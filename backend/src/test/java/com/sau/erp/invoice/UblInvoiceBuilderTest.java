package com.sau.erp.invoice;

import com.sau.erp.invoice.domain.DocumentKind;
import com.sau.erp.invoice.domain.Invoice;
import com.sau.erp.invoice.domain.InvoiceDirection;
import com.sau.erp.invoice.domain.InvoiceLine;
import com.sau.erp.invoice.domain.InvoiceProfile;
import com.sau.erp.invoice.domain.InvoiceType;
import com.sau.erp.invoice.service.InvoiceCalculator;
import com.sau.erp.invoice.ubl.UblInvoiceBuilder;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

import javax.xml.XMLConstants;
import javax.xml.namespace.NamespaceContext;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathFactory;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class UblInvoiceBuilderTest {

    @Test
    void zorunlu_ubl_tr_alanlari_ve_tutarlar_yazilir() throws Exception {
        Invoice inv = new Invoice(InvoiceDirection.SALES, InvoiceType.SATIS, 1L);
        inv.applyHeader(5L, null, 1L, LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 31), "TRY", BigDecimal.ONE,
                null, "Teşekkürler & iyi çalışmalar <3");
        inv.replaceLines(List.of(
                new InvoiceLine(7L, "M6 vida", new BigDecimal("2"), 1L, new BigDecimal("100"), new BigDecimal("10"),
                        new BigDecimal("20"), null, null, null, null, null),
                new InvoiceLine(null, "İhracat danışmanlığı", new BigDecimal("400"), 1L, new BigDecimal("0.1250"), null,
                        new BigDecimal("0"), null, null, "351", null, null)));
        InvoiceCalculator.calculate(inv);
        UUID ettn = UUID.randomUUID();
        inv.approve(DocumentKind.E_INVOICE, InvoiceProfile.TEMELFATURA, 1L, "ERP2027000000001", ettn,
                LocalTime.of(10, 30), 1L, 1L);

        String xml = UblInvoiceBuilder.build(inv,
                new UblInvoiceBuilder.Supplier("SAÜ ERP A.Ş.", "1111111114", "Sakarya", "Esentepe", "Serdivan", "Sakarya", null),
                new UblInvoiceBuilder.Customer("Örnek Ltd.", null, null, false, "1234567890", "Adapazarı", "Çark Cd.",
                        null, "Sakarya", null),
                Map.of(), null, null);

        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        Document doc = factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        XPath x = XPathFactory.newInstance().newXPath();
        x.setNamespaceContext(new NamespaceContext() {
            @Override
            public String getNamespaceURI(String prefix) {
                return switch (prefix) {
                    case "inv" -> "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2";
                    case "cac" -> "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2";
                    case "cbc" -> "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";
                    default -> XMLConstants.NULL_NS_URI;
                };
            }

            @Override
            public String getPrefix(String namespaceURI) {
                return null;
            }

            @Override
            public Iterator<String> getPrefixes(String namespaceURI) {
                return null;
            }
        });

        assertThat(x.evaluate("/inv:Invoice/cbc:ProfileID", doc)).isEqualTo("TEMELFATURA");
        assertThat(x.evaluate("/inv:Invoice/cbc:ID", doc)).isEqualTo("ERP2027000000001");
        assertThat(x.evaluate("/inv:Invoice/cbc:UUID", doc)).isEqualTo(ettn.toString());
        assertThat(x.evaluate("/inv:Invoice/cbc:InvoiceTypeCode", doc)).isEqualTo("SATIS");
        assertThat(x.evaluate("/inv:Invoice/cbc:Note", doc)).isEqualTo("Teşekkürler & iyi çalışmalar <3");
        assertThat(x.evaluate("/inv:Invoice/cac:AccountingCustomerParty/cac:Party/cac:PartyIdentification/cbc:ID/@schemeID", doc)).isEqualTo("VKN");
        assertThat(x.evaluate("/inv:Invoice/cac:AccountingCustomerParty/cac:Party/cac:PartyIdentification/cbc:ID", doc)).isEqualTo("1234567890");
        assertThat(x.evaluate("/inv:Invoice/cac:LegalMonetaryTotal/cbc:PayableAmount", doc)).isEqualTo("266.00");
        assertThat(x.evaluate("/inv:Invoice/cac:LegalMonetaryTotal/cbc:PayableAmount/@currencyID", doc)).isEqualTo("TRY");
        assertThat(x.evaluate("/inv:Invoice/cac:LegalMonetaryTotal/cbc:AllowanceTotalAmount", doc)).isEqualTo("20.00");
        assertThat(x.evaluate("count(/inv:Invoice/cac:TaxTotal/cac:TaxSubtotal)", doc)).isEqualTo("2");
        assertThat(x.evaluate("/inv:Invoice/cac:TaxTotal/cac:TaxSubtotal[cbc:Percent='0']/cac:TaxCategory/cbc:TaxExemptionReasonCode", doc)).isEqualTo("351");
        assertThat(x.evaluate("/inv:Invoice/cac:InvoiceLine[1]/cbc:InvoicedQuantity/@unitCode", doc)).isEqualTo("C62");
        assertThat(x.evaluate("/inv:Invoice/cac:InvoiceLine[1]/cac:AllowanceCharge/cbc:Amount", doc)).isEqualTo("20.00");
        assertThat(x.evaluate("/inv:Invoice/cbc:LineCountNumeric", doc)).isEqualTo("2");
        // Birim fiyat yuvarlanmaz: 400 × 0,125 = 50 (0,13 yazılsaydı 52 ederdi)
        assertThat(x.evaluate("/inv:Invoice/cac:InvoiceLine[1]/cac:Price/cbc:PriceAmount", doc)).isEqualTo("100.00");
        assertThat(x.evaluate("/inv:Invoice/cac:InvoiceLine[2]/cac:Price/cbc:PriceAmount", doc)).isEqualTo("0.125");
    }
}
