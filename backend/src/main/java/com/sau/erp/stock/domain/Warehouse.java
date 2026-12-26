package com.sau.erp.stock.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Depo. Tablo: warehouse */
@Entity
@Table(name = "warehouse")
public class Warehouse {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 20)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 500)
    private String address;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private WarehouseKind kind = WarehouseKind.CENTRAL;

    @Column(name = "region_id")
    private Long regionId;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    protected Warehouse() {
    }

    public Warehouse(String code, String name, String address) {
        this.code = code;
        this.name = name;
        this.address = address;
    }

    public void update(String code, String name, String address) {
        this.code = code;
        this.name = name;
        this.address = address;
    }

    /** Şube bir bölgeye bağlıdır; merkez deposunun bölgesi olmaz (SUB-01). */
    public void place(WarehouseKind kind, Long regionId) {
        this.kind = kind;
        this.regionId = kind == WarehouseKind.BRANCH ? regionId : null;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getAddress() { return address; }
    public WarehouseKind getKind() { return kind; }
    public Long getRegionId() { return regionId; }
    public boolean isBranch() { return kind == WarehouseKind.BRANCH; }
    public boolean isActive() { return active; }
}
