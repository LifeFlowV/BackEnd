package br.com.lifeflow.report;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class ReportIntegrationTest extends AbstractIntegrationTest {
    // o mesmo "hoje" do servidor: o relógio do CI é UTC e já virou o dia entre 21h e 0h em São Paulo
    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");

    private final String today = LocalDate.now(ZONE).toString();

    private String account(MockHttpSession s, String opening) throws Exception {
        return idOf(postAs(s, "/api/accounts", Map.of("name", "Conta", "type", "CHECKING", "openingBalance", opening, "openingDate", "2000-01-01")));
    }

    private void tx(MockHttpSession s, String type, String amount, String accountId) throws Exception {
        Map<String, Object> m = new HashMap<>();
        m.put("type", type); m.put("description", type + " teste"); m.put("amount", amount); m.put("competenceDate", today); m.put("accountId", accountId); m.put("settled", true);
        postAs(s, "/api/transactions", m).andExpect(status().isCreated());
    }

    @Test
    void dashboardUsaDadosReaisEOsTotaisBatemComAsTransacoes() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "500.00");
        tx(s, "INCOME", "1000.00", conta);
        tx(s, "EXPENSE", "300.00", conta);
        getAs(s, "/api/dashboard").andExpect(status().isOk()).andExpect(jsonPath("$.consolidatedBalance").value(1200.00))
                .andExpect(jsonPath("$.monthIncome").value(1000.00)).andExpect(jsonPath("$.monthExpense").value(300.00)).andExpect(jsonPath("$.monthResult").value(700.00))
                .andExpect(jsonPath("$.incomeVsExpense", hasSize(6))).andExpect(jsonPath("$.balanceEvolution", hasSize(6)));
        getAs(s, "/api/transactions/summary").andExpect(jsonPath("$.income").value(1000.00)).andExpect(jsonPath("$.expense").value(300.00));
    }

    @Test
    void despesaDeCartaoEntraUmaVezPorParcelaEOPagamentoDaFaturaNaoContaDeNovo() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00");
        Map<String, Object> card = new HashMap<>();
        card.put("name", "Cartão"); card.put("creditLimit", "5000.00"); card.put("closingDay", 28); card.put("dueDay", 10); card.put("paymentAccountId", conta);
        String cartao = idOf(postAs(s, "/api/credit-cards", card));
        Map<String, Object> compra = new HashMap<>();
        compra.put("cardId", cartao); compra.put("description", "TV"); compra.put("totalAmount", "300.00"); compra.put("installments", 3); compra.put("purchaseDate", today);
        postAs(s, "/api/purchases", compra).andExpect(status().isCreated());
        tx(s, "EXPENSE", "40.00", conta);

        String from = today, to = LocalDate.now(ZONE).plusDays(120).toString();
        getAs(s, "/api/reports/financial?from=" + from + "&to=" + to).andExpect(jsonPath("$.totalExpense").value(340.00))
                .andExpect(jsonPath("$.byCard[0].name").value("Cartão")).andExpect(jsonPath("$.byCard[0].amount").value(300.00));

        String fatura = json(getAs(s, "/api/invoices?cardId=" + cartao), "$[-1:].id").replaceAll("[\\[\\]\"]", "");
        postAs(s, "/api/invoices/" + fatura + "/payments", Map.of("amount", "100.00")).andExpect(status().isCreated());
        getAs(s, "/api/reports/financial?from=" + from + "&to=" + to).andExpect(jsonPath("$.totalExpense").value(340.00));   // sem dupla contagem
    }

    @Test
    void gastosPorCategoriaRespeitamOFiltroDePeriodo() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "0.00");
        tx(s, "EXPENSE", "50.00", conta);
        String amanha = LocalDate.now(ZONE).plusDays(1).toString();
        getAs(s, "/api/reports/financial?from=" + amanha + "&to=" + LocalDate.now(ZONE).plusDays(10)).andExpect(jsonPath("$.totalExpense").value(0));
        getAs(s, "/api/reports/financial?from=" + today + "&to=" + today).andExpect(jsonPath("$.byCategory[0].name").value("Sem categoria"))
                .andExpect(jsonPath("$.byPaymentMethod[0].name").value("Não informada"));
    }

    @Test
    void obrigacoesFuturasSomamDividasECartoesPorMes() throws Exception {
        MockHttpSession s = newUserSession();
        Map<String, Object> debt = new HashMap<>();
        debt.put("name", "Empréstimo"); debt.put("creditor", "Banco"); debt.put("originalAmount", "600.00"); debt.put("installments", 3);
        debt.put("contractDate", today); debt.put("firstDueDate", LocalDate.now(ZONE).plusDays(3).toString());
        postAs(s, "/api/debts", debt).andExpect(status().isCreated());
        getAs(s, "/api/reports/obligations?months=6").andExpect(jsonPath("$.future", hasSize(6))).andExpect(jsonPath("$.debtsRemaining").value(600.00))
                .andExpect(jsonPath("$.future[*].debts", hasItem(200.00))).andExpect(jsonPath("$.paidByMonth", hasSize(12)));
    }

    @Test
    void produtividadeCalculaTaxaDeConclusaoEHorasPlanejadas() throws Exception {
        MockHttpSession s = newUserSession();
        LocalDate d = LocalDate.now(ZONE);
        Map<String, Object> a = new HashMap<>(); a.put("title", "A"); a.put("date", d.toString()); a.put("startTime", "09:00"); a.put("endTime", "11:00");
        Map<String, Object> b = new HashMap<>(); b.put("title", "B"); b.put("date", d.toString());
        String idA = idOf(postAs(s, "/api/tasks", a));
        postAs(s, "/api/tasks", b).andExpect(status().isCreated());
        postAs(s, "/api/tasks/" + idA + "/status", Map.of("status", "DONE")).andExpect(status().isOk());
        getAs(s, "/api/reports/productivity?from=" + d + "&to=" + d).andExpect(jsonPath("$.tasksDone").value(1)).andExpect(jsonPath("$.tasksPending").value(1))
                .andExpect(jsonPath("$.completionRate").value(50.0)).andExpect(jsonPath("$.plannedHours").value(2.0));
    }

    @Test
    void periodoInvalidoERecusadoEDadosDeOutroUsuarioNaoVazam() throws Exception {
        MockHttpSession dono = newUserSession();
        MockHttpSession outro = newUserSession();
        tx(dono, "INCOME", "999.00", account(dono, "0.00"));
        getAs(outro, "/api/reports/financial?from=" + today + "&to=" + today).andExpect(jsonPath("$.totalIncome").value(0));
        getAs(outro, "/api/dashboard").andExpect(jsonPath("$.consolidatedBalance").value(0)).andExpect(jsonPath("$.monthIncome").value(0));
        getAs(dono, "/api/reports/financial?from=" + today + "&to=2020-01-01").andExpect(status().isUnprocessableContent());
        getAs(dono, "/api/dashboard?month=" + YearMonth.now(ZONE)).andExpect(status().isOk());
    }
}
