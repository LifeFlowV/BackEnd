package br.com.lifeflow.userdata;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.lifeflow.AbstractIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;

class UserDataIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    private final String day = LocalDate.now().toString();

    @Test
    void copiaTrazOsDadosDaPessoaSemSenhaNemDadosAlheios() throws Exception {
        MockHttpSession other = newUserSession();
        fill(other, "alheio");
        MockHttpSession s = newUserSession();
        fill(s, "meu");

        var response = getAs(s, "/api/user-data/export").andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Content-Disposition")).contains("attachment").contains("tempo-e-troco-dados-");
        String body = response.getContentAsString();

        assertThat(body).contains("Conta meu", "Despesa meu", "Compra meu", "Dívida meu", "Tarefa meu", "Evento meu", "Item meu")
                .doesNotContain("alheio").doesNotContain("password").doesNotContain("$2a$");
        assertThat(JsonPath.<List<?>>read(body, "$.data.transaction_tag")).hasSize(1);
        assertThat(JsonPath.<List<?>>read(body, "$.data.card_installment")).hasSize(2);
    }

    @Test
    void excluirApagaTudoEncerraAsSessoesENaoTocaEmOutraPessoa() throws Exception {
        MockHttpSession other = newUserSession();
        fill(other, "alheio");
        String otherBefore = dataOf(other);

        MockHttpSession s = newUserSession();
        fill(s, "meu");
        String email = JsonPath.read(getAs(s, "/api/auth/me").andReturn().getResponse().getContentAsString(), "$.email");
        UUID userId = jdbc.queryForObject("select id from app_user where email = ?", UUID.class, email);

        assertThat(postAs(s, "/api/user-data/delete", Map.of("password", "senhaSegura1")).andReturn().getResponse().getStatus()).isEqualTo(204);

        List<String> tables = jdbc.queryForList("select table_name from information_schema.columns "
                + "where table_schema = 'public' and column_name = 'user_id'", String.class);
        assertThat(tables).hasSizeGreaterThan(20);
        for (String table : tables) {
            assertThat(jdbc.queryForObject("select count(*) from " + table + " where user_id = ?", Integer.class, userId)).as(table).isZero();
        }
        assertThat(jdbc.queryForObject("select count(*) from app_user where id = ?", Integer.class, userId)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from spring_session where principal_name = ?", Integer.class, email)).isZero();
        assertThat(getAs(s, "/api/auth/me").andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(dataOf(other)).isEqualTo(otherBefore);
    }

    @Test
    void senhaErradaNaoExcluiETemLimiteDeTentativas() throws Exception {
        MockHttpSession s = newUserSession();
        for (int i = 0; i < 5; i++) {
            assertThat(postAs(s, "/api/user-data/delete", Map.of("password", "errada123")).andReturn().getResponse().getStatus()).isEqualTo(422);
        }
        assertThat(postAs(s, "/api/user-data/delete", Map.of("password", "senhaSegura1")).andReturn().getResponse().getStatus()).isEqualTo(429);
        assertThat(getAs(s, "/api/auth/me").andReturn().getResponse().getStatus()).isEqualTo(200);
    }

    /** A parte que muda entre duas cópias é só o horário. */
    private String dataOf(MockHttpSession s) throws Exception {
        Object data = JsonPath.read(getAs(s, "/api/user-data/export").andReturn().getResponse().getContentAsString(), "$.data");
        return mapper.writeValueAsString(data);
    }

    /** Um pouco de tudo, incluindo o que tem chave estrangeira restritiva. */
    private void fill(MockHttpSession s, String owner) throws Exception {
        String account = id(s, "/api/accounts", Map.of("name", "Conta " + owner, "type", "CHECKING", "openingBalance", 1000,
                "openingDate", LocalDate.now().minusDays(30).toString()));
        String parent = id(s, "/api/categories", Map.of("name", "Mãe " + owner + UUID.randomUUID(), "type", "EXPENSE"));
        String child = id(s, "/api/categories", Map.of("name", "Filha " + owner, "parentId", parent));
        String tag = id(s, "/api/tags", Map.of("name", "Etiqueta " + owner));
        String method = id(s, "/api/payment-methods", Map.of("name", "Forma " + owner, "kind", "PIX"));
        String tx = id(s, "/api/transactions", Map.of("type", "EXPENSE", "description", "Despesa " + owner, "amount", 10, "competenceDate", day,
                "accountId", account, "categoryId", child, "paymentMethodId", method, "tagIds", List.of(tag), "settled", true));
        ok(postAs(s, "/api/transactions/" + tx + "/reverse", Map.of()));
        String card = id(s, "/api/credit-cards", Map.of("name", "Cartão " + owner, "creditLimit", 5000, "closingDay", 10, "dueDay", 20,
                "paymentAccountId", account));
        id(s, "/api/purchases", Map.of("cardId", card, "description", "Compra " + owner, "totalAmount", 100, "installments", 2,
                "purchaseDate", day, "categoryId", child));
        String invoice = JsonPath.read(getAs(s, "/api/invoices?cardId=" + card).andReturn().getResponse().getContentAsString(), "$[0].id");
        ok(postAs(s, "/api/invoices/" + invoice + "/payments", Map.of("amount", 1)));
        String debt = id(s, "/api/debts", Map.of("name", "Dívida " + owner, "creditor", "C", "originalAmount", 100, "contractDate", day,
                "firstDueDate", day, "installments", 2, "categoryId", child, "paymentMethodId", method));
        String installment = JsonPath.read(getAs(s, "/api/debts/" + debt).andReturn().getResponse().getContentAsString(), "$.installments[0].id");
        ok(postAs(s, "/api/debts/installments/" + installment + "/payments", Map.of("accountId", account, "amount", 5)));
        id(s, "/api/tasks", Map.of("title", "Tarefa " + owner, "date", day, "categoryId", child, "tagIds", List.of(tag),
                "recurrence", Map.of("frequency", "DAILY")));
        String event = id(s, "/api/events", Map.of("title", "Evento " + owner, "date", day, "allDay", true, "categoryId", child, "tagIds", List.of(tag)));
        ok(postAs(s, "/api/events/" + event + "/plan/items", Map.of("description", "Item " + owner, "amount", 30, "categoryId", child)));
        ok(postAs(s, "/api/events/" + event + "/plan/reserves", Map.of("amount", 5)));
        id(s, "/api/recurring", Map.of("description", "Fixa " + owner, "type", "EXPENSE", "amount", 10, "accountId", account, "categoryId", child,
                "startDate", day, "recurrence", Map.of("frequency", "MONTHLY")));
        ok(putAs(s, "/api/budgets", Map.of("categoryId", parent, "month", day.substring(0, 7), "limitAmount", 50)));
        ok(putAs(s, "/api/reminders/settings", Map.of("eventsEnabled", true, "eventDays", 1, "tasksEnabled", true, "taskDays", 0,
                "billsEnabled", true, "billDays", 3)));
    }

    private String id(MockHttpSession s, String url, Object body) throws Exception {
        var response = postAs(s, url, body).andReturn().getResponse();
        assertThat(response.getStatus()).as(url + " " + response.getContentAsString()).isIn(200, 201);
        return JsonPath.read(response.getContentAsString(), "$.id");
    }

    private void ok(org.springframework.test.web.servlet.ResultActions result) throws Exception {
        var response = result.andReturn().getResponse();
        assertThat(response.getStatus()).as(response.getContentAsString()).isBetween(200, 299);
    }
}
