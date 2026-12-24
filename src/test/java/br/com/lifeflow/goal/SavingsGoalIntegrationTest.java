package br.com.lifeflow.goal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;

class SavingsGoalIntegrationTest extends AbstractIntegrationTest {

    private final LocalDate today = LocalDate.now(ZoneId.of("America/Sao_Paulo"));

    private void assertMoney(ResultActions result, String path, String expected) throws Exception {
        assertThat(new BigDecimal(json(result, path))).isEqualByComparingTo(expected);
    }

    private String goal(MockHttpSession s, String target, LocalDate date) throws Exception {
        Map<String, Object> body = date == null ? Map.of("name", "Viagem", "targetAmount", target)
                : Map.of("name", "Viagem", "targetAmount", target, "targetDate", date.toString());
        return idOf(postAs(s, "/api/goals", body).andExpect(status().isCreated()));
    }

    @Test
    void guardarERetirarAtualizamOQueFaltaPorMes() throws Exception {
        MockHttpSession s = newUserSession();
        // o mês atual e mais dois: três meses
        String id = goal(s, "1000.00", today.withDayOfMonth(1).plusMonths(3).minusDays(1));

        ResultActions saved = postAs(s, "/api/goals/" + id + "/entries", Map.of("amount", "100.00")).andExpect(status().isCreated());
        assertMoney(saved, "$.saved", "100");
        assertMoney(saved, "$.remaining", "900");
        assertMoney(saved, "$.perMonth", "300");

        ResultActions withdrawn = postAs(s, "/api/goals/" + id + "/entries", Map.of("amount", "-99.99")).andExpect(status().isCreated());
        assertMoney(withdrawn, "$.saved", "0.01");
        assertMoney(withdrawn, "$.perMonth", "333.33"); // 999,99 / 3

        postAs(s, "/api/goals/" + id + "/entries", Map.of("amount", "-1.00")).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors.amount").exists());
    }

    @Test
    void metaAlcancadaOuSemPrazoNaoPedeValorPorMes() throws Exception {
        MockHttpSession s = newUserSession();
        String semPrazo = goal(s, "50.00", null);
        ResultActions done = postAs(s, "/api/goals/" + semPrazo + "/entries", Map.of("amount", "80.00"));
        assertMoney(done, "$.remaining", "0");
        done.andExpect(jsonPath("$.perMonth").doesNotExist());
        ResultActions list = getAs(s, "/api/goals").andExpect(status().isOk());
        assertMoney(list, "$.totalSaved", "80");
        assertMoney(list, "$.totalTarget", "50");
    }

    @Test
    void oGuardadoSaiDoDisponivelEVoltaAoExcluirAMeta() throws Exception {
        MockHttpSession s = newUserSession();
        postAs(s, "/api/accounts", Map.of("name", "Banco", "type", "CHECKING", "openingBalance", 1000, "openingDate", today.toString()));
        String id = goal(s, "500.00", null);
        postAs(s, "/api/goals/" + id + "/entries", Map.of("amount", "200.00"));

        ResultActions with = getAs(s, "/api/event-plans");
        assertMoney(with, "$.goalsSaved", "200");
        assertMoney(with, "$.available", "800");

        deleteAs(s, "/api/goals/" + id).andExpect(status().isNoContent());
        assertMoney(getAs(s, "/api/event-plans"), "$.available", "1000");
    }

    @Test
    void metaComPrazoApareceNoCalendarioENaoViraLembrete() throws Exception {
        MockHttpSession s = newUserSession();
        LocalDate date = today.plusDays(1);
        String id = goal(s, "300.00", date);
        goal(s, "50.00", null); // sem prazo não há dia onde mostrar
        String range = "/api/calendar?from=" + today + "&to=" + today.plusDays(30);

        getAs(s, range).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("GOAL"))
                .andExpect(jsonPath("$[0].sourceId").value(id))
                .andExpect(jsonPath("$[0].title").value("Meta: Viagem"))
                .andExpect(jsonPath("$[0].date").value(date.toString()))
                .andExpect(jsonPath("$[0].amount").value(300.0))
                .andExpect(jsonPath("$[0].status").value("PLANNED"))
                .andExpect(jsonPath("$[0].editable").value(false));
        getAs(s, range + "&types=GOAL").andExpect(jsonPath("$.length()").value(1));
        getAs(s, range + "&types=EVENT,BILL").andExpect(jsonPath("$.length()").value(0));
        getAs(s, "/api/reminders?ahead=7").andExpect(jsonPath("$.items.length()").value(0));

        postAs(s, "/api/goals/" + id + "/entries", Map.of("amount", "300.00"));
        getAs(s, range).andExpect(jsonPath("$[0].status").value("DONE")).andExpect(jsonPath("$[0].done").value(true));
    }

    @Test
    void recusaPrazoNoPassadoEValorInvalido() throws Exception {
        MockHttpSession s = newUserSession();
        postAs(s, "/api/goals", Map.of("name", "X", "targetAmount", 10, "targetDate", today.minusDays(1).toString()))
                .andExpect(status().isUnprocessableContent());
        postAs(s, "/api/goals", Map.of("name", " ", "targetAmount", 0)).andExpect(status().isBadRequest());
        String id = goal(s, "10.00", null);
        postAs(s, "/api/goals/" + id + "/entries", Map.of("amount", 0)).andExpect(status().isUnprocessableContent());
        postAs(s, "/api/goals/" + id + "/entries", Map.of("amount", 1, "date", today.plusDays(1).toString()))
                .andExpect(status().isUnprocessableContent());
    }
}
