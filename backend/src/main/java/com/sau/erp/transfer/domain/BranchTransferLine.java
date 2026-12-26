package com.sau.erp.transfer.domain;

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

import java.math.BigDecimal;
import java.time.Instant;

/** Transfer satırı. Elle hazırlanan dağıtımda parti, sevk sırasında tarihi en yakın olandan seçilir. */
@Entity
@Table(name = "branch_transfer_line")
public class BranchTransferLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transfer_id")
    private BranchTransfer transfer;

    @Column(name = "line_no", nullable = false)
    private int lineNo;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "lot_id")
    private Long lotId;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal quantity;

    @Column(name = "received_quantity", precision = 18, scale = 4)
    private BigDecimal receivedQuantity;

    @Enumerated(EnumType.STRING)
    @Column(name = "difference_kind", length = 10)
    private DifferenceKind differenceKind;

    @Column(name = "difference_note", length = 500)
    private String differenceNote;

    @Column(name = "difference_at")
    private Instant differenceAt;

    @Column(name = "difference_by")
    private Long differenceBy;

    protected BranchTransferLine() {
    }

    BranchTransferLine(BranchTransfer transfer, int lineNo, Long productId, Long lotId, BigDecimal quantity) {
        this.transfer = transfer;
        this.lineNo = lineNo;
        this.productId = productId;
        this.lotId = lotId;
        this.quantity = quantity;
    }

    /** Sevk anında kesinleşen parti ve miktar. */
    public void ship(Long lotId, BigDecimal quantity) {
        this.lotId = lotId;
        this.quantity = quantity;
    }

    public void receive(BigDecimal received) {
        this.receivedQuantity = received;
    }

    public void explain(DifferenceKind kind, String note, Long userId) {
        this.differenceKind = kind;
        this.differenceNote = note;
        this.differenceAt = Instant.now();
        this.differenceBy = userId;
    }

    /** Teslim alınmayan miktar; henüz teslim alınmadıysa sıfır. */
    public BigDecimal missing() {
        return receivedQuantity == null ? BigDecimal.ZERO : quantity.subtract(receivedQuantity);
    }

    public boolean hasOpenDifference() {
        return missing().signum() > 0 && differenceKind == null;
    }

    public Long getId() { return id; }
    public int getLineNo() { return lineNo; }
    public Long getProductId() { return productId; }
    public Long getLotId() { return lotId; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getReceivedQuantity() { return receivedQuantity; }
    public DifferenceKind getDifferenceKind() { return differenceKind; }
    public String getDifferenceNote() { return differenceNote; }
}
