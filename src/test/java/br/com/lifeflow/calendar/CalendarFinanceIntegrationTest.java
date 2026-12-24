package br.com.lifeflow.calendar;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class CalendarFinanceIntegrationTest extends AbstractIntegrationTest {

    private String account(MockHttpSession s, String opening) throws Exception {
        return idOf(postAs(s, "/api/accounts", Map.of("name", "Conta", "type", "CHECKING", "openingBalance", opening, "openingDate", "2000-01-01")));
    }

    private Map<String, Object> monthlyBill(String accountId, LocalDate start) {
        Map<String, Object> m = new HashMap<>();
        m.put("description", "Internet"); m.put("type", "EXPENSE"); m.put("amount", "100.00"); m.put("accountId", accountId); m.put("startDate", start.toString());
        m.put("recurrence", Map.of("frequency", "MONTHLY", "interval", 1, "monthDay", start.getDayOfMonth()));
        return m;
    }

    @Test
    void obrigacaoRecorrenteGeraPrevisoesSemCriarPagamentos() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00");
        LocalDate inicio = LocalDate.now().plusDays(1);
        postAs(s, "/api/recurring", monthlyBill(conta, inicio)).andExpect(status().isCreated());
        getAs(s, "/api/calendar?from=" + inicio + "&to=" + inicio.plusMonths(2).plusDays(1) + "&types=RECURRING_BILL").andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].done").value(false));
        getAs(s, "/api/accounts/" + conta).andExpect(jsonPath("$.currentBalance").value(1000.00));
        getAs(s, "/api/transactions").andExpect(jsonPath("$.totalElements").value(0));   // previsão não é lançamento
    }

    @Test
    void liquidarUmaOcorrenciaCriaUmaUnicaTransacaoEMarcaNoCalendario() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00");
        LocalDate ocorrencia = LocalDate.now().minusDays(1);
        String id = idOf(postAs(s, "/api/recurring", monthlyBill(conta, ocorrencia)));
        postAs(s, "/api/recurring/" + id + "/settle", Map.of("occurrence", ocorrencia.toString())).andExpect(status().isOk()).andExpect(jsonPath("$.settled").value(true));
        getAs(s, "/api/accounts/" + conta).andExpect(jsonPath("$.currentBalance").value(900.00));
        postAs(s, "/api/recurring/" + id + "/settle", Map.of("occurrence", ocorrencia.toString())).andExpect(status().isConflict());   // sem duplicidade
        getAs(s, "/api/calendar?from=" + ocorrencia + "&to=" + ocorrencia + "&types=RECURRING_BILL").andExpect(jsonPath("$[0].done").value(true));
        getAs(s, "/api/transactions").andExpect(jsonPath("$.totalElements").value(1));
        postAs(s, "/api/recurring/" + id + "/settle", Map.of("occurrence", ocorrencia.plusDays(1).toString())).andExpect(status().isUnprocessableContent());
    }

    @Test
    void calendarioMostraContasDividasEFaturasVinculadasSemDuplicar() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = account(s, "1000.00");
        LocalDate venc = LocalDate.now().plusDays(5);
        Map<String, Object> bill = new HashMap<>();
        bill.put("type", "EXPENSE"); bill.put("description", "Luz"); bill.put("amount", "80.00"); bill.put("competenceDate", venc.toString());
        bill.put("dueDate", venc.toString()); bill.put("accountId", conta); bill.put("settled", false);
        String txId = idOf(postAs(s, "/api/transactions", bill));
        Map<String, Object> debt = new HashMap<>();
        debt.put("name", "Empréstimo"); debt.put("creditor", "Banco"); debt.put("originalAmount", "300.00"); debt.put("installments", 3);
        debt.put("contractDate", LocalDate.now().toString()); debt.put("firstDueDate", venc.toString());
        postAs(s, "/api/debts", debt).andExpect(status().isCreated());

        getAs(s, "/api/calendar?from=" + venc + "&to=" + venc + "&types=BILL,DEBT_INSTALLMENT").andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[?(@.type=='BILL')].sourceId", contains(txId)));
        postAs(s, "/api/transactions/" + txId + "/settle", null).andExpect(status().isOk());
        getAs(s, "/api/calendar?from=" + venc + "&to=" + venc + "&types=BILL").andExpect(jsonPath("$", hasSize(0)));   // paga sai das pendências, sem item duplicado
    }

    @Test
    void intervaloInvalidoERecusado() throws Exception {
        MockHttpSession s = newUserSession();
        getAs(s, "/api/calendar?from=2026-10-10&to=2026-10-01").andExpect(status().isUnprocessableContent());
        getAs(s, "/api/calendar?from=2020-01-01&to=2026-01-01").andExpect(status().isUnprocessableContent());
    }

    @Test
    void usuarioNaoAcessaObrigacoesDeOutro() throws Exception {
        MockHttpSession dono = newUserSession();
        MockHttpSession intruso = newUserSession();
        String id = idOf(postAs(dono, "/api/recurring", monthlyBill(account(dono, "10.00"), LocalDate.now())));
        postAs(intruso, "/api/recurring/" + id + "/settle", Map.of("occurrence", LocalDate.now().toString())).andExpect(status().isNotFound());
        deleteAs(intruso, "/api/recurring/" + id).andExpect(status().isNotFound());
        getAs(intruso, "/api/recurring").andExpect(jsonPath("$", hasSize(0)));
    }
}
