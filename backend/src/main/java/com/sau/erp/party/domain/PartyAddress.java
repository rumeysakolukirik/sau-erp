package com.sau.erp.party.domain;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "party_address")
public class PartyAddress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id", nullable = false)
    private Party party;

    @Enumerated(EnumType.STRING)
    @Column(name = "address_type", nullable = false, length = 10)
    private AddressType addressType;

    @Column(name = "address_line", nullable = false, length = 500)
    private String addressLine;

    @Column(length = 100)
    private String district;

    @Column(nullable = false, length = 100)
    private String city;

    @Column(name = "postal_code", length = 10)
    private String postalCode;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "country_code", nullable = false, length = 2)
    private String countryCode = "TR";

    @Column(name = "is_default", nullable = false)
    private boolean defaultAddress;

    protected PartyAddress() {
    }

    public PartyAddress(AddressType addressType, String addressLine, String district, String city,
                        String postalCode, String countryCode, boolean defaultAddress) {
        this.addressType = addressType;
        this.addressLine = addressLine;
        this.district = district;
        this.city = city;
        this.postalCode = postalCode;
        this.countryCode = countryCode == null ? "TR" : countryCode;
        this.defaultAddress = defaultAddress;
    }

    void attachTo(Party party) {
        this.party = party;
    }

    public Long getId() { return id; }
    public AddressType getAddressType() { return addressType; }
    public String getAddressLine() { return addressLine; }
    public String getDistrict() { return district; }
    public String getCity() { return city; }
    public String getPostalCode() { return postalCode; }
    public String getCountryCode() { return countryCode; }
    public boolean isDefaultAddress() { return defaultAddress; }
}
