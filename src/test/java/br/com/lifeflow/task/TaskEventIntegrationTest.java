package br.com.lifeflow.task;

import static org.hamcrest.Matchers.*;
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

class TaskEventIntegrationTest extends AbstractIntegrationTest {

    /** Próxima segunda-feira (futura), para séries semanais previsíveis. */
    private static final LocalDate MONDAY = LocalDate.now().plusDays(1).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));

    private Map<String, Object> task(String title, LocalDate date) {
        Map<String, Object> m = new HashMap<>();
        m.put("title", title);
        if (date != null) m.put("date", date.toString());
        return m;
    }

    private Map<String, Object> weekly(String title, String... days) {
        Map<String, Object> m = task(title, MONDAY);
        Map<String, Object> rec = new HashMap<>();
        rec.put("frequency", "WEEKLY");
        rec.put("interval", 1);
        rec.put("weekdays", List.of(days));
        m.put("recurrence", rec);
        return m;
    }

    private Map<String, Object> event(String title, LocalDate date, String start, String end) {
        Map<String, Object> m = new HashMap<>();
        m.put("title", title); m.put("date", date.toString()); m.put("startTime", start); m.put("endTime", end); m.put("allDay", false);
        return m;
    }

    // ---------- tarefas ----------

    @Test
    void tarefaAtrasadaEDerivadaDaDataENaoDeUmStatus() throws Exception {
        MockHttpSession s = newUserSession();
        String id = idOf(postAs(s, "/api/tasks", task("Pagar IPTU", LocalDate.now().minusDays(2))));
        getAs(s, "/api/tasks/" + id).andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.overdue").value(true));
        postAs(s, "/api/tasks/" + id + "/status", Map.of("status", "DONE")).andExpect(jsonPath("$.overdue").value(false)).andExpect(jsonPath("$.completedAt").exists());
        postAs(s, "/api/tasks/" + id + "/status", Map.of("status", "PENDING")).andExpect(jsonPath("$.completedAt").doesNotExist());
    }

    @Test
    void subtarefasAcompanhamProgressoENaoTemTerceiroNivel() throws Exception {
        MockHttpSession s = newUserSession();
        String pai = idOf(postAs(s, "/api/tasks", task("Mudança", LocalDate.now())));
        Map<String, Object> sub = task("Encaixotar livros", null);
        sub.put("parentTaskId", pai);
        String filha = idOf(postAs(s, "/api/tasks", sub));
        postAs(s, "/api/tasks/" + filha + "/status", Map.of("status", "DONE")).andExpect(status().isOk());
        getAs(s, "/api/tasks/" + pai).andExpect(jsonPath("$.subtaskTotal").value(1)).andExpect(jsonPath("$.subtaskDone").value(1));
        Map<String, Object> neta = task("Neta", null);
        neta.put("parentTaskId", filha);
        postAs(s, "/api/tasks", neta).andExpect(status().isUnprocessableContent());
    }

    @Test
    void horarioSemDataEFimAntesDoInicioSaoRecusados() throws Exception {
        MockHttpSession s = newUserSession();
        Map<String, Object> semData = task("X", null);
        semData.put("startTime", "10:00");
        postAs(s, "/api/tasks", semData).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.errors.date").exists());
        Map<String, Object> invertida = task("Y", LocalDate.now());
        invertida.put("startTime", "11:00"); invertida.put("endTime", "10:00");
        postAs(s, "/api/tasks", invertida).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.errors.endTime").exists());
    }

    @Test
    void duplicarCopiaATarefaESuasSubtarefas() throws Exception {
        MockHttpSession s = newUserSession();
        String pai = idOf(postAs(s, "/api/tasks", task("Relatório", LocalDate.now())));
        Map<String, Object> sub = task("Coletar dados", null);
        sub.put("parentTaskId", pai);
        postAs(s, "/api/tasks", sub).andExpect(status().isCreated());
        postAs(s, "/api/tasks/" + pai + "/duplicate", null).andExpect(status().isCreated()).andExpect(jsonPath("$.title").value("Relatório (cópia)"))
                .andExpect(jsonPath("$.subtaskTotal").value(1));
    }

    // ---------- recorrência ----------

    @Test
    void conclusaoDeUmaOcorrenciaNaoAfetaAsOutras() throws Exception {
        MockHttpSession s = newUserSession();
        String id = idOf(postAs(s, "/api/tasks", weekly("Academia", "MONDAY", "WEDNESDAY")));
        String segunda = MONDAY.toString();
        postAs(s, "/api/tasks/" + id + "/status?occurrence=" + segunda, Map.of("status", "DONE")).andExpect(status().isOk());
        String to = MONDAY.plusDays(6).toString();
        getAs(s, "/api/calendar?from=" + segunda + "&to=" + to + "&types=TASK").andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].done").value(true)).andExpect(jsonPath("$[1].done").value(false));
        postAs(s, "/api/tasks/" + id + "/status", Map.of("status", "DONE")).andExpect(status().isUnprocessableContent());   // exige a ocorrência
    }

    @Test
    void editarApenasEstaOcorrenciaCriaUmaTarefaAvulsaEPulaAOriginal() throws Exception {
        MockHttpSession s = newUserSession();
        String id = idOf(postAs(s, "/api/tasks", weekly("Estudar", "MONDAY")));
        Map<String, Object> edit = weekly("Estudar (prova)", "MONDAY");
        edit.remove("recurrence");
        putAs(s, "/api/tasks/" + id + "?scope=THIS&occurrence=" + MONDAY, edit).andExpect(status().isOk()).andExpect(jsonPath("$.recurrence").doesNotExist());
        String to = MONDAY.plusDays(14).toString();
        getAs(s, "/api/calendar?from=" + MONDAY + "&to=" + to + "&types=TASK").andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].title").value("Estudar (prova)")).andExpect(jsonPath("$[1].title").value("Estudar"));
    }

    @Test
    void editarEstaEAsProximasEncerraASerieAntigaEIniciaUmaNova() throws Exception {
        MockHttpSession s = newUserSession();
        String id = idOf(postAs(s, "/api/tasks", weekly("Reunião", "MONDAY")));
        LocalDate segunda = MONDAY.plusWeeks(2);
        Map<String, Object> edit = weekly("Reunião nova", "MONDAY");
        edit.put("date", segunda.toString());
        putAs(s, "/api/tasks/" + id + "?scope=THIS_AND_FOLLOWING&occurrence=" + segunda, edit).andExpect(status().isOk());
        getAs(s, "/api/calendar?from=" + MONDAY + "&to=" + MONDAY.plusWeeks(3) + "&types=TASK").andExpect(jsonPath("$[?(@.title=='Reunião')]", hasSize(2)))
                .andExpect(jsonPath("$[?(@.title=='Reunião nova')]", hasSize(2)));
    }

    @Test
    void excluirApenasUmaOcorrenciaMantemAsDemais() throws Exception {
        MockHttpSession s = newUserSession();
        String id = idOf(postAs(s, "/api/tasks", weekly("Aula", "MONDAY")));
        deleteAs(s, "/api/tasks/" + id + "?scope=THIS&occurrence=" + MONDAY.plusWeeks(1)).andExpect(status().isNoContent());
        getAs(s, "/api/calendar?from=" + MONDAY + "&to=" + MONDAY.plusWeeks(2) + "&types=TASK").andExpect(jsonPath("$", hasSize(2)));
        deleteAs(s, "/api/tasks/" + id + "?scope=THIS&occurrence=" + MONDAY.plusDays(1)).andExpect(status().isUnprocessableContent());   // não é ocorrência
    }

    // ---------- eventos e conflitos ----------

    @Test
    void sobreposicaoDeHorarioGeraAvisoEntreEventosENaoBloqueia() throws Exception {
        MockHttpSession s = newUserSession();
        LocalDate dia = LocalDate.now().plusDays(3);
        postAs(s, "/api/events", event("Dentista", dia, "10:00", "11:00")).andExpect(status().isCreated()).andExpect(jsonPath("$.hasConflict").value(false));
        postAs(s, "/api/events", event("Reunião", dia, "10:30", "11:30")).andExpect(status().isCreated()).andExpect(jsonPath("$.hasConflict").value(true));
        getAs(s, "/api/calendar?from=" + dia + "&to=" + dia).andExpect(jsonPath("$[*].conflict", everyItem(is(true))));
    }

    @Test
    void eventoExigeHorarioOuDiaInteiro() throws Exception {
        MockHttpSession s = newUserSession();
        Map<String, Object> semHora = event("X", LocalDate.now(), null, null);
        postAs(s, "/api/events", semHora).andExpect(status().isUnprocessableContent());
        semHora.put("allDay", true);
        postAs(s, "/api/events", semHora).andExpect(status().isCreated());
    }

    @Test
    void arrastarBlocoPersisteANovaAgendaEStatusFicaPreservado() throws Exception {
        MockHttpSession s = newUserSession();
        LocalDate dia = LocalDate.now().plusDays(2);
        String id = idOf(postAs(s, "/api/events", event("Futebol", dia, "18:00", "19:30")));
        Map<String, Object> patch = new HashMap<>();
        patch.put("date", dia.plusDays(1).toString()); patch.put("startTime", "19:00"); patch.put("endTime", "20:30");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/events/" + id + "/schedule").cookie(sessionCookie(s))
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType("application/json").content(mapper.writeValueAsString(patch)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.date").value(dia.plusDays(1).toString())).andExpect(jsonPath("$.startTime").value("19:00:00"));
        postAs(s, "/api/events/" + id + "/status", Map.of("status", "DONE")).andExpect(jsonPath("$.status").value("DONE"));
        getAs(s, "/api/events/" + id).andExpect(jsonPath("$.endTime").value("20:30:00"));
    }

    @Test
    void usuarioNaoAcessaTarefasEEventosDeOutro() throws Exception {
        MockHttpSession dono = newUserSession();
        MockHttpSession intruso = newUserSession();
        String t = idOf(postAs(dono, "/api/tasks", task("Privada", LocalDate.now())));
        String e = idOf(postAs(dono, "/api/events", event("Privado", LocalDate.now(), "09:00", "10:00")));
        getAs(intruso, "/api/tasks/" + t).andExpect(status().isNotFound());
        postAs(intruso, "/api/tasks/" + t + "/status", Map.of("status", "DONE")).andExpect(status().isNotFound());
        deleteAs(intruso, "/api/events/" + e).andExpect(status().isNotFound());
        getAs(intruso, "/api/calendar?from=" + LocalDate.now() + "&to=" + LocalDate.now()).andExpect(jsonPath("$", hasSize(0)));
    }
}
