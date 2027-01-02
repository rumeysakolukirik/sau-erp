package com.sau.erp.invoice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Satış faturasına bağlı iade taslağı (FKS-09). Malın döneceği depo boşsa orijinal faturanın deposu. */
public record ReturnRequest(
        @NotNull LocalDate issueDate,
        Long warehouseId,
        @Size(max = 2000) String notes,
        @NotEmpty @Valid List<Line> lines) {

    public record Line(@NotNull Long originalLineId, @NotNull @DecimalMin("0.0001") @Digits(integer = 14, fraction = 4) BigDecimal quantity) {
    }
}
