package com.sau.erp.invoice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DisputeRequest(@NotBlank @Size(max = 480) String note) {
}
