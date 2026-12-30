package com.sau.erp.definition.dto;

import com.sau.erp.definition.domain.Company;

import java.time.Instant;

public record CompanyDto(Long id, String title, String taxId, String taxOffice, String address, String district,
                         String city, String phone, String email, String webSite, String eInvoiceAlias,
                         String tradeRegistryNo, String mersisNo, Instant updatedAt) {

    public static CompanyDto from(Company c) {
        return new CompanyDto(c.getId(), c.getTitle(), c.getTaxId(), c.getTaxOffice(), c.getAddress(), c.getDistrict(),
                c.getCity(), c.getPhone(), c.getEmail(), c.getWebSite(), c.getEInvoiceAlias(), c.getTradeRegistryNo(),
                c.getMersisNo(), c.getUpdatedAt());
    }

    /** Kayıtlı bilgi, istekle aynı biçimde; değişiklik olup olmadığı bununla karşılaştırılır. */
    public CompanyRequest toRequest() {
        return new CompanyRequest(id, title, taxId, taxOffice, address, district, city, phone, email, webSite,
                eInvoiceAlias, tradeRegistryNo, mersisNo);
    }
}
