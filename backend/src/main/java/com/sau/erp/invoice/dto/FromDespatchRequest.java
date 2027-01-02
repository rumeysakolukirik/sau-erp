package com.sau.erp.invoice.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Onaylı satış irsaliyelerinden fatura taslağı (FKS-11). issueDate boşsa bugün. exchangeRate yalnızca dövizli caride
 * kullanılır; boşsa fatura tarihine göre önerilen TCMB kuru alınır.
 */
public record FromDespatchRequest(@NotEmpty List<Long> despatchIds, LocalDate issueDate,
                                  @DecimalMin("0.000001") @Digits(integer = 12, fraction = 6) BigDecimal exchangeRate) {
}
