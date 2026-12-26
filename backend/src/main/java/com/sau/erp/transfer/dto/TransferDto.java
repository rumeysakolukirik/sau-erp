package com.sau.erp.transfer.dto;

import com.sau.erp.common.workflow.ProcessStepDto;
import com.sau.erp.transfer.domain.DifferenceKind;
import com.sau.erp.transfer.domain.TransferCalculation;
import com.sau.erp.transfer.domain.TransferOrigin;
import com.sau.erp.transfer.domain.TransferStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Transfer belgesi. {@code calculation} yalnızca önerilerde, {@code steps} yalnızca ayrıntıda doludur.
 *
 * @param actions oturumdaki kullanıcının şu an yapabildikleri (APPROVE, REJECT, SHIP, CANCEL, RECEIVE, EXPLAIN)
 */
public record TransferDto(Long id, String transferNo, TransferOrigin origin, TransferStatus status, Place from, Place to,
                          String note, TransferCalculation calculation, Instant createdAt, Instant escalatedAt,
                          Instant approvalDeadline, String rejectReason, String vehiclePlate, Instant shippedAt,
                          Instant receivedAt, boolean openDifference, List<Line> lines, List<String> actions,
                          List<ProcessStepDto> steps) {

    public record Place(Long id, String code, String name, String address) {
    }

    public record Line(Long id, int lineNo, Long productId, String productCode, String productName, String unitCode,
                       Long lotId, String lotNo, LocalDate expiryDate, BigDecimal quantity, BigDecimal receivedQuantity,
                       BigDecimal missing, DifferenceKind differenceKind, String differenceNote) {
    }
}
