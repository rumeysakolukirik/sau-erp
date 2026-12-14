package com.sau.erp.finance.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Karşı tarafın mutabakat yanıtı: onay veya itiraz (itirazda kendi bakiyesi). */
public record ReconciliationResponseRequest(@NotNull Boolean confirmed,
                                            @Digits(integer = 16, fraction = 2) BigDecimal counterpartyBalance,
                                            @Size(max = 1000) String note) {
}
