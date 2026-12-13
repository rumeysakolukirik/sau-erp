package com.sau.erp.party.dto;

import com.sau.erp.party.domain.TransactionSource;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Elle cari hareket: yalnızca açılış (OPENING) ve düzeltme (ADJUSTMENT) türleri (CAR-05). */
public record TransactionRequest(
        @NotNull TransactionSource sourceType,
        @NotNull Side side,
        @NotNull LocalDate txnDate,
        LocalDate dueDate,
        @NotNull @DecimalMin(value = "0.01") @Digits(integer = 16, fraction = 2) BigDecimal amount,
        @Pattern(regexp = "[A-Z]{3}") String currencyCode,
        @DecimalMin(value = "0.000001") BigDecimal exchangeRate,
        @NotBlank @Size(max = 500) String description) {

    /** DEBIT: cari borçlanır (bakiye artar), CREDIT: cari alacaklanır (bakiye azalır). */
    public enum Side { DEBIT, CREDIT }
}
