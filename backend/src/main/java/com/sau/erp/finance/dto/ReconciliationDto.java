package com.sau.erp.finance.dto;

import com.sau.erp.finance.domain.Reconciliation;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record ReconciliationDto(Long id, Long partyId, LocalDate periodEnd, BigDecimal balance, String currencyCode,
                                Reconciliation.Status status, Instant sentAt, Instant respondedAt,
                                BigDecimal counterpartyBalance, BigDecimal difference, String note) {

    public static ReconciliationDto from(Reconciliation r) {
        BigDecimal diff = r.getCounterpartyBalance() == null ? null : r.getBalance().subtract(r.getCounterpartyBalance());
        return new ReconciliationDto(r.getId(), r.getPartyId(), r.getPeriodEnd(), r.getBalance(), r.getCurrencyCode(),
                r.getStatus(), r.getSentAt(), r.getRespondedAt(), r.getCounterpartyBalance(), diff, r.getNote());
    }
}
