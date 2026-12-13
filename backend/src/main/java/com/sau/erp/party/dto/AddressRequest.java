package com.sau.erp.party.dto;

import com.sau.erp.party.domain.AddressType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AddressRequest(
        @NotNull AddressType addressType,
        @NotBlank @Size(max = 500) String addressLine,
        @Size(max = 100) String district,
        @NotBlank @Size(max = 100) String city,
        @Size(max = 10) String postalCode,
        @Pattern(regexp = "[A-Z]{2}", message = "Ülke kodu 2 büyük harf olmalı (ör. TR)") String countryCode,
        boolean isDefault) {
}
