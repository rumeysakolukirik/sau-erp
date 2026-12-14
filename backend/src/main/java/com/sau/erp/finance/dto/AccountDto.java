package com.sau.erp.finance.dto;

import com.sau.erp.finance.domain.AccountType;
import com.sau.erp.finance.domain.TreasuryAccount;

import java.math.BigDecimal;

public record AccountDto(Long id, String code, String name, AccountType accountType, String currencyCode,
                         String bankName, String branchName, String iban, boolean active, BigDecimal balance) {

    public static AccountDto from(TreasuryAccount a, BigDecimal balance) {
        return new AccountDto(a.getId(), a.getCode(), a.getName(), a.getAccountType(), a.getCurrencyCode(),
                a.getBankName(), a.getBranchName(), a.getIban(), a.isActive(), balance);
    }
}
