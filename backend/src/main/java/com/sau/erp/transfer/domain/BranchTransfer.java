package com.sau.erp.transfer.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Şubeye giden veya şubeler arasında dolaşan malın belgesi; sevk edilince sevk irsaliyesi numarası alır (BR-33). */
@Entity
@Table(name = "branch_transfer")
public class BranchTransfer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transfer_no", length = 30)
    private String transferNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TransferOrigin origin;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TransferStatus status;

    @Column(name = "from_warehouse_id", nullable = false)
    private Long fromWarehouseId;

    @Column(name = "to_warehouse_id", nullable = false)
    private Long toWarehouseId;

    /** Bu belgenin stok hareketlerini birbirine bağlar (stock_movement.transfer_group). */
    @Column(name = "movement_group", nullable = false)
    private UUID movementGroup = UUID.randomUUID();

    @Column(name = "process_instance_id", length = 36)
    private String processInstanceId;

    @Column(length = 500)
    private String note;

    @Embedded
    private TransferCalculation calculation;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "escalated_at")
    private Instant escalatedAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decided_by")
    private Long decidedBy;

    @Column(name = "reject_reason", length = 500)
    private String rejectReason;

    @Column(name = "vehicle_plate", length = 20)
    private String vehiclePlate;

    /** Sevk irsaliyesini düzenleyen şirketin sevk anındaki bilgi sürümü (TAN-01). */
    @Column(name = "company_id")
    private Long companyId;

    @Column(name = "shipped_at")
    private Instant shippedAt;

    @Column(name = "shipped_by")
    private Long shippedBy;

    @Column(name = "received_at")
    private Instant receivedAt;

    @Column(name = "received_by")
    private Long receivedBy;

    @Version
    private int version;

    @OneToMany(mappedBy = "transfer", cascade = CascadeType.ALL)
    @OrderBy("lineNo")
    private List<BranchTransferLine> lines = new ArrayList<>();

    protected BranchTransfer() {
    }

    private BranchTransfer(TransferOrigin origin, TransferStatus status, Long fromWarehouseId, Long toWarehouseId,
                           Long createdBy) {
        this.origin = origin;
        this.status = status;
        this.fromWarehouseId = fromWarehouseId;
        this.toWarehouseId = toWarehouseId;
        this.createdBy = createdBy;
    }

    public static BranchTransfer proposal(Long from, Long to, TransferCalculation calculation, Long userId) {
        BranchTransfer t = new BranchTransfer(TransferOrigin.PROPOSAL, TransferStatus.PROPOSED, from, to, userId);
        t.calculation = calculation;
        return t;
    }

    public static BranchTransfer distribution(Long from, Long to, String note, Long userId) {
        BranchTransfer t = new BranchTransfer(TransferOrigin.MANUAL, TransferStatus.APPROVED, from, to, userId);
        t.note = note;
        return t;
    }

    public BranchTransferLine addLine(Long productId, Long lotId, BigDecimal quantity) {
        BranchTransferLine line = new BranchTransferLine(this, lines.size() + 1, productId, lotId, quantity);
        lines.add(line);
        return line;
    }

    /** Karar verilmemiş önerinin hesabı yeni satışlarla güncellenir. */
    public void recalculate(BigDecimal quantity, TransferCalculation calculation) {
        lines.get(0).ship(lines.get(0).getLotId(), quantity);
        this.calculation = calculation;
    }

    public void escalate() {
        this.escalatedAt = Instant.now();
    }

    public void approve(Long userId) {
        decide(TransferStatus.APPROVED, userId);
    }

    public void reject(String reason, Long userId) {
        this.rejectReason = reason;
        decide(TransferStatus.REJECTED, userId);
    }

    public void cancel(String reason, Long userId) {
        this.rejectReason = reason;
        decide(TransferStatus.CANCELLED, userId);
    }

    private void decide(TransferStatus status, Long userId) {
        this.status = status;
        this.decidedAt = Instant.now();
        this.decidedBy = userId;
    }

    public void ship(String transferNo, String vehiclePlate, Long companyId, Long userId) {
        this.companyId = companyId;
        this.transferNo = transferNo;
        this.vehiclePlate = vehiclePlate;
        this.status = TransferStatus.SHIPPED;
        this.shippedAt = Instant.now();
        this.shippedBy = userId;
    }

    public void receive(Long userId) {
        this.status = TransferStatus.RECEIVED;
        this.receivedAt = Instant.now();
        this.receivedBy = userId;
    }

    public boolean hasOpenDifference() {
        return lines.stream().anyMatch(BranchTransferLine::hasOpenDifference);
    }

    public void setProcessInstanceId(String processInstanceId) { this.processInstanceId = processInstanceId; }

    public Long getId() { return id; }
    public String getTransferNo() { return transferNo; }
    public TransferOrigin getOrigin() { return origin; }
    public TransferStatus getStatus() { return status; }
    public Long getFromWarehouseId() { return fromWarehouseId; }
    public Long getToWarehouseId() { return toWarehouseId; }
    public UUID getMovementGroup() { return movementGroup; }
    public String getProcessInstanceId() { return processInstanceId; }
    public String getNote() { return note; }
    public TransferCalculation getCalculation() { return calculation; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getEscalatedAt() { return escalatedAt; }
    public String getRejectReason() { return rejectReason; }
    public String getVehiclePlate() { return vehiclePlate; }
    public Long getCompanyId() { return companyId; }
    public Instant getShippedAt() { return shippedAt; }
    public Long getShippedBy() { return shippedBy; }
    public Instant getReceivedAt() { return receivedAt; }
    public List<BranchTransferLine> getLines() { return lines; }
}
