package br.com.lifeflow.account;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class AccountIntegrationTest extends AbstractIntegrationTest {

    private static Map<String, Object> conta(String nome, Object saldo) {
        Map<String, Object> m = new HashMap<>();
        m.put("name", nome);
        m.put("type", "CHECKING");
        m.put("institution", "Banco X");
        m.put("openingBalance", saldo);
        m.put("openingDate", "2026-01-01");
        return m;
    }

    @Test
    void criaContaEMantemOSaldoInicialComDuasCasas() throws Exception {
        MockHttpSession s = newUserSession();
        postAs(s, "/api/accounts", conta("Conta principal", "1234.5")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.openingBalance").value(1234.50))
                .andExpect(jsonPath("$.archived").value(false));
    }

    @Test
    void aceitaSaldoInicialNegativoMasRejeitaTresCasasDecimais() throws Exception {
        MockHttpSession s = newUserSession();
        postAs(s, "/api/accounts", conta("Cheque especial", "-250.00")).andExpect(status().isCreated());
        postAs(s, "/api/accounts", conta("Invalida", "10.123")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.openingBalance").exists());
    }

    @Test
    void validaCamposObrigatorios() throws Exception {
        MockHttpSession s = newUserSession();
        Map<String, Object> vazio = new HashMap<>();
        vazio.put("name", " ");
        postAs(s, "/api/accounts", vazio).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.type").exists())
                .andExpect(jsonPath("$.errors.openingBalance").exists())
                .andExpect(jsonPath("$.errors.openingDate").exists());
    }

    @Test
    void nomeDuplicadoPorUsuarioRetorna409ComOutroUsuarioPodeRepetir() throws Exception {
        MockHttpSession a = newUserSession();
        MockHttpSession b = newUserSession();
        postAs(a, "/api/accounts", conta("Carteira", "0")).andExpect(status().isCreated());
        postAs(a, "/api/accounts", conta("CARTEIRA", "0")).andExpect(status().isConflict());
        postAs(b, "/api/accounts", conta("Carteira", "0")).andExpect(status().isCreated());
    }

    @Test
    void editaEArquivaSemApagarOHistorico() throws Exception {
        MockHttpSession s = newUserSession();
        String id = idOf(postAs(s, "/api/accounts", conta("Poupança", "100")));
        putAs(s, "/api/accounts/" + id, conta("Poupança Renomeada", "150")).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Poupança Renomeada"));

        postAs(s, "/api/accounts/" + id + "/archive", null).andExpect(jsonPath("$.archived").value(true));
        getAs(s, "/api/accounts").andExpect(jsonPath("$", hasSize(0)));
        getAs(s, "/api/accounts?includeArchived=true").andExpect(jsonPath("$", hasSize(1)));
        getAs(s, "/api/accounts/" + id).andExpect(status().isOk());   // continua consultável

        postAs(s, "/api/accounts/" + id + "/unarchive", null).andExpect(jsonPath("$.archived").value(false));
        getAs(s, "/api/accounts").andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void usuarioNaoAcessaContasDeOutroUsuario() throws Exception {
        MockHttpSession dono = newUserSession();
        MockHttpSession intruso = newUserSession();
        String id = idOf(postAs(dono, "/api/accounts", conta("Privada", "10")));
        getAs(intruso, "/api/accounts/" + id).andExpect(status().isNotFound());
        putAs(intruso, "/api/accounts/" + id, conta("X", "1")).andExpect(status().isNotFound());
        postAs(intruso, "/api/accounts/" + id + "/archive", null).andExpect(status().isNotFound());
        getAs(intruso, "/api/accounts?includeArchived=true").andExpect(jsonPath("$", hasSize(0)));
    }
}
