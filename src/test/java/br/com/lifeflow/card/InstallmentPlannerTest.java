package br.com.lifeflow.card;

import static org.junit.jupiter.api.Assertions.*;

import br.com.lifeflow.card.domain.InstallmentPlanner;
import br.com.lifeflow.card.domain.InstallmentPlanner.Slot;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;

class InstallmentPlannerTest {

    private static BigDecimal money(String v) { return new BigDecimal(v); }

    @Test
    void compraNoDiaDeFechamentoEntraNaFaturaDoMes() {
        assertEquals(YearMonth.of(2026, 10), InstallmentPlanner.closingMonthFor(LocalDate.of(2026, 10, 10), 10));
    }

    @Test
    void compraDepoisDoFechamentoEntraNaFaturaSeguinte() {
        assertEquals(YearMonth.of(2026, 11), InstallmentPlanner.closingMonthFor(LocalDate.of(2026, 10, 11), 10));
        assertEquals(YearMonth.of(2027, 1), InstallmentPlanner.closingMonthFor(LocalDate.of(2026, 12, 20), 5));
    }

    @Test
    void vencimentoPosteriorAoFechamentoFicaNoMesmoMes() {
        YearMonth oct = YearMonth.of(2026, 10);
        assertEquals(LocalDate.of(2026, 10, 15), InstallmentPlanner.dueDate(oct, 5, 15));
    }

    @Test
    void vencimentoAnteriorOuIgualAoFechamentoVaiParaOMesSeguinte() {
        YearMonth oct = YearMonth.of(2026, 10);
        assertEquals(LocalDate.of(2026, 11, 5), InstallmentPlanner.dueDate(oct, 25, 5));
        assertEquals(LocalDate.of(2026, 11, 10), InstallmentPlanner.dueDate(oct, 10, 10));
    }

    @Test
    void compraParceladaEmDozeGeraDozeParcelasQueSomamOTotal() {
        List<Slot> slots = InstallmentPlanner.plan(money("1200.00"), 12, LocalDate.of(2026, 10, 3), 10, 20);
        assertEquals(12, slots.size());
        BigDecimal soma = BigDecimal.ZERO;
        for (Slot s : slots) {
            assertEquals(money("100.00"), s.amount());
            soma = soma.add(s.amount());
        }
        assertEquals(money("1200.00"), soma);
        assertEquals(LocalDate.of(2026, 10, 20), slots.get(0).dueDate());
        assertEquals(LocalDate.of(2027, 9, 20), slots.get(11).dueDate());
        assertEquals(1, slots.get(0).number());
        assertEquals(12, slots.get(11).number());
    }

    @Test
    void restoDeCentavosVaiParaAPrimeiraParcela() {
        List<Slot> slots = InstallmentPlanner.plan(money("100.00"), 3, LocalDate.of(2026, 10, 3), 10, 20);
        assertEquals(money("33.34"), slots.get(0).amount());
        assertEquals(money("33.33"), slots.get(1).amount());
        assertEquals(money("33.33"), slots.get(2).amount());
    }

    @Test
    void divisaoDeUmCentavoEmDuasPartesIncluiZeroEExigeValidacaoAntesDePersistir() {
        List<Slot> slots = InstallmentPlanner.plan(money("0.01"), 2, LocalDate.of(2026, 10, 3), 10, 20);
        assertEquals(money("0.01"), slots.get(0).amount());
        assertEquals(money("0.00"), slots.get(1).amount());
        assertEquals(money("0.01"), slots.stream().map(Slot::amount).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    @Test
    void compraMenorQueNumeroDeParcelasEmCentavosAlocaCentavosNoInicio() {
        List<Slot> slots = InstallmentPlanner.plan(money("0.02"), 4, LocalDate.of(2026, 10, 3), 10, 20);
        assertEquals(List.of(money("0.01"), money("0.01"), money("0.00"), money("0.00")),
                slots.stream().map(Slot::amount).toList());
    }

    @Test
    void fechamentoDia31UsaOUltimoDiaDeMesesCurtos() {
        List<Slot> slots = InstallmentPlanner.plan(money("300.00"), 3, LocalDate.of(2026, 1, 20), 31, 10);
        assertEquals(LocalDate.of(2026, 1, 31), slots.get(0).closingDate());
        assertEquals(LocalDate.of(2026, 2, 28), slots.get(1).closingDate());
        assertEquals(LocalDate.of(2026, 3, 31), slots.get(2).closingDate());
        assertEquals(LocalDate.of(2026, 2, 10), slots.get(0).dueDate());
    }

    @Test
    void compraNoUltimoDiaDeFevereiroComFechamento31EntraNaFaturaDeFevereiro() {
        assertEquals(YearMonth.of(2026, 2), InstallmentPlanner.closingMonthFor(LocalDate.of(2026, 2, 28), 31));
    }

    @Test
    void vencimentoDia31UsaOUltimoDiaDoMes() {
        YearMonth nov = YearMonth.of(2026, 11);
        assertEquals(LocalDate.of(2026, 11, 30), InstallmentPlanner.dueDate(nov, 10, 31));
    }

    @Test
    void vencimentoNoDiaDoFechamentoEfetivoEmFevereiroVaiParaMarco() {
        YearMonth feb = YearMonth.of(2026, 2);
        assertEquals(LocalDate.of(2026, 3, 28), InstallmentPlanner.dueDate(feb, 31, 28));
    }

    @Test
    void rejeitaDiasInvalidosEValorZerado() {
        assertThrows(IllegalArgumentException.class, () -> InstallmentPlanner.plan(money("10"), 1, LocalDate.now(), 0, 10));
        assertThrows(IllegalArgumentException.class, () -> InstallmentPlanner.plan(money("10"), 1, LocalDate.now(), 10, 32));
        assertThrows(IllegalArgumentException.class, () -> InstallmentPlanner.plan(BigDecimal.ZERO, 3, LocalDate.now(), 10, 20));
    }
}
