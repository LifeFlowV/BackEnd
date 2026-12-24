package br.com.lifeflow.google;

import tools.jackson.databind.JsonNode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;

/** Um evento como o Google o devolve, com a leitura dele no formato do app. */
record RemoteEvent(JsonNode raw, ZoneId zone) {

    static final String APP_MARK = "cronograna";

    String id() { return raw.path("id").asString(); }

    boolean cancelled() { return "cancelled".equals(raw.path("status").asString()); }

    /** Criado por este app (e não um compromisso que já existia no Google). */
    boolean createdByApp() {
        return !raw.path("extendedProperties").path("private").path(APP_MARK).isMissingNode();
    }

    /** Local de trabalho não é compromisso; convite recusado a pessoa já tirou da agenda. */
    boolean importable() {
        if (cancelled() || "workingLocation".equals(raw.path("eventType").asString())) return false;
        for (JsonNode guest : raw.path("attendees")) {
            if (guest.path("self").asBoolean() && "declined".equals(guest.path("responseStatus").asString())) return false;
        }
        return !raw.path("start").isMissingNode();
    }

    /** Convite de outra pessoa, aniversário e afins: o app lê, mas não altera nem apaga no Google. */
    boolean writable() {
        String type = raw.path("eventType").asString("default");
        JsonNode organizer = raw.path("organizer");
        return "default".equals(type) && (organizer.isMissingNode() || organizer.path("self").asBoolean());
    }

    EventFields fields() {
        String title = raw.path("summary").asString(null);
        String description = plain(raw.path("description").asString(null));
        String location = raw.path("location").asString(null);
        JsonNode start = raw.path("start");
        if (start.hasNonNull("date")) {
            return new EventFields(title, description, LocalDate.parse(start.get("date").asString()), null, null, true, location);
        }
        LocalDateTime from = local(start);
        LocalDateTime to = local(raw.path("end"));
        LocalTime begin = from.toLocalTime().truncatedTo(ChronoUnit.MINUTES);
        LocalTime end = to.toLocalTime().truncatedTo(ChronoUnit.MINUTES);
        // O app guarda um dia só, com fim depois do início.
        if (to.toLocalDate().isAfter(from.toLocalDate()) || !end.isAfter(begin)) {
            if (begin.isAfter(LocalTime.of(23, 58))) begin = LocalTime.of(23, 58);
            end = LocalTime.of(23, 59);
        }
        return new EventFields(title, description, from.toLocalDate(), begin, end, false, location);
    }

    /** Último dia de um evento que atravessa mais de um; nulo quando começa e termina no mesmo dia. */
    LocalDate lastDay() {
        JsonNode start = raw.path("start");
        LocalDate first;
        LocalDate last;
        if (start.hasNonNull("date")) {
            first = LocalDate.parse(start.get("date").asString());
            last = LocalDate.parse(raw.path("end").path("date").asString(first.plusDays(1).toString())).minusDays(1);
        } else {
            first = local(start).toLocalDate();
            last = local(raw.path("end")).minusMinutes(1).toLocalDate();
        }
        return last.isAfter(first) ? last : null;
    }

    /**
     * Começo e fim para gravar no Google. Se a pessoa só mudou o dia, o evento inteiro anda junto, sem perder a
     * duração que o app não sabe guardar.
     */
    Map<String, Object> moved(EventFields before, EventFields after) {
        Map<String, Object> out = new HashMap<>();
        boolean onlyDay = before.allDay() == after.allDay() && java.util.Objects.equals(before.startTime(), after.startTime())
                && java.util.Objects.equals(before.endTime(), after.endTime());
        if (!onlyDay) return times(after, zone);
        long days = ChronoUnit.DAYS.between(before.date(), after.date());
        for (String side : new String[] {"start", "end"}) {
            JsonNode node = raw.path(side);
            out.put(side, node.hasNonNull("date")
                    ? day(LocalDate.parse(node.get("date").asString()).plusDays(days))
                    : moment(local(node).plusDays(days), zone));
        }
        return out;
    }

    static Map<String, Object> times(EventFields f, ZoneId zone) {
        Map<String, Object> out = new HashMap<>();
        if (f.allDay()) {
            out.put("start", day(f.date()));
            out.put("end", day(f.date().plusDays(1)));
        } else {
            LocalDateTime start = f.date().atTime(f.startTime());
            out.put("start", moment(start, zone));
            out.put("end", moment(start.plus(Duration.between(f.startTime(), f.endTime())), zone));
        }
        return out;
    }

    // Os campos nulos são necessários: é assim que um evento passa de "com horário" para "dia inteiro" e vice-versa.
    private static Map<String, Object> day(LocalDate date) {
        Map<String, Object> out = new HashMap<>();
        out.put("date", date.toString());
        out.put("dateTime", null);
        out.put("timeZone", null);
        return out;
    }

    private static Map<String, Object> moment(LocalDateTime when, ZoneId zone) {
        Map<String, Object> out = new HashMap<>();
        out.put("date", null);
        out.put("dateTime", when.truncatedTo(ChronoUnit.SECONDS).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")));
        out.put("timeZone", zone.getId());
        return out;
    }

    private LocalDateTime local(JsonNode node) {
        return OffsetDateTime.parse(node.path("dateTime").asString()).atZoneSameInstant(zone).toLocalDateTime();
    }

    /** A descrição do Google pode vir em HTML; o app mostra texto. */
    static String plain(String text) {
        if (text == null || !text.matches("(?s).*<[a-zA-Z/][^>]*>.*")) return text;
        return text.replaceAll("(?i)<br\\s*/?>|</p>|</li>|</div>", "\n")
                .replaceAll("<[a-zA-Z/][^>]*>", "")
                .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&amp;", "&");
    }
}
