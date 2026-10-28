package br.com.lifeflow.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.lifeflow.common.money.MoneyRules;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class MoneyRulesTest {

    @Test
    void divisaoExataMantemParcelasIguais() {
        List<BigDecimal> parcelas = MoneyRules.splitEvenly(new BigDecimal("1200.00"), 12);
        assertThat(parcelas).hasSize(12).allMatch(p -> p.compareTo(new BigDecimal("100.00")) == 0);
    }

    @Test
    void restoDeCentavosVaiParaAsPrimeirasParcelas() {
        List<BigDecimal> parcelas = MoneyRules.splitEvenly(new BigDecimal("100.00"), 3);
        assertThat(parcelas).containsExactly(new BigDecimal("33.34"), new BigDecimal("33.33"), new BigDecimal("33.33"));
    }

    @Test
    void somaDasParcelasSempreIgualAoTotal() {
        BigDecimal total = new BigDecimal("0.10");
        BigDecimal soma = MoneyRules.splitEvenly(total, 3).stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(soma).isEqualByComparingTo(total);
    }

    @Test
    void arredondaMeioParaCima() {
        assertThat(MoneyRules.round(new BigDecimal("2.345"))).isEqualByComparingTo("2.35");
    }

    @Test
    void rejeitaValoresInvalidos() {
        assertThatThrownBy(() -> MoneyRules.splitEvenly(BigDecimal.ZERO, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MoneyRules.splitEvenly(new BigDecimal("10"), 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
