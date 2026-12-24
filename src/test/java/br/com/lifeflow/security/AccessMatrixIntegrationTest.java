package br.com.lifeflow.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import br.com.lifeflow.AbstractIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Matriz de autorização (LF-007). As rotas vêm do próprio Spring: uma rota nova sem sessão, sem CSRF ou com id de
 * outra pessoa entra na matriz sozinha; se ela tiver id no caminho e não estiver listada aqui, o teste falha.
 */
class AccessMatrixIntegrationTest extends AbstractIntegrationTest {
    // o mesmo "hoje" do servidor: o relógio do CI é UTC e já virou o dia entre 21h e 0h em São Paulo
    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");

    private static final Set<String> PUBLIC = Set.of("POST /api/auth/register", "POST /api/auth/register/confirm", "POST /api/auth/login",
            "POST /api/auth/password/forgot", "POST /api/auth/password/reset");

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    private List<String[]> routes() {
        List<String[]> out = new ArrayList<>();
        mappings.getHandlerMethods().forEach((info, handler) -> {
            if (!handler.getBeanType().getPackageName().startsWith("br.com.lifeflow")) return;
            for (String path : info.getPatternValues()) {
                info.getMethodsCondition().getMethods().forEach(m -> out.add(new String[] {m.name(), path}));
            }
        });
        assertThat(out).hasSizeGreaterThan(80);
        return out;
    }

    @Test
    void semSessaoNenhumaRotaPrivadaResponde() throws Exception {
        List<String> open = new ArrayList<>();
        for (String[] route : routes()) {
            if (PUBLIC.contains(route[0] + " " + route[1])) continue;
            String url = route[1].replaceAll("\\{[^}]+}", UUID.randomUUID().toString());
            int status = mvc.perform(MockMvcRequestBuilders.request(HttpMethod.valueOf(route[0]), url).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn().getResponse().getStatus();
            if (status != 401) open.add(route[0] + " " + route[1] + " → " + status);
        }
        assertThat(open).isEmpty();
    }

    @Test
    void alteracaoSemTokenCsrfERecusada() throws Exception {
        MockHttpSession s = newUserSession();
        List<String> open = new ArrayList<>();
        for (String[] route : routes()) {
            if (route[0].equals("GET")) continue;
            String url = route[1].replaceAll("\\{[^}]+}", UUID.randomUUID().toString());
            int status = mvc.perform(MockMvcRequestBuilders.request(HttpMethod.valueOf(route[0]), url).session(s).cookie(sessionCookie(s))
                    .contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn().getResponse().getStatus();
            if (status != 403) open.add(route[0] + " " + route[1] + " → " + status);
        }
        assertThat(open).isEmpty();
    }

    @Test
    void outraPessoaNaoLeNemAlteraNemUsaRegistrosAlheios() throws Exception {
        MockHttpSession a = newUserSession();
        MockHttpSession b = newUserSession();
        LocalDate today = LocalDate.now(ZONE);
        String day = today.toString();
        String month = day.substring(0, 7);

        // ---------- tudo que A tem ----------
        String account = create(a, "/api/accounts", account("Conta A"));
        String category = create(a, "/api/categories", Map.of("name", "Categoria A " + UUID.randomUUID(), "type", "EXPENSE"));
        String tag = create(a, "/api/tags", Map.of("name", "Etiqueta A"));
        String method = create(a, "/api/payment-methods", Map.of("name", "Forma A", "kind", "PIX"));
        String card = create(a, "/api/credit-cards", Map.of("name", "Cartão A", "creditLimit", 5000, "closingDay", 10, "dueDay", 20, "paymentAccountId", account));
        String purchase = create(a, "/api/purchases", Map.of("cardId", card, "description", "Compra A", "totalAmount", 100, "installments", 2, "purchaseDate", day));
        String invoice = JsonPath.read(body(a, "/api/invoices?cardId=" + card), "$[0].id");
        String debt = create(a, "/api/debts", Map.of("name", "Dívida A", "creditor", "Credor", "originalAmount", 100, "contractDate", day, "firstDueDate", day, "installments", 2));
        String installment = JsonPath.read(body(a, "/api/debts/" + debt), "$.installments[0].id");
        String task = create(a, "/api/tasks", Map.of("title", "Tarefa A", "date", day));
        String event = create(a, "/api/events", Map.of("title", "Evento A", "date", day, "allDay", true));
        String recurring = create(a, "/api/recurring", Map.of("description", "Fixa A", "type", "EXPENSE", "amount", 10, "accountId", account,
                "startDate", day, "recurrence", Map.of("frequency", "MONTHLY")));
        String transaction = create(a, "/api/transactions", Map.of("type", "EXPENSE", "description", "Despesa A", "amount", 10,
                "competenceDate", day, "accountId", account, "settled", false));
        String budget = JsonPath.read(putAs(a, "/api/budgets", Map.of("categoryId", category, "month", month, "limitAmount", 50))
                .andReturn().getResponse().getContentAsString(), "$.id");
        String item = JsonPath.read(postAs(a, "/api/events/" + event + "/plan/items", Map.of("description", "Item A", "amount", 30))
                .andReturn().getResponse().getContentAsString(), "$.items[0].id");
        String reserve = JsonPath.read(postAs(a, "/api/events/" + event + "/plan/reserves", Map.of("amount", 5))
                .andReturn().getResponse().getContentAsString(), "$.reserves[0].id");

        String goal = create(a, "/api/goals", Map.of("name", "Meta A", "targetAmount", 500));
        String goalEntry = JsonPath.read(postAs(a, "/api/goals/" + goal + "/entries", Map.of("amount", 5))
                .andReturn().getResponse().getContentAsString(), "$.entries[0].id");

        var imported = postAs(a, "/api/imports", Map.of("accountId", account, "entries",
                List.of(Map.of("line", Map.of("ref", "ref-a", "date", day, "amount", -3, "description", "Extrato A"), "action", "CREATE"))));
        String statement = JsonPath.read(imported.andReturn().getResponse().getContentAsString(), "$.importId");

        List<String> before = snapshot(a, account, month);

        // ---------- B tenta tudo que tem id no caminho ----------
        Map<String, Map<String, Object>> bodies = new HashMap<>();
        bodies.put("PUT /api/accounts/{id}", account("Invadida"));
        bodies.put("PUT /api/categories/{id}", Map.of("name", "Invadida", "type", "EXPENSE"));
        bodies.put("PUT /api/tags/{id}", Map.of("name", "Invadida"));
        bodies.put("PUT /api/payment-methods/{id}", Map.of("name", "Invadida", "kind", "PIX"));
        bodies.put("PUT /api/credit-cards/{id}", Map.of("name", "Invadido", "creditLimit", 1, "closingDay", 1, "dueDay", 2, "paymentAccountId", UUID.randomUUID()));
        bodies.put("PUT /api/purchases/{id}", Map.of("description", "Invadida"));
        bodies.put("POST /api/invoices/{id}/payments", Map.of("amount", 1));
        bodies.put("PUT /api/debts/{id}", Map.of("name", "Invadida", "creditor", "X"));
        bodies.put("POST /api/debts/installments/{id}/payments", Map.of("accountId", UUID.randomUUID(), "amount", 1));
        bodies.put("PUT /api/tasks/{id}", Map.of("title", "Invadida"));
        bodies.put("PATCH /api/tasks/{id}/schedule", Map.of("date", day));
        bodies.put("PUT /api/events/{id}", Map.of("title", "Invadido", "date", day, "allDay", true));
        bodies.put("PATCH /api/events/{id}/schedule", Map.of("date", day));
        bodies.put("PUT /api/recurring/{id}", Map.of("description", "Invadida", "type", "EXPENSE", "amount", 1, "accountId", UUID.randomUUID(),
                "startDate", day, "recurrence", Map.of("frequency", "MONTHLY")));
        bodies.put("POST /api/recurring/{id}/settle", Map.of("occurrence", day));
        bodies.put("PUT /api/transactions/{id}", Map.of("type", "EXPENSE", "description", "Invadida", "amount", 1,
                "competenceDate", day, "accountId", UUID.randomUUID(), "settled", false));
        bodies.put("POST /api/events/{eventId}/plan/items", Map.of("description", "Invadido", "amount", 1));
        bodies.put("PUT /api/events/{eventId}/plan/items/{itemId}", Map.of("description", "Invadido", "amount", 1));
        bodies.put("POST /api/events/{eventId}/plan/items/{itemId}/expense", Map.of("accountId", UUID.randomUUID(), "paid", false));
        bodies.put("POST /api/events/{eventId}/plan/reserves", Map.of("amount", 1));
        bodies.put("POST /api/events/{eventId}/plan/items/{itemId}/card-purchase", Map.of("purchaseId", purchase));

        bodies.put("PUT /api/goals/{id}", Map.of("name", "Invadida", "targetAmount", 1));
        bodies.put("POST /api/goals/{id}/entries", Map.of("amount", 1));

        Map<String, String> ids = Map.ofEntries(Map.entry("goals", goal), Map.entry("accounts", account), Map.entry("categories", category), Map.entry("tags", tag),
                Map.entry("payment-methods", method), Map.entry("credit-cards", card), Map.entry("purchases", purchase),
                Map.entry("invoices", invoice), Map.entry("debts", debt), Map.entry("tasks", task), Map.entry("events", event),
                Map.entry("imports", statement), Map.entry("recurring", recurring), Map.entry("transactions", transaction), Map.entry("budgets", budget));

        List<String> leaks = new ArrayList<>();
        for (String[] route : routes()) {
            String path = route[1];
            if (!path.contains("{")) continue;
            String url = path.replace("{eventId}", event).replace("{itemId}", item).replace("{reserveId}", reserve).replace("{entryId}", goalEntry);
            if (path.startsWith("/api/debts/installments/")) {
                url = url.replace("{id}", installment);
            } else if (url.contains("{id}")) {
                String resource = path.split("/")[2];
                assertThat(ids).as("rota nova fora da matriz: " + route[0] + " " + path).containsKey(resource);
                url = url.replace("{id}", ids.get(resource));
            }
            assertThat(url).as("rota nova fora da matriz: " + path).doesNotContain("{");
            Map<String, Object> content = bodies.getOrDefault(route[0] + " " + path, Map.of());
            // status das rotas de mudança de estado vem no corpo ou na consulta
            if (path.endsWith("/status")) {
                content = Map.of("status", "DONE");
                url += "?status=DONE";
            }
            var request = MockMvcRequestBuilders.request(HttpMethod.valueOf(route[0]), url).session(b).cookie(sessionCookie(b)).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(content));
            var response = mvc.perform(request).andReturn().getResponse();
            if (response.getStatus() != 404) {
                leaks.add(route[0] + " " + path + " → " + response.getStatus() + " " + response.getContentAsString());
            }
        }
        assertThat(leaks).isEmpty();

        // ---------- B tenta usar ids de A em registros próprios ----------
        String own = create(b, "/api/accounts", account("Conta B"));
        String ownCard = create(b, "/api/credit-cards", Map.of("name", "Cartão B", "creditLimit", 100, "closingDay", 10, "dueDay", 20, "paymentAccountId", own));
        Map<String, Object> expense = Map.of("type", "EXPENSE", "description", "B", "amount", 1, "competenceDate", day, "accountId", own, "settled", false);
        assertNotFound(b, "/api/transactions", with(expense, "accountId", account));
        assertNotFound(b, "/api/transactions", with(expense, "categoryId", category));
        assertNotFound(b, "/api/transactions", with(expense, "paymentMethodId", method));
        assertNotFound(b, "/api/transactions", with(expense, "tagIds", List.of(tag)));
        assertNotFound(b, "/api/transfers", Map.of("fromAccountId", own, "toAccountId", account, "amount", 1));
        assertNotFound(b, "/api/credit-cards", Map.of("name", "X", "creditLimit", 1, "closingDay", 1, "dueDay", 2, "paymentAccountId", account));
        assertNotFound(b, "/api/purchases", Map.of("cardId", card, "description", "X", "totalAmount", 1, "installments", 1, "purchaseDate", day));
        assertNotFound(b, "/api/purchases", Map.of("cardId", ownCard, "description", "X", "totalAmount", 1, "installments", 1, "purchaseDate", day, "categoryId", category));
        assertNotFound(b, "/api/categories", Map.of("name", "Filha", "parentId", category));
        assertNotFound(b, "/api/debts", Map.of("name", "X", "creditor", "X", "originalAmount", 1, "contractDate", day, "firstDueDate", day, "installments", 1, "categoryId", category));
        assertNotFound(b, "/api/tasks", Map.of("title", "Sub", "parentTaskId", task));
        assertNotFound(b, "/api/tasks", Map.of("title", "X", "categoryId", category));
        assertNotFound(b, "/api/events", Map.of("title", "X", "date", day, "allDay", true, "tagIds", List.of(tag)));
        assertNotFound(b, "/api/recurring", Map.of("description", "X", "type", "EXPENSE", "amount", 1, "accountId", account,
                "startDate", day, "recurrence", Map.of("frequency", "MONTHLY")));
        assertThat(putAs(b, "/api/budgets", Map.of("categoryId", category, "month", month, "limitAmount", 1))
                .andReturn().getResponse().getStatus()).isEqualTo(404);

        // vínculo com compra alheia, e importação ou conferência em conta alheia
        String ownEvent = create(b, "/api/events", Map.of("title", "Evento B", "date", day, "allDay", true));
        String ownItem = JsonPath.read(postAs(b, "/api/events/" + ownEvent + "/plan/items", Map.of("description", "Item B", "amount", 1))
                .andReturn().getResponse().getContentAsString(), "$.items[0].id");
        String link = "/api/events/" + ownEvent + "/plan/items/" + ownItem + "/card-purchase";
        assertNotFound(b, link, Map.of("purchaseId", purchase));
        assertNotFound(b, link, Map.of("cardId", card));
        Map<String, Object> line = Map.of("ref", "ref-b", "date", day, "amount", -1, "description", "Extrato B");
        assertNotFound(b, "/api/imports/preview", Map.of("accountId", account, "lines", List.of(line)));
        assertNotFound(b, "/api/imports", Map.of("accountId", account, "entries", List.of(Map.of("line", line, "action", "CREATE"))));
        assertNotFound(b, "/api/imports", Map.of("accountId", own, "entries",
                List.of(Map.of("line", line, "action", "CREATE", "categoryId", category))));

        // dispensar um lembrete com a chave de A não o esconde de A
        String reminderKey = JsonPath.read(body(a, "/api/reminders?ahead=30"), "$.items[0].key");
        postAs(b, "/api/reminders/dismissals", Map.of("keys", List.of(reminderKey)));
        assertThat(body(a, "/api/reminders?ahead=30")).contains(reminderKey);

        // ---------- as listas de B não trazem nada de A, e os dados de A continuam iguais ----------
        Pattern foreign = Pattern.compile(String.join("|", account, category, tag, method, card, purchase, invoice, debt, installment,
                task, event, recurring, transaction, budget, item, reserve, statement, goal, goalEntry));
        for (String url : listUrls(month)) {
            assertThat(foreign.matcher(body(b, url)).find()).as("vazamento em " + url).isFalse();
        }
        assertThat(snapshot(a, account, month)).isEqualTo(before);
    }

    // ---------- apoio ----------

    private static List<String> listUrls(String month) {
        String from = month + "-01";
        String to = LocalDate.parse(from).plusMonths(2).toString();
        return List.of("/api/accounts", "/api/categories", "/api/tags", "/api/payment-methods", "/api/credit-cards", "/api/invoices",
                "/api/debts", "/api/debts/summary", "/api/debts/installments?from=" + from + "&to=" + to, "/api/tasks", "/api/events",
                "/api/recurring", "/api/recurring/occurrences?from=" + from + "&to=" + to, "/api/transactions", "/api/budgets?month=" + month,
                "/api/event-plans", "/api/goals", "/api/imports", "/api/reminders?ahead=30", "/api/calendar?from=" + from + "&to=" + to, "/api/dashboard",
                "/api/reports/obligations", "/api/reports/financial?from=" + from + "&to=" + to);
    }

    private List<String> snapshot(MockHttpSession session, String account, String month) throws Exception {
        List<String> out = new ArrayList<>();
        for (String url : List.of("/api/accounts/" + account, "/api/transactions", "/api/debts", "/api/credit-cards", "/api/invoices",
                "/api/tasks", "/api/events", "/api/recurring", "/api/budgets?month=" + month, "/api/event-plans", "/api/goals", "/api/imports", "/api/categories", "/api/tags")) {
            out.add(body(session, url));
        }
        return out;
    }

    private static Map<String, Object> account(String name) {
        return Map.of("name", name, "type", "CHECKING", "openingBalance", 1000, "openingDate", LocalDate.now(ZONE).minusDays(30).toString());
    }

    private static Map<String, Object> with(Map<String, Object> base, String key, Object value) {
        Map<String, Object> copy = new HashMap<>(base);
        copy.put(key, value);
        return copy;
    }

    private String create(MockHttpSession session, String url, Object body) throws Exception {
        var response = postAs(session, url, body).andReturn().getResponse();
        assertThat(response.getStatus()).as(url + " " + response.getContentAsString()).isIn(200, 201);
        return JsonPath.read(response.getContentAsString(), "$.id");
    }

    private String body(MockHttpSession session, String url) throws Exception {
        var response = getAs(session, url).andReturn().getResponse();
        assertThat(response.getStatus()).as(url + " " + response.getContentAsString()).isEqualTo(200);
        return response.getContentAsString();
    }

    private void assertNotFound(MockHttpSession session, String url, Object body) throws Exception {
        var response = postAs(session, url, body).andReturn().getResponse();
        assertThat(response.getStatus()).as(url + " " + body + " → " + response.getContentAsString()).isEqualTo(404);
    }
}
