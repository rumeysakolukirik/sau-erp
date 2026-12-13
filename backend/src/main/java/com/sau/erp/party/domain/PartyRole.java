package com.sau.erp.party.domain;

/** Cari türü. BOTH hem müşteri hem tedarikçidir. */
public enum PartyRole {
    CUSTOMER, SUPPLIER, BOTH;

    public boolean isCustomer() {
        return this == CUSTOMER || this == BOTH;
    }

    public boolean isSupplier() {
        return this == SUPPLIER || this == BOTH;
    }
}
