package com.sau.erp.party.dto;

import com.sau.erp.party.domain.TransactionSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Cari ekstre (CAR-08 / RAP-01): devreden bakiye, dönem hareketleri ve yürüyen bakiye (TL). */
public record StatementDto(Long partyId, String partyCode, String partyName, LocalDate from, LocalDate to,
                           BigDecimal openingBalance, BigDecimal totalDebit, BigDecimal totalCredit,
                           BigDecimal closingBalance, List<Line> lines) {

    public record Line(Long id, LocalDate txnDate, LocalDate dueDate, TransactionSource sourceType,
                       String description, BigDecimal debit, BigDecimal credit, BigDecimal balance) {
    }
}
