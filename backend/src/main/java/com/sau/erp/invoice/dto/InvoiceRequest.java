package com.sau.erp.invoice.dto;

import com.sau.erp.invoice.domain.InvoiceProfile;
import com.sau.erp.invoice.domain.InvoiceType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Satış faturası taslağı (FKS-01). Belge türü (e-Fatura / e-Arşiv) taslakta seçilmez; onayda alıcının
 * mükellefiyetine göre belirlenir (BR-06). profile yalnızca e-Fatura olursa kullanılır.
 */
public record InvoiceRequest(
        @NotNull Long partyId,
        InvoiceType invoiceType,
        InvoiceProfile profile,
        @NotNull LocalDate issueDate,
        LocalDate dueDate,
        Long warehouseId,
        Long billingAddressId,
        @Pattern(regexp = "[A-Z]{3}") String currencyCode,
        @DecimalMin("0.000001") BigDecimal exchangeRate,
        @Size(max = 2000) String notes,
        @NotEmpty @Size(max = 500) @Valid List<InvoiceLineRequest> lines,
        Integer version) {
}
