package com.sau.erp.finance.dto;

import com.sau.erp.finance.domain.ChequeDirection;
import com.sau.erp.finance.domain.ChequeKind;
import com.sau.erp.finance.domain.ChequeStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record ChequeDto(Long id, ChequeKind kind, ChequeDirection direction, ChequeStatus status, String serialNo,
                        Long partyId, String partyCode, String partyName, String drawerName, String bankName,
                        String branchName, LocalDate issueDate, LocalDate dueDate, BigDecimal amount,
                        String currencyCode, Long currentHolderPartyId, String currentHolderName, Long accountId,
                        String accountCode, long daysToDue, List<Movement> movements) {

    public record Movement(ChequeStatus fromStatus, ChequeStatus toStatus, LocalDate date, String note, Instant at) {
    }
}
