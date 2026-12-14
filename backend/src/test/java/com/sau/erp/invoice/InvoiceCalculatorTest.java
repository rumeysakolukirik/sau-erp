package com.sau.erp.invoice;

import com.sau.erp.invoice.domain.Invoice;
import com.sau.erp.invoice.domain.InvoiceDirection;
import com.sau.erp.invoice.domain.InvoiceLine;
import com.sau.erp.invoice.domain.InvoiceType;
import com.sau.erp.invoice.service.InvoiceCalculator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** BR-07: satır bazında 2 hane yuvarlama, iskonto, KDV, tevkifat. */
class InvoiceCalculatorTest {

    private static InvoiceLine line(String qty, String price, String discount, String vat, String whRate) {
        return new InvoiceLine(null, "x", new BigDecimal(qty), 1L, new BigDecimal(price),
                discount == null ? null : new BigDecimal(discount), new BigDecimal(vat),
                whRate == null ? null : "602", whRate == null ? null : new BigDecimal(whRate), null, null, null);
    }

    @Test
    void iskonto_ve_kdv_satir_bazinda_hesaplanir() {
        Invoice inv = new Invoice(InvoiceDirection.SALES, InvoiceType.SATIS, 1L);
        inv.replaceLines(List.of(
                line("2", "100", "10", "20", null),       // brüt 200, isk 20, net 180, kdv 36
                line("3", "33.3333", null, "10", null)));  // brüt 100.00 (99.9999), kdv 10.00

        InvoiceCalculator.calculate(inv);

        assertThat(inv.getLineExtensionAmount()).isEqualByComparingTo("300.00");
        assertThat(inv.getDiscountTotal()).isEqualByComparingTo("20.00");
        assertThat(inv.getTaxExclusiveAmount()).isEqualByComparingTo("280.00");
        assertThat(inv.getVatTotal()).isEqualByComparingTo("46.00");
        assertThat(inv.getWithholdingTotal()).isEqualByComparingTo("0");
        assertThat(inv.getPayableAmount()).isEqualByComparingTo("326.00");
        assertThat(inv.getLines().get(0).getLineAmount()).isEqualByComparingTo("180.00");
        assertThat(inv.getLines().get(1).getVatAmount()).isEqualByComparingTo("10.00");
    }

    @Test
    void tevkifat_kdvnin_orani_kadar_odenecekten_duser() {
        Invoice inv = new Invoice(InvoiceDirection.SALES, InvoiceType.TEVKIFAT, 1L);
        inv.replaceLines(List.of(line("1", "1000", null, "20", "50")));   // KDV 200, tevkifat 5/10 = 100

        InvoiceCalculator.calculate(inv);

        assertThat(inv.getVatTotal()).isEqualByComparingTo("200.00");
        assertThat(inv.getWithholdingTotal()).isEqualByComparingTo("100.00");
        assertThat(inv.getPayableAmount()).isEqualByComparingTo("1100.00");
    }

    @Test
    void yarim_kurus_yukari_yuvarlanir() {
        Invoice inv = new Invoice(InvoiceDirection.SALES, InvoiceType.SATIS, 1L);
        inv.replaceLines(List.of(line("1", "0.125", null, "20", null)));  // 0.125 → 0.13, KDV 0.026 → 0.03

        InvoiceCalculator.calculate(inv);

        assertThat(inv.getTaxExclusiveAmount()).isEqualByComparingTo("0.13");
        assertThat(inv.getVatTotal()).isEqualByComparingTo("0.03");
        assertThat(inv.getPayableAmount()).isEqualByComparingTo("0.16");
    }
}
