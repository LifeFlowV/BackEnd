package br.com.lifeflow.debt;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class DebtIntegrationTest extends AbstractIntegrationTest {

    private String account(MockHttpSession s, String opening) throws Exception {
        return idOf(postAs(s, "/api/accounts", Map.of("name", "Conta", "type", "CHECKING", "openingBalance", opening, "openingDate", "2000-01-01")));
    }

    private Map<String, Object> debt(String amount, int parts, String rate) {
        Map<String, Object> m = new HashMap<>();
        m.put("name", "Empréstimo"); m.put("creditor", "Banco X"); m.put("originalAmount", amount); m.put("installments", parts);
        m.put("contractDate", LocalDate.now().toString()); m.put("firstDueDate", LocalDate.now().plusDays(10).toString());
        if (rate != null) m.put("interestRate", rate);
        return m;
    }

    private String firstInstallment(MockHttpSession s, String debtId) throws Exception {
        return json(getAs(s, "/api/debts/" + debtId), "$.installments[0].id");
    }

    @Test
    void criaCronogramaSemJurosComTotalIgualAoOriginal() throws Exception {
        MockHttpSession s = newUserSession();
        postAs(s, "/api/debts", debt("1000.00", 4, null)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.installments", hasSize(4))).andExpect(jsonPath("$.totalDue").value(1000.00))
                .andExpect(jsonPath("$.remaining").value(1000.00)).andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void comJurosOTotalDevidoSuperaOValorOriginal() throws Exception {
        MockHttpSession s = newUserSession();
        postAs(s, "/api/debts", debt("1000.00", 12, "2")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.originalAmount").value(1000.00)).andExpect(jsonPath("$.totalDue", greaterThan(1100.0)));
    }

    @Test
    void pagamentoParcialDepoisTotalAtualizaSaldoRestanteEContaEGeraTransacaoUnica() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00");
        String dividaId = idOf(postAs(s, "/api/debts", debt("1000.00", 4, null)));
        String parcela = firstInstallment(s, dividaId);

        postAs(s, "/api/debts/installments/" + parcela + "/payments", Map.of("accountId", conta, "amount", "100.00")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.remaining").value(900.00)).andExpect(jsonPath("$.installments[0].status").value("PARTIAL"));
        getAs(s, "/api/accounts/" + conta).andExpect(jsonPath("$.currentBalance").value(900.00));

        postAs(s, "/api/debts/installments/" + parcela + "/payments", Map.of("accountId", conta, "amount", "150.00")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.installments[0].status").value("PAID")).andExpect(jsonPath("$.paidInstallments").value(1))
                .andExpect(jsonPath("$.remaining").value(750.00));
        getAs(s, "/api/accounts/" + conta).andExpect(jsonPath("$.currentBalance").value(750.00));
        getAs(s, "/api/transactions?sort=amount&dir=asc").andExpect(jsonPath("$.totalElements").value(2));   // um lançamento por pagamento
    }

    @Test
    void naoPagaAMaisNemQuitaDuasVezes() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00");
        String dividaId = idOf(postAs(s, "/api/debts", debt("100.00", 1, null)));
        String parcela = firstInstallment(s, dividaId);
        postAs(s, "/api/debts/installments/" + parcela + "/payments", Map.of("accountId", conta, "amount", "100.01"))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.errors.amount").exists());
        postAs(s, "/api/debts/installments/" + parcela + "/payments", Map.of("accountId", conta, "amount", "100.00")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PAID"));
        postAs(s, "/api/debts/installments/" + parcela + "/payments", Map.of("accountId", conta, "amount", "1.00")).andExpect(status().isUnprocessableContent());
    }

    @Test
    void multaDePagamentoAumentaOValorDevidoDaParcela() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00");
        String dividaId = idOf(postAs(s, "/api/debts", debt("100.00", 1, null)));
        String parcela = firstInstallment(s, dividaId);
        Map<String, Object> body = new HashMap<>();
        body.put("accountId", conta); body.put("amount", "100.00"); body.put("lateFee", "5.00");
        postAs(s, "/api/debts/installments/" + parcela + "/payments", body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalDue").value(105.00)).andExpect(jsonPath("$.remaining").value(5.00)).andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void multaJaLancadaNaoESugeridaDeNovo() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00");
        Map<String, Object> atrasada = debt("100.00", 1, null);
        atrasada.put("contractDate", LocalDate.now().minusDays(40).toString());
        atrasada.put("firstDueDate", LocalDate.now().minusDays(5).toString());
        atrasada.put("penaltyRate", "2");
        String dividaId = idOf(postAs(s, "/api/debts", atrasada));
        String parcela = firstInstallment(s, dividaId);
        getAs(s, "/api/debts/" + dividaId).andExpect(jsonPath("$.installments[0].suggestedPenalty").value(2.00));
        Map<String, Object> parcial = new HashMap<>();
        parcial.put("accountId", conta); parcial.put("amount", "50.00"); parcial.put("lateFee", "2.00");
        postAs(s, "/api/debts/installments/" + parcela + "/payments", parcial).andExpect(status().isCreated())
                .andExpect(jsonPath("$.installments[0].status").value("OVERDUE"))
                .andExpect(jsonPath("$.installments[0].remaining").value(52.00))
                .andExpect(jsonPath("$.installments[0].suggestedPenalty").value(0.00));
    }

    @Test
    void resumoMostraTotaisPrevisaoMensalEProximosVencimentos() throws Exception {
        MockHttpSession s = newUserSession();
        postAs(s, "/api/debts", debt("1200.00", 3, null)).andExpect(status().isCreated());
        getAs(s, "/api/debts/summary?months=6").andExpect(jsonPath("$.totalRemaining").value(1200.00)).andExpect(jsonPath("$.activeDebts").value(1))
                .andExpect(jsonPath("$.remainingInstallments").value(3)).andExpect(jsonPath("$.upcoming", hasSize(3)))
                .andExpect(jsonPath("$.forecast", hasSize(6)));
    }

    @Test
    void naoExcluiDividaComPagamentoMasExcluiSemPagamento() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00");
        String livre = idOf(postAs(s, "/api/debts", debt("100.00", 1, null)));
        deleteAs(s, "/api/debts/" + livre).andExpect(status().isNoContent());
        String paga = idOf(postAs(s, "/api/debts", debt("100.00", 1, null)));
        postAs(s, "/api/debts/installments/" + firstInstallment(s, paga) + "/payments", Map.of("accountId", conta, "amount", "10.00")).andExpect(status().isCreated());
        deleteAs(s, "/api/debts/" + paga).andExpect(status().isUnprocessableContent());
    }

    @Test
    void usuarioNaoAcessaDividasDeOutro() throws Exception {
        MockHttpSession dono = newUserSession();
        MockHttpSession intruso = newUserSession();
        String conta = account(intruso, "100.00");
        String dividaId = idOf(postAs(dono, "/api/debts", debt("100.00", 2, null)));
        String parcela = firstInstallment(dono, dividaId);
        getAs(intruso, "/api/debts/" + dividaId).andExpect(status().isNotFound());
        postAs(intruso, "/api/debts/installments/" + parcela + "/payments", Map.of("accountId", conta, "amount", "10.00")).andExpect(status().isNotFound());
        deleteAs(intruso, "/api/debts/" + dividaId).andExpect(status().isNotFound());
        getAs(intruso, "/api/debts").andExpect(jsonPath("$", hasSize(0)));
    }
}
