package br.com.lifeflow.agenda;

import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;

/** O que acontece com o histórico e as próximas datas quando uma série é movida, editada ou concluída. */
class SerieRepetidaIntegrationTest extends AbstractIntegrationTest {

    private static final LocalDate MONDAY = LocalDate.now().plusDays(1).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));

    private Map<String, Object> weekly(String title, LocalDate start, String... days) {
        Map<String, Object> rec = new HashMap<>(Map.of("frequency", "WEEKLY", "interval", 1, "weekdays", List.of(days)));
        Map<String, Object> m = new HashMap<>(Map.of("title", title, "date", start.toString(), "recurrence", rec));
        m.put("startTime", "09:00");
        m.put("endTime", "10:00");
        m.put("allDay", false);
        return m;
    }

    private Map<String, Object> single(Map<String, Object> series, LocalDate date) {
        Map<String, Object> m = new HashMap<>(series);
        m.remove("recurrence");
        m.put("date", date.toString());
        return m;
    }

    private ResultActions schedule(MockHttpSession s, String url, LocalDate date, String start, String end) throws Exception {
        Map<String, Object> body = Map.of("date", date.toString(), "startTime", start, "endTime", end);
        return mvc.perform(patch(url).session(s).cookie(sessionCookie(s)).with(csrf()).contentType("application/json")
                .content(mapper.writeValueAsString(body)));
    }

    private ResultActions calendar(MockHttpSession s, String type) throws Exception {
        return getAs(s, "/api/calendar?types=" + type + "&from=" + MONDAY + "&to=" + MONDAY.plusWeeks(3).plusDays(6));
    }

    private static List<String> dates(LocalDate first, int weeks) {
        return java.util.stream.IntStream.range(0, weeks).mapToObj(i -> first.plusWeeks(i).toString()).toList();
    }

    @Test
    void redimensionarTodaASerieNaoApagaAsDatasAnteriores() throws Exception {
        for (String kind : List.of("events", "tasks")) {
            MockHttpSession s = newUserSession();
            String id = idOf(postAs(s, "/api/" + kind, weekly("Treino", MONDAY, "MONDAY")));
            LocalDate third = MONDAY.plusWeeks(2);
            schedule(s, "/api/" + kind + "/" + id + "/schedule?scope=ALL&occurrence=" + third, third, "09:00", "11:00")
                    .andExpect(status().isOk());
            calendar(s, kind.equals("events") ? "EVENT" : "TASK").andExpect(jsonPath("$[*].date", contains(dates(MONDAY, 4).toArray())))
                    .andExpect(jsonPath("$[*].endTime", everyItem(is("11:00:00"))));
        }
    }

    @Test
    void arrastarTodaASerieDeDiaMoveTodasAsDatas() throws Exception {
        MockHttpSession s = newUserSession();
        String id = idOf(postAs(s, "/api/events", weekly("Treino", MONDAY, "MONDAY")));
        LocalDate third = MONDAY.plusWeeks(2);
        schedule(s, "/api/events/" + id + "/schedule?scope=ALL&occurrence=" + third, third.plusDays(1), "09:00", "10:00")
                .andExpect(status().isOk());
        calendar(s, "EVENT").andExpect(jsonPath("$[*].date", contains(dates(MONDAY.plusDays(1), 4).toArray())));
    }

    @Test
    void emSerieComVariosDiasSoODiaArrastadoMuda() throws Exception {
        MockHttpSession s = newUserSession();
        String id = idOf(postAs(s, "/api/events", weekly("Treino", MONDAY, "MONDAY", "WEDNESDAY")));
        deleteAs(s, "/api/events/" + id + "?scope=THIS&occurrence=" + MONDAY.plusDays(9)).andExpect(status().isNoContent());
        schedule(s, "/api/events/" + id + "/schedule?scope=ALL&occurrence=" + MONDAY.plusDays(2), MONDAY.plusDays(3), "09:00", "10:00")
                .andExpect(status().isOk());
        getAs(s, "/api/calendar?types=EVENT&from=" + MONDAY + "&to=" + MONDAY.plusDays(13)).andExpect(jsonPath("$[*].date",
                contains(MONDAY.toString(), MONDAY.plusDays(3).toString(), MONDAY.plusDays(7).toString())));
    }

    @Test
    void arrastarEstaEAsProximasMoveODiaDaSemana() throws Exception {
        MockHttpSession s = newUserSession();
        String id = idOf(postAs(s, "/api/events", weekly("Treino", MONDAY, "MONDAY")));
        LocalDate third = MONDAY.plusWeeks(2);
        schedule(s, "/api/events/" + id + "/schedule?scope=THIS_AND_FOLLOWING&occurrence=" + third, third.plusDays(1), "09:00", "10:00")
                .andExpect(status().isOk());
        calendar(s, "EVENT").andExpect(jsonPath("$[*].date", contains(MONDAY.toString(), MONDAY.plusWeeks(1).toString(),
                third.plusDays(1).toString(), third.plusWeeks(1).plusDays(1).toString())));
    }

    @Test
    void arrastarASerieMensalInteiraMudaODiaDoMes() throws Exception {
        MockHttpSession s = newUserSession();
        LocalDate start = LocalDate.now().plusMonths(1).withDayOfMonth(5);
        Map<String, Object> series = weekly("Aluguel", start, "MONDAY");
        series.put("recurrence", Map.of("frequency", "MONTHLY", "interval", 1, "monthDay", 5));
        String id = idOf(postAs(s, "/api/events", series));
        deleteAs(s, "/api/events/" + id + "?scope=THIS&occurrence=" + start.plusMonths(2)).andExpect(status().isNoContent());
        LocalDate second = start.plusMonths(1);
        schedule(s, "/api/events/" + id + "/schedule?scope=ALL&occurrence=" + second, second.withDayOfMonth(8), "09:00", "10:00")
                .andExpect(status().isOk());
        getAs(s, "/api/calendar?types=EVENT&from=" + start.withDayOfMonth(1) + "&to=" + start.plusMonths(3).withDayOfMonth(28))
                .andExpect(jsonPath("$[*].date", contains(start.withDayOfMonth(8).toString(), second.withDayOfMonth(8).toString(),
                        start.plusMonths(3).withDayOfMonth(8).toString())));
    }

    @Test
    void editarDaPrimeiraDataEmDianteNaoDeixaUmaCopiaFantasma() throws Exception {
        for (String kind : List.of("events", "tasks")) {
            MockHttpSession s = newUserSession();
            Map<String, Object> series = weekly("Antigo", MONDAY, "MONDAY");
            String id = idOf(postAs(s, "/api/" + kind, series));
            Map<String, Object> edit = weekly("Novo", MONDAY, "MONDAY");
            putAs(s, "/api/" + kind + "/" + id + "?scope=THIS_AND_FOLLOWING&occurrence=" + MONDAY, edit).andExpect(status().isOk());
            getAs(s, "/api/" + kind).andExpect(jsonPath("$[*].title", contains("Novo")));
        }
    }

    @Test
    void estaEAsProximasNaoTrazDeVoltaDatasExcluidasNemPerdeStatus() throws Exception {
        MockHttpSession s = newUserSession();
        Map<String, Object> series = weekly("Aula", MONDAY, "MONDAY");
        String id = idOf(postAs(s, "/api/events", series));
        deleteAs(s, "/api/events/" + id + "?scope=THIS&occurrence=" + MONDAY.plusWeeks(2)).andExpect(status().isNoContent());
        postAs(s, "/api/events/" + id + "/status?occurrence=" + MONDAY.plusWeeks(3), Map.of("status", "CANCELED")).andExpect(status().isOk());
        Map<String, Object> edit = weekly("Aula nova", MONDAY.plusWeeks(1), "MONDAY");
        putAs(s, "/api/events/" + id + "?scope=THIS_AND_FOLLOWING&occurrence=" + MONDAY.plusWeeks(1), edit).andExpect(status().isOk());
        calendar(s, "EVENT").andExpect(jsonPath("$[*].date", contains(MONDAY.toString(), MONDAY.plusWeeks(1).toString(), MONDAY.plusWeeks(3).toString())))
                .andExpect(jsonPath("$[2].status").value("CANCELED"));
    }

    @Test
    void editarSoEstaOcorrenciaMantemOQueJaEstavaMarcado() throws Exception {
        for (String kind : List.of("events", "tasks")) {
            MockHttpSession s = newUserSession();
            Map<String, Object> series = weekly("Curso", MONDAY, "MONDAY");
            String id = idOf(postAs(s, "/api/" + kind, series));
            postAs(s, "/api/" + kind + "/" + id + "/status?occurrence=" + MONDAY, Map.of("status", "DONE")).andExpect(status().isOk());
            putAs(s, "/api/" + kind + "/" + id + "?scope=THIS&occurrence=" + MONDAY, single(series, MONDAY))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DONE"));
        }
    }

    @Test
    void proximaDaTarefaRepetidaPulaAsJaConcluidas() throws Exception {
        MockHttpSession s = newUserSession();
        String id = idOf(postAs(s, "/api/tasks", weekly("Regar", MONDAY, "MONDAY")));
        postAs(s, "/api/tasks/" + id + "/status?occurrence=" + MONDAY, Map.of("status", "DONE"))
                .andExpect(jsonPath("$.nextOccurrence").value(MONDAY.plusWeeks(1).toString()));
    }

    @Test
    void proximaDaContaRepetidaPulaAsJaPagas() throws Exception {
        MockHttpSession s = newUserSession();
        String account = idOf(postAs(s, "/api/accounts", Map.of("name", "Banco", "type", "CHECKING", "openingBalance", 1000,
                "openingDate", LocalDate.now().minusDays(30).toString())));
        LocalDate start = LocalDate.now().plusDays(1);
        String bill = idOf(postAs(s, "/api/recurring", Map.of("type", "EXPENSE", "description", "Internet", "amount", 100,
                "accountId", account, "startDate", start.toString(), "recurrence", Map.of("frequency", "WEEKLY", "interval", 1))));
        postAs(s, "/api/recurring/" + bill + "/settle", Map.of("occurrence", start.toString())).andExpect(status().isOk());
        getAs(s, "/api/recurring").andExpect(jsonPath("$[0].nextOccurrence").value(start.plusWeeks(1).toString()));
    }
}
