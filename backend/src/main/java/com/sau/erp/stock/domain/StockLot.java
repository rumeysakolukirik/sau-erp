package com.sau.erp.stock.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;

/** Ürün partisi: aynı üretimden gelen, aynı tarihli mal (SKT-01). Miktarı stok hareketlerinden bulunur. */
@Entity
@Table(name = "stock_lot")
public class StockLot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "lot_no", nullable = false, length = 50)
    private String lotNo;

    @Column(name = "expiry_date", nullable = false)
    private LocalDate expiryDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "expiry_kind", nullable = false, length = 4)
    private ExpiryKind expiryKind;

    @Column(name = "sale_allowed_at")
    private Instant saleAllowedAt;

    @Column(name = "sale_allowed_by")
    private Long saleAllowedBy;

    @Column(name = "sale_note", length = 500)
    private String saleNote;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected StockLot() {
    }

    public StockLot(Long productId, String lotNo, LocalDate expiryDate, ExpiryKind expiryKind) {
        this.productId = productId;
        this.lotNo = lotNo;
        this.expiryDate = expiryDate;
        this.expiryKind = expiryKind;
    }

    /** Tarih günü dahil satılabilir. Sonrasında STT satılamaz, TETT yetkili kararıyla satılır (BR-29). */
    public boolean sellableOn(LocalDate day) {
        return !expiryDate.isBefore(day) || saleAllowedAt != null;
    }

    public void allowSale(String note, Long userId) {
        this.saleNote = note;
        this.saleAllowedBy = userId;
        this.saleAllowedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public String getLotNo() { return lotNo; }
    public LocalDate getExpiryDate() { return expiryDate; }
    public ExpiryKind getExpiryKind() { return expiryKind; }
    public Instant getSaleAllowedAt() { return saleAllowedAt; }
    public String getSaleNote() { return saleNote; }
}
