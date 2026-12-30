package com.sau.erp.inbox;

import com.sau.erp.invoice.domain.DocumentKind;
import com.sau.erp.invoice.domain.Invoice;
import com.sau.erp.invoice.domain.InvoiceDirection;
import com.sau.erp.invoice.domain.InvoiceLine;
import com.sau.erp.invoice.domain.InvoiceProfile;
import com.sau.erp.invoice.domain.InvoiceType;
import com.sau.erp.invoice.service.InvoiceCalculator;
import com.sau.erp.invoice.ubl.UblInvoiceBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;
import java.util.UUID;

/** Testlerde "tedarikçiden gelen" e-Faturayı uygulamanın kendi UBL üreticisiyle oluşturur. */
public final class UblTestDocuments {

    private UblTestDocuments() {
    }

    public static String incoming(String supplierVkn, String supplierTitle, String invoiceNo, InvoiceProfile profile,
                           String sellerItemCode, String quantity, String unitPrice) {
        Invoice inv = new Invoice(InvoiceDirection.SALES, InvoiceType.SATIS, 1L);
        inv.applyHeader(1L, null, null, LocalDate.now(), LocalDate.now().plusDays(30), "TRY", BigDecimal.ONE, profile, null);
        inv.replaceLines(java.util.List.of(new InvoiceLine(null, "Tedarik kalemi " + sellerItemCode, new BigDecimal(quantity),
                1L, new BigDecimal(unitPrice), null, new BigDecimal("20"), null, null, null, null, null)));
        InvoiceCalculator.calculate(inv);
        inv.approve(DocumentKind.E_INVOICE, profile, 1L, invoiceNo, UUID.randomUUID(), LocalTime.NOON, 1L, 1L);
        return UblInvoiceBuilder.build(inv,
                new UblInvoiceBuilder.Supplier(supplierTitle, supplierVkn, "Sakarya", "Sanayi Sitesi", null, "Sakarya", null),
                new UblInvoiceBuilder.Customer("SAÜ ERP Demo Ticaret A.Ş.", null, null, false, "1111111114", "Sakarya",
                        "Esentepe Kampüsü", "Serdivan", "Sakarya", null),
                Map.of(), null, null)
                // satıcı ürün kodunu ekle (otomatik ürün eşleşmesi için)
                .replace("</cbc:Name></cac:Item>", "</cbc:Name><cac:SellersItemIdentification><cbc:ID>" + sellerItemCode
                        + "</cbc:ID></cac:SellersItemIdentification></cac:Item>");
    }
}
