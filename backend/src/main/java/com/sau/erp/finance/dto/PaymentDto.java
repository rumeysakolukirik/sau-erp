package com.sau.erp.finance.dto;

import com.sau.erp.finance.domain.Payment;
import com.sau.erp.finance.domain.PaymentDirection;
import com.sau.erp.finance.domain.PaymentMethod;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record PaymentDto(Long id, String paymentNo, PaymentDirection direction, PaymentMethod method,
                         Payment.Status status, Long partyId, String partyCode, String partyName,
                         Long accountId, String accountCode, Long chequeId, String chequeSerialNo,
                         LocalDate paymentDate, BigDecimal amount, String currencyCode, BigDecimal exchangeRate,
                         BigDecimal allocatedAmount, BigDecimal unallocatedAmount, boolean advance, String description,
                         List<Allocation> allocations, List<ExchangeDifference> exchangeDifferences, Instant createdAt) {

    public record Allocation(Long id, Long invoiceId, String invoiceNo, BigDecimal amount, Instant allocatedAt) {
    }

    /** Kur farkı (BR-27). differenceTry artıysa lehimize, eksiyse aleyhimizedir. */
    public record ExchangeDifference(Long id, Long invoiceId, String invoiceNo, BigDecimal amount,
                                     BigDecimal invoiceRate, BigDecimal paymentRate, BigDecimal differenceTry,
                                     com.sau.erp.finance.domain.ExchangeDifference.Decision decision, String note,
                                     String decidedBy, Instant decidedAt) {
    }
}
