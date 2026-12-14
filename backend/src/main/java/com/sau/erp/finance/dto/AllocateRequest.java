package com.sau.erp.finance.dto;

import jakarta.validation.Valid;

import java.util.List;

/** Mevcut tahsilat/ödemenin kapanmamış kısmını faturalara dağıtır. */
public record AllocateRequest(@Valid List<AllocationRequest> allocations, Boolean auto) {
}
