package com.sau.erp.stock.dto;

import com.sau.erp.stock.domain.MovementType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Stok hareket geçmişi satırı (STK-09): hangi belgeden geldiği despatchLineId / transferGroup ile izlenir. */
public record StockMovementDto(Long id, LocalDate movementDate, MovementType movementType,
                               Long productId, String productCode, String productName,
                               Long warehouseId, String warehouseCode, BigDecimal quantity, BigDecimal unitCost,
                               String description, Long despatchLineId, UUID transferGroup, String lotNo, LocalDate expiryDate) {

    /** Satış rolü maliyeti görmez (MAL-03). */
    public StockMovementDto withoutCost() {
        return new StockMovementDto(id, movementDate, movementType, productId, productCode, productName, warehouseId,
                warehouseCode, quantity, null, description, despatchLineId, transferGroup, lotNo, expiryDate);
    }
}
