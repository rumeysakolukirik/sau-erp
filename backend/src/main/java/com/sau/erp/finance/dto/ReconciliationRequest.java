package com.sau.erp.finance.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record ReconciliationRequest(@NotNull LocalDate periodEnd) {
}
