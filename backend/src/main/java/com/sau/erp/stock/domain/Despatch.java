package com.sau.erp.stock.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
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

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** İrsaliye başlığı. Tablo: despatch */
@Entity
@Table(name = "despatch")
public class Despatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "despatch_no", nullable = false, length = 30)
    private String despatchNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private DespatchDirection direction;

    @Column(name = "party_id", nullable = false)
    private Long partyId;

    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;

    @Column(name = "despatch_date", nullable = false)
    private LocalDate despatchDate;

    @Column(name = "shipping_address_id")
    private Long shippingAddressId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private DespatchStatus status = DespatchStatus.DRAFT;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private DespatchPurpose purpose = DespatchPurpose.SALE;

    @Column(length = 500)
    private String description;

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

    @OneToMany(mappedBy = "despatch", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNo ASC")
    private List<DespatchLine> lines = new ArrayList<>();

    protected Despatch() {
    }

    public Despatch(DespatchDirection direction, String despatchNo, Long createdBy) {
        this.direction = direction;
        this.despatchNo = despatchNo;
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
        this.updatedAt = this.createdAt;
        this.updatedBy = createdBy;
    }

    public void applyHeader(Long partyId, Long warehouseId, LocalDate date, Long shippingAddressId,
                            DespatchPurpose purpose, String description) {
        this.partyId = partyId;
        this.warehouseId = warehouseId;
        this.despatchDate = date;
        this.shippingAddressId = shippingAddressId;
        this.purpose = purpose;
        this.description = description;
    }

    public void replaceLines(List<DespatchLine> newLines) {
        lines.clear();
        short no = 1;
        for (DespatchLine line : newLines) {
            line.attachTo(this, no++);
            lines.add(line);
        }
    }

    public void setDespatchNo(String despatchNo) {
        this.despatchNo = despatchNo;
    }

    public void changeStatus(DespatchStatus status, Long userId) {
        this.status = status;
        this.updatedAt = Instant.now();
        this.updatedBy = userId;
    }

    /** Tüm satırlar faturalandıysa INVOICED, değilse APPROVED (yalnızca onaylı/faturalı irsaliyede). */
    public void refreshInvoicedStatus(Long userId) {
        if (status != DespatchStatus.APPROVED && status != DespatchStatus.INVOICED) {
            return;
        }
        boolean all = lines.stream().allMatch(l -> l.remainingQuantity().signum() == 0);
        DespatchStatus next = all ? DespatchStatus.INVOICED : DespatchStatus.APPROVED;
        if (next != status) {
            changeStatus(next, userId);
        }
    }

    public void touch(Long userId) {
        this.updatedAt = Instant.now();
        this.updatedBy = userId;
    }

    public Long getId() { return id; }
    public String getDespatchNo() { return despatchNo; }
    public DespatchDirection getDirection() { return direction; }
    public Long getPartyId() { return partyId; }
    public Long getWarehouseId() { return warehouseId; }
    public LocalDate getDespatchDate() { return despatchDate; }
    public Long getShippingAddressId() { return shippingAddressId; }
    public DespatchStatus getStatus() { return status; }
    public DespatchPurpose getPurpose() { return purpose; }
    public String getDescription() { return description; }
    public Instant getCreatedAt() { return createdAt; }
    public Integer getVersion() { return version; }
    public List<DespatchLine> getLines() { return lines; }
}
