package br.com.lifeflow.eventplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;

/** Planejamento em eventos que se repetem e itens pagos no cartão. */
class EventPlanSeriesAndCardTest extends AbstractIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
    private static final LocalDate FIRST = TODAY.plusDays(7);

    private Map<String, Object> weekly(String title, LocalDate date) {
        Map<String, Object> body = single(title, date);
        body.put("recurrence", Map.of("frequency", "WEEKLY", "interval", 1));
        return body;
    }

    private Map<String, Object> single(String title, LocalDate date) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", title);
        body.put("date", date.toString());
        body.put("allDay", true);
        return body;
    }

    private String series(MockHttpSession s) throws Exception {
        return idOf(postAs(s, "/api/events", weekly("Aula de dança", FIRST)).andExpect(status().isCreated()));
    }

    private String account(MockHttpSession s) throws Exception {
        return idOf(postAs(s, "/api/accounts", Map.of("name", "Conta", "type", "CHECKING", "openingBalance", "1000.00",
                "openingDate", "2000-01-01")).andExpect(status().isCreated()));
    }

    private String card(MockHttpSession s, String account) throws Exception {
        return idOf(postAs(s, "/api/credit-cards", Map.of("name", "Cartão", "creditLimit", "5000.00", "closingDay", 10, "dueDay", 17,
                "paymentAccountId", account)).andExpect(status().isCreated()));
    }

    private static String plan(String eventId, LocalDate date, String path) {
        return "/api/events/" + eventId + "/plan" + path + (date == null ? "" : "?occurrence=" + date);
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String add(MockHttpSession s, String eventId, LocalDate date, String description, String amount) throws Exception {
        ResultActions result = postAs(s, plan(eventId, date, "/items"), Map.of("description", description, "amount", amount))
                .andExpect(status().isCreated());
        return JsonPath.<List<String>>read(body(result), "$.items[?(@.description=='" + description + "')].id").get(0);
    }

    private void reserve(MockHttpSession s, String eventId, LocalDate date, String amount) throws Exception {
        postAs(s, plan(eventId, date, "/reserves"), Map.of("amount", amount)).andExpect(status().isCreated());
    }

    private void assertMoney(ResultActions result, String path, String expected) throws Exception {
        assertThat(new BigDecimal(json(result, path))).as(path).isEqualByComparingTo(expected);
    }

    private List<String> plannedDates(MockHttpSession s) throws Exception {
        return JsonPath.read(body(getAs(s, "/api/event-plans")), "$.events[*].occurrenceDate");
    }

    @Test
    void cadaDataDaSerieTemOProprioPlanejamento() throws Exception {
        MockHttpSession s = newUserSession();
        account(s);
        String id = series(s);
        LocalDate second = FIRST.plusWeeks(1);

        getAs(s, plan(id, null, "")).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.errors.occurrence").exists());
        getAs(s, plan(id, FIRST.plusDays(1), "")).andExpect(status().isNotFound());

        add(s, id, FIRST, "Aula", "40.00");
        add(s, id, FIRST, "Transporte", "15.00");
        reserve(s, id, FIRST, "20.00");

        ResultActions empty = getAs(s, plan(id, second, "")).andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.copyFrom").value(FIRST.toString()));
        assertMoney(empty, "$.held", "0");

        ResultActions copied = postAs(s, plan(id, second, "/copy"), null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.items", hasSize(2))).andExpect(jsonPath("$.items[0].description").value("Aula"));
        assertMoney(copied, "$.estimated", "55");
        assertMoney(copied, "$.reserved", "0");
        postAs(s, plan(id, second, "/copy"), null).andExpect(status().isUnprocessableContent());

        ResultActions overview = getAs(s, "/api/event-plans").andExpect(jsonPath("$.events", hasSize(2)))
                .andExpect(jsonPath("$.events[0].occurrenceDate").value(FIRST.toString()));
        assertMoney(overview, "$.totalHeld", "20");
        assertMoney(overview, "$.totalToReserve", "90");

        // Cancelar uma data libera só a reserva dela.
        postAs(s, "/api/events/" + id + "/status?occurrence=" + FIRST, Map.of("status", "CANCELED")).andExpect(status().isOk());
        getAs(s, plan(id, FIRST, "")).andExpect(jsonPath("$.status").value("CANCELED"));
        ResultActions after = getAs(s, "/api/event-plans");
        assertMoney(after, "$.totalHeld", "0");
        assertMoney(after, "$.totalToReserve", "55");
    }

    @Test
    void planejamentoAcompanhaMudancasNaSerie() throws Exception {
        MockHttpSession s = newUserSession();
        account(s);
        String id = series(s);
        add(s, id, FIRST, "A", "10.00");
        add(s, id, FIRST.plusWeeks(2), "B", "20.00");
        reserve(s, id, FIRST.plusWeeks(2), "5.00");

        // A série toda passa para o dia seguinte: o planejamento vai junto.
        putAs(s, "/api/events/" + id + "?scope=ALL", single("Aula de dança", FIRST.plusDays(1))).andExpect(status().isOk());
        assertThat(plannedDates(s)).containsExactly(FIRST.plusDays(1).toString(), FIRST.plusWeeks(2).plusDays(1).toString());

        // "Somente esta" vira um evento avulso e leva o que era daquela data.
        LocalDate third = FIRST.plusWeeks(2).plusDays(1);
        String single = idOf(putAs(s, "/api/events/" + id + "?scope=THIS&occurrence=" + third, single("Aula especial", third.plusDays(1)))
                .andExpect(status().isOk()));
        ResultActions moved = getAs(s, plan(single, null, "")).andExpect(jsonPath("$.items", hasSize(1)));
        assertMoney(moved, "$.reserved", "5");
        getAs(s, plan(id, third, "")).andExpect(status().isNotFound());

        // "Esta e as próximas" leva o planejamento para a nova série.
        add(s, id, FIRST.plusWeeks(3).plusDays(1), "C", "30.00");
        LocalDate split = FIRST.plusWeeks(3).plusDays(1);
        String next = idOf(putAs(s, "/api/events/" + id + "?scope=THIS_AND_FOLLOWING&occurrence=" + split,
                single("Aula nova", split.plusDays(1))).andExpect(status().isOk()));
        getAs(s, plan(next, split.plusDays(1), "")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].description").value("C"));
        getAs(s, plan(id, FIRST.plusDays(1), "")).andExpect(jsonPath("$.items[0].description").value("A"));
    }

    @Test
    void dataQueSaiDaSerieLiberaAReservaEExcluirRepeticaoApagaOPlano() throws Exception {
        MockHttpSession s = newUserSession();
        account(s);
        String id = series(s);
        add(s, id, FIRST.plusWeeks(1), "A", "10.00");
        reserve(s, id, FIRST.plusWeeks(1), "10.00");

        // Encurta a série para antes da data planejada.
        Map<String, Object> shorter = weekly("Aula de dança", FIRST);
        shorter.put("recurrence", Map.of("frequency", "WEEKLY", "interval", 1, "until", FIRST.toString()));
        putAs(s, "/api/events/" + id + "?scope=ALL", shorter).andExpect(status().isOk());
        ResultActions gone = getAs(s, plan(id, FIRST.plusWeeks(1), "")).andExpect(status().isOk())
                .andExpect(jsonPath("$.offSeries").value(true));
        assertMoney(gone, "$.held", "0");
        postAs(s, plan(id, FIRST.plusWeeks(1), "/items"), Map.of("description", "B", "amount", "1.00"))
                .andExpect(status().isUnprocessableContent());

        String other = series(s);
        add(s, other, FIRST, "B", "10.00");
        deleteAs(s, "/api/events/" + other + "?scope=THIS&occurrence=" + FIRST).andExpect(status().isNoContent());
        assertThat(plannedDates(s)).containsExactly(FIRST.plusWeeks(1).toString());
    }

    @Test
    void eventoPlanejadoQuePassaARepetirMantemOPlanoNaPrimeiraData() throws Exception {
        MockHttpSession s = newUserSession();
        account(s);
        String id = idOf(postAs(s, "/api/events", single("Feira", FIRST)).andExpect(status().isCreated()));
        add(s, id, null, "Entrada", "12.00");
        reserve(s, id, null, "12.00");

        putAs(s, "/api/events/" + id, weekly("Feira", FIRST)).andExpect(status().isOk());

        ResultActions planned = getAs(s, plan(id, FIRST, "")).andExpect(jsonPath("$.items", hasSize(1)));
        assertMoney(planned, "$.held", "12");
    }

    @Test
    void compraNoCartaoContaComoAPagarAteAFaturaSerQuitada() throws Exception {
        MockHttpSession s = newUserSession();
        String account = account(s);
        String card = card(s, account);
        String id = idOf(postAs(s, "/api/events", single("Congresso", TODAY.plusDays(20))).andExpect(status().isCreated()));
        String ticket = add(s, id, null, "Passagem", "300.00");
        reserve(s, id, null, "100.00");

        ResultActions bought = postAs(s, plan(id, null, "/items/" + ticket + "/card-purchase"),
                Map.of("cardId", card, "amount", "330.00", "installments", 3)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].cardName").value("Cartão")).andExpect(jsonPath("$.items[0].installments").value(3));
        assertMoney(bought, "$.estimated", "300");
        assertMoney(bought, "$.paid", "0");
        assertMoney(bought, "$.held", "100");
        assertMoney(bought, "$.toReserve", "230");

        // Não dá para pagar duas vezes o mesmo item.
        postAs(s, plan(id, null, "/items/" + ticket + "/expense"), Map.of("accountId", account, "paid", true))
                .andExpect(status().isUnprocessableContent());

        String invoice = JsonPath.<List<String>>read(body(getAs(s, "/api/credit-cards/" + card + "/purchases")),
                "$[0].installments[*].invoiceId").get(0);
        postAs(s, "/api/invoices/" + invoice + "/payments", Map.of("amount", "110.00")).andExpect(status().isCreated());
        ResultActions paid = getAs(s, plan(id, null, ""));
        assertMoney(paid, "$.paid", "110");
        assertMoney(paid, "$.held", "0");
        assertMoney(paid, "$.toReserve", "220");

        // Com parcela paga, o item só sai depois de desfazer o vínculo; a compra continua no cartão.
        deleteAs(s, plan(id, null, "/items/" + ticket)).andExpect(status().isUnprocessableContent());
        ResultActions unlinked = deleteAs(s, plan(id, null, "/items/" + ticket + "/card-purchase")).andExpect(status().isOk());
        assertMoney(unlinked, "$.paid", "0");
        getAs(s, "/api/credit-cards/" + card + "/purchases").andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void vinculaCompraJaLancadaUmaVezSoEExcluirACompraDesfazOVinculo() throws Exception {
        MockHttpSession s = newUserSession();
        String card = card(s, account(s));
        String id = series(s);
        String first = add(s, id, FIRST, "Figurino", "80.00");
        String second = add(s, id, FIRST, "Sapato", "90.00");
        String purchase = idOf(postAs(s, "/api/purchases", Map.of("cardId", card, "description", "Loja", "totalAmount", "85.00",
                "installments", 1, "purchaseDate", TODAY.toString())).andExpect(status().isCreated()));

        postAs(s, plan(id, FIRST, "/items/" + first + "/card-purchase"), Map.of("purchaseId", purchase)).andExpect(status().isCreated());
        postAs(s, plan(id, FIRST, "/items/" + second + "/card-purchase"), Map.of("purchaseId", purchase))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.errors.purchaseId").exists());
        postAs(s, plan(id, FIRST, "/items/" + second + "/card-purchase"), Map.of()).andExpect(status().isUnprocessableContent());
        getAs(s, "/api/credit-cards/" + card + "/purchases").andExpect(jsonPath("$", hasSize(1)));

        deleteAs(s, "/api/purchases/" + purchase).andExpect(status().isNoContent());
        getAs(s, plan(id, FIRST, "")).andExpect(jsonPath("$.items[0].cardPurchaseId").isEmpty());
    }

    @Test
    void outroUsuarioNaoUsaMinhaCompraNemMeuCartao() throws Exception {
        MockHttpSession owner = newUserSession();
        MockHttpSession other = newUserSession();
        String card = card(owner, account(owner));
        String purchase = idOf(postAs(owner, "/api/purchases", Map.of("cardId", card, "description", "Loja", "totalAmount", "10.00",
                "installments", 1, "purchaseDate", TODAY.toString())).andExpect(status().isCreated()));
        String id = idOf(postAs(other, "/api/events", single("Meu", FIRST)).andExpect(status().isCreated()));
        String item = add(other, id, null, "x", "10.00");

        postAs(other, plan(id, null, "/items/" + item + "/card-purchase"), Map.of("purchaseId", purchase)).andExpect(status().isNotFound());
        postAs(other, plan(id, null, "/items/" + item + "/card-purchase"), Map.of("cardId", card)).andExpect(status().isNotFound());
    }
}
