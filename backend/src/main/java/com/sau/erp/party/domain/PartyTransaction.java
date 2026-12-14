package com.sau.erp.party.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Cari hareket defteri satırı. Değiştirilemez (BR-09): düzeltme ters kayıtla yapılır.
 * debit = cari bize borçlandı (ör. satış faturası), credit = cari alacaklandı (ör. tahsilat).
 */
@Entity
@Immutable
@Table(name = "party_transaction")
public class PartyTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "party_id", nullable = false)
    private Long partyId;

    @Column(name = "txn_date", nullable = false)
    private LocalDate txnDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 20)
    private TransactionSource sourceType;

    @Column(name = "invoice_id")
    private Long invoiceId;

    @Column(name = "payment_id")
    private Long paymentId;

    @Column(name = "cheque_id")
    private Long chequeId;

    @Column(length = 500)
    private String description;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal debit;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal credit;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Column(name = "exchange_rate", nullable = false, precision = 18, scale = 6)
    private BigDecimal exchangeRate;

    @Column(name = "debit_try", nullable = false, precision = 18, scale = 2)
    private BigDecimal debitTry;

    @Column(name = "credit_try", nullable = false, precision = 18, scale = 2)
    private BigDecimal creditTry;

    @Column(name = "reversal_of_id")
    private Long reversalOfId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "created_by")
    private Long createdBy;

    protected PartyTransaction() {
    }

    private PartyTransaction(Long partyId, LocalDate txnDate, LocalDate dueDate, TransactionSource sourceType,
                             String description, BigDecimal debit, BigDecimal credit,
                             String currencyCode, BigDecimal exchangeRate, Long createdBy) {
        this.partyId = partyId;
        this.txnDate = txnDate;
        this.dueDate = dueDate;
        this.sourceType = sourceType;
        this.description = description;
        this.debit = debit.setScale(2, RoundingMode.HALF_UP);
        this.credit = credit.setScale(2, RoundingMode.HALF_UP);
        this.currencyCode = currencyCode;
        this.exchangeRate = exchangeRate;
        this.debitTry = this.debit.multiply(exchangeRate).setScale(2, RoundingMode.HALF_UP);
        this.creditTry = this.credit.multiply(exchangeRate).setScale(2, RoundingMode.HALF_UP);
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
    }

    /** Borç (debit) veya alacak (credit) hareketi. Tutarlardan tam olarak biri sıfırdan büyük olmalıdır. */
    public static PartyTransaction of(Long partyId, LocalDate txnDate, LocalDate dueDate, TransactionSource source,
                                      String description, BigDecimal debit, BigDecimal credit,
                                      String currencyCode, BigDecimal exchangeRate, Long createdBy) {
        boolean d = debit.signum() > 0;
        boolean c = credit.signum() > 0;
        if (d == c || debit.signum() < 0 || credit.signum() < 0) {
            throw new IllegalArgumentException("Hareket ya borç ya alacak olmalıdır");
        }
        return new PartyTransaction(partyId, txnDate, dueDate, source, description, debit, credit,
                currencyCode, exchangeRate, createdBy);
    }

    /** Belgeden (fatura) doğan hareket: invoice_id ile bağlanır. */
    public static PartyTransaction forInvoice(Long partyId, Long invoiceId, LocalDate txnDate, LocalDate dueDate,
                                              TransactionSource source, String description, BigDecimal debit,
                                              BigDecimal credit, String currencyCode, BigDecimal exchangeRate,
                                              Long createdBy) {
        PartyTransaction t = of(partyId, txnDate, dueDate, source, description, debit, credit, currencyCode,
                exchangeRate, createdBy);
        t.invoiceId = invoiceId;
        return t;
    }

    /** Tahsilat/ödemeden doğan hareket (payment_id ile bağlı). */
    public static PartyTransaction forPayment(Long partyId, Long paymentId, LocalDate txnDate, TransactionSource source,
                                              String description, BigDecimal debit, BigDecimal credit,
                                              String currencyCode, BigDecimal exchangeRate, Long createdBy) {
        PartyTransaction t = of(partyId, txnDate, null, source, description, debit, credit, currencyCode,
                exchangeRate, createdBy);
        t.paymentId = paymentId;
        return t;
    }

    /** Çekten doğan hareket (ör. karşılıksız çıkan müşteri çeki cariyi yeniden borçlandırır). */
    public static PartyTransaction forCheque(Long partyId, Long chequeId, LocalDate txnDate, String description,
                                             BigDecimal debit, BigDecimal credit, String currencyCode,
                                             BigDecimal exchangeRate, Long createdBy) {
        PartyTransaction t = of(partyId, txnDate, null, TransactionSource.CHEQUE, description, debit, credit,
                currencyCode, exchangeRate, createdBy);
        t.chequeId = chequeId;
        return t;
    }

    /** Bu hareketi tersine çeviren kayıt (borç ↔ alacak). Kaynak belge bağlantısı korunur. */
    public PartyTransaction reversal(LocalDate date, String description, Long userId) {
        PartyTransaction t = new PartyTransaction(partyId, date, dueDate, TransactionSource.REVERSAL, description,
                credit, debit, currencyCode, exchangeRate, userId);
        t.reversalOfId = id;
        t.invoiceId = invoiceId;
        t.paymentId = paymentId;
        t.chequeId = chequeId;
        return t;
    }

    public Long getId() { return id; }
    public Long getPartyId() { return partyId; }
    public LocalDate getTxnDate() { return txnDate; }
    public LocalDate getDueDate() { return dueDate; }
    public TransactionSource getSourceType() { return sourceType; }
    public Long getInvoiceId() { return invoiceId; }
    public Long getPaymentId() { return paymentId; }
    public String getDescription() { return description; }
    public BigDecimal getDebit() { return debit; }
    public BigDecimal getCredit() { return credit; }
    public String getCurrencyCode() { return currencyCode; }
    public BigDecimal getExchangeRate() { return exchangeRate; }
    public BigDecimal getDebitTry() { return debitTry; }
    public BigDecimal getCreditTry() { return creditTry; }
    public Long getReversalOfId() { return reversalOfId; }
}
