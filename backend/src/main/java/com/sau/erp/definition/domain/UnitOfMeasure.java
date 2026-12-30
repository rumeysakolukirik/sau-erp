package com.sau.erp.definition.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Ölçü birimi (Adet, Kg, Lt ...). Tablo: unit */
@Entity
@Table(name = "unit")
public class UnitOfMeasure {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 10)
    private String code;

    @Column(nullable = false, length = 50)
    private String name;

    @Column(name = "ubl_code", nullable = false, length = 5)
    private String ublCode;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Version
    @Column(nullable = false)
    private Integer version;

    protected UnitOfMeasure() {
    }

    public UnitOfMeasure(String code, String name, String ublCode) {
        update(code, name, ublCode);
    }

    public final void update(String code, String name, String ublCode) {
        this.code = code;
        this.name = name;
        this.ublCode = ublCode;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getUblCode() { return ublCode; }
    public boolean isActive() { return active; }
    public Integer getVersion() { return version; }
}
