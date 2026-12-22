package br.com.lifeflow.eventplan;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.lifeflow.eventplan.domain.PlanTotals;
import br.com.lifeflow.eventplan.domain.PlanTotals.Line;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlanTotalsTest {

    private static BigDecimal money(String v) {
        return new BigDecimal(v);
    }

    @Test
    void somaApenasOQueContaEDividePorSemana() {
        PlanTotals t = PlanTotals.of(List.of(new Line(money("200.00"), true, money("0"), money("200.00")), new Line(money("300.00"), true, money("0"), money("300.00")),
                new Line(money("90.00"), false, money("0"), money("90.00"))), money("100"), true, 15);

        assertThat(t.estimated()).isEqualByComparingTo("500.00");
        assertThat(t.held()).isEqualByComparingTo("100.00");
        assertThat(t.toReserve()).isEqualByComparingTo("400.00");
        assertThat(t.perWeek()).isEqualByComparingTo("133.34"); // 15 dias = 3 semanas, arredondando para cima
    }

    @Test
    void despesaPagaConsomeAReservaSemContarDuasVezes() {
        PlanTotals t = PlanTotals.of(List.of(new Line(money("200.00"), true, money("130.00"), money("0")), new Line(money("300.00"), true, money("0"), money("300.00"))),
                money("300"), true, 7);

        assertThat(t.paid()).isEqualByComparingTo("130.00");
        assertThat(t.outstanding()).isEqualByComparingTo("300.00");
        assertThat(t.held()).isEqualByComparingTo("170.00");
        assertThat(t.toReserve()).isEqualByComparingTo("130.00");
        assertThat(t.perWeek()).isEqualByComparingTo("130.00");
    }

    @Test
    void pagarMaisQueOReservadoNaoDeixaGuardadoNegativo() {
        PlanTotals t = PlanTotals.of(List.of(new Line(money("400.00"), true, money("400.00"), money("0")), new Line(money("100.00"), true, money("0"), money("100.00"))),
                money("300"), true, 3);

        assertThat(t.held()).isEqualByComparingTo("0.00");
        assertThat(t.toReserve()).isEqualByComparingTo("100.00");
    }

    @Test
    void eventoEncerradoLiberaAReservaENaoPedeMaisDinheiro() {
        PlanTotals t = PlanTotals.of(List.of(new Line(money("500.00"), true, money("0"), money("500.00"))), money("200"), false, 5);

        assertThat(t.reserved()).isEqualByComparingTo("200.00");
        assertThat(t.held()).isEqualByComparingTo("0");
        assertThat(t.toReserve()).isEqualByComparingTo("0");
        assertThat(t.perWeek()).isNull();
    }

    @Test
    void semPrazoNaoSugereValorSemanal() {
        assertThat(PlanTotals.of(List.of(new Line(money("10.00"), true, money("0"), money("10.00"))), BigDecimal.ZERO, true, 0).perWeek()).isNull();
        assertThat(PlanTotals.of(List.of(new Line(money("10.00"), true, money("0"), money("10.00"))), BigDecimal.ZERO, true, -2).perWeek()).isNull();
    }

    @Test
    void parceladoNoCartaoPedeSoOQueAindaNaoSaiuDaConta() {
        PlanTotals t = PlanTotals.of(List.of(new Line(money("280.00"), true, money("100.00"), money("200.00"))), money("150"), true, 7);

        assertThat(t.estimated()).isEqualByComparingTo("280.00");
        assertThat(t.paid()).isEqualByComparingTo("100.00");
        assertThat(t.outstanding()).isEqualByComparingTo("200.00");
        assertThat(t.held()).isEqualByComparingTo("50.00");
        assertThat(t.toReserve()).isEqualByComparingTo("150.00");
    }
}
