package com.sau.erp.definition.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** @param version güncellemede zorunlu, yeni kayıtta boş */
public record VatRateRequest(
        @NotNull(message = "Oran zorunludur")
        @DecimalMin(value = "0", message = "Oran 0 ile 100 arasında olmalıdır")
        @DecimalMax(value = "100", message = "Oran 0 ile 100 arasında olmalıdır")
        @Digits(integer = 3, fraction = 2, message = "Oran en fazla 2 ondalık basamak alır")
        BigDecimal rate,
        @NotBlank(message = "Ad zorunludur") @Size(max = 50) String name,
        Integer version) {
}
