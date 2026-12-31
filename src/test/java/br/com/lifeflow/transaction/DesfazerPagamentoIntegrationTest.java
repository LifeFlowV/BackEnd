package br.com.lifeflow.transaction;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

/** Pagamento marcado por engano pode ser desfeito; e o que mexe no saldo sem a pessoa perceber é recusado. */
class DesfazerPagamentoIntegrationTest extends AbstractIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now();

    private String account(MockHttpSession s, String opening, LocalDate date) throws Exception {
        return idOf(postAs(s, "/api/accounts", Map.of("name", "Conta", "type", "CHECKING", "openingBalance", opening, "openingDate", date.toString())));
    }

    /** Fecha daqui a alguns dias: a fatura de hoje está aberta em qualquer dia do mês. */
    private String card(MockHttpSession s, String accountId) throws Exception {
        int closing = Math.min(TODAY.plusDays(5).getDayOfMonth(), 28);
        return idOf(postAs(s, "/api/credit-cards", Map.of("name", "Cartão", "creditLimit", "5000.00", "closingDay", closing,
                "dueDay", Math.min(closing, 27) + 1, "paymentAccountId", accountId)));
    }

    private Map<String, Object> purchase(String cardId, String total) {
        return Map.of("cardId", cardId, "description", "Compra", "totalAmount", total, "installments", 1, "purchaseDate", TODAY.toString());
    }

    private String firstInvoice(MockHttpSession s, String cardId) throws Exception {
        return json(getAs(s, "/api/invoices?cardId=" + cardId), "$[0].id");
    }

    private String paymentTx(MockHttpSession s, String source) throws Exception {
        String body = getAs(s, "/api/transactions?size=100").andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(body, "$.content[?(@.sourceType=='" + source + "' && @.reversed==false)].id");
        return ids.get(ids.size() - 1);
    }

    private void balance(MockHttpSession s, String account, double expected) throws Exception {
        getAs(s, "/api/accounts/" + account).andExpect(jsonPath("$.currentBalance").value(expected));
    }

    @Test
    void desfazerPagamentoDeDividaReabreAParcelaEDevolveOSaldo() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00", TODAY.minusYears(1));
        String divida = idOf(postAs(s, "/api/debts", Map.of("name", "Empréstimo", "creditor", "Banco", "originalAmount", "400.00",
                "installments", 4, "contractDate", TODAY.minusDays(40).toString(), "firstDueDate", TODAY.minusDays(10).toString())));
        String parcela = json(getAs(s, "/api/debts/" + divida), "$.installments[0].id");
        postAs(s, "/api/debts/installments/" + parcela + "/payments", Map.of("accountId", conta, "amount", "105.00", "lateFee", "5.00"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.installments[0].status").value("PAID"));
        String tx = paymentTx(s, "DEBT_PAYMENT");

        postAs(s, "/api/transactions/" + tx + "/reverse", null).andExpect(status().isOk()).andExpect(jsonPath("$.type").value("INCOME"));

        balance(s, conta, 1000.00);
        getAs(s, "/api/debts/" + divida).andExpect(jsonPath("$.installments[0].paid").value(0))
                .andExpect(jsonPath("$.installments[0].totalDue").value(100.00)).andExpect(jsonPath("$.installments[0].status").value("OVERDUE"));
        getAs(s, "/api/transactions/summary").andExpect(jsonPath("$.expense").value(0)).andExpect(jsonPath("$.income").value(0));
        postAs(s, "/api/transactions/" + tx + "/reverse", null).andExpect(status().isUnprocessableContent());   // uma vez só
        deleteAs(s, "/api/debts/" + divida).andExpect(status().isNoContent());   // sem pagamento, volta a poder excluir
    }

    @Test
    void desfazerUmDeDoisPagamentosMantemOOutro() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00", TODAY.minusYears(1));
        String divida = idOf(postAs(s, "/api/debts", Map.of("name", "Empréstimo", "creditor", "Banco", "originalAmount", "100.00",
                "installments", 1, "contractDate", TODAY.toString(), "firstDueDate", TODAY.plusDays(10).toString())));
        String parcela = json(getAs(s, "/api/debts/" + divida), "$.installments[0].id");
        postAs(s, "/api/debts/installments/" + parcela + "/payments", Map.of("accountId", conta, "amount", "30.00")).andExpect(status().isCreated());
        String primeiro = paymentTx(s, "DEBT_PAYMENT");
        postAs(s, "/api/debts/installments/" + parcela + "/payments", Map.of("accountId", conta, "amount", "70.00")).andExpect(status().isCreated());

        postAs(s, "/api/transactions/" + primeiro + "/reverse", null).andExpect(status().isOk());

        balance(s, conta, 930.00);
        getAs(s, "/api/debts/" + divida).andExpect(jsonPath("$.installments[0].paid").value(70.00))
                .andExpect(jsonPath("$.installments[0].status").value("PARTIAL"));
    }

    @Test
    void desfazerPagamentoDeContaRecorrenteVoltaAFicarEmAberto() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00", TODAY.minusYears(1));
        String obrigacao = idOf(postAs(s, "/api/recurring", Map.of("type", "EXPENSE", "description", "Internet", "amount", "100.00",
                "accountId", conta, "startDate", TODAY.toString(), "recurrence", Map.of("frequency", "MONTHLY", "interval", 1))));
        postAs(s, "/api/recurring/" + obrigacao + "/settle", Map.of("occurrence", TODAY.toString())).andExpect(status().isOk());
        getAs(s, "/api/recurring").andExpect(jsonPath("$[0].nextOccurrence").value(not(TODAY.toString())));

        postAs(s, "/api/transactions/" + paymentTx(s, "RECURRING") + "/reverse", null).andExpect(status().isOk());

        balance(s, conta, 1000.00);
        getAs(s, "/api/recurring").andExpect(jsonPath("$[0].nextOccurrence").value(TODAY.toString()));
        postAs(s, "/api/recurring/" + obrigacao + "/settle", Map.of("occurrence", TODAY.toString())).andExpect(status().isOk());
        balance(s, conta, 900.00);
    }

    @Test
    void excluirObrigacaoComPagamentoTiraDaListaEMantemOLancamento() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00", TODAY.minusYears(1));
        String obrigacao = idOf(postAs(s, "/api/recurring", Map.of("type", "EXPENSE", "description", "Internet", "amount", "100.00",
                "accountId", conta, "startDate", TODAY.toString(), "recurrence", Map.of("frequency", "MONTHLY", "interval", 1))));
        postAs(s, "/api/recurring/" + obrigacao + "/settle", Map.of("occurrence", TODAY.toString())).andExpect(status().isOk());

        deleteAs(s, "/api/recurring/" + obrigacao).andExpect(status().isNoContent());

        getAs(s, "/api/recurring").andExpect(jsonPath("$", hasSize(0)));
        balance(s, conta, 900.00);
        postAs(s, "/api/transactions/" + paymentTx(s, "RECURRING") + "/reverse", null).andExpect(status().isOk());
        balance(s, conta, 1000.00);
    }

    @Test
    void faturaPagaAntesDeFecharContinuaAceitandoCompras() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00", TODAY.minusYears(1));
        String cartao = card(s, conta);
        String primeira = idOf(postAs(s, "/api/purchases", purchase(cartao, "100.00")));
        String fatura = firstInvoice(s, cartao);
        postAs(s, "/api/invoices/" + fatura + "/payments", Map.of("amount", "100.00")).andExpect(jsonPath("$.summary.status").value("PAID"));

        String segunda = idOf(postAs(s, "/api/purchases", purchase(cartao, "50.00")).andExpect(status().isCreated()));

        getAs(s, "/api/invoices/" + fatura).andExpect(jsonPath("$.summary.remaining").value(50.00))
                .andExpect(jsonPath("$.summary.status").value("OPEN"));
        // o que o pagamento cobriu não pode ser apagado; a compra lançada depois dele pode
        deleteAs(s, "/api/purchases/" + primeira).andExpect(status().isUnprocessableContent());
        deleteAs(s, "/api/purchases/" + segunda).andExpect(status().isNoContent());
        getAs(s, "/api/invoices/" + fatura).andExpect(jsonPath("$.summary.status").value("PAID")).andExpect(jsonPath("$.lines[0].paid").value(true));
    }

    @Test
    void desfazerPagamentoDeFaturaReabreSoOQueElePagou() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00", TODAY.minusYears(1));
        String cartao = card(s, conta);
        String compra = idOf(postAs(s, "/api/purchases", purchase(cartao, "100.00")));
        String fatura = firstInvoice(s, cartao);
        postAs(s, "/api/invoices/" + fatura + "/payments", Map.of("amount", "100.00")).andExpect(status().isCreated());
        postAs(s, "/api/purchases", purchase(cartao, "50.00")).andExpect(status().isCreated());
        postAs(s, "/api/invoices/" + fatura + "/payments", Map.of("amount", "50.00")).andExpect(jsonPath("$.summary.status").value("PAID"));
        String tx = json(getAs(s, "/api/transactions?size=100"), "$.content[?(@.amount==50.00)].id").replaceAll("[\\[\\]\"]", "");

        postAs(s, "/api/transactions/" + tx + "/reverse", null).andExpect(status().isOk());

        balance(s, conta, 900.00);
        getAs(s, "/api/invoices/" + fatura).andExpect(jsonPath("$.summary.remaining").value(50.00))
                .andExpect(jsonPath("$.lines[?(@.amount==100.00)].paid").value(contains(true)))
                .andExpect(jsonPath("$.lines[?(@.amount==50.00)].paid").value(contains(false)));
        postAs(s, "/api/transactions/" + paymentTx(s, "INVOICE_PAYMENT") + "/reverse", null).andExpect(status().isOk());
        balance(s, conta, 1000.00);
        getAs(s, "/api/invoices/" + fatura).andExpect(jsonPath("$.summary.paid").value(0)).andExpect(jsonPath("$.payments", hasSize(0)));
        deleteAs(s, "/api/purchases/" + compra).andExpect(status().isNoContent());
    }

    @Test
    void naoDaParaAdiantarOSaldoInicialPorCimaDeUmPagamento() throws Exception {
        MockHttpSession s = newUserSession();
        LocalDate abertura = TODAY.minusDays(100), pagamento = TODAY.minusDays(50);
        String conta = account(s, "1000.00", abertura);
        String despesa = idOf(postAs(s, "/api/transactions", Map.of("type", "EXPENSE", "description", "Mercado", "amount", "300.00",
                "competenceDate", pagamento.toString(), "accountId", conta, "settled", true, "settledDate", pagamento.toString())));

        Map<String, Object> nova = new HashMap<>(Map.of("name", "Conta", "type", "CHECKING", "openingBalance", "1000.00"));
        nova.put("openingDate", TODAY.minusDays(10).toString());
        putAs(s, "/api/accounts/" + conta, nova).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.errors.openingDate").exists());
        balance(s, conta, 700.00);

        nova.put("openingDate", pagamento.toString());   // no próprio dia do pagamento ele continua no saldo
        putAs(s, "/api/accounts/" + conta, nova).andExpect(status().isOk()).andExpect(jsonPath("$.currentBalance").value(700.00));

        // estornado na mesma data, o par não muda o saldo e deixa de prender a data
        postAs(s, "/api/transactions/" + despesa + "/reverse", Map.of("date", pagamento.toString())).andExpect(status().isOk());
        nova.put("openingDate", TODAY.minusDays(10).toString());
        putAs(s, "/api/accounts/" + conta, nova).andExpect(status().isOk()).andExpect(jsonPath("$.currentBalance").value(1000.00));
    }
}
