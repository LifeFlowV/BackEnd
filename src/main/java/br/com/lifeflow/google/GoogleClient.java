package br.com.lifeflow.google;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

/** Chamadas HTTP ao Google (autorização e agenda principal). Os endereços são configuráveis para os testes. */
class GoogleClient {

    static final String SCOPE = "https://www.googleapis.com/auth/calendar.events";
    private static final String EVENTS = "/calendars/primary/events";

    record Tokens(String accessToken, String refreshToken, String scope) { }

    record Listing(String calendarName, List<RemoteEvent> events) { }

    record Endpoints(String authorize, String token, String revoke, String api) { }

    private final String clientId;
    private final String clientSecret;
    private final Endpoints endpoints;
    private final RestClient http;
    private final ObjectMapper mapper;

    GoogleClient(String clientId, String clientSecret, Endpoints endpoints, ObjectMapper mapper) {
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.endpoints = endpoints;
        this.mapper = mapper;
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(15));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    String authorizationUrl(String redirectUri, String state) {
        return UriComponentsBuilder.fromUriString(endpoints.authorize())
                .queryParam("client_id", "{id}").queryParam("redirect_uri", "{redirect}").queryParam("response_type", "code")
                .queryParam("scope", "{scope}").queryParam("access_type", "offline").queryParam("prompt", "consent")
                .queryParam("state", "{state}")
                .encode().build(Map.of("id", clientId, "redirect", redirectUri, "scope", SCOPE, "state", state)).toString();
    }

    Tokens exchange(String code, String redirectUri) {
        MultiValueMap<String, String> form = form("authorization_code");
        form.add("code", code);
        form.add("redirect_uri", redirectUri);
        return tokens(form);
    }

    Tokens refresh(String refreshToken) {
        MultiValueMap<String, String> form = form("refresh_token");
        form.add("refresh_token", refreshToken);
        return tokens(form);
    }

    void revoke(String token) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("token", token);
        call(() -> http.post().uri(endpoints.revoke()).contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
                .retrieve().toBodilessEntity());
    }

    /** Todos os eventos da janela, com as repetições já abertas em datas. */
    Listing list(String accessToken, LocalDate from, LocalDate to, ZoneId zone) {
        List<RemoteEvent> events = new ArrayList<>();
        String name = null;
        String page = null;
        do {
            UriComponentsBuilder query = UriComponentsBuilder.fromUriString(endpoints.api() + EVENTS)
                    .queryParam("singleEvents", true).queryParam("maxResults", 2500)
                    .queryParam("timeMin", "{min}").queryParam("timeMax", "{max}").queryParam("timeZone", "{zone}");
            Map<String, Object> values = new HashMap<>(Map.of("min", from.atStartOfDay(zone).toInstant().toString(),
                    "max", to.plusDays(1).atStartOfDay(zone).toInstant().toString(), "zone", zone.getId()));
            if (page != null) {
                query.queryParam("pageToken", "{page}");
                values.put("page", page);
            }
            String uri = query.encode().build(values).toString();
            JsonNode body = get(accessToken, uri);
            if (!body.has("items")) throw new GoogleException(0, "resposta sem eventos", null);
            body.path("items").forEach(item -> events.add(new RemoteEvent(item, zone)));
            name = body.path("summary").asString(name);
            page = body.path("nextPageToken").asString(null);
        } while (page != null);
        return new Listing(name, events);
    }

    /** Na agenda principal o nome é o próprio endereço da conta. */
    String accountEmail(String accessToken) {
        return get(accessToken, endpoints.api() + EVENTS + "?maxResults=1").path("summary").asString(null);
    }

    /** Vazio quando o evento foi apagado. */
    Optional<RemoteEvent> find(String accessToken, String eventId, ZoneId zone) {
        try {
            RemoteEvent event = new RemoteEvent(get(accessToken, eventUri(eventId)), zone);
            return event.cancelled() ? Optional.empty() : Optional.of(event);
        } catch (GoogleException e) {
            if (e.status() == 404 || e.status() == 410) return Optional.empty();
            throw e;
        }
    }

    void insert(String accessToken, Map<String, Object> event) {
        call(() -> http.post().uri(endpoints.api() + EVENTS).headers(h -> h.setBearerAuth(accessToken))
                .contentType(MediaType.APPLICATION_JSON).body(event).retrieve().toBodilessEntity());
    }

    void patch(String accessToken, String eventId, Map<String, Object> changes) {
        call(() -> http.patch().uri(java.net.URI.create(eventUri(eventId))).headers(h -> h.setBearerAuth(accessToken))
                .contentType(MediaType.APPLICATION_JSON).body(changes).retrieve().toBodilessEntity());
    }

    /** Apagar o que já não existe não é erro. */
    void delete(String accessToken, String eventId) {
        try {
            call(() -> http.delete().uri(java.net.URI.create(eventUri(eventId))).headers(h -> h.setBearerAuth(accessToken))
                    .retrieve().toBodilessEntity());
        } catch (GoogleException e) {
            if (e.status() != 404 && e.status() != 410) throw e;
        }
    }

    private String eventUri(String eventId) {
        return UriComponentsBuilder.fromUriString(endpoints.api() + EVENTS).pathSegment(eventId).build().encode().toUriString();
    }

    private JsonNode get(String accessToken, String uri) {
        return call(() -> http.get().uri(java.net.URI.create(uri)).headers(h -> h.setBearerAuth(accessToken))
                .retrieve().body(JsonNode.class));
    }

    private MultiValueMap<String, String> form(String grantType) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("grant_type", grantType);
        return form;
    }

    private Tokens tokens(MultiValueMap<String, String> form) {
        JsonNode body = call(() -> http.post().uri(endpoints.token()).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().body(JsonNode.class));
        return new Tokens(body.path("access_token").asString(null), body.path("refresh_token").asString(null), body.path("scope").asString(""));
    }

    private <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            throw new GoogleException(e.getStatusCode().value(), reason(e.getResponseBodyAsString()), e);
        } catch (RestClientException e) {
            throw new GoogleException(0, "sem resposta", e);
        }
    }

    /** O Google usa {"error": "invalid_grant"} na autorização e {"error": {"errors": [{"reason": ...}]}} na agenda. */
    private String reason(String body) {
        try {
            JsonNode error = mapper.readTree(body).path("error");
            if (error.isString()) return error.asString();
            return error.path("errors").path(0).path("reason").asString(error.path("status").asString(""));
        } catch (Exception e) {
            return "";
        }
    }
}
