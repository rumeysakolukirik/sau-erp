package com.sau.erp.inbox.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "inbox_document_line")
public class InboxDocumentLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "inbox_document_id", nullable = false)
    private InboxDocument document;

    @Column(name = "line_no", nullable = false)
    private Short lineNo;

    @Column(nullable = false, length = 500)
    private String description;

    @Column(name = "seller_item_code", length = 50)
    private String sellerItemCode;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal quantity;

    @Column(name = "unit_code", length = 5)
    private String unitCode;

    @Column(name = "unit_price", nullable = false, precision = 18, scale = 4)
    private BigDecimal unitPrice;

    @Column(name = "line_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal lineAmount;

    @Column(name = "vat_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal vatRate;

    @Column(name = "vat_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal vatAmount;

    @Column(name = "matched_product_id")
    private Long matchedProductId;

    protected InboxDocumentLine() {
    }

    public InboxDocumentLine(String description, String sellerItemCode, BigDecimal quantity, String unitCode,
                             BigDecimal unitPrice, BigDecimal lineAmount, BigDecimal vatRate, BigDecimal vatAmount) {
        this.description = description;
        this.sellerItemCode = sellerItemCode;
        this.quantity = quantity;
        this.unitCode = unitCode;
        this.unitPrice = unitPrice;
        this.lineAmount = lineAmount;
        this.vatRate = vatRate;
        this.vatAmount = vatAmount;
    }

    void attachTo(InboxDocument document, short lineNo) {
        this.document = document;
        this.lineNo = lineNo;
    }

    public void matchProduct(Long productId) {
        this.matchedProductId = productId;
    }

    public Long getId() { return id; }
    public int getLineNo() { return lineNo; }
    public String getDescription() { return description; }
    public String getSellerItemCode() { return sellerItemCode; }
    public BigDecimal getQuantity() { return quantity; }
    public String getUnitCode() { return unitCode; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getLineAmount() { return lineAmount; }
    public BigDecimal getVatRate() { return vatRate; }
    public BigDecimal getVatAmount() { return vatAmount; }
    public Long getMatchedProductId() { return matchedProductId; }
}
