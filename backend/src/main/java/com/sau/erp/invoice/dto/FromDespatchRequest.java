package com.sau.erp.invoice.dto;

import jakarta.validation.constraints.NotEmpty;

import java.time.LocalDate;
import java.util.List;

/** Onaylı satış irsaliyelerinden fatura taslağı (FKS-11). issueDate boşsa bugün. */
public record FromDespatchRequest(@NotEmpty List<Long> despatchIds, LocalDate issueDate) {
}
