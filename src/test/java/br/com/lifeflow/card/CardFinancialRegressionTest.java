package br.com.lifeflow.card;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import br.com.lifeflow.AbstractIntegrationTest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockHttpSession;

/** Regressões financeiras exercitadas pela API e persistência real no banco de teste. */
@Import(CardFinancialRegressionTest.FixedClock.class)
class CardFinancialRegressionTest extends AbstractIntegrationTest {

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock financialRegressionClock() {
            return Clock.fixed(Instant.parse("2026-10-30T15:00:00Z"), ZoneId.of("America/Sao_Paulo"));
        }
    }

    private String account(MockHttpSession session) throws Exception {
        return idOf(postAs(session, "/api/accounts", Map.of("name", "Conta de teste", "type", "CHECKING",
                "openingBalance", "1000.00", "openingDate", "2000-01-01")));
    }

    private String card(MockHttpSession session, String account, int closing, int due) throws Exception {
        return idOf(postAs(session, "/api/credit-cards", Map.of("name", "Cartão de teste", "creditLimit", "1000.00",
                "closingDay", closing, "dueDay", due, "paymentAccountId", account)));
    }

    private Map<String, Object> purchase(String card, String amount, int count, String date) {
        return Map.of("cardId", card, "description", "Compra de teste", "totalAmount", amount,
                "installments", count, "purchaseDate", date);
    }

    @ParameterizedTest
    @CsvSource({"0.01,2", "0.02,4", "1.19,120"})
    void rejeitaParcelasZeradasSemPersistirCompraOuFatura(String amount, int count) throws Exception {
        MockHttpSession session = newUserSession();
        String account = account(session);
        String card = card(session, account, 28, 10);
        postAs(session, "/api/purchases", purchase(card, amount, count, "2026-02-01"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors.installments").isNotEmpty());
        getAs(session, "/api/credit-cards/" + card + "/purchases").andExpect(jsonPath("$", empty()));
        getAs(session, "/api/invoices?cardId=" + card).andExpect(jsonPath("$", empty()));
        getAs(session, "/api/credit-cards/" + card)
                .andExpect(jsonPath("$.committedLimit").value(0))
                .andExpect(jsonPath("$.availableLimit").value(1000));
        getAs(session, "/api/accounts/" + account).andExpect(jsonPath("$.currentBalance").value(1000));
    }

    @Test
    void aceitaUmCentavoPorParcelaEPersisteASomaExata() throws Exception {
        MockHttpSession session = newUserSession();
        String account = account(session);
        String card = card(session, account, 28, 10);
        String purchase = idOf(postAs(session, "/api/purchases", purchase(card, "0.02", 2, "2026-02-01"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.installments", hasSize(2)))
                .andExpect(jsonPath("$.installments[*].amount", everyItem(is(0.01)))));
        getAs(session, "/api/credit-cards/" + card + "/purchases")
                .andExpect(jsonPath("$[0].id").value(purchase))
                .andExpect(jsonPath("$[0].remainingTotal").value(0.02))
                .andExpect(jsonPath("$[0].remainingCount").value(2));
        getAs(session, "/api/invoices?cardId=" + card)
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].total", everyItem(is(0.01))));
        getAs(session, "/api/credit-cards/" + card)
                .andExpect(jsonPath("$.committedLimit").value(0.02))
                .andExpect(jsonPath("$.availableLimit").value(999.98));
        getAs(session, "/api/accounts/" + account).andExpect(jsonPath("$.currentBalance").value(1000));
    }

    @ParameterizedTest
    @CsvSource({
            "2026-02-28,31,30,2026-02-28,2026-03-30",
            "2026-02-28,31,31,2026-02-28,2026-03-31",
            "2028-02-29,31,30,2028-02-29,2028-03-30",
            "2026-04-30,31,31,2026-04-30,2026-05-31",
            "2026-01-28,28,10,2026-01-28,2026-02-10",
            "2026-01-29,28,10,2026-02-28,2026-03-10",
            "2026-12-29,28,10,2027-01-28,2027-02-10"
    })
    void persisteCicloComVencimentoDepoisDoFechamento(String date, int closing, int due,
                                                    String expectedClosing, String expectedDue) throws Exception {
        MockHttpSession session = newUserSession();
        String card = card(session, account(session), closing, due);
        postAs(session, "/api/purchases", purchase(card, "10.00", 1, date))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.installments[0].closingDate").value(expectedClosing))
                .andExpect(jsonPath("$.installments[0].dueDate").value(expectedDue));
        getAs(session, "/api/invoices?cardId=" + card)
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].closingDate").value(expectedClosing))
                .andExpect(jsonPath("$[0].dueDate").value(expectedDue))
                .andExpect(jsonPath("$[0].total").value(10));
    }

    @Test
    void pagamentosParciaisEQuitacaoConservamSaldoLimiteEIsolamento() throws Exception {
        MockHttpSession owner = newUserSession();
        MockHttpSession other = newUserSession();
        String account = account(owner);
        String card = card(owner, account, 28, 10);
        String purchase = idOf(postAs(owner, "/api/purchases", purchase(card, "100.00", 3, "2026-02-01"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.installments[*].amount", contains(33.34, 33.33, 33.33))));
        String invoice = json(getAs(owner, "/api/invoices?cardId=" + card + "&from=2026-03-10&to=2026-03-10"), "$[0].id");

        postAs(other, "/api/invoices/" + invoice + "/payments", Map.of("amount", "10.00"))
                .andExpect(status().isNotFound());
        getAs(other, "/api/credit-cards/" + card + "/purchases").andExpect(status().isNotFound());
        getAs(owner, "/api/invoices/" + invoice).andExpect(jsonPath("$.payments", empty()));

        postAs(owner, "/api/invoices/" + invoice + "/payments", Map.of("amount", "10.00", "paidDate", "2026-03-01"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.summary.remaining").value(23.34))
                .andExpect(jsonPath("$.lines[0].paid").value(false));
        getAs(owner, "/api/accounts/" + account).andExpect(jsonPath("$.currentBalance").value(990));
        getAs(owner, "/api/credit-cards/" + card).andExpect(jsonPath("$.committedLimit").value(90));
        postAs(owner, "/api/invoices/" + invoice + "/payments", Map.of("amount", "23.35"))
                .andExpect(status().isUnprocessableContent());

        postAs(owner, "/api/invoices/" + invoice + "/payments", Map.of("amount", "23.34", "paidDate", "2026-03-02"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.summary.status").value("PAID"))
                .andExpect(jsonPath("$.summary.remaining").value(0))
                .andExpect(jsonPath("$.lines[0].paid").value(true))
                .andExpect(jsonPath("$.payments", hasSize(2)));
        postAs(owner, "/api/invoices/" + invoice + "/payments", Map.of("amount", "0.01"))
                .andExpect(status().isUnprocessableContent());
        getAs(owner, "/api/accounts/" + account).andExpect(jsonPath("$.currentBalance").value(966.66));
        getAs(owner, "/api/credit-cards/" + card)
                .andExpect(jsonPath("$.committedLimit").value(66.66))
                .andExpect(jsonPath("$.availableLimit").value(933.34));
        getAs(owner, "/api/transactions/summary").andExpect(jsonPath("$.expense").value(0));
        getAs(owner, "/api/credit-cards/" + card + "/purchases")
                .andExpect(jsonPath("$[0].id").value(purchase))
                .andExpect(jsonPath("$[0].paidTotal").value(33.34))
                .andExpect(jsonPath("$[0].remainingTotal").value(66.66))
                .andExpect(jsonPath("$[0].paidCount").value(1))
                .andExpect(jsonPath("$[0].remainingCount").value(2));
        deleteAs(other, "/api/purchases/" + purchase).andExpect(status().isNotFound());
        deleteAs(owner, "/api/purchases/" + purchase).andExpect(status().isUnprocessableContent());
    }
}
