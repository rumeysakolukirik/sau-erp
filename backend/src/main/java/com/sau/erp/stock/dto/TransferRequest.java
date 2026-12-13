package com.sau.erp.stock.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Depolar arası transfer: her satır için kaynak depodan çıkış, hedef depoya giriş. */
public record TransferRequest(
        @NotNull Long fromWarehouseId,
        @NotNull Long toWarehouseId,
        @NotNull LocalDate movementDate,
        @Size(max = 500) String description,
        @NotEmpty @Valid List<Line> lines) {

    public record Line(@NotNull Long productId,
                       @NotNull @DecimalMin("0.0001") @Digits(integer = 14, fraction = 4) BigDecimal quantity) {
    }
}
