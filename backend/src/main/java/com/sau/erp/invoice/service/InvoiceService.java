package com.sau.erp.invoice.service;

import com.sau.erp.common.api.ApiError.FieldViolation;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.definition.domain.UnitOfMeasure;
import com.sau.erp.definition.domain.VatRate;
import com.sau.erp.definition.dto.ExchangeRateDto;
import com.sau.erp.definition.repository.CurrencyRepository;
import com.sau.erp.definition.repository.UnitOfMeasureRepository;
import com.sau.erp.definition.repository.VatRateRepository;
import com.sau.erp.definition.service.ExchangeRateService;
import com.sau.erp.invoice.domain.EInvoiceSubmission;
import com.sau.erp.invoice.domain.Invoice;
import com.sau.erp.invoice.domain.InvoiceDirection;
import com.sau.erp.invoice.domain.InvoiceLine;
import com.sau.erp.invoice.domain.InvoiceProfile;
import com.sau.erp.invoice.domain.InvoiceStatus;
import com.sau.erp.invoice.domain.InvoiceType;
import com.sau.erp.invoice.dto.FromDespatchRequest;
import com.sau.erp.invoice.dto.InvoiceDetailDto;
import com.sau.erp.invoice.dto.InvoiceLineRequest;
import com.sau.erp.invoice.dto.InvoiceRequest;
import com.sau.erp.invoice.dto.InvoiceSummaryDto;
import com.sau.erp.invoice.dto.ReturnRequest;
import com.sau.erp.invoice.repository.EInvoiceSubmissionRepository;
import com.sau.erp.invoice.repository.InvoiceLineRepository;
import com.sau.erp.invoice.repository.InvoiceRepository;
import com.sau.erp.invoice.repository.InvoiceStatusHistoryRepository;
import com.sau.erp.party.domain.Party;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.stock.domain.Product;
import com.sau.erp.stock.dto.DespatchLineForInvoice;
import com.sau.erp.stock.service.DespatchService;
import com.sau.erp.stock.service.ProductService;
import com.sau.erp.stock.service.WarehouseService;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Satış faturası taslakları ve sorgular (FKS-01, FKS-02, FKS-09, FKS-11). Onay: InvoiceApprovalService, iptal: InvoiceCancellationService. */
@Service
@Transactional(readOnly = true)
public class InvoiceService {

    private static final Logger log = LogManager.getLogger(InvoiceService.class);
    /** KDV %0 satırda istisna kodu verilmezse kullanılan GİB kodu: "351 - KDV İstisna Olmayan Diğer". */
    static final String DEFAULT_EXEMPTION_CODE = "351";

    private final InvoiceRepository repository;
    private final InvoiceLineRepository lineRepository;
    private final InvoiceStatusHistoryRepository historyRepository;
    private final EInvoiceSubmissionRepository submissionRepository;
    private final PartyService partyService;
    private final ProductService productService;
    private final WarehouseService warehouseService;
    private final DespatchService despatchService;
    private final UnitOfMeasureRepository unitRepository;
    private final VatRateRepository vatRateRepository;
    private final CurrencyRepository currencyRepository;
    private final ExchangeRateService exchangeRates;
    private final CurrentUserService currentUser;

    public InvoiceService(InvoiceRepository repository, InvoiceLineRepository lineRepository,
                          InvoiceStatusHistoryRepository historyRepository,
                          EInvoiceSubmissionRepository submissionRepository, PartyService partyService,
                          ProductService productService, WarehouseService warehouseService,
                          DespatchService despatchService, UnitOfMeasureRepository unitRepository,
                          VatRateRepository vatRateRepository, CurrencyRepository currencyRepository,
                          ExchangeRateService exchangeRates, CurrentUserService currentUser) {
        this.repository = repository;
        this.lineRepository = lineRepository;
        this.historyRepository = historyRepository;
        this.submissionRepository = submissionRepository;
        this.partyService = partyService;
        this.productService = productService;
        this.warehouseService = warehouseService;
        this.despatchService = despatchService;
        this.unitRepository = unitRepository;
        this.vatRateRepository = vatRateRepository;
        this.currencyRepository = currencyRepository;
        this.exchangeRates = exchangeRates;
        this.currentUser = currentUser;
    }

    // ------------------------------------------------------------------ sorgular

    /** Tarih filtresi verilmediğinde kullanılan uçlar (PostgreSQL'de null tarih parametresi tür belirsizliği yaratır). */
    static final LocalDate SEARCH_MIN_DATE = LocalDate.of(1900, 1, 1);
    static final LocalDate SEARCH_MAX_DATE = LocalDate.of(9999, 12, 31);

    public PageResponse<InvoiceSummaryDto> search(String q, InvoiceStatus status, Long partyId, LocalDate from,
                                                  LocalDate to, int page, int size) {
        if (from != null && to != null && from.isAfter(to)) {
            throw ValidationFailedException.of("from", "Başlangıç tarihi bitiş tarihinden sonra olamaz");
        }
        var statuses = status == null ? EnumSet.allOf(InvoiceStatus.class) : EnumSet.of(status);
        String pattern = com.sau.erp.common.text.SearchPatterns.contains(q);
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Order.desc("issueDate"), Sort.Order.desc("id")));
        var result = repository.search(InvoiceDirection.SALES, statuses, partyId == null ? 0L : partyId,
                from != null ? from : SEARCH_MIN_DATE, to != null ? to : SEARCH_MAX_DATE, pattern, pageable);
        Map<Long, Party> parties = partyService.findByIds(result.getContent().stream().map(Invoice::getPartyId).toList());
        return PageResponse.of(result, i -> {
            Party p = parties.get(i.getPartyId());
            return new InvoiceSummaryDto(i.getId(), i.getInvoiceNo(), i.getInvoiceType(), i.getDocumentKind(),
                    i.getProfile(), i.getStatus(), i.getIssueDate(), i.getDueDate(), i.getPartyId(),
                    p == null ? null : p.getCode(), p == null ? null : p.displayName(), i.getCurrencyCode(),
                    i.getPayableAmount());
        });
    }

    public InvoiceDetailDto get(Long id) {
        return toDetail(find(id));
    }

    /** Satırı işlem bitene kadar kilitler; gönderim, durum sorgusu ve iptal aynı anda çalışamaz. */
    public Invoice findForUpdate(Long id) {
        repository.lockById(id);
        return find(id);
    }

    public Invoice find(Long id) {
        Invoice inv = repository.findById(id).orElseThrow(() -> new NotFoundException("Fatura", id));
        if (inv.getDirection() != InvoiceDirection.SALES) {
            throw new NotFoundException("Satış faturası", id);
        }
        return inv;
    }

    // ------------------------------------------------------------------ taslak komutları

    @Transactional
    public InvoiceDetailDto create(InvoiceRequest req) {
        InvoiceType type = req.invoiceType() == null ? InvoiceType.SATIS : req.invoiceType();
        if (type == InvoiceType.IADE) {
            throw ValidationFailedException.of("invoiceType", "İade faturası satış faturasının 'İade' işlemiyle oluşturulur");
        }
        Invoice inv = new Invoice(InvoiceDirection.SALES, type, currentUser.currentUserId());
        applyRequest(inv, req, type, Map.of());
        inv = repository.save(inv);
        log.info("Satış faturası taslağı: id={} cari={} tutar={} {}", inv.getId(), inv.getPartyId(),
                inv.getPayableAmount(), inv.getCurrencyCode());
        return toDetail(inv);
    }

    @Transactional
    public InvoiceDetailDto update(Long id, InvoiceRequest req) {
        Invoice inv = find(id);
        requireDraft(inv);
        if (req.version() == null) {
            throw ValidationFailedException.of("version", "Güncellemede kayıt sürümü (version) zorunludur");
        }
        if (!inv.getVersion().equals(req.version())) {
            throw new BusinessException(ErrorCode.CONCURRENT_UPDATE,
                    "Kayıt siz düzenlerken başka biri tarafından değiştirildi. Lütfen sayfayı yenileyin.");
        }
        if (inv.getInvoiceType() == InvoiceType.IADE) {
            throw new BusinessException("İade taslağı düzenlenemez; silip yeniden oluşturun");
        }
        InvoiceType type = req.invoiceType() == null ? inv.getInvoiceType() : req.invoiceType();
        if (type == InvoiceType.IADE) {
            throw ValidationFailedException.of("invoiceType", "Fatura tipi İade yapılamaz");
        }
        // İrsaliyedeki mal o cariye teslim edildi; fatura başka cariye kesilemez
        if (!inv.getDespatchIds().isEmpty() && !inv.getPartyId().equals(req.partyId())) {
            throw ValidationFailedException.of("partyId", "İrsaliyeden oluşturulan faturada cari değiştirilemez");
        }
        Map<Long, DespatchLineForInvoice> allowed = inv.getDespatchIds().isEmpty() ? Map.of()
                : despatchService.linesForInvoicing(inv.getDespatchIds()).stream()
                .collect(Collectors.toMap(DespatchLineForInvoice::despatchLineId, Function.identity()));
        // Satır no tekilliği için eski satırlar önce silinir
        inv.replaceLines(List.of());
        repository.saveAndFlush(inv);
        inv.setInvoiceType(type);
        applyRequest(inv, req, type, allowed);
        inv.touch(currentUser.currentUserId());
        return toDetail(repository.saveAndFlush(inv));
    }

    @Transactional
    public void deleteDraft(Long id) {
        Invoice inv = find(id);
        requireDraft(inv);
        repository.delete(inv);
        log.info("Fatura taslağı silindi: id={}", id);
    }

    /** Onaylı satış irsaliyelerinin faturalanmamış kalemlerinden taslak (FKS-11). Stok irsaliyede düşmüştür. */
    @Transactional
    public InvoiceDetailDto fromDespatches(FromDespatchRequest req) {
        List<DespatchLineForInvoice> rows = despatchService.linesForInvoicing(req.despatchIds());
        if (rows.isEmpty()) {
            throw new BusinessException("Seçilen irsaliyelerde faturalanacak kalem kalmamış");
        }
        Long partyId = rows.get(0).partyId();
        List<InvoiceLineRequest> lines = rows.stream().map(r -> new InvoiceLineRequest(r.productId(), null,
                r.remaining(), null, null, null, null, null, null, null, r.despatchLineId())).toList();
        String notes = "İrsaliye: " + rows.stream().map(DespatchLineForInvoice::despatchNo).distinct()
                .collect(Collectors.joining(", "));
        LocalDate issueDate = req.issueDate() == null ? LocalDate.now() : req.issueDate();
        String currency = partyService.findByIds(List.of(partyId)).get(partyId).getCurrencyCode();
        BigDecimal rate = req.exchangeRate() != null ? req.exchangeRate()
                : exchangeRates.suggest(currency, issueDate).map(ExchangeRateDto::rate).orElse(null);
        InvoiceRequest draft = new InvoiceRequest(partyId, InvoiceType.SATIS, null, issueDate, null, null, null,
                currency, rate, notes, lines, null);

        Invoice inv = new Invoice(InvoiceDirection.SALES, InvoiceType.SATIS, currentUser.currentUserId());
        applyRequest(inv, draft, InvoiceType.SATIS, rows.stream()
                .collect(Collectors.toMap(DespatchLineForInvoice::despatchLineId, Function.identity())));
        inv.getDespatchIds().addAll(rows.stream().map(DespatchLineForInvoice::despatchId).distinct().toList());
        inv = repository.save(inv);
        log.info("İrsaliyeden fatura taslağı: id={} irsaliye={}", inv.getId(), inv.getDespatchIds());
        return toDetail(inv);
    }

    /** Satış faturasına bağlı iade taslağı (FKS-09). Fiyat, iskonto ve vergiler orijinal satırdan alınır. */
    @Transactional
    public InvoiceDetailDto createReturn(Long originalId, ReturnRequest req) {
        // Kilit: iade hazırlanırken asıl fatura iptal veya reddedilemez, aynı miktar iki kez iade edilemez
        Invoice original = findForUpdate(originalId);
        if (original.getInvoiceType() == InvoiceType.IADE) {
            throw new BusinessException("İade faturasının iadesi yapılamaz");
        }
        if (!original.getStatus().isPosted() || original.getStatus() == InvoiceStatus.ERROR) {
            throw new BusinessException("Yalnızca onaylanmış/gönderilmiş faturanın iadesi yapılabilir (durum: "
                    + original.getStatus() + ")");
        }
        if (req.issueDate().isBefore(original.getIssueDate())) {
            throw ValidationFailedException.of("issueDate", "İade tarihi fatura tarihinden önce olamaz");
        }
        Map<Long, InvoiceLine> originalLines = original.getLines().stream()
                .collect(Collectors.toMap(InvoiceLine::getId, Function.identity()));
        List<InvoiceLine> lines = new ArrayList<>();
        List<FieldViolation> errors = new ArrayList<>();
        // Aynı orijinal satır talepte birden çok kez geçebilir: önceki satırlarda istenen miktar da düşülür
        Map<Long, BigDecimal> requestedSoFar = new HashMap<>();
        for (int i = 0; i < req.lines().size(); i++) {
            ReturnRequest.Line r = req.lines().get(i);
            InvoiceLine ol = originalLines.get(r.originalLineId());
            if (ol == null) {
                errors.add(new FieldViolation("lines[" + i + "].originalLineId", "Satır bu faturaya ait değil"));
                continue;
            }
            BigDecimal returnable = ol.getQuantity().subtract(lineRepository.returnedQuantity(ol.getId(), 0L))
                    .subtract(requestedSoFar.getOrDefault(ol.getId(), BigDecimal.ZERO));
            if (r.quantity().compareTo(returnable) > 0) {
                errors.add(new FieldViolation("lines[" + i + "].quantity", "En fazla "
                        + returnable.max(BigDecimal.ZERO).stripTrailingZeros().toPlainString() + " iade edilebilir"));
                continue;
            }
            requestedSoFar.merge(ol.getId(), r.quantity(), BigDecimal::add);
            lines.add(new InvoiceLine(ol.getProductId(), ol.getDescription(), r.quantity(), ol.getUnitId(),
                    ol.getUnitPrice(), ol.getDiscountRate(), ol.getVatRate(), ol.getWithholdingCode(),
                    ol.getWithholdingRate(), ol.getExemptionCode(), null, ol.getId()));
        }
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
        Long warehouseId = req.warehouseId() != null ? req.warehouseId() : original.getWarehouseId();
        if (warehouseId != null) {
            warehouseService.requireActive(warehouseId);
        }
        Invoice inv = new Invoice(InvoiceDirection.SALES, InvoiceType.IADE, currentUser.currentUserId());
        inv.applyHeader(original.getPartyId(), original.getBillingAddressId(), warehouseId, req.issueDate(),
                req.issueDate(), original.getCurrencyCode(), original.getExchangeRate(), null,
                req.notes() == null ? "İade: " + original.getInvoiceNo() : req.notes());
        inv.setOriginalInvoiceId(original.getId());
        inv.replaceLines(lines);
        InvoiceCalculator.calculate(inv);
        inv = repository.save(inv);
        log.info("İade taslağı: id={} orijinal={}", inv.getId(), original.getInvoiceNo());
        return toDetail(inv);
    }

    // ------------------------------------------------------------------ yardımcılar

    static void requireDraft(Invoice inv) {
        if (inv.getStatus() != InvoiceStatus.DRAFT) {
            throw new BusinessException("Onaylanmış fatura düzenlenemez; iptal veya iade ile düzeltilir (BR-02)");
        }
    }

    private void applyRequest(Invoice inv, InvoiceRequest req, InvoiceType type,
                              Map<Long, DespatchLineForInvoice> allowedDespatchLines) {
        Party party = partyService.requireForDocument(req.partyId(), true);
        if (req.warehouseId() != null) {
            warehouseService.requireActive(req.warehouseId());
        }
        if (req.billingAddressId() != null
                && party.getAddresses().stream().noneMatch(a -> a.getId().equals(req.billingAddressId()))) {
            throw ValidationFailedException.of("billingAddressId", "Fatura adresi seçilen cariye ait değil");
        }
        String currency = req.currencyCode() != null ? req.currencyCode() : party.getCurrencyCode();
        if (!currencyRepository.existsById(currency)) {
            throw ValidationFailedException.of("currencyCode", "Tanımlı olmayan para birimi: " + currency);
        }
        BigDecimal rate = "TRY".equals(currency) ? BigDecimal.ONE : req.exchangeRate();
        if (rate == null) {
            throw ValidationFailedException.of("exchangeRate", "Döviz cinsinden faturada kur zorunludur (BR-08)");
        }
        if (req.profile() == InvoiceProfile.EARSIVFATURA) {
            throw ValidationFailedException.of("profile", "e-Arşiv senaryosu onayda otomatik belirlenir");
        }
        LocalDate due = req.dueDate() != null ? req.dueDate() : req.issueDate().plusDays(party.getPaymentTermDays());
        if (due.isBefore(req.issueDate())) {
            throw ValidationFailedException.of("dueDate", "Vade tarihi fatura tarihinden önce olamaz");
        }

        Map<Long, UnitOfMeasure> units = unitRepository.findAll().stream()
                .collect(Collectors.toMap(UnitOfMeasure::getId, Function.identity()));
        List<BigDecimal> vatRates = vatRateRepository.findAllByActiveTrueOrderByRateAsc().stream()
                .map(VatRate::getRate).toList();
        List<InvoiceLine> lines = new ArrayList<>();
        List<FieldViolation> errors = new ArrayList<>();
        Function<Product, BigDecimal> cardPrice = p -> cardPrice(p, currency, rate, req.issueDate());
        for (int i = 0; i < req.lines().size(); i++) {
            InvoiceLine line = buildLine(req.lines().get(i), "lines[" + i + "].", type, units, vatRates, cardPrice,
                    allowedDespatchLines, errors);
            if (line != null) {
                lines.add(line);
            }
        }
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
        inv.applyHeader(party.getId(), req.billingAddressId(), req.warehouseId(), req.issueDate(), due, currency, rate,
                req.profile(), req.notes() == null || req.notes().isBlank() ? null : req.notes().trim());
        inv.replaceLines(lines);
        InvoiceCalculator.calculate(inv);
    }

    /** Ürün kartındaki satış fiyatı, faturanın para biriminde. Kartta fiyat yoksa veya kur bilinmiyorsa null. */
    private BigDecimal cardPrice(Product p, String currency, BigDecimal rate, LocalDate issueDate) {
        if (p.getSalesPrice() == null || p.getCurrencyCode().equals(currency)) {
            return p.getSalesPrice();
        }
        BigDecimal cardRate = "TRY".equals(p.getCurrencyCode()) ? BigDecimal.ONE
                : exchangeRates.suggest(p.getCurrencyCode(), issueDate).map(ExchangeRateDto::rate).orElse(null);
        return cardRate == null ? null : p.getSalesPrice().multiply(cardRate).divide(rate, 4, RoundingMode.HALF_UP);
    }

    private InvoiceLine buildLine(InvoiceLineRequest r, String f, InvoiceType type, Map<Long, UnitOfMeasure> units,
                                  List<BigDecimal> vatRates, Function<Product, BigDecimal> cardPrice,
                                  Map<Long, DespatchLineForInvoice> allowedDespatch, List<FieldViolation> errors) {
        Product product = null;
        if (r.productId() != null) {
            product = productService.requireActive(r.productId());
        }
        Long unitId = product != null ? product.getUnit().getId() : r.unitId();
        String description = r.description() != null && !r.description().isBlank() ? r.description().trim()
                : product != null ? product.getName() : null;
        BigDecimal price = r.unitPrice() != null ? r.unitPrice() : product != null ? cardPrice.apply(product) : null;
        BigDecimal vat = r.vatRate() != null ? r.vatRate() : product != null ? product.getVatRate().getRate() : null;
        int before = errors.size();
        if (unitId == null || !units.containsKey(unitId)) errors.add(new FieldViolation(f + "unitId", "Birim seçilmelidir"));
        else if (product == null && !units.get(unitId).isActive()) errors.add(new FieldViolation(f + "unitId", "Pasif birim seçilemez"));
        if (description == null) errors.add(new FieldViolation(f + "description", "Açıklama veya ürün zorunludur"));
        if (price == null) {
            errors.add(new FieldViolation(f + "unitPrice", product == null || product.getSalesPrice() == null
                    ? "Birim fiyat zorunludur"
                    : "Karttaki fiyat " + product.getCurrencyCode() + "; bu tarih için kur bulunamadı, birim fiyatı elle yazın"));
        }
        if (vat == null || vatRates.stream().noneMatch(v -> v.compareTo(vat) == 0)) {
            errors.add(new FieldViolation(f + "vatRate", "Tanımlı ve aktif bir KDV oranı seçilmelidir"));
        }
        String exemption = blankToNull(r.exemptionCode());
        String whCode = blankToNull(r.withholdingCode());
        BigDecimal whRate = r.withholdingRate();
        switch (type) {
            case TEVKIFAT -> {
                if (whCode == null || whRate == null || whRate.signum() <= 0) {
                    errors.add(new FieldViolation(f + "withholdingCode", "Tevkifatlı faturada tevkifat kodu ve oranı zorunludur"));
                }
                if (vat != null && vat.signum() == 0) {
                    errors.add(new FieldViolation(f + "vatRate", "Tevkifat KDV'li satırda uygulanır"));
                }
            }
            case ISTISNA -> {
                if (vat != null && vat.signum() != 0) {
                    errors.add(new FieldViolation(f + "vatRate", "İstisna faturasında KDV %0 olmalıdır"));
                }
                if (exemption == null) {
                    errors.add(new FieldViolation(f + "exemptionCode", "İstisna faturasında istisna kodu zorunludur"));
                }
            }
            default -> {
                if (whCode != null || whRate != null) {
                    errors.add(new FieldViolation(f + "withholdingCode", "Tevkifat yalnızca TEVKIFAT tipli faturada girilir"));
                }
                if (vat != null && vat.signum() == 0 && exemption == null) {
                    exemption = DEFAULT_EXEMPTION_CODE;
                }
            }
        }
        if (r.despatchLineId() != null) {
            DespatchLineForInvoice d = allowedDespatch.get(r.despatchLineId());
            if (d == null) {
                errors.add(new FieldViolation(f + "despatchLineId", "İrsaliye satırı bu faturaya aktarılamaz"));
            } else if (!Objects.equals(d.productId(), r.productId())) {
                errors.add(new FieldViolation(f + "productId", "İrsaliye satırındaki ürün değiştirilemez"));
            } else if (r.quantity().compareTo(d.remaining()) > 0) {
                errors.add(new FieldViolation(f + "quantity", "İrsaliyede faturalanmamış miktar "
                        + d.remaining().stripTrailingZeros().toPlainString()));
            }
        }
        if (errors.size() > before) {
            return null;
        }
        return new InvoiceLine(product == null ? null : product.getId(), description, r.quantity(), unitId, price,
                r.discountRate(), vat, whCode, type == InvoiceType.TEVKIFAT ? whRate : null,
                vat.signum() == 0 ? exemption : null, r.despatchLineId(), null);
    }

    InvoiceDetailDto toDetail(Invoice inv) {
        Party party = partyService.findByIds(List.of(inv.getPartyId())).get(inv.getPartyId());
        String warehouseCode = inv.getWarehouseId() == null ? null : warehouseService.find(inv.getWarehouseId()).getCode();
        Map<Long, String> unitCodes = new HashMap<>();
        unitRepository.findAll().forEach(u -> unitCodes.put(u.getId(), u.getCode()));
        String originalNo = inv.getOriginalInvoiceId() == null ? null
                : repository.findById(inv.getOriginalInvoiceId()).map(Invoice::getInvoiceNo).orElse(null);
        List<InvoiceDetailDto.Line> lines = inv.getLines().stream().map(l -> new InvoiceDetailDto.Line(
                l.getId(), l.getLineNo(), l.getProductId(),
                l.getProductId() == null ? null : productService.find(l.getProductId()).getCode(),
                l.getDescription(), l.getQuantity(), l.getUnitId(), unitCodes.get(l.getUnitId()), l.getUnitPrice(),
                l.getDiscountRate(), l.getDiscountAmount(), l.getLineAmount(), l.getVatRate(), l.getVatAmount(),
                l.getWithholdingCode(), l.getWithholdingRate(), l.getWithholdingAmount(), l.getExemptionCode(),
                l.getDespatchLineId(), l.getOriginalLineId())).toList();
        List<InvoiceDetailDto.History> history = inv.getId() == null ? List.of()
                : historyRepository.findByInvoiceIdOrderByIdAsc(inv.getId()).stream()
                .map(h -> new InvoiceDetailDto.History(h.getFromStatus(), h.getToStatus(), h.getNote(), h.getChangedAt()))
                .toList();
        List<InvoiceDetailDto.Submission> submissions = inv.getId() == null ? List.of()
                : submissionRepository.findByInvoiceIdOrderByAttemptNoAsc(inv.getId()).stream()
                .map(EInvoiceSubmissionMapper::toDto).toList();
        return new InvoiceDetailDto(inv.getId(), inv.getInvoiceNo(), inv.getEttn(), inv.getInvoiceType(),
                inv.getDocumentKind(), inv.getProfile(), inv.getStatus(), inv.getIssueDate(), inv.getIssueTime(),
                inv.getDueDate(), inv.getPartyId(), party == null ? null : party.getCode(),
                party == null ? null : party.displayName(), party == null ? null : party.getTaxId(),
                party != null && party.isEInvoiceRegistered(), inv.getWarehouseId(), warehouseCode,
                inv.getCurrencyCode(), inv.getExchangeRate(), inv.getLineExtensionAmount(), inv.getDiscountTotal(),
                inv.getTaxExclusiveAmount(), inv.getVatTotal(), inv.getWithholdingTotal(), inv.getPayableAmount(),
                inv.getOriginalInvoiceId(), originalNo,
                // Tembel koleksiyon işlem içinde kopyalanır; aksi halde JSON'a yazarken oturum kapalı olur
                new java.util.LinkedHashSet<>(inv.getDespatchIds()), inv.getNotes(), inv.getVersion(),
                lines, history, submissions, inv.getApprovedAt(), inv.getCreatedAt(), inv.getDisputedAt(),
                inv.getDisputeNote());
    }

    /** Gönderim kaydını DTO'ya çevirir (XML hariç; XML ayrı uç noktadan). */
    static final class EInvoiceSubmissionMapper {
        static InvoiceDetailDto.Submission toDto(EInvoiceSubmission s) {
            return new InvoiceDetailDto.Submission(s.getAttemptNo(), s.getIntegrator(), s.getEnvelopeId(),
                    s.getStatus().name(), s.getResponseCode(), s.getResponseMessage(), s.getSentAt(), s.getRespondedAt(), s.getCheckedAt());
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
