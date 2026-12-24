package br.com.lifeflow.card;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class CardIntegrationTest extends AbstractIntegrationTest {

    private String account(MockHttpSession s, String opening) throws Exception {
        return idOf(postAs(s, "/api/accounts", Map.of("name", "Conta", "type", "CHECKING", "openingBalance", opening, "openingDate", "2000-01-01")));
    }

    private String card(MockHttpSession s, String accountId, String limit) throws Exception {
        Map<String, Object> m = new HashMap<>();
        m.put("name", "Cartão Azul"); m.put("creditLimit", limit); m.put("closingDay", 28); m.put("dueDay", 10); m.put("paymentAccountId", accountId);
        return idOf(postAs(s, "/api/credit-cards", m));
    }

    private Map<String, Object> purchase(String cardId, String total, int parts) {
        Map<String, Object> m = new HashMap<>();
        m.put("cardId", cardId); m.put("description", "Notebook"); m.put("totalAmount", total); m.put("installments", parts);
        m.put("purchaseDate", LocalDate.now().toString());
        return m;
    }

    @Test
    void compraParceladaGeraParcelasQueSomamOTotalSemMultiplicarOGasto() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "5000.00");
        String cartao = card(s, conta, "10000.00");
        postAs(s, "/api/purchases", purchase(cartao, "1200.00", 12)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.installments", hasSize(12)))
                .andExpect(jsonPath("$.installments[0].amount").value(100.00))
                .andExpect(jsonPath("$.remainingTotal").value(1200.00))
                .andExpect(jsonPath("$.remainingCount").value(12));
        getAs(s, "/api/credit-cards/" + cartao).andExpect(jsonPath("$.committedLimit").value(1200.00)).andExpect(jsonPath("$.availableLimit").value(8800.00));
        getAs(s, "/api/accounts/" + conta).andExpect(jsonPath("$.currentBalance").value(5000.00));   // compra não mexe no saldo
        getAs(s, "/api/invoices?cardId=" + cartao).andExpect(jsonPath("$", hasSize(12)));
    }

    @Test
    void restoDeCentavosVaiParaPrimeiraParcela() throws Exception {
        MockHttpSession s = newUserSession();
        String cartao = card(s, account(s, "0.00"), "1000.00");
        postAs(s, "/api/purchases", purchase(cartao, "100.00", 3)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.installments[0].amount").value(33.34)).andExpect(jsonPath("$.installments[2].amount").value(33.33));
    }

    @Test
    void pagarFaturaDebitaAContaLiberaLimiteENaoContaComoDespesaDeNovo() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00");
        String cartao = card(s, conta, "5000.00");
        postAs(s, "/api/purchases", purchase(cartao, "300.00", 3)).andExpect(status().isCreated());
        String fatura = json(getAs(s, "/api/invoices?cardId=" + cartao), "$[-1:].id").replaceAll("[\\[\\]\"]", "");   // a de vencimento mais próximo
        postAs(s, "/api/invoices/" + fatura + "/payments", Map.of("amount", "100.00")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.summary.status").value("PAID")).andExpect(jsonPath("$.summary.remaining").value(0.0));
        getAs(s, "/api/accounts/" + conta).andExpect(jsonPath("$.currentBalance").value(900.00));
        getAs(s, "/api/credit-cards/" + cartao).andExpect(jsonPath("$.committedLimit").value(200.00));
        getAs(s, "/api/transactions/summary").andExpect(jsonPath("$.expense").value(0));   // sem dupla contagem
    }

    @Test
    void pagamentoMaiorQueOSaldoOuDuplicadoERecusado() throws Exception {
        MockHttpSession s = newUserSession();
        String cartao = card(s, account(s, "1000.00"), "5000.00");
        postAs(s, "/api/purchases", purchase(cartao, "100.00", 1)).andExpect(status().isCreated());
        String fatura = json(getAs(s, "/api/invoices?cardId=" + cartao), "$[0].id");
        postAs(s, "/api/invoices/" + fatura + "/payments", Map.of("amount", "100.01")).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.errors.amount").exists());
        postAs(s, "/api/invoices/" + fatura + "/payments", Map.of("amount", "100.00")).andExpect(status().isCreated());
        postAs(s, "/api/invoices/" + fatura + "/payments", Map.of("amount", "100.00")).andExpect(status().isUnprocessableContent());
    }

    @Test
    void pagamentoParcialMantemAFaturaEmAbertoELiberaSoOQueFoiPago() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00");
        String cartao = card(s, conta, "5000.00");
        postAs(s, "/api/purchases", purchase(cartao, "200.00", 1)).andExpect(status().isCreated());
        String fatura = json(getAs(s, "/api/invoices?cardId=" + cartao), "$[0].id");
        postAs(s, "/api/invoices/" + fatura + "/payments", Map.of("amount", "50.00")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.summary.remaining").value(150.00)).andExpect(jsonPath("$.summary.status", not("PAID")));
        getAs(s, "/api/credit-cards/" + cartao).andExpect(jsonPath("$.committedLimit").value(150.00));
    }

    @Test
    void excluirCompraSemPagamentoLiberaOLimiteEComPagamentoEBloqueado() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00");
        String cartao = card(s, conta, "5000.00");
        String livre = idOf(postAs(s, "/api/purchases", purchase(cartao, "100.00", 2)));
        deleteAs(s, "/api/purchases/" + livre).andExpect(status().isNoContent());
        getAs(s, "/api/credit-cards/" + cartao).andExpect(jsonPath("$.committedLimit").value(0.0));

        String paga = idOf(postAs(s, "/api/purchases", purchase(cartao, "100.00", 1)));
        String fatura = json(getAs(s, "/api/invoices?cardId=" + cartao), "$[0].id");
        postAs(s, "/api/invoices/" + fatura + "/payments", Map.of("amount", "10.00")).andExpect(status().isCreated());
        deleteAs(s, "/api/purchases/" + paga).andExpect(status().isUnprocessableContent());
    }

    @Test
    void diaDeFechamentoInvalidoERecusado() throws Exception {
        MockHttpSession s = newUserSession();
        Map<String, Object> m = new HashMap<>();
        m.put("name", "X"); m.put("creditLimit", "100.00"); m.put("closingDay", 32); m.put("dueDay", 10); m.put("paymentAccountId", account(s, "0.00"));
        postAs(s, "/api/credit-cards", m).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.closingDay").exists());
    }

    @Test
    void usuarioNaoAcessaCartoesFaturasEComprasDeOutro() throws Exception {
        MockHttpSession dono = newUserSession();
        MockHttpSession intruso = newUserSession();
        String cartao = card(dono, account(dono, "100.00"), "1000.00");
        String compra = idOf(postAs(dono, "/api/purchases", purchase(cartao, "50.00", 1)));
        String fatura = json(getAs(dono, "/api/invoices?cardId=" + cartao), "$[0].id");
        getAs(intruso, "/api/credit-cards/" + cartao).andExpect(status().isNotFound());
        getAs(intruso, "/api/invoices/" + fatura).andExpect(status().isNotFound());
        postAs(intruso, "/api/invoices/" + fatura + "/payments", Map.of("amount", "10.00")).andExpect(status().isNotFound());
        deleteAs(intruso, "/api/purchases/" + compra).andExpect(status().isNotFound());
        postAs(intruso, "/api/purchases", purchase(cartao, "10.00", 1)).andExpect(status().isNotFound());
    }
}
