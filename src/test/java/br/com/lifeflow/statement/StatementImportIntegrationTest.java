package br.com.lifeflow.statement;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class StatementImportIntegrationTest extends AbstractIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);

    private String newAccount(MockHttpSession s, String name) throws Exception {
        return idOf(postAs(s, "/api/accounts", Map.of("name", name, "type", "CHECKING", "openingBalance", "1000.00",
                "openingDate", TODAY.minusDays(60).toString())));
    }

    private String categoryId(MockHttpSession s, String name) throws Exception {
        return json(getAs(s, "/api/categories"), "$[?(@.name=='" + name + "')].id").replaceAll("[\\[\\]\"]", "");
    }

    private static Map<String, Object> line(String ref, LocalDate date, String amount, String description) {
        return Map.of("ref", ref, "date", date.toString(), "amount", amount, "description", description);
    }

    private static Map<String, Object> create(Map<String, Object> line) {
        return Map.of("line", line, "action", "CREATE");
    }

    private Map<String, Object> tx(String accountId, String type, String description, String amount, LocalDate date, boolean settled) {
        Map<String, Object> m = new HashMap<>();
        m.put("type", type);
        m.put("description", description);
        m.put("amount", amount);
        m.put("competenceDate", date.toString());
        m.put("settled", settled);
        if (settled) m.put("settledDate", date.toString());
        m.put("accountId", accountId);
        return m;
    }

    private void assertBalance(MockHttpSession s, String accountId, double current) throws Exception {
        getAs(s, "/api/accounts/" + accountId).andExpect(jsonPath("$.currentBalance").value(current));
    }

    @Test
    void importaEntradasESaidasENaoDuplicaAoReenviar() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Banco");
        var mercado = line("ofx:1", YESTERDAY, "-200.00", "MERCADO CENTRAL");
        var salario = line("ofx:2", YESTERDAY, "500.00", "SALARIO");
        var body = Map.of("accountId", conta, "entries", List.of(create(mercado), create(salario)));

        postAs(s, "/api/imports", body).andExpect(status().isOk()).andExpect(jsonPath("$.created").value(2));
        assertBalance(s, conta, 1300.00);
        postAs(s, "/api/imports", body).andExpect(status().isOk()).andExpect(jsonPath("$.created").value(0))
                .andExpect(jsonPath("$.skipped").value(2));
        assertBalance(s, conta, 1300.00);
        postAs(s, "/api/imports/preview", Map.of("accountId", conta, "lines", List.of(mercado, salario)))
                .andExpect(jsonPath("$.lines[*].status", contains("IMPORTED", "IMPORTED")));
        getAs(s, "/api/transactions/summary").andExpect(jsonPath("$.income").value(500.0)).andExpect(jsonPath("$.expense").value(200.0));
    }

    @Test
    void conferenciaReconheceLancamentoManualContaPrevistaEDatasForaDoPeriodo() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Banco");
        String manual = idOf(postAs(s, "/api/transactions", tx(conta, "EXPENSE", "Farmácia", "30.00", YESTERDAY, true)));
        String aluguel = idOf(postAs(s, "/api/transactions", tx(conta, "EXPENSE", "Aluguel", "800.00", TODAY.plusDays(3), false)));

        postAs(s, "/api/imports/preview", Map.of("accountId", conta, "lines", List.of(
                line("a", YESTERDAY, "-30.00", "FARMACIA BOA"),
                line("b", YESTERDAY, "-800.00", "PIX ALUGUEL"),
                line("c", YESTERDAY, "-30.00", "FARMACIA BOA"),
                line("d", TODAY.minusDays(90), "-10.00", "Antiga"),
                line("e", TODAY.plusDays(1), "-10.00", "Agendada"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[*].status", contains("REGISTERED", "PLANNED", "NEW", "BEFORE_OPENING", "FUTURE")))
                .andExpect(jsonPath("$.lines[0].matchId").value(manual))
                .andExpect(jsonPath("$.lines[1].matchId").value(aluguel));

        postAs(s, "/api/imports", Map.of("accountId", conta, "entries", List.of(
                Map.of("line", line("b", YESTERDAY, "-800.00", "PIX ALUGUEL"), "action", "SETTLE_PLANNED", "matchId", aluguel))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.settled").value(1)).andExpect(jsonPath("$.created").value(0));

        getAs(s, "/api/transactions/" + aluguel).andExpect(jsonPath("$.status").value("SETTLED"))
                .andExpect(jsonPath("$.settledDate").value(YESTERDAY.toString()));
        assertBalance(s, conta, 170.00);
        getAs(s, "/api/transactions?size=50").andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void contaRecorrentePrevistaEDadaComoPagaSemDuplicar() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Banco");
        String modelo = idOf(postAs(s, "/api/recurring", Map.of("type", "EXPENSE", "description", "Internet", "amount", "99.90",
                "accountId", conta, "startDate", YESTERDAY.toString(), "recurrence", Map.of("frequency", "MONTHLY"))));
        var linha = line("x", YESTERDAY, "-99.90", "DEB INTERNET FIBRA");

        postAs(s, "/api/imports/preview", Map.of("accountId", conta, "lines", List.of(linha)))
                .andExpect(jsonPath("$.lines[0].status").value("RECURRING"))
                .andExpect(jsonPath("$.lines[0].matchId").value(modelo))
                .andExpect(jsonPath("$.lines[0].matchDate").value(YESTERDAY.toString()));
        postAs(s, "/api/imports", Map.of("accountId", conta, "entries", List.of(
                Map.of("line", linha, "action", "SETTLE_RECURRING", "matchId", modelo, "matchDate", YESTERDAY.toString()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.settled").value(1));
        assertBalance(s, conta, 900.10);
    }

    @Test
    void sugereACategoriaUsadaNaMesmaDescricao() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Banco");
        String alimentacao = categoryId(s, "Alimentação");
        var antiga = tx(conta, "EXPENSE", "Padaria Estrela 01/02", "8.00", TODAY.minusDays(30), true);
        antiga.put("categoryId", alimentacao);
        postAs(s, "/api/transactions", antiga).andExpect(status().isCreated());

        postAs(s, "/api/imports/preview", Map.of("accountId", conta, "lines", List.of(
                line("p", YESTERDAY, "-12.00", "PADARIA ESTRELA 05/03"),
                line("q", YESTERDAY, "-13.00", "Compra no débito - Padaria Estrela"),
                line("r", YESTERDAY, "-14.00", "Compra no débito - Posto Estrela"))))
                .andExpect(jsonPath("$.lines[0].status").value("NEW"))
                .andExpect(jsonPath("$.lines[0].suggestedCategoryId").value(alimentacao))
                .andExpect(jsonPath("$.lines[1].suggestedCategoryId").value(alimentacao))
                .andExpect(jsonPath("$.lines[2].suggestedCategoryId").value(nullValue()));
    }

    @Test
    void erroEmUmaLinhaNaoGravaNenhuma() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Banco");
        postAs(s, "/api/imports", Map.of("accountId", conta, "entries", List.of(
                create(line("ok", YESTERDAY, "-10.00", "Boa")),
                create(line("ruim", TODAY.plusDays(2), "-10.00", "Futura")))))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.detail", containsString("Futura")));
        assertBalance(s, conta, 1000.00);
        getAs(s, "/api/transactions").andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void naoMexeEmContaNemEmLancamentoDeOutraPessoa() throws Exception {
        MockHttpSession dona = newUserSession();
        MockHttpSession outra = newUserSession();
        String contaDela = newAccount(dona, "Banco");
        String prevista = idOf(postAs(dona, "/api/transactions", tx(contaDela, "EXPENSE", "Aluguel", "800.00", TODAY, false)));
        String contaOutra = newAccount(outra, "Outra");
        var linha = line("z", YESTERDAY, "-800.00", "Aluguel");

        postAs(outra, "/api/imports", Map.of("accountId", contaDela, "entries", List.of(create(linha)))).andExpect(status().isNotFound());
        postAs(outra, "/api/imports/preview", Map.of("accountId", contaDela, "lines", List.of(linha))).andExpect(status().isNotFound());
        postAs(outra, "/api/imports", Map.of("accountId", contaOutra, "entries", List.of(
                Map.of("line", linha, "action", "SETTLE_PLANNED", "matchId", prevista)))).andExpect(status().isNotFound());
        getAs(dona, "/api/transactions/" + prevista).andExpect(jsonPath("$.status").value("PLANNED"));
    }

    @Test
    void desfazerEstornaOQueCriouEReabreAsPrevistas() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Banco");
        String aluguel = idOf(postAs(s, "/api/transactions", tx(conta, "EXPENSE", "Aluguel", "800.00", TODAY.plusDays(3), false)));
        String modelo = idOf(postAs(s, "/api/recurring", Map.of("type", "EXPENSE", "description", "Internet", "amount", "99.90",
                "accountId", conta, "startDate", YESTERDAY.toString(), "recurrence", Map.of("frequency", "MONTHLY"))));
        var mercado = line("m", YESTERDAY, "-200.00", "Mercado");
        var internet = line("i", YESTERDAY, "-99.90", "Internet");
        var body = Map.of("accountId", conta, "entries", List.of(create(mercado),
                Map.of("line", line("a", YESTERDAY, "-800.00", "Aluguel"), "action", "SETTLE_PLANNED", "matchId", aluguel),
                Map.of("line", internet, "action", "SETTLE_RECURRING", "matchId", modelo, "matchDate", YESTERDAY.toString())));
        String id = json(postAs(s, "/api/imports", body), "$.importId");
        assertBalance(s, conta, -99.90);

        getAs(s, "/api/imports").andExpect(jsonPath("$[0].id").value(id)).andExpect(jsonPath("$[0].toRemove").value(2))
                .andExpect(jsonPath("$[0].toReopen").value(1)).andExpect(jsonPath("$[0].changed", hasSize(0)));
        postAs(s, "/api/imports/" + id + "/undo", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.removed").value(2)).andExpect(jsonPath("$.reopened").value(1)).andExpect(jsonPath("$.kept").value(0));

        assertBalance(s, conta, 1000.00);
        // nada é apagado: os três pagamentos ficam estornados, cada um com a contrapartida, e o aluguel volta em aberto
        getAs(s, "/api/transactions/" + aluguel).andExpect(jsonPath("$.status").value("SETTLED"))
                .andExpect(jsonPath("$.reversed").value(true));
        getAs(s, "/api/transactions?size=50").andExpect(jsonPath("$.totalElements").value(7))
                .andExpect(jsonPath("$.content[?(@.reversed==true)]", hasSize(3)))
                .andExpect(jsonPath("$.content[?(@.reversalOfId!=null)]", hasSize(3)));
        getAs(s, "/api/transactions?status=PLANNED").andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].description").value("Aluguel"))
                .andExpect(jsonPath("$.content[0].dueDate").value(TODAY.plusDays(3).toString()));
        getAs(s, "/api/transactions/summary").andExpect(jsonPath("$.expense").value(0))
                .andExpect(jsonPath("$.plannedExpense").value(800.0));
        getAs(s, "/api/imports").andExpect(jsonPath("$", hasSize(0)));
        postAs(s, "/api/imports/" + id + "/undo", null).andExpect(status().isNotFound());

        // o mesmo arquivo pode ser enviado de novo, sem bloquear nem duplicar, e desfeito outra vez
        postAs(s, "/api/imports/preview", Map.of("accountId", conta, "lines", List.of(mercado,
                line("a", YESTERDAY, "-800.00", "Aluguel"), internet)))
                .andExpect(jsonPath("$.lines[*].status", contains("NEW", "PLANNED", "RECURRING")));
        String aberto = json(getAs(s, "/api/transactions?status=PLANNED"), "$.content[0].id");
        var deNovo = Map.of("accountId", conta, "entries", List.of(create(mercado),
                Map.of("line", line("a", YESTERDAY, "-800.00", "Aluguel"), "action", "SETTLE_PLANNED", "matchId", aberto),
                Map.of("line", internet, "action", "SETTLE_RECURRING", "matchId", modelo, "matchDate", YESTERDAY.toString())));
        String outra = json(postAs(s, "/api/imports", deNovo).andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.settled").value(2)).andExpect(jsonPath("$.skipped").value(0)), "$.importId");
        assertBalance(s, conta, -99.90);
        postAs(s, "/api/imports", deNovo).andExpect(jsonPath("$.skipped").value(3));
        postAs(s, "/api/imports/" + outra + "/undo", null).andExpect(jsonPath("$.removed").value(2))
                .andExpect(jsonPath("$.reopened").value(1));
        assertBalance(s, conta, 1000.00);
        getAs(s, "/api/transactions?status=PLANNED").andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void desfazerContaDeEventoMantemOCustoLigadoAContaEmAberto() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Banco");
        String evento = idOf(postAs(s, "/api/events", Map.of("title", "Viagem", "date", TODAY.plusDays(10).toString(), "allDay", true)));
        String item = json(postAs(s, "/api/events/" + evento + "/plan/items",
                Map.of("description", "Hospedagem", "amount", "300.00")), "$.items[0].id");
        String plano = "/api/events/" + evento + "/plan";
        postAs(s, plano + "/items/" + item + "/expense",
                Map.of("accountId", conta, "amount", "300.00", "date", TODAY.plusDays(2).toString(), "paid", false))
                .andExpect(status().is2xxSuccessful());
        String prevista = json(getAs(s, "/api/transactions?status=PLANNED"), "$.content[0].id");
        String descricao = json(getAs(s, "/api/transactions?status=PLANNED"), "$.content[0].description");
        String id = json(postAs(s, "/api/imports", Map.of("accountId", conta, "entries", List.of(
                Map.of("line", line("h", YESTERDAY, "-300.00", descricao), "action", "SETTLE_PLANNED", "matchId", prevista)))), "$.importId");

        postAs(s, "/api/imports/" + id + "/undo", null).andExpect(jsonPath("$.reopened").value(1));

        String aberta = json(getAs(s, "/api/transactions?status=PLANNED"), "$.content[0].id");
        getAs(s, plano).andExpect(jsonPath("$.items[0].transactionId").value(aberta))
                .andExpect(jsonPath("$.items[0].transactionStatus").value("PLANNED"));
    }

    @Test
    void desfazerAceitaDescricaoLongaDoExtrato() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Banco");
        String id = json(postAs(s, "/api/imports", Map.of("accountId", conta,
                "entries", List.of(create(line("l", YESTERDAY, "-10.00", "X".repeat(200)))))), "$.importId");

        postAs(s, "/api/imports/" + id + "/undo", null).andExpect(status().isOk()).andExpect(jsonPath("$.removed").value(1));
        assertBalance(s, conta, 1000.00);
    }

    @Test
    void desfazerMantemOQueFoiAlteradoDepoisENaoAceitaOutraPessoa() throws Exception {
        MockHttpSession s = newUserSession();
        String conta = newAccount(s, "Banco");
        var editada = line("e", YESTERDAY, "-10.00", "Editada");
        var estornada = line("r", YESTERDAY, "-20.00", "Estornada");
        var intacta = line("n", YESTERDAY, "-30.00", "Intacta");
        String id = json(postAs(s, "/api/imports", Map.of("accountId", conta,
                "entries", List.of(create(editada), create(estornada), create(intacta)))), "$.importId");

        String idEditada = json(getAs(s, "/api/transactions?q=Editada"), "$.content[0].id");
        var alterada = tx(conta, "EXPENSE", "Editada por mim", "10.00", YESTERDAY, true);
        putAs(s, "/api/transactions/" + idEditada, alterada).andExpect(status().isOk());
        String idEstornada = json(getAs(s, "/api/transactions?q=Estornada"), "$.content[0].id");
        postAs(s, "/api/transactions/" + idEstornada + "/reverse", null).andExpect(status().isOk());

        postAs(newUserSession(), "/api/imports/" + id + "/undo", null).andExpect(status().isNotFound());
        getAs(s, "/api/imports").andExpect(jsonPath("$[0].toRemove").value(1)).andExpect(jsonPath("$[0].changed", hasSize(2)));
        postAs(s, "/api/imports/" + id + "/undo", null).andExpect(jsonPath("$.removed").value(1)).andExpect(jsonPath("$.kept").value(2));
        assertBalance(s, conta, 990.00);
        // editada, estornada + contrapartida dela, intacta + contrapartida do desfazer
        getAs(s, "/api/transactions").andExpect(jsonPath("$.totalElements").value(5));
    }
}
