package com.sau.erp.finance.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.finance.domain.ExchangeDifference;
import com.sau.erp.finance.domain.ExchangeDifference.Decision;
import com.sau.erp.finance.domain.Payment;
import com.sau.erp.finance.domain.PaymentDirection;
import com.sau.erp.finance.dto.ExchangeDecisionRequest;
import com.sau.erp.finance.dto.PaymentDto;
import com.sau.erp.finance.repository.ExchangeDifferenceRepository;
import com.sau.erp.party.service.PartyService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Kur farkı (BR-27): dövizli fatura, faturadakinden farklı kurdan kapanınca cari TL olarak açık kalır.
 * Fark kapama anında ayrı bir cari hareket olarak yazılır; faturaya gerek olup olmadığına muhasebe karar verir.
 * "Fatura gerekli" kararında hareket ters kayıtla geri alınır, çünkü aynı farkı kur farkı faturası yazacaktır.
 */
@Service
@Transactional(readOnly = true)
public class ExchangeDifferenceService {

    private static final Logger log = LogManager.getLogger(ExchangeDifferenceService.class);

    private final ExchangeDifferenceRepository differences;
    private final PartyService parties;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public ExchangeDifferenceService(ExchangeDifferenceRepository differences, PartyService parties, AuditService audit,
                                     JdbcTemplate jdbc) {
        this.differences = differences;
        this.parties = parties;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    /**
     * Kapanan kısmın TL farkı. Yuvarlama birikimli yapılır: parça parça kapanan faturada farkların toplamı,
     * tek seferde kapanan faturanın farkına kuruşu kuruşuna eşittir ve cari TL bakiyesi sıfırlanır.
     */
    static BigDecimal differenceTry(BigDecimal amount, BigDecimal paidBefore, BigDecimal paymentRate,
                                    BigDecimal closedBefore, BigDecimal invoiceRate) {
        return portion(amount, paidBefore, paymentRate).subtract(portion(amount, closedBefore, invoiceRate));
    }

    private static BigDecimal portion(BigDecimal amount, BigDecimal before, BigDecimal rate) {
        return before.add(amount).multiply(rate).setScale(2, RoundingMode.HALF_UP)
                .subtract(before.multiply(rate).setScale(2, RoundingMode.HALF_UP));
    }

    /**
     * @param paidBefore   fişten daha önce dağıtılmış tutar (döviz)
     * @param closedBefore faturanın daha önce kapanmış tutarı (döviz)
     */
    @Transactional
    public void post(Payment p, Long invoiceId, BigDecimal amount, BigDecimal paidBefore, BigDecimal closedBefore,
                     LocalDate date, Long userId) {
        if ("TRY".equals(p.getCurrencyCode())) {
            return;
        }
        Map<String, Object> inv = jdbc.queryForMap("select invoice_no, exchange_rate from invoice where id = ?", invoiceId);
        BigDecimal invoiceRate = (BigDecimal) inv.get("exchange_rate");
        BigDecimal raw = differenceTry(amount, paidBefore, p.getExchangeRate(), closedBefore, invoiceRate);
        // Tahsilatta kur yükselince fark lehimize, ödemede kur yükselince aleyhimizedir
        BigDecimal difference = p.getDirection() == PaymentDirection.COLLECTION ? raw : raw.negate();
        if (difference.signum() == 0) {
            return;
        }
        String description = "Kur farkı " + p.getPaymentNo() + " · " + inv.get("invoice_no") + " · "
                + amount.toPlainString() + " " + p.getCurrencyCode() + " · kur " + rate(invoiceRate) + " / "
                + rate(p.getExchangeRate());
        Long transactionId = parties.postExchangeDifference(p.getPartyId(), p.getId(), date, description, difference, userId);
        differences.save(new ExchangeDifference(p.getId(), invoiceId, transactionId, amount, invoiceRate,
                p.getExchangeRate(), difference));
        log.info("Kur farkı: fiş {} fatura {} {} TL", p.getPaymentNo(), inv.get("invoice_no"), difference);
    }

    /** Kapama kaldırılınca o faturanın farkları ters kayıtla geri alınır. */
    @Transactional
    public void cancelFor(Payment p, Long invoiceId, Long userId) {
        differences.lockActive(p.getId()).stream().filter(d -> d.getInvoiceId().equals(invoiceId)).forEach(d -> {
            parties.reverseTransaction(d.getPartyTransactionId(), LocalDate.now(),
                    "Kapama kaldırıldı, kur farkı geri alındı: " + p.getPaymentNo(), userId);
            d.cancel();
        });
    }

    /** Fiş iptalinde cari hareketleri fişle birlikte ters çevrilir; burada yalnızca farklar kapatılır. */
    @Transactional
    public void cancelAll(Long paymentId) {
        differences.lockActive(paymentId).forEach(ExchangeDifference::cancel);
    }

    @Transactional
    public void decide(Payment p, Long id, ExchangeDecisionRequest req, Long userId) {
        ExchangeDifference d = differences.lockById(id).filter(x -> x.getPaymentId().equals(p.getId()))
                .orElseThrow(() -> new NotFoundException("Kur farkı", id));
        if (d.getDecision() != Decision.PENDING) {
            throw new BusinessException("Bu kur farkı için karar verilmiş. Değiştirmek için kapamayı kaldırıp yeniden yapın (BR-27)");
        }
        String note = req.note() == null || req.note().isBlank() ? null : req.note().trim();
        boolean invoice = req.invoiceNeeded();
        if (!invoice && note == null) {
            throw ValidationFailedException.of("note", "Fatura gerekmiyorsa gerekçe yazılmalıdır (BR-27)");
        }
        if (invoice) {
            parties.reverseTransaction(d.getPartyTransactionId(), LocalDate.now(),
                    "Kur farkı faturayla kapanacak: " + p.getPaymentNo(), userId);
        }
        d.decide(invoice ? Decision.INVOICE : Decision.NO_INVOICE, note, userId);
        audit.record("PAYMENT", p.getId(), "EXCHANGE_DECISION", null, Map.of("differenceId", id,
                "decision", d.getDecision().name(), "differenceTry", d.getDifferenceTry(),
                "note", note == null ? "" : note), userId);
    }

    List<PaymentDto.ExchangeDifference> of(Long paymentId) {
        return differences.findByPaymentIdAndCancelledAtIsNullOrderByIdAsc(paymentId).stream()
                .map(d -> new PaymentDto.ExchangeDifference(d.getId(), d.getInvoiceId(),
                        jdbc.queryForObject("select invoice_no from invoice where id = ?", String.class, d.getInvoiceId()),
                        d.getAmount(), d.getInvoiceRate(), d.getPaymentRate(), d.getDifferenceTry(), d.getDecision(),
                        d.getDecisionNote(), d.getDecidedBy() == null ? null : jdbc.queryForObject(
                                "select full_name from app_user where id = ?", String.class, d.getDecidedBy()),
                        d.getDecidedAt()))
                .toList();
    }

    private static String rate(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString().replace('.', ',');
    }
}
