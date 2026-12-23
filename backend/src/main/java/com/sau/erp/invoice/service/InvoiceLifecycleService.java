package com.sau.erp.invoice.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.common.logging.RequestContext;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.common.security.Roles;
import com.sau.erp.definition.repository.UnitOfMeasureRepository;
import com.sau.erp.invoice.domain.Company;
import com.sau.erp.invoice.domain.DocumentKind;
import com.sau.erp.invoice.domain.EInvoiceSubmission;
import com.sau.erp.invoice.domain.Invoice;
import com.sau.erp.invoice.domain.InvoiceLine;
import com.sau.erp.invoice.domain.InvoiceProfile;
import com.sau.erp.invoice.domain.InvoiceSeries;
import com.sau.erp.invoice.domain.InvoiceStatus;
import com.sau.erp.invoice.domain.InvoiceStatusHistory;
import com.sau.erp.invoice.domain.InvoiceType;
import com.sau.erp.invoice.dto.InvoiceDetailDto;
import com.sau.erp.invoice.dto.ReceiverResponseRequest;
import com.sau.erp.invoice.integrator.IntegratorClient;
import com.sau.erp.invoice.repository.CompanyRepository;
import com.sau.erp.invoice.repository.EInvoiceSubmissionRepository;
import com.sau.erp.invoice.repository.InvoiceLineRepository;
import com.sau.erp.invoice.repository.InvoiceRepository;
import com.sau.erp.invoice.repository.InvoiceSeriesRepository;
import com.sau.erp.invoice.repository.InvoiceStatusHistoryRepository;
import com.sau.erp.invoice.ubl.UblInvoiceBuilder;
import com.sau.erp.party.domain.LegalType;
import com.sau.erp.party.domain.Party;
import com.sau.erp.party.domain.PartyAddress;
import com.sau.erp.party.domain.TransactionSource;
import com.sau.erp.party.dto.BalanceDto;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.stock.domain.Product;
import com.sau.erp.stock.service.DespatchService;
import com.sau.erp.stock.service.ProductService;
import com.sau.erp.stock.service.StockService;
import com.sau.erp.stock.service.WarehouseService;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Fatura yaşam döngüsü: onay (FKS-03/04/08), entegratöre gönderim ve yeniden gönderim (FKS-05/07),
 * durum takibi (FKS-06), ticari fatura kabul/ret (FKS-10) ve iptal.
 */
@Service
@Transactional
public class InvoiceLifecycleService {

    private static final Logger log = LogManager.getLogger(InvoiceLifecycleService.class);
    private static final ZoneId TR = ZoneId.of("Europe/Istanbul");
    /** Gönderilmiş e-Fatura iptal edilemez; bu durumlarda iade faturası düzenlenir. */
    private static final Set<InvoiceStatus> E_INVOICE_DELIVERED =
            EnumSet.of(InvoiceStatus.SENT, InvoiceStatus.DELIVERED, InvoiceStatus.ACCEPTED);

    private final InvoiceRepository repository;
    private final InvoiceService invoiceService;
    private final InvoiceLineRepository lineRepository;
    private final InvoiceSeriesRepository seriesRepository;
    private final InvoiceStatusHistoryRepository historyRepository;
    private final EInvoiceSubmissionRepository submissionRepository;
    private final CompanyRepository companyRepository;
    private final UnitOfMeasureRepository unitRepository;
    private final PartyService partyService;
    private final ProductService productService;
    private final WarehouseService warehouseService;
    private final StockService stockService;
    private final DespatchService despatchService;
    private final IntegratorClient integrator;
    private final ParameterService parameters;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final com.sau.erp.common.metrics.BusinessMetrics metrics;

    public InvoiceLifecycleService(InvoiceRepository repository, InvoiceService invoiceService,
                                   InvoiceLineRepository lineRepository, InvoiceSeriesRepository seriesRepository,
                                   InvoiceStatusHistoryRepository historyRepository,
                                   EInvoiceSubmissionRepository submissionRepository,
                                   CompanyRepository companyRepository, UnitOfMeasureRepository unitRepository,
                                   PartyService partyService, ProductService productService,
                                   WarehouseService warehouseService, StockService stockService,
                                   DespatchService despatchService, IntegratorClient integrator,
                                   ParameterService parameters, CurrentUserService currentUser, AuditService audit,
                                   org.springframework.jdbc.core.JdbcTemplate jdbc,
            com.sau.erp.common.metrics.BusinessMetrics metrics) {
        this.repository = repository;
        this.invoiceService = invoiceService;
        this.lineRepository = lineRepository;
        this.seriesRepository = seriesRepository;
        this.historyRepository = historyRepository;
        this.submissionRepository = submissionRepository;
        this.companyRepository = companyRepository;
        this.unitRepository = unitRepository;
        this.partyService = partyService;
        this.productService = productService;
        this.warehouseService = warehouseService;
        this.stockService = stockService;
        this.despatchService = despatchService;
        this.integrator = integrator;
        this.parameters = parameters;
        this.currentUser = currentUser;
        this.audit = audit;
        this.jdbc = jdbc;
        this.metrics = metrics;
    }

    // ------------------------------------------------------------------ onay

    public InvoiceDetailDto approve(Long id) {
        Invoice inv = invoiceService.find(id);
        InvoiceService.requireDraft(inv);
        if (inv.getLines().isEmpty()) {
            throw new BusinessException("Kalemi olmayan fatura onaylanamaz");
        }
        boolean isReturn = inv.getInvoiceType() == InvoiceType.IADE;
        if (!isReturn) {
            requireSecondPerson(inv);
        }
        Party party = partyService.requireForDocument(inv.getPartyId(), true);
        List<String> notes = new ArrayList<>();

        // BR-06: belge türü onay anında, alıcının güncel mükellefiyetine göre
        boolean registered = partyService.checkEInvoice(party.getId()).registered();
        DocumentKind kind = registered ? DocumentKind.E_INVOICE : DocumentKind.E_ARCHIVE;
        InvoiceProfile profile;
        if (!registered) {
            profile = InvoiceProfile.EARSIVFATURA;
        } else if (isReturn) {
            profile = InvoiceProfile.TEMELFATURA; // iade faturası ticari senaryoda gönderilmez
        } else if (inv.getProfile() != null) {
            profile = inv.getProfile();
        } else {
            profile = InvoiceProfile.valueOf(parameters.get("invoice.defaultProfile", "TEMELFATURA"));
        }

        // CAR-07 / BR-16: risk kontrolü (iade bakiyeyi azalttığı için kontrol edilmez)
        BigDecimal payableTry = inv.getPayableAmount().multiply(inv.getExchangeRate()).setScale(2, RoundingMode.HALF_UP);
        if (!isReturn) {
            BalanceDto risk = partyService.riskAfter(party.getId(), payableTry);
            if (risk.riskExceeded()) {
                boolean block = parameters.getBoolean("risk.blockOnExceed", false);
                if (block && !currentUser.hasRole(Roles.YONETICI)) {
                    throw new BusinessException("Risk limiti aşılıyor: kullanılabilir risk "
                            + risk.availableRisk().add(payableTry).toPlainString() + " TL, fatura " + payableTry
                            + " TL. Yönetici onayı gerekir (CAR-07)");
                }
                notes.add("UYARI: risk limiti aşıldı (kalan " + risk.availableRisk().toPlainString() + " TL)");
            }
        } else {
            revalidateReturnQuantities(inv);
        }

        // BR-05: irsaliyeden sonra en geç 7 gün
        if (!inv.getDespatchIds().isEmpty()) {
            int maxDays = Integer.parseInt(parameters.get(ParameterService.MAX_DAYS_AFTER_DESPATCH, "7",
                    inv.getIssueDate()));
            LocalDate latest = despatchDates(inv);
            if (latest != null && ChronoUnit.DAYS.between(latest, inv.getIssueDate()) > maxDays) {
                notes.add("UYARI: fatura irsaliyeden " + maxDays + " günden sonra düzenlendi (BR-05)");
            }
        }

        // Stok: irsaliyesiz ve stok takipli satırlar (STK-06)
        Map<Long, Product> products = new HashMap<>();
        Map<Long, BigDecimal> outgoing = new LinkedHashMap<>();
        for (InvoiceLine l : inv.getLines()) {
            if (l.getProductId() != null && l.getDespatchLineId() == null) {
                Product p = products.computeIfAbsent(l.getProductId(), productService::requireActive);
                if (p.movesStock() && !isReturn) {
                    outgoing.merge(p.getId(), l.getQuantity(), BigDecimal::add);
                }
            }
        }
        boolean needsWarehouse = products.values().stream().anyMatch(Product::movesStock);
        if (needsWarehouse) {
            if (inv.getWarehouseId() == null) {
                throw ValidationFailedException.of("warehouseId", "Stok takipli kalem için depo seçilmelidir");
            }
            warehouseService.requireActive(inv.getWarehouseId());
            if (!outgoing.isEmpty()) {
                stockService.ensureAvailable(outgoing, inv.getWarehouseId());
            }
        }

        // BR-03 / BR-04: numara ve ETTN
        InvoiceSeries series = series(kind, inv.getIssueDate().getYear());
        if (series.getLastIssueDate() != null && inv.getIssueDate().isBefore(series.getLastIssueDate())) {
            throw new BusinessException("Fatura tarihi " + inv.getIssueDate() + ", bu serideki son faturanın tarihinden ("
                    + series.getLastIssueDate() + ") önce olamaz (BR-04)");
        }
        String number = series.next(inv.getIssueDate());
        Long userId = currentUser.currentUserId();
        inv.approve(kind, profile, series.getId(), number, UUID.randomUUID(),
                LocalTime.now(TR).truncatedTo(ChronoUnit.SECONDS), userId);
        repository.flush();

        // Stok hareketleri
        String desc = (isReturn ? "Satış iadesi " : "Satış faturası ") + number + " · " + party.getCode();
        for (InvoiceLine l : inv.getLines()) {
            Product p = l.getProductId() == null ? null : products.get(l.getProductId());
            if (p != null && p.movesStock() && l.getDespatchLineId() == null) {
                if (isReturn) {
                    stockService.recordInvoiceReturn(p, inv.getWarehouseId(), inv.getIssueDate(), l.getQuantity(), l.getId(),
                            l.getOriginalLineId(), originalDespatchLine(l), desc, userId);
                } else {
                    stockService.recordInvoiceSale(p, inv.getWarehouseId(), inv.getIssueDate(), l.getQuantity(), l.getId(),
                            desc, userId);
                }
            }
        }
        // Cari hareket (BR-08: belge dövizi + TL karşılığı)
        partyService.postInvoice(party.getId(), inv.getId(), inv.getIssueDate(), inv.getDueDate(),
                isReturn ? TransactionSource.SALES_RETURN : TransactionSource.SALES_INVOICE, desc,
                isReturn ? BigDecimal.ZERO : inv.getPayableAmount(), isReturn ? inv.getPayableAmount() : BigDecimal.ZERO,
                inv.getCurrencyCode(), inv.getExchangeRate(), userId);
        // İrsaliye faturalanan miktarları
        despatchService.applyInvoiced(despatchDeltas(inv, BigDecimal.ONE));

        String note = kind + " / " + profile + (notes.isEmpty() ? "" : " · " + String.join(" · ", notes));
        history(inv, InvoiceStatus.DRAFT, InvoiceStatus.APPROVED, note, userId);
        metrics.invoiceApproved(kind.name(), inv.getInvoiceType().name(), payableTry);
        audit.record("INVOICE", id, "APPROVE", Map.of("status", "DRAFT"), Map.of("status", "APPROVED",
                "invoiceNo", number, "documentKind", kind.name(), "payable", inv.getPayableAmount()), userId);
        log.info("Fatura onaylandı: {} {} {} cari={} tutar={} {}", number, kind, profile, party.getCode(),
                inv.getPayableAmount(), inv.getCurrencyCode());
        return invoiceService.toDetail(inv);
    }

    // ------------------------------------------------------------------ gönderim ve durum

    public InvoiceDetailDto send(Long id) {
        Invoice inv = invoiceService.find(id);
        if (inv.getStatus() != InvoiceStatus.APPROVED && inv.getStatus() != InvoiceStatus.ERROR) {
            throw new BusinessException("Yalnızca onaylanmış veya hata almış fatura gönderilebilir (durum: "
                    + inv.getStatus() + ")");
        }
        Party party = partyService.findByIds(List.of(inv.getPartyId())).get(inv.getPartyId());
        String xml = ubl(inv);
        int attempt = (int) submissionRepository.countByInvoiceId(id) + 1;
        EInvoiceSubmission submission = new EInvoiceSubmission(id, attempt, integrator.name(), xml, traceId());
        IntegratorClient.SendResult result = integrator.send(inv.getDocumentKind().name(), party.getTaxId(),
                party.getEInvoiceAlias(), inv.getEttn(), xml);
        submission.complete(result.success(), result.envelopeId(), result.code(), result.message());
        submissionRepository.save(submission);
        metrics.invoiceSent(result.success());

        Long userId = currentUser.currentUserId();
        InvoiceStatus from = inv.getStatus();
        InvoiceStatus to = result.success() ? InvoiceStatus.SENT : InvoiceStatus.ERROR;
        inv.changeStatus(to, userId);
        history(inv, from, to, "Deneme " + attempt + ": " + result.code() + " " + result.message(), userId);
        if (result.success()) {
            log.info("Fatura gönderildi: {} deneme={} zarf={}", inv.getInvoiceNo(), attempt, result.envelopeId());
        } else {
            log.warn("Fatura gönderimi başarısız: {} deneme={} {} {}", inv.getInvoiceNo(), attempt, result.code(),
                    result.message());
        }
        return invoiceService.toDetail(inv);
    }

    /** Entegratörden teslim durumunu sorgular: SENT → DELIVERED. */
    public InvoiceDetailDto refreshStatus(Long id) {
        Invoice inv = invoiceService.find(id);
        if (inv.getStatus() != InvoiceStatus.SENT) {
            return invoiceService.toDetail(inv);
        }
        var last = submissionRepository.findByInvoiceIdOrderByAttemptNoAsc(id).stream()
                .filter(s -> s.getStatus() == EInvoiceSubmission.Status.SUCCESS).reduce((a, b) -> b);
        if (last.isPresent() && integrator.isDelivered(last.get().getEnvelopeId())) {
            Long userId = currentUser.currentUserId();
            inv.changeStatus(InvoiceStatus.DELIVERED, userId);
            history(inv, InvoiceStatus.SENT, InvoiceStatus.DELIVERED,
                    inv.getProfile() == InvoiceProfile.TICARIFATURA ? "Alıcıya ulaştı; kabul/ret yanıtı bekleniyor ("
                            + parameters.getInt(ParameterService.COMMERCIAL_RESPONSE_DAYS, 8) + " gün)"
                            : "Alıcıya ulaştı", userId);
        }
        return invoiceService.toDetail(inv);
    }

    /** Ticari faturaya alıcı yanıtı (FKS-10). Ret: stok ve cari hareketleri ters kayıtla geri alınır. */
    public InvoiceDetailDto receiverResponse(Long id, ReceiverResponseRequest req) {
        Invoice inv = invoiceService.find(id);
        if (inv.getProfile() != InvoiceProfile.TICARIFATURA || inv.getStatus() != InvoiceStatus.DELIVERED) {
            throw new BusinessException("Kabul/ret yanıtı yalnızca alıcıya ulaşmış ticari faturaya verilir");
        }
        Long userId = currentUser.currentUserId();
        if (req.accepted()) {
            inv.changeStatus(InvoiceStatus.ACCEPTED, userId);
            history(inv, InvoiceStatus.DELIVERED, InvoiceStatus.ACCEPTED, "Alıcı kabul etti", userId);
        } else {
            if (req.reason() == null || req.reason().isBlank()) {
                throw ValidationFailedException.of("reason", "Ret gerekçesi zorunludur");
            }
            reverse(inv, "Alıcı reddetti: " + inv.getInvoiceNo(), userId);
            inv.changeStatus(InvoiceStatus.REJECTED, userId);
            history(inv, InvoiceStatus.DELIVERED, InvoiceStatus.REJECTED, "Alıcı reddetti: " + req.reason(), userId);
        }
        audit.record("INVOICE", id, req.accepted() ? "RECEIVER_ACCEPT" : "RECEIVER_REJECT", null,
                Map.of("reason", req.reason() == null ? "" : req.reason()), userId);
        return invoiceService.toDetail(inv);
    }

    /**
     * İptal. Taslak doğrudan iptal edilir. e-Arşiv onaylı/gönderilmiş haliyle iptal edilebilir.
     * e-Fatura yalnızca alıcıya gönderilmeden (onaylı veya hata) iptal edilebilir; gönderilmişse iade düzenlenir.
     */
    public InvoiceDetailDto cancel(Long id, String reason) {
        Invoice inv = invoiceService.find(id);
        InvoiceStatus from = inv.getStatus();
        Long userId = currentUser.currentUserId();
        switch (from) {
            case CANCELLED, REJECTED -> throw new BusinessException("Fatura zaten " + from + " durumunda");
            case DRAFT -> { }
            default -> {
                if (inv.getDocumentKind() == DocumentKind.E_INVOICE && E_INVOICE_DELIVERED.contains(from)) {
                    throw new BusinessException("Alıcıya iletilmiş e-Fatura iptal edilemez; iade faturası düzenleyin");
                }
                // İade edilen kısım zaten geri alındı; asıl fatura da ters kaydedilirse stok ve cari iki kez düzelir
                requireArchiveCancelWindow(inv);
                Integer activeReturns = jdbc.queryForObject("""
                        select count(*) from invoice
                        where original_invoice_id = ? and status not in ('CANCELLED', 'REJECTED')
                        """, Integer.class, inv.getId());
                if (activeReturns != null && activeReturns > 0) {
                    throw new BusinessException("Faturaya bağlı iade faturası var; önce iadeyi iptal edin veya taslağı silin");
                }
                reverse(inv, "İptal: " + inv.getInvoiceNo(), userId);
            }
        }
        inv.changeStatus(InvoiceStatus.CANCELLED, userId);
        history(inv, from, InvoiceStatus.CANCELLED, reason == null || reason.isBlank() ? "İptal edildi" : reason, userId);
        audit.record("INVOICE", id, "CANCEL", Map.of("status", from.name()),
                Map.of("status", "CANCELLED", "reason", reason == null ? "" : reason), userId);
        log.info("Fatura iptal edildi: id={} no={} önceki durum={}", id, inv.getInvoiceNo(), from);
        return invoiceService.toDetail(inv);
    }

    /**
     * Alıcıya ulaşmasından sonra yanıt süresi (parametre, varsayılan 8 gün) geçmiş ve yanıt gelmemiş ticari satış faturalarını kabul edilmiş sayar (BR-11).
     * Zamanlanmış görev çağırır; asOf, testte ve yönetim ekranında tarih verilebilmesi içindir.
     */
    public int autoAcceptExpiredSales(java.time.Instant asOf) {
        Map<Long, Integer> expired = new LinkedHashMap<>();
        jdbc.query("""
                select i.id, min(h.changed_at) as delivered_at from invoice i
                join invoice_status_history h on h.invoice_id = i.id and h.to_status = 'DELIVERED'
                where i.direction = 'SALES' and i.status = 'DELIVERED' and i.profile = 'TICARIFATURA'
                group by i.id order by i.id
                """, rs -> {
            java.time.Instant delivered = rs.getTimestamp("delivered_at").toInstant();
            // Süre, belgenin ulaştığı gün geçerli olan parametreden okunur (BR-23)
            int days = Integer.parseInt(parameters.get(ParameterService.COMMERCIAL_RESPONSE_DAYS, "8",
                    LocalDate.ofInstant(delivered, TR)));
            if (delivered.isBefore(asOf.minus(days, ChronoUnit.DAYS))) {
                expired.put(rs.getLong("id"), days);
            }
        });
        expired.forEach((id, days) -> {
            Invoice inv = invoiceService.find(id);
            inv.changeStatus(InvoiceStatus.ACCEPTED, null);
            history(inv, InvoiceStatus.DELIVERED, InvoiceStatus.ACCEPTED,
                    days + " gün içinde yanıt gelmedi; kabul edilmiş sayıldı (BR-11)", null);
        });
        if (!expired.isEmpty()) {
            log.info("Süresi dolan {} ticari satış faturası kabul edilmiş sayıldı", expired.size());
        }
        return expired.size();
    }

    /** İtiraz işareti (BR-24): itirazlı faturaya vade hatırlatması gönderilmez. note boşsa itiraz kaldırılır. */
    public InvoiceDetailDto dispute(Long id, String note) {
        Invoice inv = invoiceService.find(id);
        if (!inv.getStatus().isPosted()) {
            throw new BusinessException("Yalnızca onaylanmış fatura itirazlı işaretlenebilir (durum: " + inv.getStatus() + ")");
        }
        Long userId = currentUser.currentUserId();
        boolean on = note != null && !note.isBlank();
        inv.markDisputed(on ? note.trim() : null, userId);
        history(inv, inv.getStatus(), inv.getStatus(), on ? "İtiraz: " + note.trim() : "İtiraz kaldırıldı", userId);
        audit.record("INVOICE", id, on ? "DISPUTE" : "DISPUTE_RESOLVED", null, Map.of("note", on ? note.trim() : ""), userId);
        return invoiceService.toDetail(inv);
    }

    /** Onaylı faturanın UBL-TR XML'i (onaydan önce numara/ETTN olmadığı için üretilmez). */
    @Transactional(readOnly = true)
    public String ublXml(Long id) {
        Invoice inv = invoiceService.find(id);
        if (inv.getEttn() == null) {
            throw new BusinessException("UBL belgesi onaydan sonra üretilir");
        }
        return ubl(inv);
    }

    // ------------------------------------------------------------------ yardımcılar

    /** BR-26: parametredeki tutarın üstündeki faturayı, taslağı hazırlayan veya son düzenleyen kişi onaylayamaz. */
    private void requireSecondPerson(Invoice inv) {
        BigDecimal limit = parameters.getDecimal(ParameterService.SELF_APPROVAL_LIMIT, new BigDecimal("50000"));
        BigDecimal amountTry = inv.getPayableAmount().multiply(inv.getExchangeRate()).setScale(2, RoundingMode.HALF_UP);
        Long userId = currentUser.currentUserId();
        if (amountTry.compareTo(limit) > 0 && userId != null
                && (userId.equals(inv.getCreatedBy()) || userId.equals(inv.getUpdatedBy()))) {
            throw new BusinessException(ErrorCode.FORBIDDEN, limit.toPlainString()
                    + " TL üstündeki faturayı, taslağı hazırlayandan farklı biri onaylamalıdır (BR-26)");
        }
    }

    /** BR-17: e-Arşiv fatura, alıcıya iletilmesinden sonra yalnızca parametredeki süre içinde iptal edilir. */
    private void requireArchiveCancelWindow(Invoice inv) {
        if (inv.getDocumentKind() != DocumentKind.E_ARCHIVE) {
            return;
        }
        LocalDate delivered = null;
        for (InvoiceStatusHistory h : historyRepository.findByInvoiceIdOrderByIdAsc(inv.getId())) {
            if (h.getFromStatus() != h.getToStatus()
                    && (h.getToStatus() == InvoiceStatus.SENT || h.getToStatus() == InvoiceStatus.DELIVERED)) {
                delivered = LocalDate.ofInstant(h.getChangedAt(), TR);   // teslim bilgisi varsa gönderimin yerine geçer
            }
        }
        if (delivered == null) {
            return;
        }
        int days = Integer.parseInt(parameters.get(ParameterService.E_ARCHIVE_CANCEL_DAYS, "8", delivered));
        if (LocalDate.now(TR).isAfter(delivered.plusDays(days))) {
            throw new BusinessException("e-Arşiv faturanın " + days + " günlük iptal süresi "
                    + delivered.plusDays(days).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"))
                    + " tarihinde doldu; iade faturası düzenleyin (BR-17)");
        }
    }

    private void reverse(Invoice inv, String description, Long userId) {
        Integer allocations = jdbc.queryForObject("select count(*) from payment_allocation where invoice_id = ?",
                Integer.class, inv.getId());
        if (allocations != null && allocations > 0) {
            throw new BusinessException("Faturaya tahsilat/ödeme kapatılmış; önce kapamayı kaldırın (BR-10)");
        }
        LocalDate today = LocalDate.now(TR);
        List<Long> lineIds = inv.getLines().stream().map(InvoiceLine::getId).toList();
        int stock = stockService.reverseInvoiceMovements(lineIds, today, description, userId);
        int party = partyService.reverseInvoice(inv.getId(), today, description, userId);
        despatchService.applyInvoiced(despatchDeltas(inv, BigDecimal.ONE.negate()));
        log.info("Fatura ters kaydı: {} stok={} cari={}", inv.getInvoiceNo(), stock, party);
    }

    /** İade edilen satır irsaliyeyle çıktıysa o irsaliye satırı. */
    private Long originalDespatchLine(InvoiceLine l) {
        return l.getOriginalLineId() == null ? null
                : lineRepository.findById(l.getOriginalLineId()).map(InvoiceLine::getDespatchLineId).orElse(null);
    }

    private Map<Long, BigDecimal> despatchDeltas(Invoice inv, BigDecimal sign) {
        Map<Long, BigDecimal> deltas = new LinkedHashMap<>();
        inv.getLines().stream().filter(l -> l.getDespatchLineId() != null)
                .forEach(l -> deltas.merge(l.getDespatchLineId(), l.getQuantity().multiply(sign), BigDecimal::add));
        return deltas;
    }

    private LocalDate despatchDates(Invoice inv) {
        LocalDate latest = null;
        for (Long despatchId : inv.getDespatchIds()) {
            LocalDate d = despatchService.get(despatchId).despatchDate();
            if (latest == null || d.isAfter(latest)) {
                latest = d;
            }
        }
        return latest;
    }

    /** İade miktarı orijinal satır bazında toplanarak kontrol edilir; aynı satır iadede birden çok kez geçebilir. */
    private void revalidateReturnQuantities(Invoice inv) {
        Map<Long, BigDecimal> totals = new LinkedHashMap<>();
        Map<Long, Integer> firstLineNo = new HashMap<>();
        for (InvoiceLine l : inv.getLines()) {
            totals.merge(l.getOriginalLineId(), l.getQuantity(), BigDecimal::add);
            firstLineNo.putIfAbsent(l.getOriginalLineId(), l.getLineNo());
        }
        for (Map.Entry<Long, BigDecimal> e : totals.entrySet()) {
            InvoiceLine original = lineRepository.findById(e.getKey()).orElseThrow();
            BigDecimal returnable = original.getQuantity().subtract(lineRepository.returnedQuantity(original.getId(), inv.getId()));
            if (e.getValue().compareTo(returnable) > 0) {
                throw new BusinessException("Satır " + firstLineNo.get(e.getKey()) + ": en fazla "
                        + returnable.max(BigDecimal.ZERO).stripTrailingZeros().toPlainString() + " iade edilebilir");
            }
        }
    }

    private InvoiceSeries series(DocumentKind kind, int year) {
        String prefix = parameters.get("invoice.prefix." + kind.name(), kind == DocumentKind.E_INVOICE ? "ERP" : "EAR");
        return seriesRepository.findForUpdate(prefix, (short) year)
                .orElseGet(() -> seriesRepository.saveAndFlush(new InvoiceSeries(prefix, kind, year)));
    }

    private void history(Invoice inv, InvoiceStatus from, InvoiceStatus to, String note, Long userId) {
        historyRepository.save(new InvoiceStatusHistory(inv.getId(), from, to, note, userId));
    }

    private String ubl(Invoice inv) {
        Company company = companyRepository.findFirstByOrderByIdAsc()
                .orElseThrow(() -> new BusinessException("Şirket bilgileri tanımlı değil (company)"));
        Party p = partyService.findByIds(List.of(inv.getPartyId())).get(inv.getPartyId());
        PartyAddress address = p.getAddresses().stream()
                .filter(a -> inv.getBillingAddressId() == null ? a.isDefaultAddress() : a.getId().equals(inv.getBillingAddressId()))
                .findFirst().orElse(p.getAddresses().isEmpty() ? null : p.getAddresses().get(0));
        var customer = new UblInvoiceBuilder.Customer(p.displayName(), p.getFirstName(), p.getLastName(),
                p.getLegalType() == LegalType.INDIVIDUAL, p.getTaxId(), p.getTaxOffice(),
                address == null ? null : address.getAddressLine(), address == null ? null : address.getDistrict(),
                address == null ? null : address.getCity(), p.getEmail());
        Map<Long, String> ublUnits = new HashMap<>();
        unitRepository.findAll().forEach(u -> ublUnits.put(u.getId(), u.getUblCode()));
        Map<Long, UblInvoiceBuilder.LineInfo> info = new HashMap<>();
        for (InvoiceLine l : inv.getLines()) {
            String code = l.getProductId() == null ? null : productService.find(l.getProductId()).getCode();
            info.put(l.getId(), new UblInvoiceBuilder.LineInfo(ublUnits.getOrDefault(l.getUnitId(), "C62"),
                    l.getDescription(), code));
        }
        Invoice original = inv.getOriginalInvoiceId() == null ? null : repository.findById(inv.getOriginalInvoiceId()).orElse(null);
        var supplier = new UblInvoiceBuilder.Supplier(company.getTitle(), company.getTaxId(), company.getTaxOffice(),
                company.getAddress(), company.getDistrict(), company.getCity(), company.getEmail());
        return UblInvoiceBuilder.build(inv, supplier, customer, info,
                original == null ? null : original.getInvoiceNo(), original == null ? null : original.getIssueDate());
    }

    private static String traceId() {
        return RequestContext.traceOrRequestId();
    }
}
