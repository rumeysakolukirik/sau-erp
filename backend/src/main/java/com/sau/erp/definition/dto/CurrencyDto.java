package com.sau.erp.definition.dto;

import com.sau.erp.definition.domain.Currency;

public record CurrencyDto(String code, String name, String symbol) {

    public static CurrencyDto from(Currency c) {
        return new CurrencyDto(c.getCode(), c.getName(), c.getSymbol());
    }
}
