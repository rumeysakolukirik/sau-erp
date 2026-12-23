package com.sau.erp.stock.domain;

import com.sau.erp.definition.domain.UnitOfMeasure;
import com.sau.erp.definition.domain.VatRate;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;

/** Ürün / hizmet kartı. Tablo: product */
@Entity
@Table(name = "product")
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Column(nullable = false, length = 250)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "product_type", nullable = false, length = 10)
    private ProductType productType;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "unit_id", nullable = false)
    private UnitOfMeasure unit;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vat_rate_id", nullable = false)
    private VatRate vatRate;

    @Column(length = 50)
    private String barcode;

    @Column(name = "purchase_price", precision = 18, scale = 4)
    private BigDecimal purchasePrice;

    @Column(name = "sales_price", precision = 18, scale = 4)
    private BigDecimal salesPrice;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode = "TRY";

    @Column(name = "track_stock", nullable = false)
    private boolean trackStock = true;

    @Column(name = "min_stock", precision = 18, scale = 4)
    private BigDecimal minStock;

    /** Doluysa ürün parti ve tarihle izlenir (SKT-01). */
    @Enumerated(EnumType.STRING)
    @Column(name = "expiry_kind", length = 4)
    private ExpiryKind expiryKind;

    /** Bu ürüne özel uyarı süresi; boşsa expiry.warnDays parametresi geçerlidir. */
    @Column(name = "expiry_warn_days")
    private Integer expiryWarnDays;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Version
    @Column(nullable = false)
    private Integer version;

    protected Product() {
    }

    public Product(String code, Long createdBy) {
        this.code = code;
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
        this.updatedAt = this.createdAt;
        this.updatedBy = createdBy;
    }

    public void apply(String code, String name, ProductType type, UnitOfMeasure unit, VatRate vatRate,
                      String barcode, BigDecimal purchasePrice, BigDecimal salesPrice, String currencyCode,
                      boolean trackStock, BigDecimal minStock, ExpiryKind expiryKind, Integer expiryWarnDays) {
        this.code = code;
        this.name = name;
        this.productType = type;
        this.unit = unit;
        this.vatRate = vatRate;
        this.barcode = barcode;
        this.purchasePrice = purchasePrice;
        this.salesPrice = salesPrice;
        this.currencyCode = currencyCode;
        // Hizmetler stok takip edilmez (STK-04, veritabanında da CHECK kısıtı var)
        this.trackStock = type == ProductType.GOODS && trackStock;
        this.minStock = this.trackStock ? minStock : null;
        this.expiryKind = this.trackStock ? expiryKind : null;
        this.expiryWarnDays = this.expiryKind == null ? null : expiryWarnDays;
    }

    /** Bu ürün stok hareketi üretir mi? */
    public boolean movesStock() {
        return productType == ProductType.GOODS && trackStock;
    }

    /** Hareketleri parti numarası ve tarihle mi tutulur? */
    public boolean tracksExpiry() {
        return expiryKind != null;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public void touch(Long userId) {
        this.updatedAt = Instant.now();
        this.updatedBy = userId;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public ProductType getProductType() { return productType; }
    public UnitOfMeasure getUnit() { return unit; }
    public VatRate getVatRate() { return vatRate; }
    public String getBarcode() { return barcode; }
    public BigDecimal getPurchasePrice() { return purchasePrice; }
    public BigDecimal getSalesPrice() { return salesPrice; }
    public String getCurrencyCode() { return currencyCode; }
    public boolean isTrackStock() { return trackStock; }
    public BigDecimal getMinStock() { return minStock; }
    public ExpiryKind getExpiryKind() { return expiryKind; }
    public Integer getExpiryWarnDays() { return expiryWarnDays; }
    public boolean isActive() { return active; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Integer getVersion() { return version; }
}
