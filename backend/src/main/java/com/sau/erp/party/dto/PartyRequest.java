package com.sau.erp.party.dto;

import com.sau.erp.party.domain.LegalType;
import com.sau.erp.party.domain.PartyRole;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/**
 * Cari kart oluşturma/güncelleme. Kişi türüne bağlı kurallar (unvan / ad-soyad, VKN / TCKN)
 * service katmanında kontrol edilir. Güncellemede version zorunludur (eşzamanlı düzenleme kontrolü).
 */
public record PartyRequest(
        @NotBlank @Size(max = 30) @Pattern(regexp = "[A-Za-z0-9._-]+", message = "Kod yalnızca harf, rakam, . _ - içerebilir")
        String code,
        @NotNull PartyRole partyRole,
        @NotNull LegalType legalType,
        @Size(max = 250) String title,
        @Size(max = 100) String firstName,
        @Size(max = 100) String lastName,
        @NotBlank String taxId,
        @Size(max = 100) String taxOffice,
        @Pattern(regexp = "[A-Z]{3}", message = "Para birimi 3 büyük harf olmalı (ör. TRY)") String currencyCode,
        @Min(0) @Max(365) Integer paymentTermDays,
        @DecimalMin("0") @Digits(integer = 16, fraction = 2) BigDecimal riskLimit,
        @Email @Size(max = 200) String email,
        @Size(max = 30) String phone,
        @Size(max = 2000) String notes,
        @Valid List<AddressRequest> addresses,
        @Valid List<ContactRequest> contacts,
        Integer version) {
}
