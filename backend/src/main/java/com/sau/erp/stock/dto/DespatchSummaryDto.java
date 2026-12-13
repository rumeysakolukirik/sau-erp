package com.sau.erp.stock.dto;

import com.sau.erp.stock.domain.DespatchDirection;
import com.sau.erp.stock.domain.DespatchStatus;

import java.time.LocalDate;

public record DespatchSummaryDto(Long id, String despatchNo, DespatchDirection direction, DespatchStatus status,
                                 LocalDate despatchDate, Long partyId, String partyCode, String partyName,
                                 Long warehouseId, String warehouseCode, int lineCount) {
}
