package br.com.lifeflow.category;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DefaultCategoriesTest {

    @Test
    void contemOsNoveGruposDaEspecificacao() {
        assertThat(DefaultCategories.ALL).extracting(DefaultCategories.Group::name)
                .containsExactly("Moradia", "Alimentação", "Transporte", "Saúde", "Educação", "Lazer", "Pessoal", "Tecnologia", "Renda");
    }

    @Test
    void apenasRendaEReceita() {
        DefaultCategories.ALL.forEach(g ->
                assertThat(g.type()).isEqualTo(g.name().equals("Renda") ? CategoryType.INCOME : CategoryType.EXPENSE));
    }

    @Test
    void nomesSaoUnicosDentroDeCadaGrupoMasPodemRepetirEntreGrupos() {
        DefaultCategories.ALL.forEach(g -> {
            Set<String> seen = new HashSet<>();
            g.children().forEach(c -> assertThat(seen.add(c.toLowerCase())).as(g.name() + "/" + c).isTrue());
        });
        // "Manutenção" existe em Moradia e Transporte; "Jogos" em Lazer e Tecnologia (por isso a unicidade é entre irmãos)
        long manutencao = DefaultCategories.ALL.stream().filter(g -> g.children().contains("Manutenção")).count();
        assertThat(manutencao).isEqualTo(2);
    }
}
