package br.com.lifeflow.budget;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class MonthlyBudgetIntegrationTest extends AbstractIntegrationTest {

    private String categoryId(MockHttpSession session, String name) throws Exception {
        return json(getAs(session, "/api/categories"), "$[?(@.name=='" + name + "')].id")
                .replaceAll("[\\[\\]\"]", "");
    }

    @Test
    void criaOuAtualizaLimiteMensalEIsolaDadosPorUsuario() throws Exception {
        MockHttpSession owner = newUserSession();
        MockHttpSession other = newUserSession();
        String category = categoryId(owner, "Moradia");

        putAs(owner, "/api/budgets", Map.of("categoryId", category, "month", "2026-10", "limitAmount", 1200))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryName").value("Moradia"))
                .andExpect(jsonPath("$.limitAmount").value(1200))
                .andExpect(jsonPath("$.spentAmount").value(0))
                .andExpect(jsonPath("$.status").value("OK"));

        String id = json(getAs(owner, "/api/budgets?month=2026-10"), "$[0].id").replace("\"", "");
        putAs(owner, "/api/budgets", Map.of("categoryId", category, "month", "2026-10", "limitAmount", 1500))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        getAs(owner, "/api/budgets?month=2026-10").andExpect(jsonPath("$", org.hamcrest.Matchers.hasSize(1)))
                .andExpect(jsonPath("$[0].limitAmount").value(1500));
        getAs(other, "/api/budgets?month=2026-10").andExpect(jsonPath("$", org.hamcrest.Matchers.empty()));
        deleteAs(other, "/api/budgets/" + id).andExpect(status().isNotFound());
    }

    @Test
    void rejeitaCategoriaDeReceitaEMesInvalido() throws Exception {
        MockHttpSession session = newUserSession();
        String incomeCategory = categoryId(session, "Renda");
        putAs(session, "/api/budgets", Map.of("categoryId", incomeCategory, "month", "2026-10", "limitAmount", 100))
                .andExpect(status().isUnprocessableContent());
        putAs(session, "/api/budgets", Map.of("categoryId", categoryId(session, "Moradia"), "month", "2026-13", "limitAmount", 100))
                .andExpect(status().isBadRequest());
    }

    @Test
    void somaDespesasDeSubcategoriasEAvisaAoAtingirOitentaPorCento() throws Exception {
        MockHttpSession session = newUserSession();
        String parent = categoryId(session, "Moradia");
        String child = json(getAs(session, "/api/categories"), "$[?(@.name=='Moradia')].children[?(@.name=='Aluguel')].id")
                .replaceAll("[\\[\\]\"]", "");
        String account = idOf(postAs(session, "/api/accounts", Map.of("name", "Conta principal", "type", "CHECKING",
                "openingBalance", "1000.00", "openingDate", "2000-01-01")));
        Map<String, Object> expense = new HashMap<>();
        expense.put("type", "EXPENSE");
        expense.put("description", "Aluguel");
        expense.put("amount", "800.00");
        expense.put("competenceDate", LocalDate.now().withDayOfMonth(1).toString());
        expense.put("accountId", account);
        expense.put("categoryId", child);
        expense.put("settled", true);
        postAs(session, "/api/transactions", expense).andExpect(status().isCreated());

        putAs(session, "/api/budgets", Map.of("categoryId", parent, "month", YearMonth.now().toString(), "limitAmount", 1000))
                .andExpect(status().isOk()).andExpect(jsonPath("$.spentAmount").value(800))
                .andExpect(jsonPath("$.percentageUsed").value(80)).andExpect(jsonPath("$.status").value("WARNING"));
    }
}
