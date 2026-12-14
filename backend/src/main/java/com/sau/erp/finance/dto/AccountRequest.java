package com.sau.erp.finance.dto;

import com.sau.erp.finance.domain.AccountType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AccountRequest(
        @NotBlank @Size(max = 20) @Pattern(regexp = "[A-Za-z0-9._-]+") String code,
        @NotBlank @Size(max = 100) String name,
        @NotNull AccountType accountType,
        @Pattern(regexp = "[A-Z]{3}") String currencyCode,
        @Size(max = 100) String bankName,
        @Size(max = 100) String branchName,
        @Size(max = 40) String iban) {
}
