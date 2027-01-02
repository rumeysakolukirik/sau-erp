package com.sau.erp.invoice.ubl;

import com.sau.erp.invoice.domain.Invoice;
import com.sau.erp.invoice.domain.InvoiceLine;
import com.sau.erp.invoice.domain.InvoiceType;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.TreeMap;

/**
 * UBL-TR 1.2 (UBL 2.1) fatura belgesi üretir (FKS-04). Zorunlu alanlar ve KDV/tevkifat toplamları
 * yazılır; imza (mali mühür) ve XSLT görünümü entegratör tarafındadır ve kapsam dışıdır.
 */
public final class UblInvoiceBuilder {

    static final String NS_INVOICE = "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2";
    static final String NS_CAC = "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2";
    static final String NS_CBC = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";
    private static final String KDV_CODE = "0015";

    /** Satıcı (faturayı düzenleyen şirket). */
    public record Supplier(String title, String taxId, String taxOffice, String address, String district,
                           String city, String email) {
    }

    /** Alıcı bilgileri (cari karttan). */
    public record Customer(String name, String firstName, String lastName, boolean individual, String taxId,
                           String taxOffice, String address, String district, String city, String email) {
    }

    /** Satıra ait UBL bilgileri: birim kodu (C62, KGM ...) ve ürün adı. */
    public record LineInfo(String unitCode, String itemName, String sellerItemCode) {
    }

    private UblInvoiceBuilder() {
    }

    public static String build(Invoice inv, Supplier company, Customer customer, Map<Long, LineInfo> lineInfo,
                               String originalInvoiceNo, java.time.LocalDate originalIssueDate) {
        try {
            StringWriter out = new StringWriter();
            XMLStreamWriter w = XMLOutputFactory.newInstance().createXMLStreamWriter(out);
            w.writeStartDocument("UTF-8", "1.0");
            w.setDefaultNamespace(NS_INVOICE);
            w.setPrefix("cac", NS_CAC);
            w.setPrefix("cbc", NS_CBC);
            w.writeStartElement(NS_INVOICE, "Invoice");
            w.writeDefaultNamespace(NS_INVOICE);
            w.writeNamespace("cac", NS_CAC);
            w.writeNamespace("cbc", NS_CBC);

            String cur = inv.getCurrencyCode();
            cbc(w, "UBLVersionID", "2.1");
            cbc(w, "CustomizationID", "TR1.2");
            cbc(w, "ProfileID", inv.getProfile().name());
            cbc(w, "ID", inv.getInvoiceNo());
            cbc(w, "CopyIndicator", "false");
            cbc(w, "UUID", inv.getEttn().toString());
            cbc(w, "IssueDate", inv.getIssueDate().toString());
            if (inv.getIssueTime() != null) {
                cbc(w, "IssueTime", inv.getIssueTime().format(DateTimeFormatter.ofPattern("HH:mm:ss")));
            }
            cbc(w, "InvoiceTypeCode", inv.getInvoiceType().name());
            if (inv.getNotes() != null) {
                cbc(w, "Note", inv.getNotes());
            }
            cbc(w, "DocumentCurrencyCode", cur);
            cbc(w, "LineCountNumeric", String.valueOf(inv.getLines().size()));

            if (inv.getInvoiceType() == InvoiceType.IADE && originalInvoiceNo != null) {
                start(w, NS_CAC, "BillingReference");
                start(w, NS_CAC, "InvoiceDocumentReference");
                cbc(w, "ID", originalInvoiceNo);
                cbc(w, "IssueDate", originalIssueDate.toString());
                cbc(w, "DocumentTypeCode", "IADE");
                w.writeEndElement();
                w.writeEndElement();
            }

            // Satıcı
            start(w, NS_CAC, "AccountingSupplierParty");
            start(w, NS_CAC, "Party");
            partyIdentification(w, company.taxId().length() == 11 ? "TCKN" : "VKN", company.taxId());
            start(w, NS_CAC, "PartyName");
            cbc(w, "Name", company.title());
            w.writeEndElement();
            address(w, company.address(), company.district(), company.city());
            taxScheme(w, company.taxOffice());
            if (company.email() != null) {
                start(w, NS_CAC, "Contact");
                cbc(w, "ElectronicMail", company.email());
                w.writeEndElement();
            }
            w.writeEndElement();
            w.writeEndElement();

            // Alıcı
            start(w, NS_CAC, "AccountingCustomerParty");
            start(w, NS_CAC, "Party");
            partyIdentification(w, customer.individual() ? "TCKN" : "VKN", customer.taxId());
            if (!customer.individual()) {
                start(w, NS_CAC, "PartyName");
                cbc(w, "Name", customer.name());
                w.writeEndElement();
            }
            address(w, customer.address() == null ? "-" : customer.address(), customer.district(),
                    customer.city() == null ? "-" : customer.city());
            if (customer.taxOffice() != null) {
                taxScheme(w, customer.taxOffice());
            }
            if (customer.individual()) {
                start(w, NS_CAC, "Person");
                cbc(w, "FirstName", customer.firstName());
                cbc(w, "FamilyName", customer.lastName());
                w.writeEndElement();
            }
            w.writeEndElement();
            w.writeEndElement();

            if (!"TRY".equals(cur)) {
                start(w, NS_CAC, "PricingExchangeRate");
                cbc(w, "SourceCurrencyCode", cur);
                cbc(w, "TargetCurrencyCode", "TRY");
                cbc(w, "CalculationRate", inv.getExchangeRate().stripTrailingZeros().toPlainString());
                w.writeEndElement();
            }

            // KDV toplamı: oran bazında alt toplamlar
            Map<BigDecimal, BigDecimal[]> byRate = new TreeMap<>();   // oran → {matrah, KDV}
            Map<BigDecimal, String> exemptionByRate = new TreeMap<>(); // %0 için istisna kodu
            for (InvoiceLine l : inv.getLines()) {
                BigDecimal rate = l.getVatRate().stripTrailingZeros();
                BigDecimal[] sums = byRate.computeIfAbsent(rate, r -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
                sums[0] = sums[0].add(l.getLineAmount());
                sums[1] = sums[1].add(l.getVatAmount());
                if (l.getExemptionCode() != null) {
                    exemptionByRate.putIfAbsent(rate, l.getExemptionCode());
                }
            }
            start(w, NS_CAC, "TaxTotal");
            amount(w, "TaxAmount", inv.getVatTotal(), cur);
            for (var e : byRate.entrySet()) {
                start(w, NS_CAC, "TaxSubtotal");
                amount(w, "TaxableAmount", e.getValue()[0], cur);
                amount(w, "TaxAmount", e.getValue()[1], cur);
                cbc(w, "Percent", e.getKey().toPlainString());
                start(w, NS_CAC, "TaxCategory");
                if (e.getKey().signum() == 0 && exemptionByRate.containsKey(e.getKey())) {
                    cbc(w, "TaxExemptionReasonCode", exemptionByRate.get(e.getKey()));
                }
                kdvScheme(w);
                w.writeEndElement();
                w.writeEndElement();
            }
            w.writeEndElement();

            if (inv.getWithholdingTotal().signum() > 0) {
                start(w, NS_CAC, "WithholdingTaxTotal");
                amount(w, "TaxAmount", inv.getWithholdingTotal(), cur);
                for (InvoiceLine l : inv.getLines()) {
                    if (l.getWithholdingAmount().signum() > 0) {
                        start(w, NS_CAC, "TaxSubtotal");
                        amount(w, "TaxableAmount", l.getVatAmount(), cur);
                        amount(w, "TaxAmount", l.getWithholdingAmount(), cur);
                        cbc(w, "Percent", l.getWithholdingRate().stripTrailingZeros().toPlainString());
                        start(w, NS_CAC, "TaxCategory");
                        start(w, NS_CAC, "TaxScheme");
                        cbc(w, "Name", "KDV TEVKİFAT");
                        cbc(w, "TaxTypeCode", l.getWithholdingCode());
                        w.writeEndElement();
                        w.writeEndElement();
                        w.writeEndElement();
                    }
                }
                w.writeEndElement();
            }

            start(w, NS_CAC, "LegalMonetaryTotal");
            amount(w, "LineExtensionAmount", inv.getLineExtensionAmount(), cur);
            amount(w, "TaxExclusiveAmount", inv.getTaxExclusiveAmount(), cur);
            amount(w, "TaxInclusiveAmount", inv.getTaxExclusiveAmount().add(inv.getVatTotal()), cur);
            amount(w, "AllowanceTotalAmount", inv.getDiscountTotal(), cur);
            amount(w, "PayableAmount", inv.getPayableAmount(), cur);
            w.writeEndElement();

            for (InvoiceLine l : inv.getLines()) {
                LineInfo info = l.getId() == null ? null : lineInfo.get(l.getId());
                if (info == null) {
                    info = new LineInfo("C62", l.getDescription(), null);
                }
                start(w, NS_CAC, "InvoiceLine");
                cbc(w, "ID", String.valueOf(l.getLineNo()));
                start(w, NS_CBC, "InvoicedQuantity");
                w.writeAttribute("unitCode", info.unitCode());
                w.writeCharacters(l.getQuantity().stripTrailingZeros().toPlainString());
                w.writeEndElement();
                amount(w, "LineExtensionAmount", l.getLineAmount(), cur);
                if (l.getDiscountAmount().signum() > 0) {
                    start(w, NS_CAC, "AllowanceCharge");
                    cbc(w, "ChargeIndicator", "false");
                    cbc(w, "MultiplierFactorNumeric", l.getDiscountRate().divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString());
                    amount(w, "Amount", l.getDiscountAmount(), cur);
                    amount(w, "BaseAmount", l.getLineAmount().add(l.getDiscountAmount()), cur);
                    w.writeEndElement();
                }
                start(w, NS_CAC, "TaxTotal");
                amount(w, "TaxAmount", l.getVatAmount(), cur);
                start(w, NS_CAC, "TaxSubtotal");
                amount(w, "TaxableAmount", l.getLineAmount(), cur);
                amount(w, "TaxAmount", l.getVatAmount(), cur);
                cbc(w, "Percent", l.getVatRate().stripTrailingZeros().toPlainString());
                start(w, NS_CAC, "TaxCategory");
                if (l.getExemptionCode() != null) {
                    cbc(w, "TaxExemptionReasonCode", l.getExemptionCode());
                }
                kdvScheme(w);
                w.writeEndElement();
                w.writeEndElement();
                w.writeEndElement();
                start(w, NS_CAC, "Item");
                cbc(w, "Name", info.itemName());
                if (info.sellerItemCode() != null) {
                    start(w, NS_CAC, "SellersItemIdentification");
                    cbc(w, "ID", info.sellerItemCode());
                    w.writeEndElement();
                }
                w.writeEndElement();
                start(w, NS_CAC, "Price");
                unitPrice(w, l.getUnitPrice(), cur);
                w.writeEndElement();
                w.writeEndElement();
            }

            w.writeEndElement();
            w.writeEndDocument();
            w.close();
            return out.toString();
        } catch (XMLStreamException e) {
            throw new IllegalStateException("UBL belgesi üretilemedi", e);
        }
    }

    private static void start(XMLStreamWriter w, String ns, String name) throws XMLStreamException {
        w.writeStartElement(ns, name);
    }

    private static void cbc(XMLStreamWriter w, String name, String value) throws XMLStreamException {
        w.writeStartElement(NS_CBC, name);
        w.writeCharacters(value == null ? "" : value);
        w.writeEndElement();
    }

    private static void amount(XMLStreamWriter w, String name, BigDecimal value, String currency) throws XMLStreamException {
        w.writeStartElement(NS_CBC, name);
        w.writeAttribute("currencyID", currency);
        w.writeCharacters(value.setScale(2, RoundingMode.HALF_UP).toPlainString());
        w.writeEndElement();
    }

    /** Birim fiyat 4 haneye kadar tutulur; 2 haneye yuvarlanırsa belgede miktar × fiyat satır tutarını vermez. */
    private static void unitPrice(XMLStreamWriter w, BigDecimal value, String currency) throws XMLStreamException {
        BigDecimal exact = value.stripTrailingZeros();
        w.writeStartElement(NS_CBC, "PriceAmount");
        w.writeAttribute("currencyID", currency);
        w.writeCharacters((exact.scale() < 2 ? exact.setScale(2) : exact).toPlainString());
        w.writeEndElement();
    }

    private static void partyIdentification(XMLStreamWriter w, String scheme, String id) throws XMLStreamException {
        w.writeStartElement(NS_CAC, "PartyIdentification");
        w.writeStartElement(NS_CBC, "ID");
        w.writeAttribute("schemeID", scheme);
        w.writeCharacters(id);
        w.writeEndElement();
        w.writeEndElement();
    }

    private static void address(XMLStreamWriter w, String street, String district, String city) throws XMLStreamException {
        start(w, NS_CAC, "PostalAddress");
        cbc(w, "StreetName", street);
        cbc(w, "CitySubdivisionName", district == null ? city : district);
        cbc(w, "CityName", city);
        start(w, NS_CAC, "Country");
        cbc(w, "Name", "Türkiye");
        w.writeEndElement();
        w.writeEndElement();
    }

    private static void taxScheme(XMLStreamWriter w, String taxOffice) throws XMLStreamException {
        start(w, NS_CAC, "PartyTaxScheme");
        start(w, NS_CAC, "TaxScheme");
        cbc(w, "Name", taxOffice);
        w.writeEndElement();
        w.writeEndElement();
    }

    private static void kdvScheme(XMLStreamWriter w) throws XMLStreamException {
        start(w, NS_CAC, "TaxScheme");
        cbc(w, "Name", "KDV");
        cbc(w, "TaxTypeCode", KDV_CODE);
        w.writeEndElement();
    }
}
