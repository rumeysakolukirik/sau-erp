package com.sau.erp.definition.domain;

import com.sau.erp.definition.dto.CompanyRequest;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/**
 * Faturayı düzenleyen şirketin bir bilgi sürümü. Satır hiç güncellenmez: değişiklik yeni satırdır, kesilmiş belge
 * kendi satırına bağlı kalır (TAN-01). Tablo: company
 */
@Entity
@Immutable
@Table(name = "company")
public class Company {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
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

    @Column(name = "web_site", length = 200)
    private String webSite;

    @Column(name = "e_invoice_alias", length = 200)
    private String eInvoiceAlias;

    @Column(name = "trade_registry_no", length = 50)
    private String tradeRegistryNo;

    @Column(name = "mersis_no", length = 16)
    private String mersisNo;

    /** Yerine geçtiği sürüm; benzersizdir, aynı sürümden iki yeni sürüm türemez. */
    @Column(name = "replaces_id")
    private Long replacesId;

    /** Bu sürümün eklendiği an. */
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "created_by")
    private Long createdBy;

    @Version
    @Column(nullable = false)
    private Integer version;

    protected Company() {
    }

    /** Alanları temizlenmiş istekten, verilen sürümün yerine geçen yeni sürüm. */
    public Company(CompanyRequest r, Long replacesId, Long userId) {
        this.title = r.title();
        this.taxId = r.taxId();
        this.taxOffice = r.taxOffice();
        this.address = r.address();
        this.city = r.city();
        this.district = r.district();
        this.phone = r.phone();
        this.email = r.email();
        this.webSite = r.webSite();
        this.eInvoiceAlias = r.eInvoiceAlias();
        this.tradeRegistryNo = r.tradeRegistryNo();
        this.mersisNo = r.mersisNo();
        this.replacesId = replacesId;
        this.updatedAt = Instant.now();
        this.createdBy = userId;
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
    public String getWebSite() { return webSite; }
    public String getEInvoiceAlias() { return eInvoiceAlias; }
    public String getTradeRegistryNo() { return tradeRegistryNo; }
    public String getMersisNo() { return mersisNo; }
    public Instant getUpdatedAt() { return updatedAt; }
}
