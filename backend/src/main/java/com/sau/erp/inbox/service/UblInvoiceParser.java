package com.sau.erp.inbox.service;

import com.sau.erp.common.exception.ValidationFailedException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Gelen UBL-TR faturasını okur (FKB-02). Dış kaynaklı XML olduğundan DTD ve dış varlıklar kapalıdır (XXE).
 * Yalnızca kabul sürecinde gereken alanlar okunur; imza doğrulaması entegratör tarafındadır.
 */
public final class UblInvoiceParser {

    static final String CAC = "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2";
    static final String CBC = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";

    public record Parsed(String senderTaxId, String senderTitle, String invoiceNo, UUID ettn, String profile,
                         String invoiceType, LocalDate issueDate, String currencyCode, BigDecimal exchangeRate,
                         BigDecimal taxExclusiveAmount, BigDecimal vatTotal, BigDecimal payableAmount,
                         List<Line> lines) {
    }

    public record Line(String description, String sellerItemCode, BigDecimal quantity, String unitCode,
                       BigDecimal unitPrice, BigDecimal lineAmount, BigDecimal vatRate, BigDecimal vatAmount) {
    }

    private UblInvoiceParser() {
    }

    public static Parsed parse(String xml) {
        Document doc;
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature("http://xml.org/sax/features/external-general-entities", false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw ValidationFailedException.of("xml", "Geçerli bir UBL XML belgesi değil: " + e.getMessage());
        }
        Element root = doc.getDocumentElement();
        if (!"Invoice".equals(root.getLocalName())) {
            throw ValidationFailedException.of("xml", "Kök eleman Invoice olmalıdır");
        }
        try {
            Element supplier = child(child(root, CAC, "AccountingSupplierParty"), CAC, "Party");
            String taxId = text(child(child(supplier, CAC, "PartyIdentification"), CBC, "ID"));
            Element partyName = child(supplier, CAC, "PartyName");
            String title = partyName != null ? text(child(partyName, CBC, "Name")) : personName(child(supplier, CAC, "Person"));

            Element rate = child(root, CAC, "PricingExchangeRate");
            Element totals = child(root, CAC, "LegalMonetaryTotal");
            List<Line> lines = new ArrayList<>();
            for (Element line : children(root, CAC, "InvoiceLine")) {
                Element qty = child(line, CBC, "InvoicedQuantity");
                Element item = child(line, CAC, "Item");
                Element seller = child(item, CAC, "SellersItemIdentification");
                Element subtotal = child(child(line, CAC, "TaxTotal"), CAC, "TaxSubtotal");
                lines.add(new Line(text(child(item, CBC, "Name")),
                        seller == null ? null : text(child(seller, CBC, "ID")),
                        decimal(qty), qty.getAttribute("unitCode"),
                        decimal(child(child(line, CAC, "Price"), CBC, "PriceAmount")),
                        decimal(child(line, CBC, "LineExtensionAmount")),
                        decimal(child(subtotal, CBC, "Percent")),
                        decimal(child(subtotal, CBC, "TaxAmount"))));
            }
            if (lines.isEmpty()) {
                throw ValidationFailedException.of("xml", "Faturada satır (InvoiceLine) yok");
            }
            return new Parsed(taxId, title, text(child(root, CBC, "ID")), UUID.fromString(text(child(root, CBC, "UUID"))),
                    text(child(root, CBC, "ProfileID")), text(child(root, CBC, "InvoiceTypeCode")),
                    LocalDate.parse(text(child(root, CBC, "IssueDate"))), text(child(root, CBC, "DocumentCurrencyCode")),
                    rate == null ? BigDecimal.ONE : decimal(child(rate, CBC, "CalculationRate")),
                    decimal(child(totals, CBC, "TaxExclusiveAmount")),
                    decimal(child(child(root, CAC, "TaxTotal"), CBC, "TaxAmount")),
                    decimal(child(totals, CBC, "PayableAmount")), lines);
        } catch (ValidationFailedException e) {
            throw e;
        } catch (RuntimeException e) {
            throw ValidationFailedException.of("xml", "UBL belgesinde zorunlu alan eksik veya hatalı: " + e.getMessage());
        }
    }

    private static Element child(Element parent, String ns, String name) {
        if (parent == null) {
            throw new IllegalArgumentException("üst eleman yok (" + name + ")");
        }
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e && ns.equals(e.getNamespaceURI()) && name.equals(e.getLocalName())) {
                return e;
            }
        }
        return null;
    }

    private static List<Element> children(Element parent, String ns, String name) {
        List<Element> list = new ArrayList<>();
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            if (nodes.item(i) instanceof Element e && ns.equals(e.getNamespaceURI()) && name.equals(e.getLocalName())) {
                list.add(e);
            }
        }
        return list;
    }

    private static String text(Element e) {
        if (e == null) {
            throw new IllegalArgumentException("eleman bulunamadı");
        }
        return e.getTextContent().trim();
    }

    private static BigDecimal decimal(Element e) {
        return new BigDecimal(text(e));
    }

    private static String personName(Element person) {
        if (person == null) {
            return null;
        }
        Element first = child(person, CBC, "FirstName");
        Element last = child(person, CBC, "FamilyName");
        return ((first == null ? "" : text(first)) + " " + (last == null ? "" : text(last))).trim();
    }
}
