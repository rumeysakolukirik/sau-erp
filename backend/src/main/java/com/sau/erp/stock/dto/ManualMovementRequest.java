package com.sau.erp.stock.dto;

import com.sau.erp.stock.domain.MovementType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Partiyle izlenen üründe girişte lotNo ve expiryDate, sayım eksiğinde lotId zorunludur (BR-30).
 * Elle stok hareketi: OPENING (açılış, miktar pozitif) veya COUNT_ADJ (sayım farkı, + fazla / - eksik).
 */
public record ManualMovementRequest(
        @NotNull Long productId,
        @NotNull Long warehouseId,
        @NotNull MovementType movementType,
        @NotNull LocalDate movementDate,
        @NotNull @Digits(integer = 14, fraction = 4) BigDecimal quantity,
        @DecimalMin("0") @Digits(integer = 14, fraction = 4) BigDecimal unitCost,
        @NotBlank @Size(max = 500) String description,
        @Size(max = 50) String lotNo,
        LocalDate expiryDate,
        Long lotId) {
}
