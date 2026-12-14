package com.sau.erp.invoice.service;

import com.sau.erp.invoice.domain.Invoice;
import com.sau.erp.invoice.domain.InvoiceLine;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Fatura tutar hesabı (BR-07, FKS-02). Yuvarlama satır bazında, 2 ondalık, HALF_UP:
 * <pre>
 *   brüt      = miktar × birim fiyat
 *   iskonto   = brüt × iskonto oranı / 100
 *   satır     = brüt − iskonto                      (KDV matrahı)
 *   KDV       = satır × KDV oranı / 100
 *   tevkifat  = KDV × tevkifat oranı / 100          (alıcının beyan edeceği kısım)
 *   ödenecek  = Σ satır + Σ KDV − Σ tevkifat
 * </pre>
 */
public final class InvoiceCalculator {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private InvoiceCalculator() {
    }

    public static void calculate(Invoice invoice) {
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        BigDecimal withholding = BigDecimal.ZERO;
        for (InvoiceLine line : invoice.getLines()) {
            BigDecimal lineGross = round(line.getQuantity().multiply(line.getUnitPrice()));
            BigDecimal lineDiscount = round(lineGross.multiply(line.getDiscountRate()).divide(HUNDRED));
            BigDecimal lineNet = lineGross.subtract(lineDiscount);
            BigDecimal lineVat = round(lineNet.multiply(line.getVatRate()).divide(HUNDRED));
            BigDecimal lineWithholding = line.getWithholdingRate() == null ? BigDecimal.ZERO
                    : round(lineVat.multiply(line.getWithholdingRate()).divide(HUNDRED));
            line.setAmounts(lineDiscount, lineNet, lineVat, lineWithholding);

            gross = gross.add(lineGross);
            discount = discount.add(lineDiscount);
            net = net.add(lineNet);
            vat = vat.add(lineVat);
            withholding = withholding.add(lineWithholding);
        }
        invoice.setTotals(gross, discount, net, vat, withholding, net.add(vat).subtract(withholding));
    }

    static BigDecimal round(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
