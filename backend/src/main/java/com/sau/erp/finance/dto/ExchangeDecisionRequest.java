package com.sau.erp.finance.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Muhasebenin kur farkı kararı (BR-27). Fatura gerekmiyorsa gerekçe zorunludur. */
public record ExchangeDecisionRequest(@NotNull Boolean invoiceNeeded, @Size(max = 300) String note) {
}
