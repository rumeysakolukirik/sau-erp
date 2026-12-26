package com.sau.erp.finance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Çek / senet (FIN-06, FIN-07). Tablo: cheque */
@Entity
@Table(name = "cheque")
public class Cheque {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ChequeKind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private ChequeDirection direction;

    @Column(name = "serial_no", nullable = false, length = 30)
    private String serialNo;

    @Column(name = "party_id", nullable = false)
    private Long partyId;

    @Column(name = "drawer_name", length = 250)
    private String drawerName;

    @Column(name = "bank_name", length = 100)
    private String bankName;

    @Column(name = "branch_name", length = 100)
    private String branchName;

    @Column(name = "issue_date")
    private LocalDate issueDate;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private ChequeStatus status;

    @Column(name = "current_holder_party_id")
    private Long currentHolderPartyId;

    @Column(name = "treasury_account_id")
    private Long accountId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private Integer version;

    protected Cheque() {
    }

    public Cheque(ChequeKind kind, ChequeDirection direction, String serialNo, Long partyId, String drawerName,
                  String bankName, String branchName, LocalDate issueDate, LocalDate dueDate, BigDecimal amount,
                  String currencyCode, Long accountId, Long createdBy) {
        this.kind = kind;
        this.direction = direction;
        this.serialNo = serialNo;
        this.partyId = partyId;
        this.drawerName = drawerName;
        this.bankName = bankName;
        this.branchName = branchName;
        this.issueDate = issueDate;
        this.dueDate = dueDate;
        this.amount = amount;
        this.currencyCode = currencyCode;
        this.accountId = accountId;
        this.status = direction == ChequeDirection.RECEIVED ? ChequeStatus.PORTFOLIO : ChequeStatus.ISSUED;
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
        this.updatedAt = this.createdAt;
    }

    public void moveTo(ChequeStatus status, Long holderPartyId, Long accountId) {
        this.status = status;
        if (status == ChequeStatus.PORTFOLIO) {
            this.currentHolderPartyId = null;   // cirosu iptal edilen çek yeniden bizdedir
        } else if (holderPartyId != null) {
            this.currentHolderPartyId = holderPartyId;
        }
        if (accountId != null) {
            this.accountId = accountId;
        }
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public ChequeKind getKind() { return kind; }
    public ChequeDirection getDirection() { return direction; }
    public String getSerialNo() { return serialNo; }
    public Long getPartyId() { return partyId; }
    public String getDrawerName() { return drawerName; }
    public String getBankName() { return bankName; }
    public String getBranchName() { return branchName; }
    public LocalDate getIssueDate() { return issueDate; }
    public LocalDate getDueDate() { return dueDate; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrencyCode() { return currencyCode; }
    public ChequeStatus getStatus() { return status; }
    public Long getCurrentHolderPartyId() { return currentHolderPartyId; }
    public Long getAccountId() { return accountId; }
    public Integer getVersion() { return version; }
}
