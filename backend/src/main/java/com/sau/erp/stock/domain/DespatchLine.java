package com.sau.erp.stock.domain;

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
@Table(name = "despatch_line")
public class DespatchLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "despatch_id", nullable = false)
    private Despatch despatch;

    @Column(name = "line_no", nullable = false)
    private Short lineNo;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal quantity;

    @Column(name = "unit_id", nullable = false)
    private Long unitId;

    @Column(name = "invoiced_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal invoicedQuantity = BigDecimal.ZERO;

    protected DespatchLine() {
    }

    public DespatchLine(Long productId, BigDecimal quantity, Long unitId) {
        this.productId = productId;
        this.quantity = quantity;
        this.unitId = unitId;
    }

    void attachTo(Despatch despatch, short lineNo) {
        this.despatch = despatch;
        this.lineNo = lineNo;
    }

    /** Faturalanan miktarı değiştirir (fatura onayı +, fatura iptali -). İrsaliye miktarını aşamaz. */
    public void addInvoiced(BigDecimal delta) {
        BigDecimal next = invoicedQuantity.add(delta);
        if (next.signum() < 0 || next.compareTo(quantity) > 0) {
            throw new IllegalStateException("Faturalanan miktar irsaliye miktarı dışında: " + next);
        }
        invoicedQuantity = next;
    }

    public BigDecimal remainingQuantity() {
        return quantity.subtract(invoicedQuantity);
    }

    public Despatch getDespatch() { return despatch; }
    public Long getId() { return id; }
    public int getLineNo() { return lineNo; }
    public Long getProductId() { return productId; }
    public BigDecimal getQuantity() { return quantity; }
    public Long getUnitId() { return unitId; }
    public BigDecimal getInvoicedQuantity() { return invoicedQuantity; }
}
