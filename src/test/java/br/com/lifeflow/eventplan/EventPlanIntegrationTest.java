package br.com.lifeflow.eventplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;

class EventPlanIntegrationTest extends AbstractIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Sao_Paulo"));

    private Map<String, Object> eventBody(String title, int daysAhead) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", title);
        body.put("date", TODAY.plusDays(daysAhead).toString());
        body.put("allDay", true);
        return body;
    }

    private String event(MockHttpSession s, String title, int daysAhead) throws Exception {
        return idOf(postAs(s, "/api/events", eventBody(title, daysAhead)).andExpect(status().isCreated()));
    }

    private String account(MockHttpSession s) throws Exception {
        return idOf(postAs(s, "/api/accounts", Map.of("name", "Conta", "type", "CHECKING", "openingBalance", "1000.00",
                "openingDate", "2000-01-01")).andExpect(status().isCreated()));
    }

    private Map<String, Object> item(String description, String amount, String group) {
        Map<String, Object> body = new HashMap<>();
        body.put("description", description);
        body.put("amount", amount);
        body.put("optionGroup", group);
        return body;
    }

    private String addItem(MockHttpSession s, String eventId, String description, String amount, String group) throws Exception {
        ResultActions result = postAs(s, "/api/events/" + eventId + "/plan/items", item(description, amount, group))
                .andExpect(status().isCreated());
        List<String> ids = JsonPath.read(result.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8),
                "$.items[?(@.description=='" + description + "')].id");
        return ids.get(0);
    }

    private void assertMoney(ResultActions result, String path, String expected) throws Exception {
        assertThat(new BigDecimal(json(result, path))).as(path).isEqualByComparingTo(expected);
    }

    private String plan(String eventId) {
        return "/api/events/" + eventId + "/plan";
    }

    @Test
    void alternativasContamUmaVezEReservaNaoMexeNoSaldo() throws Exception {
        MockHttpSession s = newUserSession();
        account(s);
        String id = event(s, "Hackathon", 14);
        addItem(s, id, "Alimentação", "120.00", null);
        addItem(s, id, "Ônibus", "40.00", "Transporte");
        String app = addItem(s, id, "Aplicativo", "90.00", "transporte");

        ResultActions before = getAs(s, plan(id)).andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.daysUntil").value(14));
        assertMoney(before, "$.estimated", "160");

        ResultActions chosen = postAs(s, plan(id) + "/items/" + app + "/select", null).andExpect(status().isOk());
        assertMoney(chosen, "$.estimated", "210");

        ResultActions reserved = postAs(s, plan(id) + "/reserves", Map.of("amount", "50.00")).andExpect(status().isCreated());
        assertMoney(reserved, "$.held", "50");
        assertMoney(reserved, "$.toReserve", "160");
        assertMoney(reserved, "$.perWeek", "80");

        ResultActions overview = getAs(s, "/api/event-plans").andExpect(jsonPath("$.events", hasSize(1)));
        assertMoney(overview, "$.consolidatedBalance", "1000");
        assertMoney(overview, "$.totalHeld", "50");
        assertMoney(overview, "$.available", "950");
        assertMoney(overview, "$.totalToReserve", "160");

        postAs(s, plan(id) + "/reserves", Map.of("amount", "-60.00")).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors.amount").exists());
        ResultActions released = postAs(s, plan(id) + "/reserves", Map.of("amount", "-20.00")).andExpect(status().isCreated());
        assertMoney(released, "$.reserved", "30");
    }

    @Test
    void despesaRegistradaViraTransacaoEConsomeAReserva() throws Exception {
        MockHttpSession s = newUserSession();
        String account = account(s);
        String id = event(s, "Viagem", 10);
        String hotel = addItem(s, id, "Hospedagem", "300.00", null);
        addItem(s, id, "Comida", "100.00", null);
        postAs(s, plan(id) + "/reserves", Map.of("amount", "350.00")).andExpect(status().isCreated());

        ResultActions paid = postAs(s, plan(id) + "/items/" + hotel + "/expense",
                Map.of("accountId", account, "amount", "280.00", "paid", true)).andExpect(status().isCreated());
        assertMoney(paid, "$.paid", "280");
        assertMoney(paid, "$.held", "70");
        assertMoney(paid, "$.toReserve", "30");

        ResultActions overview = getAs(s, "/api/event-plans");
        assertMoney(overview, "$.consolidatedBalance", "720");
        assertMoney(overview, "$.available", "650");

        // Segundo registro, exclusão do item pago e troca de grupo são recusados.
        postAs(s, plan(id) + "/items/" + hotel + "/expense", Map.of("accountId", account, "paid", true))
                .andExpect(status().isUnprocessableContent());
        deleteAs(s, plan(id) + "/items/" + hotel).andExpect(status().isUnprocessableContent());
        putAs(s, plan(id) + "/items/" + hotel, item("Hospedagem", "300.00", "Onde ficar")).andExpect(status().isUnprocessableContent());

        // Estornar a despesa devolve o item para "em aberto".
        String tx = JsonPath.<List<String>>read(paid.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8),
                "$.items[?(@.description=='Hospedagem')].transactionId").get(0);
        postAs(s, "/api/transactions/" + tx + "/reverse", Map.of()).andExpect(status().is2xxSuccessful());
        ResultActions after = getAs(s, plan(id));
        assertMoney(after, "$.paid", "0");
        assertMoney(after, "$.held", "350");
        assertMoney(after, "$.toReserve", "50");
    }

    @Test
    void contaAPagarNaoContaComoPagaAteSerLiquidada() throws Exception {
        MockHttpSession s = newUserSession();
        String account = account(s);
        String id = event(s, "Show", 20);
        String ticket = addItem(s, id, "Ingresso", "150.00", null);

        ResultActions planned = postAs(s, plan(id) + "/items/" + ticket + "/expense",
                Map.of("accountId", account, "date", TODAY.plusDays(5).toString(), "paid", false)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].transactionStatus").value("PLANNED"));
        assertMoney(planned, "$.paid", "0");
        assertMoney(planned, "$.toReserve", "150");

        String tx = json(getAs(s, plan(id)), "$.items[0].transactionId");
        postAs(s, "/api/transactions/" + tx + "/settle", Map.of()).andExpect(status().isOk());
        assertMoney(getAs(s, plan(id)), "$.paid", "150");
    }

    @Test
    void excluirItemCancelaAContaAPagarQueNasceuDele() throws Exception {
        MockHttpSession s = newUserSession();
        String account = account(s);
        String id = event(s, "Show", 10);
        String ticket = addItem(s, id, "Ingresso", "150.00", null);
        ResultActions planned = postAs(s, plan(id) + "/items/" + ticket + "/expense",
                Map.of("accountId", account, "amount", "150.00", "paid", false)).andExpect(status().isCreated());
        String tx = JsonPath.<List<String>>read(planned.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8),
                "$.items[?(@.description=='Ingresso')].transactionId").get(0);

        deleteAs(s, plan(id) + "/items/" + ticket).andExpect(status().isOk());

        getAs(s, "/api/transactions/" + tx).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELED"));
    }

    @Test
    void reservaDeContaQueJaEstaNoAPagarEInformadaParaNaoSerDescontadaDuasVezes() throws Exception {
        MockHttpSession s = newUserSession();
        String account = account(s);
        String id = event(s, "Viagem", 10);
        String hotel = addItem(s, id, "Hospedagem", "300.00", null);
        String food = addItem(s, id, "Comida", "100.00", null);
        postAs(s, plan(id) + "/reserves", Map.of("amount", "250.00")).andExpect(status().isCreated());
        assertMoney(getAs(s, "/api/event-plans"), "$.totalHeldInBills", "0");

        // Vence hoje, então já entra em "a pagar" deste mês: os 250 guardados são para essa mesma conta.
        postAs(s, plan(id) + "/items/" + hotel + "/expense", Map.of("accountId", account, "paid", false))
                .andExpect(status().isCreated());
        ResultActions overview = getAs(s, "/api/event-plans");
        assertMoney(overview, "$.totalHeld", "250");
        assertMoney(overview, "$.totalHeldInBills", "250");

        // Uma conta que vence só daqui a dois meses ainda não está em "a pagar": a reserva segue separada.
        deleteAs(s, plan(id) + "/items/" + hotel).andExpect(status().isOk());
        postAs(s, plan(id) + "/items/" + food + "/expense",
                Map.of("accountId", account, "paid", false, "date", TODAY.plusDays(70).toString())).andExpect(status().isCreated());
        assertMoney(getAs(s, "/api/event-plans"), "$.totalHeldInBills", "0");
    }

    @Test
    void reservaDeCompraNumaFaturaEmAbertoTambemEInformada() throws Exception {
        MockHttpSession s = newUserSession();
        String account = account(s);
        String card = idOf(postAs(s, "/api/credit-cards", Map.of("name", "Cartão", "creditLimit", "5000.00", "closingDay", 10,
                "dueDay", 17, "paymentAccountId", account)).andExpect(status().isCreated()));
        String id = event(s, "Show", 10);
        String ticket = addItem(s, id, "Ingresso", "150.00", null);
        postAs(s, plan(id) + "/reserves", Map.of("amount", "200.00")).andExpect(status().isCreated());

        // Compra de dois meses atrás: a fatura já venceu e conta como atrasada no início.
        postAs(s, plan(id) + "/items/" + ticket + "/card-purchase", Map.of("cardId", card, "date", TODAY.minusDays(70).toString()))
                .andExpect(status().isCreated());

        ResultActions overview = getAs(s, "/api/event-plans");
        assertMoney(overview, "$.totalHeld", "200");
        assertMoney(overview, "$.totalHeldInBills", "150");
    }

    @Test
    void excluirAlternativaEscolhidaPassaAEscolhaEExcluirEventoLiberaAReserva() throws Exception {
        MockHttpSession s = newUserSession();
        account(s);
        String id = event(s, "Congresso", 30);
        String cheap = addItem(s, id, "Pousada", "100.00", "Dormir");
        addItem(s, id, "Hotel", "250.00", "Dormir");

        ResultActions result = deleteAs(s, plan(id) + "/items/" + cheap).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].selected").value(true));
        assertMoney(result, "$.estimated", "250");

        postAs(s, plan(id) + "/reserves", Map.of("amount", "100.00")).andExpect(status().isCreated());
        deleteAs(s, "/api/events/" + id).andExpect(status().isNoContent());
        getAs(s, plan(id)).andExpect(status().isNotFound());
        assertMoney(getAs(s, "/api/event-plans"), "$.totalHeld", "0");
    }

    @Test
    void eventoCanceladoLiberaAReserva() throws Exception {
        MockHttpSession s = newUserSession();
        account(s);
        String id = event(s, "Festa", 8);
        addItem(s, id, "Presente", "80.00", null);
        postAs(s, plan(id) + "/reserves", Map.of("amount", "80.00")).andExpect(status().isCreated());
        postAs(s, "/api/events/" + id + "/status", Map.of("status", "CANCELED")).andExpect(status().isOk());

        ResultActions overview = getAs(s, "/api/event-plans");
        assertMoney(overview, "$.totalHeld", "0");
        assertMoney(overview, "$.totalToReserve", "0");
        postAs(s, plan(id) + "/reserves", Map.of("amount", "10.00")).andExpect(status().isUnprocessableContent());
    }

    @Test
    void outroUsuarioNaoVeNemAlteraOPlanejamento() throws Exception {
        MockHttpSession owner = newUserSession();
        MockHttpSession other = newUserSession();
        String otherAccount = account(other);
        String id = event(owner, "Particular", 5);
        String itemId = addItem(owner, id, "Algo", "10.00", null);

        getAs(other, plan(id)).andExpect(status().isNotFound());
        postAs(other, plan(id) + "/items", item("x", "1.00", null)).andExpect(status().isNotFound());
        putAs(other, plan(id) + "/items/" + itemId, item("x", "1.00", null)).andExpect(status().isNotFound());
        deleteAs(other, plan(id) + "/items/" + itemId).andExpect(status().isNotFound());
        postAs(other, plan(id) + "/reserves", Map.of("amount", "1.00")).andExpect(status().isNotFound());
        getAs(other, "/api/event-plans").andExpect(jsonPath("$.events", hasSize(0)));
        // A conta de outro usuário não serve para registrar despesa no meu evento.
        postAs(owner, plan(id) + "/items/" + itemId + "/expense", Map.of("accountId", otherAccount, "paid", true))
                .andExpect(status().isNotFound());
    }

    @Test
    void recusaCategoriaDeReceitaEValorInvalido() throws Exception {
        MockHttpSession s = newUserSession();
        String id = event(s, "Único", 3);
        postAs(s, plan(id) + "/items", item("x", "0.00", null)).andExpect(status().isBadRequest());
        String income = json(getAs(s, "/api/categories"), "$[?(@.name=='Renda')].id").replaceAll("[\\[\\]\"]", "");
        Map<String, Object> bad = item("x", "1.00", null);
        bad.put("categoryId", income);
        postAs(s, plan(id) + "/items", bad).andExpect(status().isUnprocessableContent());
    }

    @Test
    void cliquesSimultaneosRegistramUmaUnicaDespesa() throws Exception {
        MockHttpSession s = newUserSession();
        String account = account(s);
        String id = event(s, "Corrida", 4);
        String itemId = addItem(s, id, "Inscrição", "60.00", null);
        Map<String, Object> body = Map.of("accountId", account, "paid", true);

        java.util.concurrent.Callable<Integer> call = () -> postAs(s, plan(id) + "/items/" + itemId + "/expense", body)
                .andReturn().getResponse().getStatus();
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var results = pool.invokeAll(List.of(call, call));
            assertThat(List.of(results.get(0).get(), results.get(1).get())).containsExactlyInAnyOrder(201, 422);
        } finally {
            pool.shutdown();
        }
        assertMoney(getAs(s, "/api/event-plans"), "$.consolidatedBalance", "940");
    }
}
