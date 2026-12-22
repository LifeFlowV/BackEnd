package br.com.lifeflow.statement;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.lifeflow.statement.domain.StatementMatcher;
import br.com.lifeflow.statement.domain.StatementMatcher.Candidate;
import br.com.lifeflow.statement.domain.StatementMatcher.Kind;
import br.com.lifeflow.statement.domain.StatementMatcher.Row;
import br.com.lifeflow.statement.domain.StatementText;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StatementMatcherTest {

    private static final LocalDate DAY = LocalDate.of(2026, 3, 10);

    private static Row row(int index, int days, String amount, String description) {
        return new Row(index, DAY.plusDays(days), new BigDecimal(amount), description);
    }

    private static Candidate candidate(Kind kind, int days, String amount, String description, boolean sameDayOnly) {
        return new Candidate(kind, UUID.randomUUID(), new BigDecimal(amount), List.of(DAY.plusDays(days)), description,
                DAY.plusDays(days), sameDayOnly);
    }

    @Test
    void umRegistroCasaComUmaLinhaSo() {
        var only = candidate(Kind.REGISTERED, 0, "-5.00", "Café", false);
        var matches = StatementMatcher.match(List.of(row(0, 0, "-5.00", "CAFE"), row(1, 0, "-5.00", "CAFE")), List.of(only));
        assertThat(matches).containsOnlyKeys(0);
    }

    @Test
    void valorESentidoPrecisamBaterEADataTemJanelaPorTipo() {
        var rows = List.of(row(0, 0, "-50.00", "Mercado"));
        assertThat(StatementMatcher.match(rows, List.of(candidate(Kind.REGISTERED, 0, "50.00", "Mercado", false)))).isEmpty();
        assertThat(StatementMatcher.match(rows, List.of(candidate(Kind.REGISTERED, 0, "-50.01", "Mercado", false)))).isEmpty();
        assertThat(StatementMatcher.match(rows, List.of(candidate(Kind.REGISTERED, 4, "-50.00", "Mercado", false)))).isEmpty();
        assertThat(StatementMatcher.match(rows, List.of(candidate(Kind.PLANNED, 10, "-50.00", "Mercado", false)))).hasSize(1);
        assertThat(StatementMatcher.match(rows, List.of(candidate(Kind.PLANNED, 11, "-50.00", "Mercado", false)))).isEmpty();
    }

    @Test
    void lancamentoQueVeioDeOutroExtratoSoCasaNoMesmoDia() {
        var rows = List.of(row(0, 1, "-5.00", "Café"));
        assertThat(StatementMatcher.match(rows, List.of(candidate(Kind.REGISTERED, 0, "-5.00", "Café", true)))).isEmpty();
        assertThat(StatementMatcher.match(List.of(row(0, 0, "-5.00", "Café")),
                List.of(candidate(Kind.REGISTERED, 0, "-5.00", "Café", true)))).hasSize(1);
    }

    @Test
    void descricaoParecidaDecideEntreValoresIguais() {
        var internet = candidate(Kind.PLANNED, 0, "-100.00", "Internet", false);
        var energia = candidate(Kind.PLANNED, 3, "-100.00", "Energia", false);
        var matches = StatementMatcher.match(List.of(row(0, 0, "-100.00", "DEB AUTOMATICO ENERGIA")), List.of(internet, energia));
        assertThat(matches.get(0)).isSameAs(energia);
    }

    @Test
    void normalizaAcentosNumerosEPalavrasGenericas() {
        assertThat(StatementText.normalize("PADARIA São João 12/03 *4411")).isEqualTo("padaria sao joao");
        assertThat(StatementText.similar("Compra cartão Padaria", "Compra cartão Farmácia")).isFalse();
        assertThat(StatementText.similar("Pagamento ALUGUEL", "aluguel março")).isTrue();
    }
}
