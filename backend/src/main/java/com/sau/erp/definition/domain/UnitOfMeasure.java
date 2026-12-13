package com.sau.erp.definition.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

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

    protected UnitOfMeasure() {
    }

    public UnitOfMeasure(String code, String name, String ublCode) {
        this.code = code;
        this.name = name;
        this.ublCode = ublCode;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getUblCode() { return ublCode; }
}
