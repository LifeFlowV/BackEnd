package br.com.lifeflow.google;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Um Google de mentira: autorização e agenda principal, com o bastante do comportamento real para os testes. */
class FakeGoogle {

    static final String EMAIL = "agenda@exemplo.com";
    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String EVENTS = "/calendar/v3/calendars/primary/events";

    final Map<String, ObjectNode> events = new LinkedHashMap<>();
    final List<String> writes = new ArrayList<>();
    final List<String> revoked = new ArrayList<>();
    String email = EMAIL;
    String grantedScope = GoogleClient.SCOPE;
    boolean accessExpired;
    boolean listBroken;
    int pageSize = 2500;

    private final HttpServer server;

    FakeGoogle() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/", this::handle);
        server.start();
    }

    String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    synchronized void reset() {
        events.clear();
        writes.clear();
        revoked.clear();
        email = EMAIL;
        grantedScope = GoogleClient.SCOPE;
        accessExpired = false;
        listBroken = false;
        pageSize = 2500;
    }

    /** Um evento criado direto no Google. */
    ObjectNode add(String id, String summary, LocalDate date, String start, String end) {
        ObjectNode event = JSON.createObjectNode().put("id", id).put("status", "confirmed").put("summary", summary)
                .put("eventType", "default");
        event.putObject("organizer").put("self", true);
        time(event, "start", date, start);
        time(event, "end", start == null ? date.plusDays(1) : date, end);
        events.put(id, event);
        return event;
    }

    static void time(ObjectNode event, String side, LocalDate date, String time) {
        ObjectNode node = event.putObject(side);
        if (time == null) node.put("date", date.toString());
        else node.put("dateTime", date + "T" + time + ":00-03:00");
    }

    List<ObjectNode> active() {
        return events.values().stream().filter(e -> !"cancelled".equals(e.path("status").asText())).toList();
    }

    ObjectNode titled(String summary) {
        return active().stream().filter(e -> summary.equals(e.path("summary").asText())).findFirst()
                .orElseThrow(() -> new AssertionError("Sem evento no Google: " + summary));
    }

    private synchronized void handle(HttpExchange x) throws IOException {
        String path = x.getRequestURI().getPath();
        String method = x.getRequestMethod();
        String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        if (path.equals("/token")) {
            Map<String, String> form = params(body);
            if (accessExpired) {
                reply(x, 400, "{\"error\":\"invalid_grant\"}");
                return;
            }
            ObjectNode out = JSON.createObjectNode().put("access_token", "access").put("scope", grantedScope);
            if ("authorization_code".equals(form.get("grant_type"))) out.put("refresh_token", "refresh-secreto");
            reply(x, 200, out.toString());
        } else if (path.equals("/revoke")) {
            revoked.add(params(body).get("token"));
            reply(x, 200, "{}");
        } else if (!"Bearer access".equals(x.getRequestHeaders().getFirst("Authorization"))) {
            reply(x, 401, "{}");
        } else if (path.equals(EVENTS) && method.equals("GET")) {
            list(x, params(x.getRequestURI().getRawQuery()));
        } else if (path.equals(EVENTS) && method.equals("POST")) {
            insert(x, (ObjectNode) JSON.readTree(body));
        } else if (path.startsWith(EVENTS + "/")) {
            one(x, method, path.substring(EVENTS.length() + 1), body);
        } else {
            reply(x, 404, "{}");
        }
    }

    private void list(HttpExchange x, Map<String, String> query) throws IOException {
        if (listBroken) {
            reply(x, 500, "{}");
            return;
        }
        List<ObjectNode> found = active();
        if (query.containsKey("timeMin")) {
            LocalDate from = Instant.parse(query.get("timeMin")).atZone(ZONE).toLocalDate();
            LocalDate to = Instant.parse(query.get("timeMax")).atZone(ZONE).toLocalDate();
            found = found.stream().filter(e -> !day(e).isBefore(from) && day(e).isBefore(to)).toList();
        }
        int start = Integer.parseInt(query.getOrDefault("pageToken", "0"));
        int end = Math.min(found.size(), start + pageSize);
        ObjectNode out = JSON.createObjectNode().put("summary", email);
        out.putArray("items").addAll(found.subList(start, end));
        if (end < found.size()) out.put("nextPageToken", String.valueOf(end));
        reply(x, 200, out.toString());
    }

    private static LocalDate day(JsonNode event) {
        JsonNode start = event.path("start");
        return start.has("date") ? LocalDate.parse(start.get("date").asText())
                : OffsetDateTime.parse(start.get("dateTime").asText()).atZoneSameInstant(ZONE).toLocalDate();
    }

    private void insert(HttpExchange x, ObjectNode event) throws IOException {
        String id = event.path("id").asText();
        if (!id.matches("[a-v0-9]{5,1024}")) {
            reply(x, 400, "{}");
        } else if (events.containsKey(id)) {
            reply(x, 409, "{\"error\":{\"errors\":[{\"reason\":\"duplicate\"}]}}");
        } else {
            event.put("status", "confirmed").put("eventType", "default");
            event.putObject("organizer").put("self", true);
            offsets(event);
            events.put(id, event);
            writes.add("insert " + id);
            reply(x, 200, event.toString());
        }
    }

    private void one(HttpExchange x, String method, String id, String body) throws IOException {
        ObjectNode event = events.get(id);
        if (event == null) {
            reply(x, 404, "{}");
        } else if (method.equals("GET")) {
            reply(x, 200, event.toString());
        } else if (method.equals("DELETE")) {
            if ("cancelled".equals(event.path("status").asText())) {
                reply(x, 410, "{}");
                return;
            }
            event.put("status", "cancelled");
            writes.add("delete " + id);
            reply(x, 204, "");
        } else if (method.equals("PATCH")) {
            JSON.readTree(body).properties().forEach(field -> {
                if (field.getValue().isObject() && (field.getKey().equals("start") || field.getKey().equals("end"))) {
                    ObjectNode merged = event.path(field.getKey()).isObject() ? (ObjectNode) event.get(field.getKey()) : event.putObject(field.getKey());
                    field.getValue().properties().forEach(part -> {
                        if (part.getValue().isNull()) merged.remove(part.getKey());
                        else merged.set(part.getKey(), part.getValue());
                    });
                } else {
                    event.set(field.getKey(), field.getValue());
                }
            });
            offsets(event);
            writes.add("patch " + id);
            reply(x, 200, event.toString());
        }
    }

    /** Como o Google, devolve os horários já com o deslocamento. */
    private static void offsets(ObjectNode event) {
        for (String side : new String[] {"start", "end"}) {
            if (event.path(side).has("dateTime")) {
                String value = event.path(side).get("dateTime").asText();
                if (value.length() == 19) ((ObjectNode) event.get(side)).put("dateTime", value + "-03:00");
            }
        }
    }

    private static Map<String, String> params(String query) {
        Map<String, String> out = new LinkedHashMap<>();
        if (query == null) return out;
        for (String pair : query.split("&")) {
            String[] parts = pair.split("=", 2);
            out.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8), URLDecoder.decode(parts.length > 1 ? parts[1] : "", StandardCharsets.UTF_8));
        }
        return out;
    }

    private static void reply(HttpExchange x, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().add("Content-Type", "application/json");
        x.sendResponseHeaders(status, status == 204 ? -1 : bytes.length);
        if (status != 204) x.getResponseBody().write(bytes);
        x.close();
    }
}
