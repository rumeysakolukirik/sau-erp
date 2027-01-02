package com.sau.erp.party.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.ReturnedAmountSql;
import com.sau.erp.common.api.ApiError.FieldViolation;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.common.idempotency.IdempotencyService;
import com.sau.erp.common.security.Roles;
import com.sau.erp.definition.repository.CurrencyRepository;
import com.sau.erp.party.domain.AddressType;
import com.sau.erp.party.domain.LegalType;
import com.sau.erp.party.domain.Party;
import com.sau.erp.party.domain.PartyAddress;
import com.sau.erp.party.domain.PartyContact;
import com.sau.erp.party.domain.PartyRole;
import com.sau.erp.party.domain.PartyTransaction;
import com.sau.erp.party.dto.AddressRequest;
import com.sau.erp.party.dto.BalanceDto;
import com.sau.erp.party.dto.ContactRequest;
import com.sau.erp.party.dto.PartyDetailDto;
import com.sau.erp.party.dto.PartyRequest;
import com.sau.erp.party.dto.PartySummaryDto;
import com.sau.erp.party.dto.StatementDto;
import com.sau.erp.party.dto.TransactionDto;
import com.sau.erp.party.dto.TransactionRequest;
import com.sau.erp.party.einvoice.TaxpayerStatusService.TaxpayerStatus;
import com.sau.erp.party.repository.PartyRepository;
import com.sau.erp.party.repository.PartyTransactionRepository;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Cari kart iş kuralları (İş Analiz §5.2 CAR-01..10, BR-01, BR-09, BR-15, BR-16). */
@Service
@Transactional(readOnly = true)
public class PartyService {

    private static final Logger log = LogManager.getLogger(PartyService.class);
    private static final String AUDIT_ENTITY = "PARTY";
    private static final IdempotencyService.Operation MANUAL_TXN =
            new IdempotencyService.Operation("POST /api/v1/parties/{id}/transactions", 201);

    /** Cari adresten gelir, gövdede yoktur; özete katılmazsa aynı anahtar başka caride ilk carinin kaydını döndürürdü. */
    private record ManualTransaction(Long partyId, TransactionRequest request) {
    }

    private final PartyRepository partyRepository;
    private final PartyTransactionRepository transactionRepository;
    private final CurrencyRepository currencyRepository;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final IdempotencyService idempotency;

    public PartyService(PartyRepository partyRepository, PartyTransactionRepository transactionRepository,
                        CurrencyRepository currencyRepository,
                        CurrentUserService currentUser, AuditService audit,
                        org.springframework.jdbc.core.JdbcTemplate jdbc, IdempotencyService idempotency) {
        this.partyRepository = partyRepository;
        this.transactionRepository = transactionRepository;
        this.currencyRepository = currencyRepository;
        this.currentUser = currentUser;
        this.audit = audit;
        this.jdbc = jdbc;
        this.idempotency = idempotency;
    }

    // ------------------------------------------------------------------ sorgular

    public PageResponse<PartySummaryDto> search(String q, PartyRole role, Boolean active, int page, int size) {
        Set<PartyRole> roles = role == null ? EnumSet.allOf(PartyRole.class)
                : role == PartyRole.BOTH ? EnumSet.of(PartyRole.BOTH)
                : EnumSet.of(role, PartyRole.BOTH);
        List<Boolean> actives = active == null ? List.of(true, false) : List.of(active);
        String pattern = com.sau.erp.common.text.SearchPatterns.contains(q);
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by("code"));
        return PageResponse.of(partyRepository.search(roles, actives, pattern, pageable), PartySummaryDto::from);
    }

    public PartyDetailDto get(Long id) {
        Party party = find(id);
        // BR-28: depo rolü bakiye ve risk bilgisini göremez; alanlar yanıta hiç yazılmaz
        boolean financeVisible = currentUser.hasRole(Roles.YONETICI) || currentUser.hasRole(Roles.MUHASEBE)
                || currentUser.hasRole(Roles.SATIS);
        return PartyDetailDto.from(party, financeVisible ? balanceOf(party) : null);
    }

    /** Carinin hareketlerini görme yetkisi; ekstre ve bakiye izi aynı kuralı kullanır. */
    public Party requireStatementAccess(Long id) {
        Party party = find(id);
        if (currentUser.hasRole(Roles.SATIS) && !currentUser.hasRole(Roles.MUHASEBE)
                && !currentUser.hasRole(Roles.YONETICI) && !party.getPartyRole().isCustomer()) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Satış rolü yalnızca müşteri ekstresi görebilir");
        }
        return party;
    }

    public StatementDto statement(Long id, LocalDate from, LocalDate to) {
        Party party = requireStatementAccess(id);
        LocalDate start = from != null ? from : LocalDate.now().withDayOfYear(1);
        LocalDate end = to != null ? to : LocalDate.now();
        if (start.isAfter(end)) {
            throw ValidationFailedException.of("from", "Başlangıç tarihi bitiş tarihinden sonra olamaz");
        }

        BigDecimal opening = transactionRepository.balanceTryBefore(id, start);
        BigDecimal running = opening;
        BigDecimal totalDebit = BigDecimal.ZERO;
        BigDecimal totalCredit = BigDecimal.ZERO;
        List<StatementDto.Line> lines = new ArrayList<>();
        for (PartyTransaction t : transactionRepository.findByPartyIdAndTxnDateBetweenOrderByTxnDateAscIdAsc(id, start, end)) {
            running = running.add(t.getDebitTry()).subtract(t.getCreditTry());
            totalDebit = totalDebit.add(t.getDebitTry());
            totalCredit = totalCredit.add(t.getCreditTry());
            lines.add(new StatementDto.Line(t.getId(), t.getTxnDate(), t.getDueDate(), t.getSourceType(),
                    t.getDescription(), t.getDebitTry(), t.getCreditTry(), running));
        }
        return new StatementDto(party.getId(), party.getCode(), party.displayName(), start, end,
                opening, totalDebit, totalCredit, running, lines);
    }

    /**
     * Risk kontrolü (BR-16, CAR-07): bakiye + vadesi gelmemiş müşteri çekleri. Satış faturası onayında çağrılır.
     */
    public BalanceDto riskAfter(Long partyId, BigDecimal additionalAmountTry) {
        Party party = find(partyId);
        BigDecimal balance = transactionRepository.balanceTry(partyId).add(additionalAmountTry);
        return toBalance(party.getRiskLimit(), balance, chequeRiskTry(partyId), overdueTry(partyId));
    }

    /**
     * Belge (irsaliye, fatura, tahsilat) düzenlenecek cariyi doğrular: aktif olmalı (BR-15)
     * ve belge yönüne uygun türde olmalı (satış belgesi → müşteri, alış belgesi → tedarikçi).
     */
    public Party requireForDocument(Long id, boolean asCustomer) {
        Party party = find(id);
        if (!party.isActive()) {
            throw new BusinessException("Pasif cari ile belge düzenlenemez: " + party.getCode() + " (BR-15)");
        }
        if (asCustomer ? !party.getPartyRole().isCustomer() : !party.getPartyRole().isSupplier()) {
            throw new BusinessException("Cari " + party.getCode() + " bu belge için uygun türde değil ("
                    + (asCustomer ? "müşteri" : "tedarikçi") + " olmalı)");
        }
        return party;
    }

    /** VKN/TCKN ile cari (gelen fatura eşleştirmesi, FKB-03). */
    public java.util.Optional<Party> findByTaxId(String taxId) {
        return taxId == null ? java.util.Optional.empty() : partyRepository.findFirstByTaxId(taxId);
    }

    /** E-postanın gönderenini tanıma (EPS-04). Bir adres birden çok kartta yazılı olabilir. */
    public List<Party> findActiveSuppliersByEmail(String email) {
        return email == null || email.isBlank() ? List.of() : partyRepository.findActiveSuppliersByEmail(email);
    }

    /** Liste ekranları için toplu cari okuma. */
    public Map<Long, Party> findByIds(java.util.Collection<Long> ids) {
        Map<Long, Party> map = new java.util.HashMap<>();
        partyRepository.findAllById(ids).forEach(p -> map.put(p.getId(), p));
        return map;
    }

    // ------------------------------------------------------------------ belge hareketleri

    /** Tahsilat/ödeme için cari: aktif olmalı (BR-15). */
    public Party requireActive(Long id) {
        Party party = find(id);
        if (!party.isActive()) {
            throw new BusinessException("Pasif cariye işlem yapılamaz: " + party.getCode() + " (BR-15)");
        }
        return party;
    }

    /** Tahsilat (alacak) veya ödeme (borç) cari hareketi. */
    @Transactional
    public void postPayment(Long partyId, Long paymentId, LocalDate date,
                            com.sau.erp.party.domain.TransactionSource source, String description,
                            BigDecimal debit, BigDecimal credit, String currency, BigDecimal rate, Long userId) {
        transactionRepository.save(PartyTransaction.forPayment(partyId, paymentId, date, source, description,
                debit, credit, currency, rate, userId));
    }

    /** İptal edilen tahsilat/ödemenin cari hareketlerini ters kayıtla geri alır. */
    @Transactional
    public int reversePayment(Long paymentId, LocalDate date, String description, Long userId) {
        var originals = transactionRepository.findUnreversedByPaymentId(paymentId);
        originals.forEach(t -> transactionRepository.save(t.reversal(date, description, userId)));
        return originals.size();
    }

    /** Kur farkı (BR-27), TL hareket: artı tutar cariye borç, eksi tutar alacak yazılır. Hareketin id'sini döner. */
    @Transactional
    public Long postExchangeDifference(Long partyId, Long paymentId, LocalDate date, String description,
                                       BigDecimal differenceTry, Long userId) {
        return transactionRepository.save(PartyTransaction.forPayment(partyId, paymentId, date,
                com.sau.erp.party.domain.TransactionSource.EXCHANGE_DIFFERENCE, description,
                differenceTry.max(BigDecimal.ZERO), differenceTry.negate().max(BigDecimal.ZERO), "TRY",
                BigDecimal.ONE, userId)).getId();
    }

    /** Tek bir hareketi ters kayıtla geri alır; daha önce ters çevrildiyse dokunmaz (BR-09). */
    @Transactional
    public void reverseTransaction(Long transactionId, LocalDate date, String description, Long userId) {
        if (!transactionRepository.existsByReversalOfId(transactionId)) {
            transactionRepository.findById(transactionId)
                    .ifPresent(t -> transactionRepository.save(t.reversal(date, description, userId)));
        }
    }

    /**
     * Çekten doğan cari hareket (karşılıksız çek). Döviz çekinde TL karşılığı, çeki cariye bağlayan
     * tahsilattaki kurla hesaplanır; böylece karşılıksız kayıt tahsilatın düşürdüğü tutarı aynen geri getirir.
     */
    @Transactional
    public void postCheque(Long partyId, Long chequeId, LocalDate date, String description, BigDecimal debit,
                           BigDecimal credit, String currency, Long userId) {
        BigDecimal rate = "TRY".equals(currency) ? BigDecimal.ONE : chequeRate(partyId, chequeId);
        transactionRepository.save(PartyTransaction.forCheque(partyId, chequeId, date, description, debit, credit,
                currency, rate, userId));
    }

    /** Çeki cariden alan (veya cariye veren) ilk ödeme fişinin kuru; bulunamazsa 1. */
    private BigDecimal chequeRate(Long partyId, Long chequeId) {
        List<BigDecimal> rates = jdbc.queryForList("""
                select p.exchange_rate from payment p
                where p.cheque_id = ? and p.party_id = ?
                order by p.id limit 1
                """, BigDecimal.class, chequeId, partyId);
        if (rates.isEmpty() || rates.get(0) == null) {
            log.warn("Çek {} için kur bulunamadı, 1 kabul edildi (cari={})", chequeId, partyId);
            return BigDecimal.ONE;
        }
        return rates.get(0);
    }

    /** Belirli tarih itibarıyla TL bakiye (mutabakat). */
    public BigDecimal balanceAsOf(Long partyId, LocalDate asOf) {
        find(partyId);
        return transactionRepository.balanceTryAsOf(partyId, asOf);
    }

    /** Fatura onayında cari hareket yazar (satış → borç, iade → alacak). */
    @Transactional
    public void postInvoice(Long partyId, Long invoiceId, LocalDate date, LocalDate dueDate,
                            com.sau.erp.party.domain.TransactionSource source, String description,
                            BigDecimal debit, BigDecimal credit, String currency, BigDecimal rate, Long userId) {
        transactionRepository.save(PartyTransaction.forInvoice(partyId, invoiceId, date, dueDate, source,
                description, debit, credit, currency, rate, userId));
    }

    /** Fatura iptal/ret edildiğinde o faturanın cari hareketlerini ters kayıtla geri alır (BR-09). */
    @Transactional
    public int reverseInvoice(Long invoiceId, LocalDate date, String description, Long userId) {
        var originals = transactionRepository.findByInvoiceIdAndSourceTypeNot(invoiceId,
                com.sau.erp.party.domain.TransactionSource.REVERSAL);
        originals.forEach(t -> transactionRepository.save(t.reversal(date, description, userId)));
        return originals.size();
    }

    // ------------------------------------------------------------------ komutlar

    @Transactional
    public PartyDetailDto create(PartyRequest req) {
        checkSalesRoleRestriction(req.partyRole());
        if (req.riskLimit() != null && !currentUser.hasRole(Roles.YONETICI)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Risk limitini yalnızca yönetici belirleyebilir");
        }
        String taxId = normalizeTaxId(req.taxId());
        validate(req, taxId, null);

        Long userId = currentUser.currentUserId();
        Party party = new Party(req.code().trim(), userId);
        apply(party, req, taxId);
        party = partyRepository.save(party);

        audit.record(AUDIT_ENTITY, party.getId(), "CREATE", null, snapshot(party), userId);
        log.info("Cari oluşturuldu: id={} kod={} tür={}", party.getId(), party.getCode(), party.getPartyRole());
        return PartyDetailDto.from(party, balanceOf(party));
    }

    @Transactional
    public PartyDetailDto update(Long id, PartyRequest req) {
        if (req.version() == null) {
            throw ValidationFailedException.of("version", "Güncellemede kayıt sürümü (version) zorunludur");
        }
        Party party = find(id);
        if (!party.getVersion().equals(req.version())) {
            throw new BusinessException(ErrorCode.CONCURRENT_UPDATE,
                    "Kayıt siz düzenlerken başka biri tarafından değiştirildi. Lütfen sayfayı yenileyin.");
        }
        checkSalesRoleRestriction(party.getPartyRole());
        checkSalesRoleRestriction(req.partyRole());

        BigDecimal oldRisk = party.getRiskLimit();
        boolean riskChanged = !sameAmount(oldRisk, req.riskLimit());
        if (riskChanged && !currentUser.hasRole(Roles.YONETICI)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Risk limitini yalnızca yönetici değiştirebilir");
        }
        String taxId = normalizeTaxId(req.taxId());
        validate(req, taxId, id);

        Map<String, Object> before = snapshot(party);
        Long userId = currentUser.currentUserId();
        party.setCode(req.code().trim());
        // Varsayılan adres tekilliği (kısmi unique index) için eski alt kayıtlar önce silinir
        party.clearChildren();
        partyRepository.saveAndFlush(party);
        apply(party, req, taxId);
        party.touch(userId);
        party = partyRepository.saveAndFlush(party);

        if (riskChanged) {
            audit.record(AUDIT_ENTITY, id, "RISK_LIMIT_CHANGE",
                    mapOf("riskLimit", oldRisk), mapOf("riskLimit", req.riskLimit()), userId);
        }
        audit.record(AUDIT_ENTITY, id, "UPDATE", before, snapshot(party), userId);
        return PartyDetailDto.from(party, balanceOf(party));
    }

    @Transactional
    public PartyDetailDto setActive(Long id, boolean active) {
        Party party = find(id);
        if (party.isActive() == active) {
            return PartyDetailDto.from(party, balanceOf(party));
        }
        Long userId = currentUser.currentUserId();
        party.setActive(active);
        party.touch(userId);
        audit.record(AUDIT_ENTITY, id, active ? "ACTIVATE" : "DEACTIVATE",
                mapOf("active", !active), mapOf("active", active), userId);
        log.info("Cari {}: id={} kod={}", active ? "aktifleştirildi" : "pasife alındı", id, party.getCode());
        return PartyDetailDto.from(party, balanceOf(party));
    }

    /** Aynı anahtarla gelen ikinci istek yeni hareket yazmaz, ilk hareketi döner. */
    @Transactional
    public TransactionDto addManualTransaction(String idempotencyKey, Long id, TransactionRequest req) {
        return idempotency.execute(idempotencyKey, MANUAL_TXN, new ManualTransaction(id, req),
                () -> addManualTransaction(id, req), TransactionDto::id,
                txnId -> transactionRepository.findById(txnId).map(TransactionDto::from)
                        .orElseThrow(() -> new NotFoundException("Cari hareket", txnId)));
    }

    private TransactionDto addManualTransaction(Long id, TransactionRequest req) {
        if (!req.sourceType().isManual()) {
            throw ValidationFailedException.of("sourceType",
                    "Elle yalnızca açılış (OPENING) veya düzeltme (ADJUSTMENT) hareketi girilebilir");
        }
        Party party = find(id);
        if (!party.isActive()) {
            throw new BusinessException("Pasif cariye hareket girilemez (BR-15)");
        }
        String currency = req.currencyCode() == null ? "TRY" : req.currencyCode();
        if (!currencyRepository.existsById(currency)) {
            throw ValidationFailedException.of("currencyCode", "Tanımlı olmayan para birimi: " + currency);
        }
        BigDecimal rate = "TRY".equals(currency) ? BigDecimal.ONE : req.exchangeRate();
        if (rate == null) {
            throw ValidationFailedException.of("exchangeRate", "Döviz cinsinden harekette kur zorunludur");
        }
        boolean debit = req.side() == TransactionRequest.Side.DEBIT;
        Long userId = currentUser.currentUserId();
        PartyTransaction txn = transactionRepository.save(PartyTransaction.of(
                id, req.txnDate(), req.dueDate(), req.sourceType(), req.description(),
                debit ? req.amount() : BigDecimal.ZERO, debit ? BigDecimal.ZERO : req.amount(),
                currency, rate, userId));

        audit.record(AUDIT_ENTITY, id, "MANUAL_TXN", null, mapOf(
                "transactionId", txn.getId(), "sourceType", req.sourceType().name(), "side", req.side().name(),
                "amount", req.amount(), "currency", currency), userId);
        log.info("Elle cari hareket: cari={} tür={} {} {} {}", party.getCode(), req.sourceType(), req.side(),
                req.amount(), currency);
        return TransactionDto.from(txn);
    }

    @Transactional(readOnly = true)
    public String taxIdOf(Long id) {
        return find(id).getTaxId();
    }

    /** Mükellefiyet sorgusunun sonucunu karta yazar; sorgu sürerken vergi numarası değiştiyse sonuç geçersizdir. */
    @Transactional
    public void recordEInvoiceStatus(TaxpayerStatus status) {
        Party party = find(status.partyId());
        if (!party.getTaxId().equals(status.taxId())) {
            throw new BusinessException(ErrorCode.CONCURRENT_UPDATE,
                    "Carinin vergi numarası bu sırada değişti; yeniden deneyin");
        }
        party.recordEInvoiceStatus(status.registered(), status.alias(), status.checkedAt());
        party.touch(currentUser.currentUserId());
        log.info("e-Fatura mükellefiyet sorgusu: cari={} sonuç={}", party.getCode(), status.registered());
    }

    // ------------------------------------------------------------------ yardımcılar

    private Party find(Long id) {
        return partyRepository.findById(id).orElseThrow(() -> new NotFoundException("Cari", id));
    }

    private BalanceDto balanceOf(Party party) {
        return party.getId() == null
                ? toBalance(party.getRiskLimit(), BigDecimal.ZERO)
                : toBalance(party.getRiskLimit(), transactionRepository.balanceTry(party.getId()),
                chequeRiskTry(party.getId()), overdueTry(party.getId()));
    }

    /** Bakiye ve risk limitinden kullanılabilir riski hesaplar (BR-16). */
    public static BalanceDto toBalance(BigDecimal riskLimit, BigDecimal balance) {
        return toBalance(riskLimit, balance, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    public static BalanceDto toBalance(BigDecimal riskLimit, BigDecimal balance, BigDecimal chequeRisk,
                                       BigDecimal overdue) {
        BigDecimal exposure = balance.max(BigDecimal.ZERO).add(chequeRisk);
        BigDecimal available = riskLimit == null ? null : riskLimit.subtract(exposure);
        boolean exceeded = available != null && available.signum() < 0;
        return new BalanceDto(balance, overdue, chequeRisk, riskLimit, available, exceeded);
    }

    /** Vadesi geçmiş açık satış faturaları (TL; kapama ve iade düşülmüş). */
    private BigDecimal overdueTry(Long partyId) {
        BigDecimal v = jdbc.queryForObject("""
                select coalesce(sum(greatest(i.payable_amount - coalesce(a.allocated, 0)
                           - coalesce(rt.returned, 0), 0) * i.exchange_rate), 0)
                from invoice i
                left join (select invoice_id, sum(amount) allocated from payment_allocation group by invoice_id) a
                       on a.invoice_id = i.id
                """ + ReturnedAmountSql.JOIN_OF_PARTY + """
                where i.party_id = ? and i.direction = 'SALES' and i.invoice_type <> 'IADE'
                  and i.status in ('APPROVED','SENT','DELIVERED','ACCEPTED','ERROR') and i.due_date < current_date
                """, BigDecimal.class, partyId, partyId);
        return v == null ? BigDecimal.ZERO : v.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /**
     * Carinin verdiği, henüz tahsil edilmemiş ve vadesi geçmemiş çek/senetler (TL).
     * Döviz çeki, cariden alındığı tahsilat fişinin kuruyla TL'ye çevrilir (bakiye de o kurla düşmüştür).
     */
    private BigDecimal chequeRiskTry(Long partyId) {
        BigDecimal v = jdbc.queryForObject("""
                select coalesce(sum(c.amount * case when c.currency_code = 'TRY' then 1 else coalesce(
                           (select p.exchange_rate from payment p
                            where p.cheque_id = c.id and p.party_id = c.party_id
                            order by p.id limit 1), 1) end), 0)
                from cheque c
                where c.party_id = ? and c.direction = 'RECEIVED'
                  and c.status in ('PORTFOLIO','IN_BANK','ENDORSED') and c.due_date >= current_date
                """, BigDecimal.class, partyId);
        return v == null ? BigDecimal.ZERO : v.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /** Satış rolü (yönetici/muhasebe değilse) yalnızca müşteri kartı yönetebilir. */
    private void checkSalesRoleRestriction(PartyRole role) {
        boolean salesOnly = currentUser.hasRole(Roles.SATIS)
                && !currentUser.hasRole(Roles.MUHASEBE) && !currentUser.hasRole(Roles.YONETICI);
        if (salesOnly && role != PartyRole.CUSTOMER) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Satış rolü yalnızca müşteri kartı oluşturup düzenleyebilir");
        }
    }

    private void validate(PartyRequest req, String taxId, Long selfId) {
        List<FieldViolation> errors = new ArrayList<>();
        if (req.legalType() == LegalType.CORPORATE && isBlank(req.title())) {
            errors.add(new FieldViolation("title", "Tüzel kişide unvan zorunludur"));
        }
        if (req.legalType() == LegalType.INDIVIDUAL) {
            if (isBlank(req.firstName())) errors.add(new FieldViolation("firstName", "Ad zorunludur"));
            if (isBlank(req.lastName())) errors.add(new FieldViolation("lastName", "Soyad zorunludur"));
        }
        String taxError = TaxIdValidator.validate(req.legalType(), taxId);
        if (taxError != null) {
            errors.add(new FieldViolation("taxId", taxError));
        }
        String currency = req.currencyCode() == null ? "TRY" : req.currencyCode();
        if (!currencyRepository.existsById(currency)) {
            errors.add(new FieldViolation("currencyCode", "Tanımlı olmayan para birimi: " + currency));
        }
        List<AddressRequest> addresses = Objects.requireNonNullElse(req.addresses(), List.of());
        for (AddressType type : AddressType.values()) {
            long defaults = addresses.stream().filter(a -> a.addressType() == type && a.isDefault()).count();
            if (defaults > 1) {
                errors.add(new FieldViolation("addresses", type + " türünde en fazla bir varsayılan adres olabilir"));
            }
        }
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }

        String code = req.code().trim();
        boolean codeTaken = selfId == null ? partyRepository.existsByCode(code)
                : partyRepository.existsByCodeAndIdNot(code, selfId);
        if (codeTaken) {
            throw new BusinessException(ErrorCode.CONFLICT, "Bu kodla kayıtlı bir cari zaten var: " + code);
        }
        if (!Party.FINAL_CONSUMER_TAX_ID.equals(taxId)) {
            var existing = selfId == null ? partyRepository.findFirstByTaxId(taxId)
                    : partyRepository.findFirstByTaxIdAndIdNot(taxId, selfId);
            existing.ifPresent(p -> {
                throw new BusinessException(ErrorCode.CONFLICT,
                        "Bu VKN/TCKN ile kayıtlı bir cari zaten var: " + p.getCode() + " - " + p.displayName());
            });
        }
    }

    private static void apply(Party party, PartyRequest req, String taxId) {
        party.applyIdentity(req.partyRole(), req.legalType(), trim(req.title()), trim(req.firstName()),
                trim(req.lastName()), taxId, trim(req.taxOffice()));
        party.applyCommercial(req.currencyCode() == null ? "TRY" : req.currencyCode(),
                req.paymentTermDays() == null ? 0 : req.paymentTermDays(), req.riskLimit());
        party.applyContactInfo(trim(req.email()), trim(req.phone()), trim(req.notes()));
        party.replaceAddresses(Objects.requireNonNullElse(req.addresses(), List.<AddressRequest>of()).stream()
                .map(a -> new PartyAddress(a.addressType(), a.addressLine().trim(), trim(a.district()), a.city().trim(),
                        trim(a.postalCode()), a.countryCode(), a.isDefault()))
                .toList());
        party.replaceContacts(Objects.requireNonNullElse(req.contacts(), List.<ContactRequest>of()).stream()
                .map(c -> new PartyContact(c.fullName().trim(), trim(c.jobTitle()), trim(c.phone()), trim(c.email())))
                .toList());
    }

    private static Map<String, Object> snapshot(Party p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", p.getCode());
        m.put("partyRole", p.getPartyRole().name());
        m.put("legalType", p.getLegalType().name());
        m.put("name", p.displayName());
        m.put("taxId", p.getTaxId());
        m.put("currencyCode", p.getCurrencyCode());
        m.put("paymentTermDays", p.getPaymentTermDays());
        m.put("riskLimit", p.getRiskLimit());
        m.put("active", p.isActive());
        return m;
    }

    private static Map<String, Object> mapOf(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private static boolean sameAmount(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    private static String normalizeTaxId(String taxId) {
        return taxId == null ? null : taxId.replaceAll("\\s", "");
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
