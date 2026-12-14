package com.sau.erp.party.dto;

import java.math.BigDecimal;

/**
 * Cari bakiye özeti (TL). balance > 0: cari bize borçlu. overdue: vadesi geçmiş açık satış faturaları.
 * chequeRisk: carinin verdiği, vadesi gelmemiş/tahsil edilmemiş çek ve senetler (BR-16).
 * availableRisk = riskLimit − (max(bakiye, 0) + chequeRisk); limit yoksa null (sınırsız).
 */
public record BalanceDto(BigDecimal balance, BigDecimal overdue, BigDecimal chequeRisk, BigDecimal riskLimit,
                         BigDecimal availableRisk, boolean riskExceeded) {
}
