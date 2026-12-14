package com.sau.erp.finance.dto;

import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Çek işlemi: bankaya verme / tahsil / ödeme için hesap; tarih boşsa bugün. */
public record ChequeActionRequest(Long accountId, LocalDate date, @Size(max = 500) String note) {
}
