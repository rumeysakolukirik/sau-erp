package com.sau.erp.stock.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** İmha kaydı (SKT-04): partiden çıkan miktar fire hareketi olur. */
public record WasteRequest(
        @NotNull Long lotId,
        @NotNull Long warehouseId,
        @NotNull @DecimalMin("0.0001") @Digits(integer = 14, fraction = 4) BigDecimal quantity,
        @NotBlank @Size(max = 500) String description) {
}
