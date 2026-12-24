package br.com.lifeflow.reminder;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;

class ReminderIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private Clock clock;

    private LocalDate today() { return LocalDate.now(clock); }

    private String account(MockHttpSession s) throws Exception {
        return idOf(postAs(s, "/api/accounts", Map.of("name", "Conta", "type", "CHECKING", "openingBalance", "1000.00", "openingDate", "2000-01-01")));
    }

    private String bill(MockHttpSession s, String accountId, String description, LocalDate due) throws Exception {
        Map<String, Object> m = new HashMap<>();
        m.put("type", "EXPENSE"); m.put("description", description); m.put("amount", "80.00"); m.put("competenceDate", due.toString());
        m.put("dueDate", due.toString()); m.put("accountId", accountId); m.put("settled", false);
        return idOf(postAs(s, "/api/transactions", m));
    }

    private void event(MockHttpSession s, String title, LocalDate date) throws Exception {
        postAs(s, "/api/events", Map.of("title", title, "date", date.toString(), "allDay", true)).andExpect(status().isCreated());
    }

    private List<String> titles(MockHttpSession s, String url) throws Exception {
        return JsonPath.read(getAs(s, url).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8), "$.items[*].title");
    }

    private List<String> keys(MockHttpSession s, String title) throws Exception {
        return JsonPath.read(getAs(s, "/api/reminders").andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8), "$.items[?(@.title=='" + title + "')].key");
    }

    @Test
    void usaAAntecedenciaDeCadaGrupoEIgnoraOQueAindaEstaLonge() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s);
        bill(s, conta, "Luz", today().plusDays(3));       // dentro dos 3 dias padrão
        bill(s, conta, "Água", today().plusDays(4));      // fora
        bill(s, conta, "Aluguel", today().minusDays(2));  // atrasada
        event(s, "Dentista", today().plusDays(1));        // 1 dia antes
        event(s, "Show", today().plusDays(2));
        event(s, "Reunião passada", today().minusDays(1));
        postAs(s, "/api/tasks", Map.of("title", "Entregar relatório", "date", today().toString())).andExpect(status().isCreated());
        postAs(s, "/api/tasks", Map.of("title", "Tarefa de amanhã", "date", today().plusDays(1).toString())).andExpect(status().isCreated());

        getAs(s, "/api/reminders").andExpect(jsonPath("$.items[*].title", contains("Aluguel", "Entregar relatório", "Dentista", "Luz")))
                .andExpect(jsonPath("$.items[0].overdue").value(true)).andExpect(jsonPath("$.items[0].daysUntil").value(-2))
                .andExpect(jsonPath("$.items[3].amount").value(80.00)).andExpect(jsonPath("$.dismissed").value(0));
        // para agendar no aparelho: inclui o que passa a valer nos próximos dias, com o dia do aviso
        getAs(s, "/api/reminders?ahead=2").andExpect(jsonPath("$.items[*].title", hasItems("Água", "Show", "Tarefa de amanhã")))
                .andExpect(jsonPath("$.items[?(@.title=='Água')].remindOn", contains(today().plusDays(1).toString())));
    }

    @Test
    void contaPagaSaiDosLembretes() throws Exception {
        MockHttpSession s = newUserSession();
        String id = bill(s, account(s), "Internet", today());
        getAs(s, "/api/reminders").andExpect(jsonPath("$.items", hasSize(1)));
        postAs(s, "/api/transactions/" + id + "/settle", null).andExpect(status().isOk());
        getAs(s, "/api/reminders").andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    void preferenciasMudamOsAvisosEValidamOsLimites() throws Exception {
        MockHttpSession s = newUserSession();
        bill(s, account(s), "Água", today().plusDays(10));
        event(s, "Dentista", today());
        getAs(s, "/api/reminders/settings").andExpect(jsonPath("$.billDays").value(3)).andExpect(jsonPath("$.eventDays").value(1));
        Map<String, Object> prefs = Map.of("eventsEnabled", false, "eventDays", 1, "tasksEnabled", true, "taskDays", 0, "billsEnabled", true, "billDays", 10);
        putAs(s, "/api/reminders/settings", prefs).andExpect(status().isOk());
        putAs(s, "/api/reminders/settings", prefs).andExpect(status().isOk());   // grava de novo sem duplicar
        getAs(s, "/api/reminders/settings").andExpect(jsonPath("$.billDays").value(10)).andExpect(jsonPath("$.eventsEnabled").value(false));
        getAs(s, "/api/reminders").andExpect(jsonPath("$.items[*].title", contains("Água")));

        Map<String, Object> invalid = new HashMap<>(prefs);
        invalid.put("billDays", 31);
        putAs(s, "/api/reminders/settings", invalid).andExpect(status().isBadRequest());
        getAs(s, "/api/reminders?ahead=31").andExpect(status().isUnprocessableContent());
    }

    @Test
    void dispensarEscondeSoParaODonoEPodeSerDesfeito() throws Exception {
        MockHttpSession dono = newUserSession();
        MockHttpSession outro = newUserSession();
        event(dono, "Dentista", today());
        List<String> keys = keys(dono, "Dentista");

        postAs(outro, "/api/reminders/dismissals", Map.of("keys", keys)).andExpect(status().isNoContent());
        getAs(outro, "/api/reminders").andExpect(jsonPath("$.items", hasSize(0)));   // não enxerga o do dono
        getAs(dono, "/api/reminders").andExpect(jsonPath("$.items", hasSize(1)));

        postAs(dono, "/api/reminders/dismissals", Map.of("keys", keys)).andExpect(status().isNoContent());
        postAs(dono, "/api/reminders/dismissals", Map.of("keys", keys)).andExpect(status().isNoContent());   // repetir não falha
        getAs(dono, "/api/reminders").andExpect(jsonPath("$.items", hasSize(0))).andExpect(jsonPath("$.dismissed").value(1));
        deleteAs(dono, "/api/reminders/dismissals").andExpect(status().isNoContent());
        getAs(dono, "/api/reminders").andExpect(jsonPath("$.items", hasSize(1)));

        postAs(dono, "/api/reminders/dismissals", Map.of("keys", List.of("qualquer coisa"))).andExpect(status().isBadRequest());
    }

    @Test
    void tarefaRepetidaAtrasadaViraUmSoAviso() throws Exception {
        MockHttpSession s = newUserSession();
        postAs(s, "/api/tasks", Map.of("title", "Remédio", "date", today().minusDays(10).toString(),
                "recurrence", Map.of("frequency", "DAILY", "interval", 1))).andExpect(status().isCreated());
        getAs(s, "/api/reminders").andExpect(jsonPath("$.items", hasSize(2)))   // o atrasado mais recente e o de hoje
                .andExpect(jsonPath("$.items[0].date").value(today().minusDays(1).toString()));
        postAs(s, "/api/reminders/dismissals", Map.of("keys", List.of(keys(s, "Remédio").get(0)))).andExpect(status().isNoContent());
        getAs(s, "/api/reminders").andExpect(jsonPath("$.items", hasSize(1))).andExpect(jsonPath("$.items[0].daysUntil").value(0));
    }

    @Test
    void exigeLogin() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/reminders"))
                .andExpect(status().isUnauthorized());
    }
}
