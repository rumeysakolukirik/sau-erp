package com.sau.erp.inbox.dto;

import com.sau.erp.inbox.domain.InboxSource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * E-posta (PDF/XML) veya kâğıt ile gelen faturanın elle girişi (FKB-02). Satır tutarları ve KDV
 * miktar × birim fiyat üzerinden hesaplanır; belge toplamı boşsa satırlardan alınır.
 */
public record ManualInboxRequest(
        @NotNull InboxSource source,
        @NotBlank @Pattern(regexp = "\\d{10,11}", message = "VKN 10, TCKN 11 hanedir") String senderTaxId,
        @Size(max = 250) String senderTitle,
        @NotBlank @Size(max = 30) String invoiceNo,
        UUID ettn,
        @Pattern(regexp = "TEMELFATURA|TICARIFATURA|EARSIVFATURA") String profile,
        @NotNull LocalDate issueDate,
        LocalDate dueDate,
        @Pattern(regexp = "[A-Z]{3}") String currencyCode,
        @DecimalMin("0.000001") BigDecimal exchangeRate,
        @DecimalMin("0") @Digits(integer = 16, fraction = 2) BigDecimal payableAmount,
        Long attachmentId,
        @NotEmpty @Valid List<Line> lines) {

    public record Line(@NotBlank @Size(max = 500) String description,
                       @Size(max = 50) String sellerItemCode,
                       @NotNull @DecimalMin("0.0001") BigDecimal quantity,
                       @Size(max = 5) String unitCode,
                       @NotNull @DecimalMin("0") BigDecimal unitPrice,
                       @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal vatRate) {
    }
}
