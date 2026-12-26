package com.sau.erp.definition.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Önerilen kur: rateDate, TCMB'nin bu kuru açıkladığı gün. */
public record ExchangeRateDto(String currencyCode, LocalDate rateDate, BigDecimal rate) {
}
