package br.com.lifeflow.card;

import static org.junit.jupiter.api.Assertions.assertEquals;

import br.com.lifeflow.card.domain.InvoiceStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class InvoiceStatusTest {

    private static final LocalDate CLOSING = LocalDate.of(2026, 10, 28);
    private static final LocalDate DUE = LocalDate.of(2026, 11, 10);
    private static BigDecimal v(String s) { return new BigDecimal(s); }

    @Test
    void abertaAteODiaDoFechamento() {
        assertEquals(InvoiceStatus.OPEN, InvoiceStatus.of(v("100"), v("0"), CLOSING, DUE, CLOSING));
    }

    @Test
    void fechadaEntreFechamentoEVencimento() {
        assertEquals(InvoiceStatus.CLOSED, InvoiceStatus.of(v("100"), v("0"), CLOSING, DUE, CLOSING.plusDays(1)));
        assertEquals(InvoiceStatus.CLOSED, InvoiceStatus.of(v("100"), v("40"), CLOSING, DUE, DUE));
    }

    @Test
    void vencidaDepoisDoVencimentoSeNaoQuitada() {
        assertEquals(InvoiceStatus.OVERDUE, InvoiceStatus.of(v("100"), v("40"), CLOSING, DUE, DUE.plusDays(1)));
    }

    @Test
    void quitadaVirapagaEmQualquerMomento() {
        assertEquals(InvoiceStatus.PAID, InvoiceStatus.of(v("100"), v("100"), CLOSING, DUE, CLOSING.minusDays(5)));
        assertEquals(InvoiceStatus.PAID, InvoiceStatus.of(v("100"), v("100"), CLOSING, DUE, DUE.plusDays(30)));
    }
}
