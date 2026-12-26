package com.sau.erp.inbox.dto;

import com.sau.erp.inbox.domain.ObjectionMethod;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** İtiraz alanları yalnızca temel e-Faturada zorunludur: sistemden ret yanıtı verilemez (BR-25). */
public record RejectRequest(@NotBlank @Size(max = 500) String reason, ObjectionMethod objectionMethod,
                            @Size(max = 100) String objectionReference, LocalDate objectionDate) {
}
