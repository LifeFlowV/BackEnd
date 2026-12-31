package br.com.lifeflow.security;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.lifeflow.AbstractIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

/**
 * Duplicidade e concorrência (LF-007): a mesma ação disparada várias vezes ao mesmo tempo (clique duplo, duas abas,
 * rede instável) só pode valer uma vez, e a resposta das demais é um erro do cliente, nunca erro 500.
 */
class ConcurrencyIntegrationTest extends AbstractIntegrationTest {

    private static final int PARALLEL = 6;
    private static final int ROUNDS = 3;

    private final String day = LocalDate.now().toString();

    @Test
    void pagarAMesmaFaturaAoMesmoTempoNaoPagaAMais() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            MockHttpSession s = newUserSession();
            String account = account(s);
            String card = card(s, account);
            purchase(s, card, 100, 1);
            String invoice = read(s, "/api/invoices?cardId=" + card, "$[0].id");

            assertOnlyOne(() -> status(postAs(s, "/api/invoices/" + invoice + "/payments", Map.of("amount", 100))));

            assertThat(this.<List<?>>readValue(s, "/api/invoices/" + invoice, "$.payments")).hasSize(1);
            assertThat(balance(s, account)).isEqualTo(900.0);
        }
    }

    @Test
    void pagarAMesmaParcelaDeDividaAoMesmoTempoNaoPagaAMais() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            MockHttpSession s = newUserSession();
            String account = account(s);
            String debt = id(postAs(s, "/api/debts", Map.of("name", "D", "creditor", "C", "originalAmount", 200, "contractDate", day,
                    "firstDueDate", day, "installments", 2)));
            String installment = read(s, "/api/debts/" + debt, "$.installments[0].id");

            assertOnlyOne(() -> status(postAs(s, "/api/debts/installments/" + installment + "/payments",
                    Map.of("accountId", account, "amount", 100))));

            assertThat(balance(s, account)).isEqualTo(900.0);
        }
    }

    @Test
    void liquidarEEstornarAoMesmoTempoValeUmaVez() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            MockHttpSession s = newUserSession();
            String account = account(s);
            String tx = id(postAs(s, "/api/transactions", Map.of("type", "EXPENSE", "description", "X", "amount", 100,
                    "competenceDate", day, "accountId", account, "settled", false)));

            assertOnlyOne(() -> status(postAs(s, "/api/transactions/" + tx + "/settle", Map.of())));
            assertThat(balance(s, account)).isEqualTo(900.0);

            assertOnlyOne(() -> status(postAs(s, "/api/transactions/" + tx + "/reverse", Map.of())));
            assertThat(balance(s, account)).isEqualTo(1000.0);
        }
    }

    @Test
    void estornarTransferenciaPelasDuasPontasAoMesmoTempoValeUmaVez() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            MockHttpSession s = newUserSession();
            String from = account(s);
            String to = account(s);
            var transfer = postAs(s, "/api/transfers", Map.of("fromAccountId", from, "toAccountId", to, "amount", 100))
                    .andReturn().getResponse().getContentAsString();
            List<String> legs = List.of(JsonPath.read(transfer, "$.out.id"), JsonPath.read(transfer, "$.in.id"));
            var next = new java.util.concurrent.atomic.AtomicInteger();

            assertOnlyOne(() -> status(postAs(s, "/api/transactions/" + legs.get(next.getAndIncrement() % 2) + "/reverse", Map.of())));

            assertThat(balance(s, from)).isEqualTo(1000.0);
            assertThat(balance(s, to)).isEqualTo(1000.0);
        }
    }

    @Test
    void registrarAMesmaOcorrenciaFixaAoMesmoTempoValeUmaVez() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            MockHttpSession s = newUserSession();
            String account = account(s);
            String recurring = id(postAs(s, "/api/recurring", Map.of("description", "Aluguel", "type", "EXPENSE", "amount", 100,
                    "accountId", account, "startDate", day, "recurrence", Map.of("frequency", "MONTHLY"))));

            assertOnlyOne(() -> status(postAs(s, "/api/recurring/" + recurring + "/settle", Map.of("occurrence", day))));

            assertThat(balance(s, account)).isEqualTo(900.0);
        }
    }

    @Test
    void comprasSimultaneasNoCartaoNaoViramErroInterno() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            MockHttpSession s = newUserSession();
            String card = card(s, account(s));

            // todas caem na mesma fatura, que ainda não existe
            List<Integer> statuses = inParallel(() -> status(postAs(s, "/api/purchases", Map.of("cardId", card, "description", "P",
                    "totalAmount", 10, "installments", 1, "purchaseDate", day))));

            assertThat(statuses).allMatch(code -> code == 201);
            assertThat(this.<Double>readValue(s, "/api/invoices?cardId=" + card, "$[0].total")).isEqualTo(10.0 * PARALLEL);
        }
    }

    @Test
    void compraLancadaDuranteOPagamentoNaoSomeDentroDeFaturaQuitada() throws Exception {
        for (int round = 0; round < 8; round++) {
            MockHttpSession s = newUserSession();
            String account = account(s);
            String card = card(s, account);
            purchase(s, card, 100, 1);
            String invoice = read(s, "/api/invoices?cardId=" + card, "$[0].id");
            var turn = new java.util.concurrent.atomic.AtomicInteger();

            List<Integer> statuses = inParallel(() -> turn.getAndIncrement() == 0
                    ? status(postAs(s, "/api/invoices/" + invoice + "/payments", Map.of("amount", 100)))
                    : status(postAs(s, "/api/purchases", Map.of("cardId", card, "description", "P", "totalAmount", 7,
                            "installments", 1, "purchaseDate", day))));

            assertThat(statuses).allMatch(code -> code < 500);
            // a compra entra antes ou depois do pagamento (a fatura ainda está aberta); em nenhuma ordem uma compra
            // fica marcada como paga sem o pagamento cobrir o valor dela
            double covered = readValue(s, "/api/invoices/" + invoice, "$.summary.paid");
            List<Number> marked = readValue(s, "/api/invoices/" + invoice, "$.lines[?(@.paid==true)].amount");
            assertThat(marked.stream().mapToDouble(Number::doubleValue).sum())
                    .as("parcela marcada como paga sem ter sido").isLessThanOrEqualTo(covered);
        }
    }

    // ---------- apoio ----------

    interface Action {
        int run() throws Exception;
    }

    private List<Integer> inParallel(Action action) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(PARALLEL);
        CyclicBarrier start = new CyclicBarrier(PARALLEL);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < PARALLEL; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return action.run();
                }));
            }
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> f : futures) statuses.add(f.get(30, TimeUnit.SECONDS));
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }

    private void assertOnlyOne(Action action) throws Exception {
        List<Integer> statuses = inParallel(action);
        assertThat(statuses).as("respostas").filteredOn(code -> code < 300).hasSize(1);
        assertThat(statuses).as("respostas").allMatch(code -> code < 500);
    }

    private static int status(org.springframework.test.web.servlet.ResultActions r) {
        return r.andReturn().getResponse().getStatus();
    }

    private String id(org.springframework.test.web.servlet.ResultActions r) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String account(MockHttpSession s) throws Exception {
        return id(postAs(s, "/api/accounts", Map.of("name", "C " + UUID.randomUUID(), "type", "CHECKING", "openingBalance", 1000,
                "openingDate", LocalDate.now().minusDays(30).toString())));
    }

    private String card(MockHttpSession s, String account) throws Exception {
        return id(postAs(s, "/api/credit-cards", Map.of("name", "Cartão", "creditLimit", 5000, "closingDay", 10, "dueDay", 20,
                "paymentAccountId", account)));
    }

    private void purchase(MockHttpSession s, String card, int amount, int installments) throws Exception {
        assertThat(status(postAs(s, "/api/purchases", Map.of("cardId", card, "description", "P", "totalAmount", amount,
                "installments", installments, "purchaseDate", day)))).isEqualTo(201);
    }

    private double balance(MockHttpSession s, String account) throws Exception {
        return readValue(s, "/api/accounts/" + account, "$.currentBalance");
    }

    private String read(MockHttpSession s, String url, String path) throws Exception {
        return readValue(s, url, path);
    }

    private <T> T readValue(MockHttpSession s, String url, String path) throws Exception {
        return JsonPath.read(getAs(s, url).andReturn().getResponse().getContentAsString(), path);
    }
}
