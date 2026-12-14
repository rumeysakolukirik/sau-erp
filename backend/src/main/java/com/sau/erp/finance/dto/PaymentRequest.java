package com.sau.erp.finance.dto;

import com.sau.erp.finance.domain.PaymentDirection;
import com.sau.erp.finance.domain.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Tahsilat / ödeme fişi (FIN-02). Nakit, havale/EFT ve kredi kartında kasa/banka hesabı zorunlu.
 * Çek/senetle tahsilatta "document" bilgisi; çekle ödemede ya portföyden ciro edilecek çek
 * (endorseChequeId) ya da kendi çekimiz (document + accountId: ödeneceği banka hesabı).
 * Kapama: allocations ile elle veya autoAllocate ile en eski vadeden (FIN-04).
 */
public record PaymentRequest(
        @NotNull PaymentDirection direction,
        @NotNull PaymentMethod method,
        @NotNull Long partyId,
        Long accountId,
        @NotNull LocalDate paymentDate,
        @NotNull @DecimalMin("0.01") @Digits(integer = 16, fraction = 2) BigDecimal amount,
        @Pattern(regexp = "[A-Z]{3}") String currencyCode,
        @DecimalMin("0.000001") BigDecimal exchangeRate,
        @Size(max = 500) String description,
        @Valid Document document,
        Long endorseChequeId,
        @Valid List<AllocationRequest> allocations,
        Boolean autoAllocate) {

    /** Çek/senet bilgisi. */
    public record Document(@NotBlank @Size(max = 30) String serialNo,
                           @Size(max = 250) String drawerName,
                           @Size(max = 100) String bankName,
                           @Size(max = 100) String branchName,
                           LocalDate issueDate,
                           @NotNull LocalDate dueDate) {
    }
}
