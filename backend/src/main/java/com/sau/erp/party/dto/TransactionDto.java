package com.sau.erp.party.dto;

import com.sau.erp.party.domain.PartyTransaction;
import com.sau.erp.party.domain.TransactionSource;

import java.math.BigDecimal;
import java.time.LocalDate;

public record TransactionDto(Long id, LocalDate txnDate, LocalDate dueDate, TransactionSource sourceType,
                             String description, BigDecimal debit, BigDecimal credit, String currencyCode,
                             BigDecimal exchangeRate, BigDecimal debitTry, BigDecimal creditTry) {

    public static TransactionDto from(PartyTransaction t) {
        return new TransactionDto(t.getId(), t.getTxnDate(), t.getDueDate(), t.getSourceType(), t.getDescription(),
                t.getDebit(), t.getCredit(), t.getCurrencyCode(), t.getExchangeRate(), t.getDebitTry(), t.getCreditTry());
    }
}
