package com.sau.erp.definition.dto;

import com.sau.erp.definition.domain.VatRate;

import java.math.BigDecimal;

public record VatRateDto(Long id, BigDecimal rate, String name, boolean active, Integer version) {

    public static VatRateDto from(VatRate v) {
        return new VatRateDto(v.getId(), v.getRate(), v.getName(), v.isActive(), v.getVersion());
    }
}
