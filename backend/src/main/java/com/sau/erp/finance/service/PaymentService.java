package com.sau.erp.finance.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.api.ApiError.FieldViolation;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.definition.repository.CurrencyRepository;
import com.sau.erp.finance.domain.AccountType;
import com.sau.erp.finance.domain.Cheque;
import com.sau.erp.finance.domain.ChequeDirection;
import com.sau.erp.finance.domain.ChequeKind;
import com.sau.erp.finance.domain.ChequeStatus;
import com.sau.erp.finance.domain.Payment;
import com.sau.erp.finance.domain.PaymentAllocation;
import com.sau.erp.finance.domain.PaymentDirection;
import com.sau.erp.finance.domain.PaymentMethod;
import com.sau.erp.finance.domain.TreasuryAccount;
import com.sau.erp.finance.domain.TreasuryMovementType;
import com.sau.erp.finance.dto.AgingRowDto;
import com.sau.erp.finance.dto.AllocateRequest;
import com.sau.erp.finance.dto.AllocationRequest;
import com.sau.erp.finance.dto.ExchangeDecisionRequest;
import com.sau.erp.finance.dto.OpenInvoiceDto;
import com.sau.erp.finance.dto.PaymentDto;
import com.sau.erp.finance.dto.PaymentRequest;
import com.sau.erp.finance.repository.ChequeRepository;
import com.sau.erp.finance.repository.PaymentAllocationRepository;
import com.sau.erp.finance.repository.PaymentRepository;
import com.sau.erp.party.domain.Party;
import com.sau.erp.party.domain.TransactionSource;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tahsilat ve ödeme (FIN-02..05), fatura kapama (FIN-04, BR-10), açık faturalar ve yaşlandırma (RAP-03).
 * Bir fiş: cari hareket + (nakit/havale/kart ise) kasa/banka hareketi veya (çek/senet ise) portföy kaydı üretir.
 */
@Service
@Transactional(readOnly = true)
public class PaymentService {

    private static final Logger log = LogManager.getLogger(PaymentService.class);
    /** Açık (kapama yapılabilir) fatura durumları. */
    static final String POSTED_STATUSES = "('APPROVED','SENT','DELIVERED','ACCEPTED','ERROR','REGISTERED')";

    private final PaymentRepository payments;
    private final PaymentAllocationRepository allocations;
    private final ChequeRepository cheques;
    private final TreasuryService treasury;
    private final ChequeService chequeService;
    private final PartyService partyService;
    private final CurrencyRepository currencies;
    private final JdbcTemplate jdbc;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final ExchangeDifferenceService exchangeDifferences;
    private final com.sau.erp.common.metrics.BusinessMetrics metrics;

    public PaymentService(PaymentRepository payments, PaymentAllocationRepository allocations, ChequeRepository cheques,
                          TreasuryService treasury, ChequeService chequeService, PartyService partyService,
                          CurrencyRepository currencies, JdbcTemplate jdbc, CurrentUserService currentUser,
                          AuditService audit, ExchangeDifferenceService exchangeDifferences,
            com.sau.erp.common.metrics.BusinessMetrics metrics) {
        this.payments = payments;
        this.allocations = allocations;
        this.cheques = cheques;
        this.treasury = treasury;
        this.chequeService = chequeService;
        this.partyService = partyService;
        this.currencies = currencies;
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.audit = audit;
        this.exchangeDifferences = exchangeDifferences;
        this.metrics = metrics;
    }

    // ------------------------------------------------------------------ sorgular

    public PageResponse<PaymentDto> search(PaymentDirection direction, Payment.Status status, Long partyId,
                                           int page, int size) {
        var directions = direction == null ? EnumSet.allOf(PaymentDirection.class) : EnumSet.of(direction);
        var statuses = status == null ? EnumSet.allOf(Payment.Status.class) : EnumSet.of(status);
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Order.desc("paymentDate"), Sort.Order.desc("id")));
        return PageResponse.of(payments.search(directions, statuses, partyId == null ? 0L : partyId, pageable),
                p -> toDto(p, false));
    }

    public PaymentDto get(Long id) {
        return toDto(find(id), true);
    }

    /**
     * Kapanmamış faturalar. Tahsilat için: müşteriye kesilmiş satış faturaları; ödeme için: tedarikçinin
     * alış faturaları ve müşteriye düzenlenmiş iade faturaları. En eski vade önce.
     */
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

    /** Alacak (COLLECTION) veya borç (PAYMENT) yaşlandırması, TL, cari bazında (RAP-03). */
    public List<AgingRowDto> aging(PaymentDirection direction, LocalDate asOf) {
        LocalDate day = asOf != null ? asOf : LocalDate.now();
        String filter = direction == PaymentDirection.COLLECTION
                ? "i.direction = 'SALES' and i.invoice_type <> 'IADE'"
                : "i.direction = 'PURCHASE'";
        Map<Long, BigDecimal[]> rows = new LinkedHashMap<>();
        jdbc.query("""
                select i.party_id, coalesce(i.due_date, i.issue_date) as due,
                       (i.payable_amount - coalesce(a.allocated, 0)) * i.exchange_rate as open_try
                from invoice i
                left join (select invoice_id, sum(amount) allocated from payment_allocation group by invoice_id) a
                       on a.invoice_id = i.id
                where i.status in """ + POSTED_STATUSES + " and " + filter + " " + """
                  and i.payable_amount > coalesce(a.allocated, 0) and i.issue_date <= ?
                order by i.party_id
                """, rs -> {
            BigDecimal[] b = rows.computeIfAbsent(rs.getLong("party_id"), k -> new BigDecimal[]{
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            long days = ChronoUnit.DAYS.between(rs.getObject("due", LocalDate.class), day);
            int bucket = days <= 0 ? 0 : days <= 30 ? 1 : days <= 60 ? 2 : days <= 90 ? 3 : 4;
            b[bucket] = b[bucket].add(rs.getBigDecimal("open_try"));
        }, day);
        Map<Long, Party> parties = partyService.findByIds(rows.keySet());
        List<AgingRowDto> result = new ArrayList<>();
        rows.forEach((partyId, b) -> {
            Party p = parties.get(partyId);
            BigDecimal[] r = new BigDecimal[5];
            BigDecimal total = BigDecimal.ZERO;
            for (int i = 0; i < 5; i++) {
                r[i] = b[i].setScale(2, RoundingMode.HALF_UP);
                total = total.add(r[i]);
            }
            result.add(new AgingRowDto(partyId, p == null ? null : p.getCode(), p == null ? null : p.displayName(),
                    r[0], r[1], r[2], r[3], r[4], total));
        });
        result.sort((a, c) -> c.total().compareTo(a.total()));
        return result;
    }

    // ------------------------------------------------------------------ komutlar

    @Transactional
    public PaymentDto create(PaymentRequest req) {
        Party party = partyService.requireActive(req.partyId());
        String currency = req.currencyCode() != null ? req.currencyCode() : party.getCurrencyCode();
        if (!currencies.existsById(currency)) {
            throw ValidationFailedException.of("currencyCode", "Tanımlı olmayan para birimi: " + currency);
        }
        BigDecimal rate = "TRY".equals(currency) ? BigDecimal.ONE : req.exchangeRate();
        if (rate == null) {
            throw ValidationFailedException.of("exchangeRate", "Döviz cinsinden işlemde kur zorunludur (BR-08)");
        }
        boolean collection = req.direction() == PaymentDirection.COLLECTION;
        Long userId = currentUser.currentUserId();

        TreasuryAccount account = null;
        Cheque cheque = null;
        if (!req.method().isDocument()) {
            if (req.accountId() == null) {
                throw ValidationFailedException.of("accountId", "Kasa veya banka hesabı seçilmelidir");
            }
            account = treasury.requireUsable(req.accountId(), currency);
            AccountType needed = req.method() == PaymentMethod.CASH ? AccountType.CASH : AccountType.BANK;
            if (account.getAccountType() != needed) {
                throw ValidationFailedException.of("accountId", req.method() == PaymentMethod.CASH
                        ? "Nakit işlem kasa hesabıyla yapılır" : "Havale/EFT ve kredi kartı banka hesabıyla yapılır");
            }
        } else if (collection) {
            cheque = newCheque(req, ChequeDirection.RECEIVED, party, currency, null, userId);
        } else if (req.endorseChequeId() != null) {
            cheque = chequeService.endorse(req.endorseChequeId(), party.getId(), req.amount(), currency,
                    req.paymentDate(), userId);
        } else {
            Long bankId = null;
            if (req.method() == PaymentMethod.CHEQUE) {
                if (req.accountId() == null) {
                    throw ValidationFailedException.of("accountId", "Kendi çekimizde ödeneceği banka hesabı seçilmelidir");
                }
                TreasuryAccount bank = treasury.requireUsable(req.accountId(), currency);
                if (bank.getAccountType() != AccountType.BANK) {
                    throw ValidationFailedException.of("accountId", "Çek bir banka hesabına bağlı olmalıdır");
                }
                bankId = bank.getId();
            }
            cheque = newCheque(req, ChequeDirection.ISSUED, party, currency, bankId, userId);
        }

        String number = collection
                ? String.format("THS%d%09d", req.paymentDate().getYear(), payments.nextCollectionNumber())
                : String.format("ODM%d%09d", req.paymentDate().getYear(), payments.nextPaymentNumber());
        Payment p = payments.save(new Payment(number, req.direction(), req.method(), party.getId(),
                account == null ? null : account.getId(), cheque == null ? null : cheque.getId(), req.paymentDate(),
                req.amount(), currency, rate, blank(req.description()), userId));

        String desc = (collection ? "Tahsilat " : "Ödeme ") + number + " · " + party.getCode()
                + (req.description() == null ? "" : " · " + req.description());
        if (account != null) {
            treasury.post(account, req.paymentDate(), collection ? TreasuryMovementType.COLLECTION
                    : TreasuryMovementType.PAYMENT, collection ? req.amount() : req.amount().negate(), desc,
                    p.getId(), null, null);
        }
        partyService.postPayment(party.getId(), p.getId(), req.paymentDate(),
                collection ? TransactionSource.COLLECTION : TransactionSource.PAYMENT, desc,
                collection ? BigDecimal.ZERO : req.amount(), collection ? req.amount() : BigDecimal.ZERO,
                currency, rate, userId);

        allocate(p, req.allocations(), Boolean.TRUE.equals(req.autoAllocate()), req.paymentDate(), userId);
        metrics.payment(req.direction().name(), req.method().name(), req.amount().multiply(rate));
        audit.record("PAYMENT", p.getId(), "CREATE", null, Map.of("paymentNo", number, "direction",
                req.direction().name(), "method", req.method().name(), "amount", req.amount(), "currency", currency), userId);
        log.info("{} {}: cari={} {} {} {}", collection ? "Tahsilat" : "Ödeme", number, party.getCode(),
                req.method(), req.amount(), currency);
        return toDto(p, true);
    }

    @Transactional
    public PaymentDto allocate(Long id, AllocateRequest req) {
        Payment p = find(id);
        if (p.getStatus() != Payment.Status.POSTED) {
            throw new BusinessException("İptal edilmiş fişte kapama yapılamaz");
        }
        Long userId = currentUser.currentUserId();
        allocate(p, req.allocations(), Boolean.TRUE.equals(req.auto()), LocalDate.now(), userId);
        audit.record("PAYMENT", id, "ALLOCATE", null, Map.of("auto", Boolean.TRUE.equals(req.auto())), userId);
        return toDto(p, true);
    }

    /** Avans işareti (KR-07): henüz faturası olmayan, bilerek açıkta bırakılan tahsilat. */
    @Transactional
    public PaymentDto markAdvance(Long id, boolean advance) {
        Payment p = find(id);
        if (p.getStatus() != Payment.Status.POSTED || p.getDirection() != PaymentDirection.COLLECTION) {
            throw new BusinessException("Yalnızca iptal edilmemiş tahsilat avans olarak işaretlenir");
        }
        p.markAdvance(advance);
        audit.record("PAYMENT", id, advance ? "MARK_ADVANCE" : "UNMARK_ADVANCE", null, null, currentUser.currentUserId());
        return toDto(p, true);
    }

    @Transactional
    public PaymentDto removeAllocation(Long id, Long allocationId) {
        Payment p = find(id);
        PaymentAllocation a = allocations.findById(allocationId)
                .filter(x -> x.getPaymentId().equals(id))
                .orElseThrow(() -> new NotFoundException("Kapama", allocationId));
        Long userId = currentUser.currentUserId();
        allocations.delete(a);
        exchangeDifferences.cancelFor(p, a.getInvoiceId(), userId);
        audit.record("PAYMENT", id, "UNALLOCATE", Map.of("invoiceId", a.getInvoiceId(), "amount", a.getAmount()),
                null, userId);
        return toDto(p, true);
    }

    /** Muhasebenin kur farkı kararı (BR-27). */
    @Transactional
    public PaymentDto decideExchangeDifference(Long id, Long differenceId, ExchangeDecisionRequest req) {
        Payment p = find(id);
        exchangeDifferences.decide(p, differenceId, req, currentUser.currentUserId());
        return toDto(p, true);
    }

    /** İptal: kapamalar kaldırılır, cari ve kasa/banka ters kaydı yapılır, çek/senet geri alınır. */
    @Transactional
    public PaymentDto cancel(Long id, String reason) {
        Payment p = find(id);
        if (p.getStatus() == Payment.Status.CANCELLED) {
            throw new BusinessException("Fiş zaten iptal edilmiş");
        }
        Long userId = currentUser.currentUserId();
        if (p.getChequeId() != null) {
            chequeService.revertForCancelledPayment(p.getChequeId(), p.getDirection(), userId);
        }
        String desc = "İptal: " + p.getPaymentNo() + (reason == null || reason.isBlank() ? "" : " · " + reason);
        LocalDate today = LocalDate.now();
        allocations.deleteByPaymentId(id);
        exchangeDifferences.cancelAll(id);
        treasury.reversePayment(id, today, desc);
        partyService.reversePayment(id, today, desc, userId);
        p.cancel();
        audit.record("PAYMENT", id, "CANCEL", Map.of("status", "POSTED"),
                Map.of("status", "CANCELLED", "reason", reason == null ? "" : reason), userId);
        log.info("Fiş iptal edildi: {}", p.getPaymentNo());
        return toDto(p, true);
    }

    // ------------------------------------------------------------------ yardımcılar

    private Payment find(Long id) {
        return payments.findById(id).orElseThrow(() -> new NotFoundException("Tahsilat/ödeme", id));
    }

    private Cheque newCheque(PaymentRequest req, ChequeDirection direction, Party party, String currency, Long bankId,
                             Long userId) {
        if (req.document() == null) {
            throw ValidationFailedException.of("document", "Çek/senet bilgileri (seri no, vade) zorunludur");
        }
        if (req.document().dueDate().isBefore(req.paymentDate())) {
            throw ValidationFailedException.of("document.dueDate", "Vade, işlem tarihinden önce olamaz");
        }
        ChequeKind kind = req.method() == PaymentMethod.CHEQUE ? ChequeKind.CHEQUE : ChequeKind.PROMISSORY_NOTE;
        var d = req.document();
        return chequeService.register(new Cheque(kind, direction, d.serialNo().trim(), party.getId(),
                direction == ChequeDirection.RECEIVED ? (d.drawerName() != null ? d.drawerName() : party.displayName()) : null,
                blank(d.bankName()), blank(d.branchName()), d.issueDate(), d.dueDate(), req.amount(), currency, bankId,
                userId), req.paymentDate(), userId);
    }

    /**
     * Kapama (FIN-04). Fatura satırı kilitlenir; bir faturaya kapanan toplam ödenecek tutarı aşamaz (BR-10),
     * fişte dağıtılan toplam fiş tutarını aşamaz. auto: en eski vadeli açık faturadan başlayarak.
     */
    private void allocate(Payment p, List<AllocationRequest> requested, boolean auto, LocalDate differenceDate,
                          Long userId) {
        BigDecimal remaining = p.getAmount().subtract(allocations.allocatedFromPayment(p.getId()));
        List<AllocationRequest> plan = new ArrayList<>();
        if (auto) {
            for (OpenInvoiceDto inv : openInvoices(p.getPartyId(), p.getDirection())) {
                if (remaining.signum() <= 0) {
                    break;
                }
                if (!inv.currencyCode().equals(p.getCurrencyCode())) {
                    continue;
                }
                BigDecimal amt = inv.openAmount().min(remaining);
                plan.add(new AllocationRequest(inv.invoiceId(), amt));
                remaining = remaining.subtract(amt);
            }
        } else if (requested != null) {
            plan.addAll(requested);
            BigDecimal total = requested.stream().map(AllocationRequest::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (total.compareTo(remaining) > 0) {
                throw ValidationFailedException.of("allocations", "Kapama toplamı (" + total.toPlainString()
                        + ") fişin kapanmamış tutarını (" + remaining.toPlainString() + ") aşıyor");
            }
        }
        Map<Long, Integer> index = new HashMap<>();
        List<FieldViolation> errors = new ArrayList<>();
        for (int i = 0; i < plan.size(); i++) {
            AllocationRequest a = plan.get(i);
            if (index.put(a.invoiceId(), i) != null) {
                errors.add(new FieldViolation("allocations[" + i + "].invoiceId", "Aynı fatura iki kez seçilmiş"));
                continue;
            }
            String error = checkInvoice(p, a);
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

    /** Faturayı kilitler ve kapamaya uygunluğunu döner (null = uygun). */
    private String checkInvoice(Payment p, AllocationRequest a) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select party_id, direction, invoice_type, status, currency_code, payable_amount, invoice_no
                from invoice where id = ? for update
                """, a.invoiceId());
        if (rows.isEmpty()) {
            return "Fatura bulunamadı";
        }
        Map<String, Object> inv = rows.get(0);
        if (!p.getPartyId().equals(((Number) inv.get("party_id")).longValue())) {
            return "Fatura bu cariye ait değil";
        }
        if (!POSTED_STATUSES.contains("'" + inv.get("status") + "'")) {
            return "Fatura kapamaya uygun durumda değil (" + inv.get("status") + ")";
        }
        boolean salesNormal = "SALES".equals(inv.get("direction")) && !"IADE".equals(inv.get("invoice_type"));
        if ((p.getDirection() == PaymentDirection.COLLECTION) != salesNormal) {
            return p.getDirection() == PaymentDirection.COLLECTION
                    ? "Tahsilat yalnızca satış faturalarına kapatılır" : "Ödeme alış veya iade faturalarına kapatılır";
        }
        if (!p.getCurrencyCode().equals(inv.get("currency_code"))) {
            return "Fatura " + inv.get("currency_code") + ", fiş " + p.getCurrencyCode() + " cinsinden";
        }
        BigDecimal open = ((BigDecimal) inv.get("payable_amount")).subtract(allocations.allocatedToInvoice(a.invoiceId()));
        if (a.amount().compareTo(open) > 0) {
            return inv.get("invoice_no") + " faturasının açık tutarı " + open.toPlainString() + " (BR-10)";
        }
        return null;
    }

    private PaymentDto toDto(Payment p, boolean withAllocations) {
        Party party = partyService.findByIds(List.of(p.getPartyId())).get(p.getPartyId());
        String accountCode = p.getAccountId() == null ? null : treasury.find(p.getAccountId()).getCode();
        String chequeSerial = p.getChequeId() == null ? null
                : cheques.findById(p.getChequeId()).map(Cheque::getSerialNo).orElse(null);
        List<PaymentAllocation> list = allocations.findByPaymentIdOrderByIdAsc(p.getId());
        BigDecimal allocated = list.stream().map(PaymentAllocation::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<PaymentDto.Allocation> dtoAllocations = !withAllocations ? List.of() : list.stream()
                .map(a -> new PaymentDto.Allocation(a.getId(), a.getInvoiceId(), jdbc.queryForObject(
                        "select invoice_no from invoice where id = ?", String.class, a.getInvoiceId()),
                        a.getAmount(), a.getAllocatedAt())).toList();
        return new PaymentDto(p.getId(), p.getPaymentNo(), p.getDirection(), p.getMethod(), p.getStatus(), p.getPartyId(),
                party == null ? null : party.getCode(), party == null ? null : party.displayName(), p.getAccountId(),
                accountCode, p.getChequeId(), chequeSerial, p.getPaymentDate(), p.getAmount(), p.getCurrencyCode(),
                p.getExchangeRate(), allocated, p.getAmount().subtract(allocated), p.isAdvance(), p.getDescription(), dtoAllocations,
                withAllocations ? exchangeDifferences.of(p.getId()) : List.of(),
                p.getCreatedAt());
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
