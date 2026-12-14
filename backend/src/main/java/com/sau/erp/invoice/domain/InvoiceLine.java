package com.sau.erp.invoice.domain;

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

/** Fatura satırı. KDV oranı ve fiyat belge anındaki değerdir (tanım değişse de fatura değişmez). */
@Entity
@Table(name = "invoice_line")
public class InvoiceLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false)
    private Invoice invoice;

    @Column(name = "line_no", nullable = false)
    private Short lineNo;

    @Column(name = "product_id")
    private Long productId;

    @Column(nullable = false, length = 500)
    private String description;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal quantity;

    @Column(name = "unit_id", nullable = false)
    private Long unitId;

    @Column(name = "unit_price", nullable = false, precision = 18, scale = 4)
    private BigDecimal unitPrice;

    @Column(name = "discount_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal discountRate = BigDecimal.ZERO;

    @Column(name = "discount_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "line_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal lineAmount;

    @Column(name = "vat_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal vatRate;

    @Column(name = "vat_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal vatAmount;

    @Column(name = "withholding_code", length = 10)
    private String withholdingCode;

    @Column(name = "withholding_rate", precision = 5, scale = 2)
    private BigDecimal withholdingRate;

    @Column(name = "withholding_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal withholdingAmount = BigDecimal.ZERO;

    @Column(name = "exemption_code", length = 10)
    private String exemptionCode;

    @Column(name = "despatch_line_id")
    private Long despatchLineId;

    @Column(name = "original_line_id")
    private Long originalLineId;

    protected InvoiceLine() {
    }

    public InvoiceLine(Long productId, String description, BigDecimal quantity, Long unitId, BigDecimal unitPrice,
                       BigDecimal discountRate, BigDecimal vatRate, String withholdingCode,
                       BigDecimal withholdingRate, String exemptionCode, Long despatchLineId, Long originalLineId) {
        this.productId = productId;
        this.description = description;
        this.quantity = quantity;
        this.unitId = unitId;
        this.unitPrice = unitPrice;
        this.discountRate = discountRate == null ? BigDecimal.ZERO : discountRate;
        this.vatRate = vatRate;
        this.withholdingCode = withholdingCode;
        this.withholdingRate = withholdingRate;
        this.exemptionCode = exemptionCode;
        this.despatchLineId = despatchLineId;
        this.originalLineId = originalLineId;
    }

    void attachTo(Invoice invoice, short lineNo) {
        this.invoice = invoice;
        this.lineNo = lineNo;
    }

    /** Hesaplanan tutarları yazar (InvoiceCalculator). */
    public void setAmounts(BigDecimal discountAmount, BigDecimal lineAmount, BigDecimal vatAmount,
                           BigDecimal withholdingAmount) {
        this.discountAmount = discountAmount;
        this.lineAmount = lineAmount;
        this.vatAmount = vatAmount;
        this.withholdingAmount = withholdingAmount;
    }

    public Long getId() { return id; }
    public int getLineNo() { return lineNo; }
    public Long getProductId() { return productId; }
    public String getDescription() { return description; }
    public BigDecimal getQuantity() { return quantity; }
    public Long getUnitId() { return unitId; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getDiscountRate() { return discountRate; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public BigDecimal getLineAmount() { return lineAmount; }
    public BigDecimal getVatRate() { return vatRate; }
    public BigDecimal getVatAmount() { return vatAmount; }
    public String getWithholdingCode() { return withholdingCode; }
    public BigDecimal getWithholdingRate() { return withholdingRate; }
    public BigDecimal getWithholdingAmount() { return withholdingAmount; }
    public String getExemptionCode() { return exemptionCode; }
    public Long getDespatchLineId() { return despatchLineId; }
    public Long getOriginalLineId() { return originalLineId; }
}
