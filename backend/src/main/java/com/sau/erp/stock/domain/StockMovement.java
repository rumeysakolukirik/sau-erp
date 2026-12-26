package com.sau.erp.stock.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Stok hareket defteri satırı. Değiştirilemez ve silinmez (BR-09); iptal ters kayıtla yapılır.
 * Miktar işaretlidir ve ürünün ana birimindedir: giriş +, çıkış -.
 */
@Entity
@Immutable
@Table(name = "stock_movement")
public class StockMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;

    @Column(name = "movement_date", nullable = false)
    private LocalDate movementDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "movement_type", nullable = false, length = 15)
    private MovementType movementType;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal quantity;

    @Column(name = "unit_cost", precision = 18, scale = 4)
    private BigDecimal unitCost;

    @Column(name = "despatch_line_id")
    private Long despatchLineId;

    @Column(name = "invoice_line_id")
    private Long invoiceLineId;

    @Column(name = "transfer_group")
    private UUID transferGroup;

    @Column(name = "reversal_of_id")
    private Long reversalOfId;

    @Column(name = "lot_id")
    private Long lotId;

    /** En yakın tarihli parti yerine başkası seçildiyse gerekçesi (SKT-02). */
    @Column(name = "lot_reason", length = 300)
    private String lotReason;

    @Column(length = 500)
    private String description;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "created_by")
    private Long createdBy;

    protected StockMovement() {
    }

    private StockMovement(Long productId, Long warehouseId, LocalDate date, MovementType type, BigDecimal quantity,
                          BigDecimal unitCost, String description, Long createdBy) {
        if (quantity == null || quantity.signum() == 0) {
            throw new IllegalArgumentException("Stok hareket miktarı sıfır olamaz");
        }
        this.productId = productId;
        this.warehouseId = warehouseId;
        this.movementDate = date;
        this.movementType = type;
        this.quantity = quantity;
        this.unitCost = unitCost;
        this.description = description;
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
    }

    public static StockMovement manual(Long productId, Long warehouseId, LocalDate date, MovementType type,
                                       BigDecimal signedQuantity, BigDecimal unitCost, String description, Long userId) {
        return new StockMovement(productId, warehouseId, date, type, signedQuantity, unitCost, description, userId);
    }

    public static StockMovement transfer(Long productId, Long warehouseId, LocalDate date, boolean incoming,
                                         BigDecimal quantity, UUID group, String description, Long userId) {
        StockMovement m = new StockMovement(productId, warehouseId, date,
                incoming ? MovementType.TRANSFER_IN : MovementType.TRANSFER_OUT,
                incoming ? quantity : quantity.negate(), null, description, userId);
        m.transferGroup = group;
        return m;
    }

    public static StockMovement fromDespatch(Long productId, Long warehouseId, LocalDate date, boolean outgoing,
                                             BigDecimal quantity, Long despatchLineId, String description, Long userId) {
        StockMovement m = new StockMovement(productId, warehouseId, date,
                outgoing ? MovementType.SALE : MovementType.PURCHASE,
                outgoing ? quantity.negate() : quantity, null, description, userId);
        m.despatchLineId = despatchLineId;
        return m;
    }

    /** Faturadan doğan hareket (irsaliyesiz satırlar, STK-06). signedQuantity: çıkış -, giriş +. */
    public static StockMovement fromInvoice(Long productId, Long warehouseId, LocalDate date, MovementType type,
                                            BigDecimal signedQuantity, Long invoiceLineId, String description,
                                            Long userId) {
        StockMovement m = new StockMovement(productId, warehouseId, date, type, signedQuantity, null, description, userId);
        m.invoiceLineId = invoiceLineId;
        return m;
    }

    /** Fire hareketi: çıkış, o günkü ortalama maliyetle değerlenir. */
    public static StockMovement waste(Long productId, Long warehouseId, LocalDate date, BigDecimal quantity,
                                      BigDecimal unitCost, String description, Long userId) {
        return new StockMovement(productId, warehouseId, date, MovementType.WASTE, quantity.negate(), unitCost,
                description, userId);
    }

    /** Partiyi yazar; yalnızca kayıttan önce çağrılır. */
    public StockMovement withLot(Long lotId, String lotReason) {
        this.lotId = lotId;
        this.lotReason = lotReason;
        return this;
    }

    /** Bu hareketi tersine çeviren kayıt (iptal). */
    public StockMovement reversal(LocalDate date, String description, Long userId) {
        StockMovement m = new StockMovement(productId, warehouseId, date, MovementType.REVERSAL,
                quantity.negate(), unitCost, description, userId);
        m.reversalOfId = id;
        m.despatchLineId = despatchLineId;
        m.invoiceLineId = invoiceLineId;
        m.lotId = lotId;
        return m;
    }

    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public Long getWarehouseId() { return warehouseId; }
    public LocalDate getMovementDate() { return movementDate; }
    public MovementType getMovementType() { return movementType; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getUnitCost() { return unitCost; }
    public Long getDespatchLineId() { return despatchLineId; }
    public Long getInvoiceLineId() { return invoiceLineId; }
    public UUID getTransferGroup() { return transferGroup; }
    public Long getReversalOfId() { return reversalOfId; }
    public Long getLotId() { return lotId; }
    public String getLotReason() { return lotReason; }
    public String getDescription() { return description; }
    public Instant getCreatedAt() { return createdAt; }
}
