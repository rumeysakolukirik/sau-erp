package com.sau.erp.party.dto;

import com.sau.erp.party.domain.AddressType;
import com.sau.erp.party.domain.LegalType;
import com.sau.erp.party.domain.Party;
import com.sau.erp.party.domain.PartyRole;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record PartyDetailDto(
        Long id, String code, PartyRole partyRole, LegalType legalType,
        String title, String firstName, String lastName, String displayName,
        String taxId, String taxOffice, String currencyCode, int paymentTermDays, BigDecimal riskLimit,
        boolean eInvoiceRegistered, String eInvoiceAlias, Instant eInvoiceCheckedAt,
        String email, String phone, String notes, boolean active, Integer version,
        List<Address> addresses, List<Contact> contacts, BalanceDto balance,
        Instant createdAt, Instant updatedAt) {

    public record Address(Long id, AddressType addressType, String addressLine, String district, String city,
                          String postalCode, String countryCode, boolean isDefault) {
    }

    public record Contact(Long id, String fullName, String jobTitle, String phone, String email) {
    }

    /** balance null ise kullanıcı finans bilgisini göremez (BR-28); risk limiti de verilmez. */
    public static PartyDetailDto from(Party p, BalanceDto balance) {
        return new PartyDetailDto(
                p.getId(), p.getCode(), p.getPartyRole(), p.getLegalType(),
                p.getTitle(), p.getFirstName(), p.getLastName(), p.displayName(),
                p.getTaxId(), p.getTaxOffice(), p.getCurrencyCode(), p.getPaymentTermDays(),
                balance == null ? null : p.getRiskLimit(),
                p.isEInvoiceRegistered(), p.getEInvoiceAlias(), p.getEInvoiceCheckedAt(),
                p.getEmail(), p.getPhone(), p.getNotes(), p.isActive(), p.getVersion(),
                p.getAddresses().stream().map(a -> new Address(a.getId(), a.getAddressType(), a.getAddressLine(),
                        a.getDistrict(), a.getCity(), a.getPostalCode(), a.getCountryCode(), a.isDefaultAddress())).toList(),
                p.getContacts().stream().map(c -> new Contact(c.getId(), c.getFullName(), c.getJobTitle(),
                        c.getPhone(), c.getEmail())).toList(),
                balance, p.getCreatedAt(), p.getUpdatedAt());
    }
}
