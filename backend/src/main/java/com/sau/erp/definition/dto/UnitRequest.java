package com.sau.erp.definition.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** @param version güncellemede zorunlu, yeni kayıtta boş */
public record UnitRequest(
        @NotBlank(message = "Kod zorunludur") @Size(max = 10) String code,
        @NotBlank(message = "Ad zorunludur") @Size(max = 50) String name,
        @NotBlank(message = "UBL kodu zorunludur")
        @Pattern(regexp = "\\s*[A-Z0-9]{2,5}\\s*", message = "UBL kodu 2-5 büyük harf veya rakam olmalıdır (ör. C62, KGM)")
        String ublCode,
        Integer version) {
}
