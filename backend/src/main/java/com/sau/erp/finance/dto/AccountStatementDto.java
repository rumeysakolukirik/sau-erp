package com.sau.erp.finance.dto;

import com.sau.erp.finance.domain.TreasuryMovementType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Kasa/banka ekstresi (FIN-09): devreden bakiye, hareketler, yürüyen bakiye. */
public record AccountStatementDto(Long accountId, String accountCode, String currencyCode, LocalDate from,
                                  LocalDate to, BigDecimal openingBalance, BigDecimal totalIn, BigDecimal totalOut,
                                  BigDecimal closingBalance, List<Line> lines) {

    public record Line(Long id, LocalDate date, TreasuryMovementType type, String description, BigDecimal amountIn,
                       BigDecimal amountOut, BigDecimal balance, Long paymentId, Long chequeId) {
    }
}
