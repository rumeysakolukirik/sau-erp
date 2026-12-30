package com.sau.erp.definition.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;

/** KDV oranı. Tablo: vat_rate */
@Entity
@Table(name = "vat_rate")
public class VatRate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, precision = 5, scale = 2)
    private BigDecimal rate;

    @Column(nullable = false, length = 50)
    private String name;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Version
    @Column(nullable = false)
    private Integer version;

    protected VatRate() {
    }

    public VatRate(BigDecimal rate, String name) {
        update(rate, name);
    }

    public final void update(BigDecimal rate, String name) {
        this.rate = rate;
        this.name = name;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Long getId() { return id; }
    public BigDecimal getRate() { return rate; }
    public String getName() { return name; }
    public boolean isActive() { return active; }
    public Integer getVersion() { return version; }
}
