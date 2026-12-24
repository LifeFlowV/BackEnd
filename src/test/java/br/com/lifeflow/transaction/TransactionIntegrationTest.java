package br.com.lifeflow.transaction;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class TransactionIntegrationTest extends AbstractIntegrationTest {

    private static final String TODAY = LocalDate.now().toString();

    private String newAccount(MockHttpSession s, String name, String opening) throws Exception {
        return idOf(postAs(s, "/api/accounts", Map.of("name", name, "type", "CHECKING", "openingBalance", opening, "openingDate", "2000-01-01")));
    }

    private String categoryId(MockHttpSession s, String name) throws Exception {
        return json(getAs(s, "/api/categories"), "$[?(@.name=='" + name + "')].id").replaceAll("[\\[\\]\"]", "");
    }

    private Map<String, Object> tx(String type, String desc, String amount, String accountId, boolean settled) {
        Map<String, Object> m = new HashMap<>();
        m.put("type", type);
        m.put("description", desc);
        m.put("amount", amount);
        m.put("competenceDate", TODAY);
        m.put("accountId", accountId);
        m.put("settled", settled);
        return m;
    }

    private void assertBalance(MockHttpSession s, String accountId, double current, double projected) throws Exception {
        getAs(s, "/api/accounts/" + accountId).andExpect(jsonPath("$.currentBalance").value(current))
                .andExpect(jsonPath("$.projectedBalance").value(projected));
    }

    @Test
    void saldoUsaSoMovimentacoesLiquidadasEPrevistoIncluiOPlanejado() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Principal", "1000.00");
        postAs(s, "/api/transactions", tx("INCOME", "Salário", "500.00", conta, true)).andExpect(status().isCreated());
        postAs(s, "/api/transactions", tx("EXPENSE", "Mercado", "200.00", conta, true)).andExpect(status().isCreated());
        postAs(s, "/api/transactions", tx("EXPENSE", "Aluguel pendente", "300.00", conta, false)).andExpect(status().isCreated());
        assertBalance(s, conta, 1300.00, 1000.00);   // pendente não reduz o saldo atual
    }

    @Test
    void transferenciaMovimentaOsDoisSaldosEFicaForaDeReceitaEDespesa() throws Exception {
        MockHttpSession s = newUserSession();
        String a = newAccount(s, "A", "1000.00");
        String b = newAccount(s, "B", "0.00");
        postAs(s, "/api/transfers", Map.of("fromAccountId", a, "toAccountId", b, "amount", "250.00")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.out.type").value("TRANSFER_OUT")).andExpect(jsonPath("$.in.type").value("TRANSFER_IN"));
        assertBalance(s, a, 750.00, 750.00);
        assertBalance(s, b, 250.00, 250.00);
        getAs(s, "/api/transactions/summary").andExpect(jsonPath("$.income").value(0)).andExpect(jsonPath("$.expense").value(0));
    }

    @Test
    void transferenciaParaAMesmaContaERecusada() throws Exception {
        MockHttpSession s = newUserSession();
        String a = newAccount(s, "A", "10.00");
        postAs(s, "/api/transfers", Map.of("fromAccountId", a, "toAccountId", a, "amount", "1.00"))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.errors.toAccountId").exists());
    }

    @Test
    void estornoDesfazOEfeitoNoSaldoEExcluiOParDosTotais() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Principal", "100.00");
        String id = idOf(postAs(s, "/api/transactions", tx("INCOME", "Venda", "50.00", conta, true)));
        assertBalance(s, conta, 150.00, 150.00);
        postAs(s, "/api/transactions/" + id + "/reverse", null).andExpect(status().isOk()).andExpect(jsonPath("$.type").value("EXPENSE"))
                .andExpect(jsonPath("$.reversalOfId").value(id));
        assertBalance(s, conta, 100.00, 100.00);
        getAs(s, "/api/transactions/summary").andExpect(jsonPath("$.income").value(0)).andExpect(jsonPath("$.expense").value(0));
        postAs(s, "/api/transactions/" + id + "/reverse", null).andExpect(status().isUnprocessableContent());   // não estorna duas vezes
    }

    @Test
    void estornoDeTransferenciaDevolveOsDoisSaldos() throws Exception {
        MockHttpSession s = newUserSession();
        String a = newAccount(s, "A", "500.00");
        String b = newAccount(s, "B", "0.00");
        String out = json(postAs(s, "/api/transfers", Map.of("fromAccountId", a, "toAccountId", b, "amount", "200.00")), "$.out.id");
        assertBalance(s, a, 300.00, 300.00);
        assertBalance(s, b, 200.00, 200.00);
        postAs(s, "/api/transactions/" + out + "/reverse", null).andExpect(status().isOk());
        assertBalance(s, a, 500.00, 500.00);
        assertBalance(s, b, 0.00, 0.00);
    }

    @Test
    void liquidadaNaoEExcluidaMasPlanejadaSim() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Principal", "0.00");
        String liquidada = idOf(postAs(s, "/api/transactions", tx("EXPENSE", "Pago", "10.00", conta, true)));
        String planejada = idOf(postAs(s, "/api/transactions", tx("EXPENSE", "A pagar", "10.00", conta, false)));
        deleteAs(s, "/api/transactions/" + liquidada).andExpect(status().isUnprocessableContent());
        deleteAs(s, "/api/transactions/" + planejada).andExpect(status().isNoContent());
    }

    @Test
    void liquidarUmaPlanejadaPassaAMovimentarOSaldo() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Principal", "100.00");
        String id = idOf(postAs(s, "/api/transactions", tx("EXPENSE", "Conta de luz", "40.00", conta, false)));
        assertBalance(s, conta, 100.00, 60.00);
        postAs(s, "/api/transactions/" + id + "/settle", null).andExpect(jsonPath("$.status").value("SETTLED"));
        assertBalance(s, conta, 60.00, 60.00);
    }

    @Test
    void categoriaIncompativelComOTipoERecusada() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Principal", "0.00");
        Map<String, Object> receitaEmCategoriaDeDespesa = tx("INCOME", "X", "10.00", conta, true);
        receitaEmCategoriaDeDespesa.put("categoryId", categoryId(s, "Moradia"));
        postAs(s, "/api/transactions", receitaEmCategoriaDeDespesa).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors.categoryId").exists());
    }

    @Test
    void cartaoDeCreditoNaoEAceitoComoFormaDePagamentoDeTransacaoComum() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Principal", "0.00");
        String cartao = json(getAs(s, "/api/payment-methods"), "$[?(@.kind=='CREDIT_CARD')].id").replaceAll("[\\[\\]\"]", "");
        Map<String, Object> body = tx("EXPENSE", "Compra", "10.00", conta, true);
        body.put("paymentMethodId", cartao);
        postAs(s, "/api/transactions", body).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.errors.paymentMethodId").exists());
    }

    @Test
    void validaDatasDeLiquidacao() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Principal", "0.00");
        Map<String, Object> futura = tx("EXPENSE", "Futura", "10.00", conta, true);
        futura.put("settledDate", LocalDate.now().plusDays(3).toString());
        postAs(s, "/api/transactions", futura).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.errors.settledDate").exists());
        Map<String, Object> antiga = tx("EXPENSE", "Antiga", "10.00", conta, true);
        antiga.put("settledDate", "1999-12-31");
        postAs(s, "/api/transactions", antiga).andExpect(status().isUnprocessableContent());
    }

    @Test
    void valorZeroOuNegativoEInvalido() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Principal", "0.00");
        postAs(s, "/api/transactions", tx("EXPENSE", "Zero", "0.00", conta, true)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.amount").exists());
        postAs(s, "/api/transactions", tx("EXPENSE", "Negativo", "-5.00", conta, true)).andExpect(status().isBadRequest());
    }

    @Test
    void contaArquivadaNaoRecebeNovosLancamentos() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Velha", "0.00");
        postAs(s, "/api/accounts/" + conta + "/archive", null).andExpect(status().isOk());
        postAs(s, "/api/transactions", tx("EXPENSE", "X", "1.00", conta, true)).andExpect(status().isUnprocessableContent());
    }

    @Test
    void filtroPorCategoriaPrincipalIncluiSubcategoriasEBuscaPorDescricao() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Principal", "0.00");
        String aluguel = json(getAs(s, "/api/categories"), "$[?(@.name=='Moradia')].children[?(@.name=='Aluguel')].id").replaceAll("[\\[\\]\"]", "");
        Map<String, Object> body = tx("EXPENSE", "Aluguel de outubro", "900.00", conta, true);
        body.put("categoryId", aluguel);
        postAs(s, "/api/transactions", body).andExpect(status().isCreated());
        postAs(s, "/api/transactions", tx("EXPENSE", "Cinema", "40.00", conta, true)).andExpect(status().isCreated());

        getAs(s, "/api/transactions?categoryId=" + categoryId(s, "Moradia")).andExpect(jsonPath("$.totalElements").value(1));
        getAs(s, "/api/transactions?q=CINE").andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.content[0].description").value("Cinema"));
        getAs(s, "/api/transactions?size=1&page=1&sort=amount&dir=asc").andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.totalPages").value(2)).andExpect(jsonPath("$.content[0].description").value("Aluguel de outubro"));
    }

    @Test
    void usuarioNaoAcessaTransacoesNemContasDeOutroUsuario() throws Exception {
        MockHttpSession dono = newUserSession();
        MockHttpSession intruso = newUserSession();
        String conta = newAccount(dono, "Privada", "0.00");
        String id = idOf(postAs(dono, "/api/transactions", tx("EXPENSE", "Segredo", "1.00", conta, true)));
        getAs(intruso, "/api/transactions/" + id).andExpect(status().isNotFound());
        postAs(intruso, "/api/transactions/" + id + "/reverse", null).andExpect(status().isNotFound());
        postAs(intruso, "/api/transactions", tx("EXPENSE", "Invasão", "1.00", conta, true)).andExpect(status().isNotFound());
        getAs(intruso, "/api/transactions").andExpect(jsonPath("$.totalElements").value(0));
    }
}
