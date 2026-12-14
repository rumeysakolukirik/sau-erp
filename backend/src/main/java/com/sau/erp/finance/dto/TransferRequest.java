package com.sau.erp.finance.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Virman: aynı para birimindeki iki kasa/banka hesabı arasında (FIN-08). */
public record TransferRequest(@NotNull Long fromAccountId, @NotNull Long toAccountId, @NotNull LocalDate movementDate,
                              @NotNull @DecimalMin("0.01") @Digits(integer = 16, fraction = 2) BigDecimal amount,
                              @Size(max = 500) String description) {
}
