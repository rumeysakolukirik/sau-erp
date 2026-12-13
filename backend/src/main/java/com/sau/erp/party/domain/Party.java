package com.sau.erp.party.domain;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Cari kart (müşteri ve/veya tedarikçi). Tablo: party */
@Entity
@Table(name = "party")
public class Party {

    /** TCKN'si bilinmeyen nihai tüketici için kullanılan değer (BR-01). */
    public static final String FINAL_CONSUMER_TAX_ID = "11111111111";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 30)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(name = "party_role", nullable = false, length = 10)
    private PartyRole partyRole;

    @Enumerated(EnumType.STRING)
    @Column(name = "legal_type", nullable = false, length = 10)
    private LegalType legalType;

    @Column(length = 250)
    private String title;

    @Column(name = "first_name", length = 100)
    private String firstName;

    @Column(name = "last_name", length = 100)
    private String lastName;

    @Column(name = "tax_id", nullable = false, length = 11)
    private String taxId;

    @Column(name = "tax_office", length = 100)
    private String taxOffice;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode = "TRY";

    @Column(name = "payment_term_days", nullable = false)
    private Short paymentTermDays = 0;

    @Column(name = "risk_limit", precision = 18, scale = 2)
    private BigDecimal riskLimit;

    @Column(name = "e_invoice_registered", nullable = false)
    private boolean eInvoiceRegistered;

    @Column(name = "e_invoice_alias", length = 200)
    private String eInvoiceAlias;

    @Column(name = "e_invoice_checked_at")
    private Instant eInvoiceCheckedAt;

    @Column(length = 200)
    private String email;

    @Column(length = 30)
    private String phone;

    @Column(columnDefinition = "text")
    private String notes;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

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

    @OneToMany(mappedBy = "party", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("addressType ASC, id ASC")
    private List<PartyAddress> addresses = new ArrayList<>();

    @OneToMany(mappedBy = "party", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<PartyContact> contacts = new ArrayList<>();

    protected Party() {
    }

    public Party(String code, Long createdBy) {
        this.code = code;
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
        this.updatedAt = this.createdAt;
        this.updatedBy = createdBy;
    }

    /** Görünen ad: tüzel kişide unvan, gerçek kişide ad soyad. */
    public String displayName() {
        return legalType == LegalType.CORPORATE
                ? title
                : ((firstName == null ? "" : firstName) + " " + (lastName == null ? "" : lastName)).trim();
    }

    public void applyIdentity(PartyRole partyRole, LegalType legalType, String title, String firstName,
                              String lastName, String taxId, String taxOffice) {
        this.partyRole = partyRole;
        this.legalType = legalType;
        this.title = legalType == LegalType.CORPORATE ? title : null;
        this.firstName = legalType == LegalType.INDIVIDUAL ? firstName : null;
        this.lastName = legalType == LegalType.INDIVIDUAL ? lastName : null;
        if (!taxId.equals(this.taxId)) {
            // Vergi no değişince e-Fatura mükellefiyeti yeniden sorgulanmalı
            this.eInvoiceRegistered = false;
            this.eInvoiceAlias = null;
            this.eInvoiceCheckedAt = null;
        }
        this.taxId = taxId;
        this.taxOffice = taxOffice;
    }

    public void applyCommercial(String currencyCode, int paymentTermDays, BigDecimal riskLimit) {
        this.currencyCode = currencyCode;
        this.paymentTermDays = (short) paymentTermDays;
        this.riskLimit = riskLimit;
    }

    public void applyContactInfo(String email, String phone, String notes) {
        this.email = email;
        this.phone = phone;
        this.notes = notes;
    }

    public void replaceAddresses(List<PartyAddress> newAddresses) {
        addresses.clear();
        newAddresses.forEach(a -> {
            a.attachTo(this);
            addresses.add(a);
        });
    }

    public void replaceContacts(List<PartyContact> newContacts) {
        contacts.clear();
        newContacts.forEach(c -> {
            c.attachTo(this);
            contacts.add(c);
        });
    }

    public void clearChildren() {
        addresses.clear();
        contacts.clear();
    }

    public void recordEInvoiceStatus(boolean registered, String alias, Instant checkedAt) {
        this.eInvoiceRegistered = registered;
        this.eInvoiceAlias = registered ? alias : null;
        this.eInvoiceCheckedAt = checkedAt;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public void touch(Long userId) {
        this.updatedAt = Instant.now();
        this.updatedBy = userId;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public PartyRole getPartyRole() { return partyRole; }
    public LegalType getLegalType() { return legalType; }
    public String getTitle() { return title; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public String getTaxId() { return taxId; }
    public String getTaxOffice() { return taxOffice; }
    public String getCurrencyCode() { return currencyCode; }
    public int getPaymentTermDays() { return paymentTermDays == null ? 0 : paymentTermDays; }
    public BigDecimal getRiskLimit() { return riskLimit; }
    public boolean isEInvoiceRegistered() { return eInvoiceRegistered; }
    public String getEInvoiceAlias() { return eInvoiceAlias; }
    public Instant getEInvoiceCheckedAt() { return eInvoiceCheckedAt; }
    public String getEmail() { return email; }
    public String getPhone() { return phone; }
    public String getNotes() { return notes; }
    public boolean isActive() { return active; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Integer getVersion() { return version; }
    public List<PartyAddress> getAddresses() { return addresses; }
    public List<PartyContact> getContacts() { return contacts; }
}
