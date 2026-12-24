package br.com.lifeflow.category;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class CategoryIntegrationTest extends AbstractIntegrationTest {

    private String moradiaId(MockHttpSession s) throws Exception {
        return json(getAs(s, "/api/categories"), "$[?(@.name=='Moradia')].id").replaceAll("[\\[\\]\"]", "");
    }

    @Test
    void novoUsuarioRecebeAsCategoriasPadraoComSubcategorias() throws Exception {
        MockHttpSession s = newUserSession();
        getAs(s, "/api/categories").andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(9)))
                .andExpect(jsonPath("$[?(@.name=='Moradia')].children[*].name", hasItem("Aluguel")))
                .andExpect(jsonPath("$[?(@.name=='Renda')].type", contains("INCOME")));
    }

    @Test
    void subcategoriaHerdaOTipoDoPaiEIgnoraOTipoEnviado() throws Exception {
        MockHttpSession s = newUserSession();
        postAs(s, "/api/categories", Map.of("name", "Pet", "parentId", moradiaId(s), "type", "INCOME"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("EXPENSE"));
    }

    @Test
    void naoPermiteTerceiroNivel() throws Exception {
        MockHttpSession s = newUserSession();
        String filha = idOf(postAs(s, "/api/categories", Map.of("name", "Pet", "parentId", moradiaId(s))));
        postAs(s, "/api/categories", Map.of("name", "Ração", "parentId", filha))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors.parentId").exists());
    }

    @Test
    void nomeDuplicadoEntreIrmaosRetorna409MasMesmoNomeEmOutroPaiEPermitido() throws Exception {
        MockHttpSession s = newUserSession();
        postAs(s, "/api/categories", Map.of("name", "aluguel", "parentId", moradiaId(s)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.errors.name").exists());
        postAs(s, "/api/categories", Map.of("name", "Aluguel", "type", "EXPENSE"))   // nível raiz: nome livre
                .andExpect(status().isCreated());
    }

    @Test
    void categoriaPrincipalSemTipoRetorna422() throws Exception {
        MockHttpSession s = newUserSession();
        postAs(s, "/api/categories", Map.of("name", "Sem tipo")).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors.type").exists());
    }

    @Test
    void desativarPaiDesativaFilhasERespeitaOFiltroDeInativas() throws Exception {
        MockHttpSession s = newUserSession();
        String id = moradiaId(s);
        postAs(s, "/api/categories/" + id + "/deactivate", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.children[*].active", everyItem(is(false))));
        getAs(s, "/api/categories").andExpect(jsonPath("$", hasSize(8)));
        getAs(s, "/api/categories?includeInactive=true").andExpect(jsonPath("$", hasSize(9)));
    }

    @Test
    void naoExcluiCategoriaComSubcategoriasMasExcluiAFolha() throws Exception {
        MockHttpSession s = newUserSession();
        deleteAs(s, "/api/categories/" + moradiaId(s)).andExpect(status().isUnprocessableContent());
        String folha = idOf(postAs(s, "/api/categories", Map.of("name", "Pet", "parentId", moradiaId(s))));
        deleteAs(s, "/api/categories/" + folha).andExpect(status().isNoContent());
        getAs(s, "/api/categories/" + folha).andExpect(status().isNotFound());
    }

    @Test
    void restaurarPadroesEIdempotenteERecriaOQueFoiExcluido() throws Exception {
        MockHttpSession s = newUserSession();
        postAs(s, "/api/categories/defaults", null).andExpect(jsonPath("$.created").value(0));
        String aluguel = json(getAs(s, "/api/categories"), "$[?(@.name=='Moradia')].children[?(@.name=='Aluguel')].id")
                .replaceAll("[\\[\\]\"]", "");
        deleteAs(s, "/api/categories/" + aluguel).andExpect(status().isNoContent());
        postAs(s, "/api/categories/defaults", null).andExpect(jsonPath("$.created").value(1));
    }

    @Test
    void usuarioNaoAcessaCategoriasDeOutroUsuario() throws Exception {
        MockHttpSession dono = newUserSession();
        MockHttpSession intruso = newUserSession();
        String id = moradiaId(dono);
        getAs(intruso, "/api/categories/" + id).andExpect(status().isNotFound());
        putAs(intruso, "/api/categories/" + id, Map.of("name", "Invadida")).andExpect(status().isNotFound());
        deleteAs(intruso, "/api/categories/" + id).andExpect(status().isNotFound());
        postAs(intruso, "/api/categories", Map.of("name", "Filha", "parentId", id)).andExpect(status().isNotFound());
        getAs(dono, "/api/categories/" + id).andExpect(jsonPath("$.name").value("Moradia"));
    }

    @Test
    void semSessaoRetorna401() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/categories"))
                .andExpect(status().isUnauthorized());
    }
}
