package com.sau.erp.invoice.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.Immutable;

/** Faturayı düzenleyen şirket (salt okunur; tek satır). Tablo: company */
@Entity
@Immutable
@Table(name = "company")
public class Company {

    @Id
    private Long id;

    @Column(nullable = false, length = 250)
    private String title;

    @Column(name = "tax_id", nullable = false, length = 11)
    private String taxId;

    @Column(name = "tax_office", nullable = false, length = 100)
    private String taxOffice;

    @Column(nullable = false, length = 500)
    private String address;

    @Column(nullable = false, length = 100)
    private String city;

    @Column(length = 100)
    private String district;

    @Column(length = 30)
    private String phone;

    @Column(length = 200)
    private String email;

    @Column(name = "e_invoice_alias", length = 200)
    private String eInvoiceAlias;

    @Version
    @Column(nullable = false)
    private Integer version;

    protected Company() {
    }

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public String getTaxId() { return taxId; }
    public String getTaxOffice() { return taxOffice; }
    public String getAddress() { return address; }
    public String getCity() { return city; }
    public String getDistrict() { return district; }
    public String getPhone() { return phone; }
    public String getEmail() { return email; }
    public String getEInvoiceAlias() { return eInvoiceAlias; }
}
