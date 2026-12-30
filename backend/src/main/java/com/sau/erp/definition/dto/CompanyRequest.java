package com.sau.erp.definition.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** @param id formun açıldığı andaki şirket sürümü; bu arada başkası değiştirdiyse kayıt reddedilir */
public record CompanyRequest(
        @NotNull(message = "Şirket bilgisinin sürümü (id) zorunludur") Long id,
        @NotBlank(message = "Unvan zorunludur") @Size(max = 250) String title,
        @NotBlank(message = "VKN zorunludur") String taxId,
        @NotBlank(message = "Vergi dairesi zorunludur") @Size(max = 100) String taxOffice,
        @NotBlank(message = "Adres zorunludur") @Size(max = 500) String address,
        @Size(max = 100) String district,
        @NotBlank(message = "İl zorunludur") @Size(max = 100) String city,
        @Size(max = 30) String phone,
        @Email(message = "Geçerli bir e-posta adresi giriniz") @Size(max = 200) String email,
        @Size(max = 200) String webSite,
        @Size(max = 200) String eInvoiceAlias,
        @Size(max = 50) String tradeRegistryNo,
        @Pattern(regexp = "\\s*(\\d{16})?\\s*", message = "MERSİS no 16 hane olmalıdır") String mersisNo) {

    /** Baştaki ve sondaki boşluklar atılır, boş alan null olur. */
    public CompanyRequest cleaned() {
        return new CompanyRequest(id, clean(title), clean(taxId), clean(taxOffice), clean(address), clean(district),
                clean(city), clean(phone), clean(email), clean(webSite), clean(eInvoiceAlias), clean(tradeRegistryNo),
                clean(mersisNo));
    }

    private static String clean(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
