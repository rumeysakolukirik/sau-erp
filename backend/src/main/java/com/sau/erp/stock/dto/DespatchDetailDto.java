package com.sau.erp.stock.dto;

import com.sau.erp.stock.domain.DespatchDirection;
import com.sau.erp.stock.domain.DespatchPurpose;
import com.sau.erp.stock.domain.DespatchStatus;
import com.sau.erp.stock.domain.ExpiryKind;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record DespatchDetailDto(Long id, String despatchNo, DespatchDirection direction, DespatchStatus status,
                                LocalDate despatchDate, Long partyId, String partyCode, String partyName,
                                Long warehouseId, String warehouseCode, String warehouseName,
                                Long shippingAddressId, DespatchPurpose purpose, String description, Integer version,
                                List<Line> lines, Instant createdAt) {

    public record Line(Long id, int lineNo, Long productId, String productCode, String productName,
                       String unitCode, BigDecimal quantity, BigDecimal invoicedQuantity, boolean movesStock,
                       ExpiryKind expiryKind, String lotNo, LocalDate expiryDate, Long lotId, String lotReason) {
    }
}
