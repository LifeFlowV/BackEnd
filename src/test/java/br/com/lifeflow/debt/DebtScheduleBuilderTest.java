package br.com.lifeflow.debt;

import static org.junit.jupiter.api.Assertions.*;

import br.com.lifeflow.debt.domain.DebtScheduleBuilder;
import br.com.lifeflow.debt.domain.DebtScheduleBuilder.Line;
import br.com.lifeflow.debt.domain.InstallmentStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class DebtScheduleBuilderTest {

    private static BigDecimal money(String v) { return new BigDecimal(v); }

    @Test
    void semJurosDivideOPrincipalEMantemOVencimentoNoMesmoDia() {
        List<Line> lines = DebtScheduleBuilder.build(money("1000.00"), 3, null, LocalDate.of(2026, 1, 31));
        assertEquals(money("333.34"), lines.get(0).principal());
        assertEquals(money("333.33"), lines.get(2).principal());
        assertEquals(money("0.00"), lines.get(0).interest());
        assertEquals(LocalDate.of(2026, 1, 31), lines.get(0).dueDate());
        assertEquals(LocalDate.of(2026, 2, 28), lines.get(1).dueDate());
        assertEquals(LocalDate.of(2026, 3, 31), lines.get(2).dueDate());
    }

    @Test
    void tabelaPriceMantemPrincipalIgualAoValorOriginal() {
        List<Line> lines = DebtScheduleBuilder.build(money("1000.00"), 12, money("2"), LocalDate.of(2026, 11, 10));
        assertEquals(12, lines.size());
        BigDecimal principal = BigDecimal.ZERO;
        for (Line l : lines) principal = principal.add(l.principal());
        assertEquals(money("1000.00"), principal);
        assertEquals(money("20.00"), lines.get(0).interest());
    }

    @Test
    void tabelaPriceTemParcelaPraticamenteConstante() {
        List<Line> lines = DebtScheduleBuilder.build(money("1000.00"), 12, money("2"), LocalDate.of(2026, 11, 10));
        BigDecimal esperada = money("94.56");
        for (int i = 0; i < 11; i++) {
            assertTrue(lines.get(i).total().subtract(esperada).abs().compareTo(money("0.02")) <= 0,
                    "parcela " + (i + 1) + " = " + lines.get(i).total());
        }
        assertTrue(lines.get(11).total().subtract(esperada).abs().compareTo(money("0.20")) <= 0, "ultima = " + lines.get(11).total());
    }

    @Test
    void jurosDiminuemAoLongoDoCronograma() {
        List<Line> lines = DebtScheduleBuilder.build(money("5000.00"), 24, money("1.5"), LocalDate.of(2026, 11, 5));
        for (int i = 1; i < lines.size(); i++) {
            assertTrue(lines.get(i).interest().compareTo(lines.get(i - 1).interest()) <= 0);
        }
    }

    @Test
    void taxaZeroTrataComoSemJuros() {
        List<Line> lines = DebtScheduleBuilder.build(money("600.00"), 3, BigDecimal.ZERO, LocalDate.of(2026, 11, 5));
        assertEquals(money("200.00"), lines.get(1).principal());
        assertEquals(money("0.00"), lines.get(1).interest());
    }

    @Test
    void parcelasDeDividaDeUmCentavoNaoSaoMarcadasComoPagasSemPagamento() {
        List<Line> lines = DebtScheduleBuilder.build(money("0.01"), 2, null, LocalDate.of(2026, 11, 5));
        assertEquals(money("0.01"), lines.get(0).principal());
        assertEquals(money("0.00"), lines.get(1).principal());
        assertEquals(InstallmentStatus.OPEN, InstallmentStatus.of(lines.get(1).total(), money("0.00"),
                lines.get(1).dueDate(), lines.get(1).dueDate()));
    }

    @Test
    void rejeitaEntradasInvalidas() {
        assertThrows(IllegalArgumentException.class, () -> DebtScheduleBuilder.build(BigDecimal.ZERO, 3, null, LocalDate.now()));
        assertThrows(IllegalArgumentException.class, () -> DebtScheduleBuilder.build(money("100"), 0, null, LocalDate.now()));
    }

    @Test
    void statusDaParcelaEDerivadoDaDataEDosPagamentos() {
        LocalDate hoje = LocalDate.of(2026, 10, 19);
        BigDecimal total = money("100.00");
        assertEquals(InstallmentStatus.OPEN, InstallmentStatus.of(total, money("0.00"), LocalDate.of(2026, 10, 25), hoje));
        assertEquals(InstallmentStatus.PARTIAL, InstallmentStatus.of(total, money("40.00"), LocalDate.of(2026, 10, 25), hoje));
        assertEquals(InstallmentStatus.OVERDUE, InstallmentStatus.of(total, money("0.00"), LocalDate.of(2026, 10, 18), hoje));
        assertEquals(InstallmentStatus.OVERDUE, InstallmentStatus.of(total, money("40.00"), LocalDate.of(2026, 10, 18), hoje));
        assertEquals(InstallmentStatus.PAID, InstallmentStatus.of(total, money("100.00"), LocalDate.of(2026, 10, 1), hoje));
        assertEquals(InstallmentStatus.OPEN, InstallmentStatus.of(total, money("0.00"), hoje, hoje));
    }
}
