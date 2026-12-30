package com.sau.erp.invoice.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.common.metrics.BusinessMetrics;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.common.security.Roles;
import com.sau.erp.definition.service.CompanyService;
import com.sau.erp.invoice.domain.DocumentKind;
import com.sau.erp.invoice.domain.Invoice;
import com.sau.erp.invoice.domain.InvoiceLine;
import com.sau.erp.invoice.domain.InvoiceProfile;
import com.sau.erp.invoice.domain.InvoiceSeries;
import com.sau.erp.invoice.domain.InvoiceStatus;
import com.sau.erp.invoice.domain.InvoiceStatusHistory;
import com.sau.erp.invoice.domain.InvoiceType;
import com.sau.erp.invoice.dto.InvoiceDetailDto;
import com.sau.erp.invoice.repository.InvoiceLineRepository;
import com.sau.erp.invoice.repository.InvoiceRepository;
import com.sau.erp.invoice.repository.InvoiceSeriesRepository;
import com.sau.erp.invoice.repository.InvoiceStatusHistoryRepository;
import com.sau.erp.party.domain.Party;
import com.sau.erp.party.domain.TransactionSource;
import com.sau.erp.party.dto.BalanceDto;
import com.sau.erp.party.einvoice.TaxpayerStatusService;
import com.sau.erp.party.einvoice.TaxpayerStatusService.TaxpayerStatus;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Fatura onayı (FKS-03, BR-06). Alıcının mükellefiyeti dış servisten, onay işlemi başlamadan sorgulanır:
 * yavaş bir yanıt fatura serisinin kilidini ve veritabanı bağlantısını tutmaz. Servise ulaşılamazsa onay hiç başlamaz;
 * fatura taslak kalır, numara almaz ve yanlışlıkla e-Arşiv kesilmez.
 *
 * <p>Sınıfta bu yüzden {@code @Transactional} yoktur. Onay işlemini {@link TransactionTemplate} başlatır: aynı sınıfın
 * içinden çağrılan metotta {@code @Transactional} devreye girmez.
 */
@Service
public class InvoiceApprovalService {

    private static final Logger log = LogManager.getLogger(InvoiceApprovalService.class);
    private static final ZoneId TR = ZoneId.of("Europe/Istanbul");

    private final InvoiceRepository repository;
    private final InvoiceService invoiceService;
    private final InvoiceLineRepository lineRepository;
    private final InvoiceSeriesRepository seriesRepository;
    private final InvoiceStatusHistoryRepository historyRepository;
    private final TaxpayerStatusService taxpayers;
    private final PartyService partyService;
    private final ProductService productService;
    private final WarehouseService warehouseService;
    private final StockService stockService;
    private final DespatchService despatchService;
    private final CompanyService companies;
    private final ParameterService parameters;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final BusinessMetrics metrics;
    private final TransactionTemplate tx;

    public InvoiceApprovalService(InvoiceRepository repository, InvoiceService invoiceService,
                                  InvoiceLineRepository lineRepository, InvoiceSeriesRepository seriesRepository,
                                  InvoiceStatusHistoryRepository historyRepository, TaxpayerStatusService taxpayers,
                                  PartyService partyService, ProductService productService,
                                  WarehouseService warehouseService, StockService stockService,
                                  DespatchService despatchService, CompanyService companies,
                                  ParameterService parameters,
                                  CurrentUserService currentUser, AuditService audit, BusinessMetrics metrics,
                                  PlatformTransactionManager transactions) {
        this.repository = repository;
        this.invoiceService = invoiceService;
        this.lineRepository = lineRepository;
        this.seriesRepository = seriesRepository;
        this.historyRepository = historyRepository;
        this.taxpayers = taxpayers;
        this.partyService = partyService;
        this.productService = productService;
        this.warehouseService = warehouseService;
        this.stockService = stockService;
        this.despatchService = despatchService;
        this.companies = companies;
        this.parameters = parameters;
        this.currentUser = currentUser;
        this.audit = audit;
        this.metrics = metrics;
        this.tx = new TransactionTemplate(transactions);
    }

    public InvoiceDetailDto approve(Long id) {
        Invoice inv = invoiceService.find(id);
        InvoiceService.requireDraft(inv);
        TaxpayerStatus taxpayer = taxpayers.query(inv.getPartyId());
        return tx.execute(status -> approve(id, taxpayer));
    }

    /** Denetimlerin sırası kullanıcının ilk hangi hatayı göreceğini belirler; numara bütün denetimlerden sonra alınır. */
    private InvoiceDetailDto approve(Long id, TaxpayerStatus taxpayer) {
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
        requireSameReceiver(party, taxpayer);
        DocumentKind kind = taxpayer.registered() ? DocumentKind.E_INVOICE : DocumentKind.E_ARCHIVE;
        InvoiceProfile profile = profileFor(inv, kind, isReturn);

        List<String> notes = new ArrayList<>();
        BigDecimal payableTry = payableTry(inv);
        if (isReturn) {
            revalidateReturnQuantities(inv);
        } else {
            checkRisk(party, payableTry, notes);
        }
        warnIfLateAfterDespatch(inv, notes);
        Map<Long, Product> products = requireStock(inv, isReturn);

        InvoiceSeries series = seriesFor(kind, inv.getIssueDate());
        String number = series.next(inv.getIssueDate());
        Long userId = currentUser.currentUserId();
        inv.approve(kind, profile, series.getId(), number, UUID.randomUUID(),
                LocalTime.now(TR).truncatedTo(ChronoUnit.SECONDS), companies.current().getId(), userId);
        repository.flush();

        String desc = (isReturn ? "Satış iadesi " : "Satış faturası ") + number + " · " + party.getCode();
        recordStock(inv, products, isReturn, desc, userId);
        // Cari hareket (BR-08: belge dövizi + TL karşılığı)
        partyService.postInvoice(party.getId(), inv.getId(), inv.getIssueDate(), inv.getDueDate(),
                isReturn ? TransactionSource.SALES_RETURN : TransactionSource.SALES_INVOICE, desc,
                isReturn ? BigDecimal.ZERO : inv.getPayableAmount(), isReturn ? inv.getPayableAmount() : BigDecimal.ZERO,
                inv.getCurrencyCode(), inv.getExchangeRate(), userId);
        // İrsaliye faturalanan miktarları
        despatchService.applyInvoiced(inv.despatchDeltas(BigDecimal.ONE));

        String note = kind + " / " + profile + (notes.isEmpty() ? "" : " · " + String.join(" · ", notes));
        history(inv, InvoiceStatus.DRAFT, InvoiceStatus.APPROVED, note, userId);
        metrics.invoiceApproved(kind.name(), inv.getInvoiceType().name(), payableTry);
        audit.record("INVOICE", id, "APPROVE", Map.of("status", "DRAFT"), Map.of("status", "APPROVED",
                "invoiceNo", number, "documentKind", kind.name(), "payable", inv.getPayableAmount()), userId);
        log.info("Fatura onaylandı: {} {} {} cari={} tutar={} {}", number, kind, profile, party.getCode(),
                inv.getPayableAmount(), inv.getCurrencyCode());
        return invoiceService.toDetail(inv);
    }

    // ------------------------------------------------------------------ denetimler

    /** BR-26: parametredeki tutarın üstündeki faturayı, taslağı hazırlayan veya son düzenleyen kişi onaylayamaz. */
    private void requireSecondPerson(Invoice inv) {
        BigDecimal limit = parameters.getDecimal(ParameterService.SELF_APPROVAL_LIMIT, new BigDecimal("50000"));
        BigDecimal amountTry = payableTry(inv);
        Long userId = currentUser.currentUserId();
        if (amountTry.compareTo(limit) > 0 && userId != null
                && (userId.equals(inv.getCreatedBy()) || userId.equals(inv.getUpdatedBy()))) {
            throw new BusinessException(ErrorCode.FORBIDDEN, limit.toPlainString()
                    + " TL üstündeki faturayı, taslağı hazırlayandan farklı biri onaylamalıdır (BR-26)");
        }
    }

    /** Mükellefiyet, taslakta yazan alıcı için sorgulandı; alıcı bu sırada değiştiyse sonuç kullanılamaz. */
    private static void requireSameReceiver(Party party, TaxpayerStatus taxpayer) {
        if (!party.getId().equals(taxpayer.partyId()) || !party.getTaxId().equals(taxpayer.taxId())) {
            throw new BusinessException(ErrorCode.CONCURRENT_UPDATE,
                    "Faturanın alıcısı bu sırada değişti; yeniden onaylayın");
        }
    }

    /** BR-06: senaryo, onay anındaki belge türüne göre. */
    private InvoiceProfile profileFor(Invoice inv, DocumentKind kind, boolean isReturn) {
        if (kind == DocumentKind.E_ARCHIVE) {
            return InvoiceProfile.EARSIVFATURA;
        }
        if (isReturn) {
            return InvoiceProfile.TEMELFATURA; // iade faturası ticari senaryoda gönderilmez
        }
        return inv.getProfile() != null ? inv.getProfile()
                : InvoiceProfile.valueOf(parameters.get("invoice.defaultProfile", "TEMELFATURA"));
    }

    /** CAR-07 / BR-16: risk kontrolü. İade bakiyeyi azalttığı için kontrol edilmez. */
    private void checkRisk(Party party, BigDecimal payableTry, List<String> notes) {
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

    /** BR-05: irsaliyeden sonra en geç 7 gün. */
    private void warnIfLateAfterDespatch(Invoice inv, List<String> notes) {
        if (!inv.getDespatchIds().isEmpty()) {
            int maxDays = Integer.parseInt(parameters.get(ParameterService.MAX_DAYS_AFTER_DESPATCH, "7",
                    inv.getIssueDate()));
            LocalDate latest = despatchDates(inv);
            if (latest != null && ChronoUnit.DAYS.between(latest, inv.getIssueDate()) > maxDays) {
                notes.add("UYARI: fatura irsaliyeden " + maxDays + " günden sonra düzenlendi (BR-05)");
            }
        }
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

    /** İrsaliyesiz ve stok takipli satırlar için depo ve miktar denetimi (STK-06). @return satırlardaki ürünler */
    private Map<Long, Product> requireStock(Invoice inv, boolean isReturn) {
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
        return products;
    }

    // ------------------------------------------------------------------ numara ve kayıtlar

    /** BR-03 / BR-04: faturanın serisi, satırı kilitlenmiş olarak. */
    private InvoiceSeries seriesFor(DocumentKind kind, LocalDate issueDate) {
        InvoiceSeries series = series(kind, issueDate.getYear());
        if (series.getLastIssueDate() != null && issueDate.isBefore(series.getLastIssueDate())) {
            throw new BusinessException("Fatura tarihi " + issueDate + ", bu serideki son faturanın tarihinden ("
                    + series.getLastIssueDate() + ") önce olamaz (BR-04)");
        }
        return series;
    }

    private InvoiceSeries series(DocumentKind kind, int year) {
        String prefix = parameters.get("invoice.prefix." + kind.name(), kind == DocumentKind.E_INVOICE ? "ERP" : "EAR");
        return seriesRepository.findForUpdate(prefix, (short) year)
                .orElseGet(() -> seriesRepository.saveAndFlush(new InvoiceSeries(prefix, kind, year)));
    }

    private void recordStock(Invoice inv, Map<Long, Product> products, boolean isReturn, String desc, Long userId) {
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
    }

    /** İade edilen satır irsaliyeyle çıktıysa o irsaliye satırı. */
    private Long originalDespatchLine(InvoiceLine l) {
        return l.getOriginalLineId() == null ? null
                : lineRepository.findById(l.getOriginalLineId()).map(InvoiceLine::getDespatchLineId).orElse(null);
    }

    private static BigDecimal payableTry(Invoice inv) {
        return inv.getPayableAmount().multiply(inv.getExchangeRate()).setScale(2, RoundingMode.HALF_UP);
    }

    private void history(Invoice inv, InvoiceStatus from, InvoiceStatus to, String note, Long userId) {
        historyRepository.save(new InvoiceStatusHistory(inv.getId(), from, to, note, userId));
    }
}
