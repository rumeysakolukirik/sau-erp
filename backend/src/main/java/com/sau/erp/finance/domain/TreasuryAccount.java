package com.sau.erp.finance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Kasa veya banka hesabı (FIN-01). Tablo: treasury_account */
@Entity
@Table(name = "treasury_account")
public class TreasuryAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 20)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false, length = 4)
    private AccountType accountType;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode = "TRY";

    @Column(name = "bank_name", length = 100)
    private String bankName;

    @Column(name = "branch_name", length = 100)
    private String branchName;

    @Column(length = 34)
    private String iban;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    protected TreasuryAccount() {
    }

    public TreasuryAccount(String code) {
        this.code = code;
    }

    public void apply(String code, String name, AccountType type, String currencyCode, String bankName,
                      String branchName, String iban) {
        this.code = code;
        this.name = name;
        this.accountType = type;
        this.currencyCode = currencyCode;
        this.bankName = type == AccountType.BANK ? bankName : null;
        this.branchName = type == AccountType.BANK ? branchName : null;
        this.iban = type == AccountType.BANK ? iban : null;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public AccountType getAccountType() { return accountType; }
    public String getCurrencyCode() { return currencyCode; }
    public String getBankName() { return bankName; }
    public String getBranchName() { return branchName; }
    public String getIban() { return iban; }
    public boolean isActive() { return active; }
}
