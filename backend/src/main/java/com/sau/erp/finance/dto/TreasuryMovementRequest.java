package com.sau.erp.finance.dto;

import com.sau.erp.finance.domain.TreasuryMovementType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Elle kasa/banka hareketi: EXPENSE (masraf, çıkış), INCOME (gelir, giriş), OPENING (açılış, giriş). */
public record TreasuryMovementRequest(
        @NotNull TreasuryMovementType movementType,
        @NotNull LocalDate movementDate,
        @NotNull @DecimalMin("0.01") @Digits(integer = 16, fraction = 2) BigDecimal amount,
        @NotBlank @Size(max = 500) String description) {
}
