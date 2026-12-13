package com.sau.erp.party.dto;

import java.math.BigDecimal;

/**
 * Cari bakiye özeti (TL). balance > 0: cari bize borçlu. availableRisk, risk limiti tanımlıysa
 * limit - max(bakiye, 0) olarak hesaplanır; limit yoksa null (sınırsız).
 * Vadesi geçmiş bakiye, fatura kapama (S7) ile birlikte eklenecek.
 */
public record BalanceDto(BigDecimal balance, BigDecimal riskLimit, BigDecimal availableRisk, boolean riskExceeded) {
}
