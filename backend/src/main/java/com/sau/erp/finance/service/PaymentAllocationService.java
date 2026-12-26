package com.sau.erp.finance.service;

import com.sau.erp.common.api.ApiError.FieldViolation;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.finance.domain.Payment;
import com.sau.erp.finance.domain.PaymentAllocation;
import com.sau.erp.finance.domain.PaymentDirection;
import com.sau.erp.finance.dto.AllocationRequest;
import com.sau.erp.finance.dto.OpenInvoiceDto;
import com.sau.erp.finance.repository.PaymentAllocationRepository;
import com.sau.erp.finance.repository.PaymentRepository;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Fatura kapama (FIN-04, BR-10): fişin tutarını açık faturalara dağıtır.
 *
 * <p>Kilit sırası sabittir: önce fiş, sonra faturalar (birden çoksa id sırasıyla). Kalan tutarlar kilitlerden sonra
 * okunur; aynı fişe veya faturaya aynı anda gelen iki kapama böylece sıraya girer ve birbirini kilitleyemez.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class PaymentAllocationService {

    private static final Logger log = LogManager.getLogger(PaymentAllocationService.class);
    /** Açık (kapama yapılabilir) fatura durumları. */
    static final String POSTED_STATUSES = "('APPROVED','SENT','DELIVERED','ACCEPTED','ERROR','REGISTERED')";

    /** Kilitlenmiş fatura satırı. */
    private record LockedInvoice(long partyId, String direction, String invoiceType, String status, String currencyCode,
                                 BigDecimal payableAmount, String invoiceNo) {
    }

    private final PaymentRepository payments;
    private final PaymentAllocationRepository allocations;
    private final ExchangeDifferenceService exchangeDifferences;
    private final JdbcTemplate jdbc;

    public PaymentAllocationService(PaymentRepository payments, PaymentAllocationRepository allocations,
                                    ExchangeDifferenceService exchangeDifferences, JdbcTemplate jdbc) {
        this.payments = payments;
        this.allocations = allocations;
        this.exchangeDifferences = exchangeDifferences;
        this.jdbc = jdbc;
    }

    /** Fişi işlem sonuna kadar kilitler. Kapamaları değiştiren her iş buradan başlar. */
    public Payment lockPayment(Long id) {
        return payments.findByIdForUpdate(id).orElseThrow(() -> new NotFoundException("Tahsilat/ödeme", id));
    }

    /**
     * Kapanmamış faturalar. Tahsilat için: müşteriye kesilmiş satış faturaları; ödeme için: tedarikçinin
     * alış faturaları ve müşteriye düzenlenmiş iade faturaları. En eski vade önce.
     */
    @Transactional(readOnly = true)
    public List<OpenInvoiceDto> openInvoices(Long partyId, PaymentDirection direction) {
        String filter = direction == PaymentDirection.COLLECTION
                ? "i.direction = 'SALES' and i.invoice_type <> 'IADE'"
                : "(i.direction = 'PURCHASE' or (i.direction = 'SALES' and i.invoice_type = 'IADE'))";
        LocalDate today = LocalDate.now();
        return jdbc.query("""
                select i.id, i.invoice_no, i.direction, i.invoice_type, i.issue_date, i.due_date, i.currency_code,
                       i.payable_amount, coalesce(a.allocated, 0) as allocated
                from invoice i
                left join (select invoice_id, sum(amount) allocated from payment_allocation group by invoice_id) a
                       on a.invoice_id = i.id
                where i.party_id = ? and i.status in """ + POSTED_STATUSES + " and " + filter + " " + """
                  and i.payable_amount > coalesce(a.allocated, 0)
                order by coalesce(i.due_date, i.issue_date), i.id
                """, (rs, n) -> {
            BigDecimal payable = rs.getBigDecimal("payable_amount");
            BigDecimal allocated = rs.getBigDecimal("allocated");
            LocalDate due = rs.getObject("due_date", LocalDate.class);
            long overdue = due == null ? 0 : Math.max(0, ChronoUnit.DAYS.between(due, today));
            return new OpenInvoiceDto(rs.getLong("id"), rs.getString("invoice_no"), rs.getString("direction"),
                    rs.getString("invoice_type"), rs.getObject("issue_date", LocalDate.class), due,
                    rs.getString("currency_code"), payable, allocated, payable.subtract(allocated), overdue);
        }, partyId);
    }

    /**
     * Kapama. Bir faturaya kapanan toplam ödenecek tutarı, fişten dağıtılan toplam fiş tutarını aşamaz (BR-10).
     *
     * @param p    bu işlemde oluşturulmuş veya {@link #lockPayment} ile kilitlenmiş fiş
     * @param auto en eski vadeli açık faturadan başlayarak dağıt
     */
    public void allocate(Payment p, List<AllocationRequest> requested, boolean auto, LocalDate differenceDate, Long userId) {
        List<AllocationRequest> plan;
        Map<Long, LockedInvoice> invoices;
        if (auto) {
            invoices = lockInvoices(openInvoices(p.getPartyId(), p.getDirection()).stream()
                    .filter(i -> i.currencyCode().equals(p.getCurrencyCode())).map(OpenInvoiceDto::invoiceId).toList());
            plan = oldestFirst(p, invoices.keySet());
        } else {
            plan = requested == null ? List.of() : requested;
            invoices = lockInvoices(plan.stream().map(AllocationRequest::invoiceId).toList());
            BigDecimal remaining = remaining(p);
            BigDecimal total = plan.stream().map(AllocationRequest::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (total.compareTo(remaining) > 0) {
                throw ValidationFailedException.of("allocations", "Kapama toplamı (" + total.toPlainString()
                        + ") fişin kapanmamış tutarını (" + remaining.toPlainString() + ") aşıyor");
            }
        }
        Set<Long> seen = new HashSet<>();
        List<FieldViolation> errors = new ArrayList<>();
        for (int i = 0; i < plan.size(); i++) {
            AllocationRequest a = plan.get(i);
            if (!seen.add(a.invoiceId())) {
                errors.add(new FieldViolation("allocations[" + i + "].invoiceId", "Aynı fatura iki kez seçilmiş"));
                continue;
            }
            String error = checkInvoice(p, a, invoices.get(a.invoiceId()));
            if (error != null) {
                errors.add(new FieldViolation("allocations[" + i + "].amount", error));
                continue;
            }
            BigDecimal paidBefore = allocations.allocatedFromPayment(p.getId());
            BigDecimal closedBefore = allocations.allocatedToInvoice(a.invoiceId());
            allocations.findByPaymentIdAndInvoiceId(p.getId(), a.invoiceId()).ifPresentOrElse(
                    existing -> existing.add(a.amount()),
                    () -> allocations.save(new PaymentAllocation(p.getId(), a.invoiceId(), a.amount(), userId)));
            exchangeDifferences.post(p, a.invoiceId(), a.amount(), paidBefore, closedBefore, differenceDate, userId);
        }
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
        if (!plan.isEmpty()) {
            log.info("Kapama: fiş {} → {} fatura", p.getPaymentNo(), plan.size());
        }
    }

    /** Tek kapamayı ve kur farkını kaldırır; kaldırılan kapamayı döner. */
    public PaymentAllocation remove(Payment p, Long allocationId, Long userId) {
        PaymentAllocation a = allocations.findById(allocationId)
                .filter(x -> x.getPaymentId().equals(p.getId()))
                .orElseThrow(() -> new NotFoundException("Kapama", allocationId));
        allocations.delete(a);
        exchangeDifferences.cancelFor(p, a.getInvoiceId(), userId);
        return a;
    }

    /**
     * Karşılıksız çekte fişin bütün kapamalarını ve kur farklarını kaldırır; fiş kayıtlı kalır, faturalar yeniden açılır.
     *
     * @return serbest kalan tutar (fişin para biriminde)
     */
    public BigDecimal releaseAll(Payment p, Long userId) {
        BigDecimal released = BigDecimal.ZERO;
        for (PaymentAllocation a : allocations.findByPaymentIdOrderByIdAsc(p.getId())) {
            released = released.add(remove(p, a.getId(), userId).getAmount());
        }
        return released;
    }

    /** Fiş iptalinde bütün kapamaları kaldırır. */
    public void removeAll(Payment p) {
        allocations.deleteByPaymentId(p.getId());
        exchangeDifferences.cancelAll(p.getId());
    }

    // ------------------------------------------------------------------ yardımcılar

    private BigDecimal remaining(Payment p) {
        return p.getAmount().subtract(allocations.allocatedFromPayment(p.getId()));
    }

    /** Açık tutarlar kilitlerden sonra yeniden okunur; kilit beklerken kapanan fatura listeden düşer. */
    private List<AllocationRequest> oldestFirst(Payment p, Set<Long> locked) {
        BigDecimal remaining = remaining(p);
        List<AllocationRequest> plan = new ArrayList<>();
        for (OpenInvoiceDto inv : openInvoices(p.getPartyId(), p.getDirection())) {
            if (remaining.signum() <= 0) {
                break;
            }
            if (!locked.contains(inv.invoiceId())) {
                continue;
            }
            BigDecimal amount = inv.openAmount().min(remaining);
            plan.add(new AllocationRequest(inv.invoiceId(), amount));
            remaining = remaining.subtract(amount);
        }
        return plan;
    }

    private Map<Long, LockedInvoice> lockInvoices(Collection<Long> ids) {
        Map<Long, LockedInvoice> locked = new HashMap<>();
        ids.stream().distinct().sorted().forEach(id -> jdbc.query("""
                select party_id, direction, invoice_type, status, currency_code, payable_amount, invoice_no
                from invoice where id = ? for update
                """, rs -> {
            locked.put(id, new LockedInvoice(rs.getLong("party_id"), rs.getString("direction"),
                    rs.getString("invoice_type"), rs.getString("status"), rs.getString("currency_code"),
                    rs.getBigDecimal("payable_amount"), rs.getString("invoice_no")));
        }, id));
        return locked;
    }

    /** Faturanın kapamaya uygunluğu (null = uygun). */
    private String checkInvoice(Payment p, AllocationRequest a, LockedInvoice inv) {
        if (inv == null) {
            return "Fatura bulunamadı";
        }
        if (p.getPartyId() != inv.partyId()) {
            return "Fatura bu cariye ait değil";
        }
        if (!POSTED_STATUSES.contains("'" + inv.status() + "'")) {
            return "Fatura kapamaya uygun durumda değil (" + inv.status() + ")";
        }
        boolean salesNormal = "SALES".equals(inv.direction()) && !"IADE".equals(inv.invoiceType());
        if ((p.getDirection() == PaymentDirection.COLLECTION) != salesNormal) {
            return p.getDirection() == PaymentDirection.COLLECTION
                    ? "Tahsilat yalnızca satış faturalarına kapatılır" : "Ödeme alış veya iade faturalarına kapatılır";
        }
        if (!p.getCurrencyCode().equals(inv.currencyCode())) {
            return "Fatura " + inv.currencyCode() + ", fiş " + p.getCurrencyCode() + " cinsinden";
        }
        BigDecimal open = inv.payableAmount().subtract(allocations.allocatedToInvoice(a.invoiceId()));
        if (a.amount().compareTo(open) > 0) {
            return inv.invoiceNo() + " faturasının açık tutarı " + open.toPlainString() + " (BR-10)";
        }
        return null;
    }
}
