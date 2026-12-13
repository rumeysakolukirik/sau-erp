package com.sau.erp.stock.dto;

import java.util.List;
import java.util.UUID;

public record TransferResultDto(UUID transferGroup, List<StockMovementDto> movements) {
}
