package com.sau.erp.inbox.service;

import com.sau.erp.attachment.AttachmentService;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.inbox.domain.CheckOutcome;
import com.sau.erp.inbox.domain.InboxDocument;
import com.sau.erp.inbox.domain.InboxDocumentLine;
import com.sau.erp.inbox.domain.InboxSource;
import com.sau.erp.inbox.domain.InboxStatus;
import com.sau.erp.inbox.dto.InboxDetailDto;
import com.sau.erp.inbox.dto.InboxSummaryDto;
import com.sau.erp.inbox.dto.ManualInboxRequest;
import com.sau.erp.inbox.repository.InboxDocumentRepository;
import com.sau.erp.inbox.repository.InboxResponseOutbox;
import com.sau.erp.inbox.workflow.ApprovalWorkflow;
import com.sau.erp.invoice.repository.InvoiceRepository;
import com.sau.erp.party.domain.LegalType;
import com.sau.erp.party.domain.Party;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.party.service.TaxIdValidator;
import com.sau.erp.stock.service.ProductService;
import com.sau.erp.user.domain.AppUser;
import com.sau.erp.user.repository.AppUserRepository;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Gelen kutusu: belge alma, eşleştirme, kontrol, atama ve sorgular (FKB-01..04, FKB-09). */
@Service
@Transactional(readOnly = true)
public class InboxService {

    private static final Logger log = LogManager.getLogger(InboxService.class);
    static final ZoneId TR = ZoneId.of("Europe/Istanbul");

    private final InboxDocumentRepository repository;
    private final InboxCheckService checkService;
    private final PartyService partyService;
    private final ProductService productService;
    private final AttachmentService attachmentService;
    private final AppUserRepository userRepository;
    private final InvoiceRepository invoiceRepository;
    private final ApprovalWorkflow workflow;
    private final InboxResponseOutbox responses;
    private final ParameterService parameters;
    private final com.sau.erp.common.metrics.BusinessMetrics metrics;

    public InboxService(InboxDocumentRepository repository, InboxCheckService checkService, PartyService partyService,
                        ProductService productService, AttachmentService attachmentService,
                        AppUserRepository userRepository, InvoiceRepository invoiceRepository,
                        ApprovalWorkflow workflow, InboxResponseOutbox responses,
                        ParameterService parameters,
            com.sau.erp.common.metrics.BusinessMetrics metrics) {
        this.repository = repository;
        this.checkService = checkService;
        this.partyService = partyService;
        this.productService = productService;
        this.attachmentService = attachmentService;
        this.userRepository = userRepository;
        this.invoiceRepository = invoiceRepository;
        this.workflow = workflow;
        this.responses = responses;
        this.parameters = parameters;
        this.metrics = metrics;
    }

    // ------------------------------------------------------------------ sorgular

    public PageResponse<InboxSummaryDto> search(InboxStatus status, InboxSource source, Long assignedTo,
                                                boolean openOnly, int page, int size) {
        var statuses = status != null ? EnumSet.of(status)
                : openOnly ? EnumSet.of(InboxStatus.NEW, InboxStatus.IN_REVIEW, InboxStatus.PENDING_APPROVAL)
                : EnumSet.allOf(InboxStatus.class);
        var sources = source == null ? EnumSet.allOf(InboxSource.class) : EnumSet.of(source);
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Order.asc("responseDeadline").nullsLast(), Sort.Order.desc("receivedAt")));
        var result = repository.search(statuses, sources, assignedTo == null ? 0L : assignedTo, pageable);
        Map<Long, Party> parties = partyService.findByIds(result.getContent().stream()
                .map(InboxDocument::getPartyId).filter(Objects::nonNull).toList());
        Map<Long, String> users = userNames();
        LocalDate today = LocalDate.now(TR);
        return PageResponse.of(result, d -> {
            Party p = d.getPartyId() == null ? null : parties.get(d.getPartyId());
            int fails = (int) d.getChecks().stream().filter(c -> c.getResult() == CheckOutcome.FAIL).count();
            int warns = (int) d.getChecks().stream().filter(c -> c.getResult() == CheckOutcome.WARN).count();
            return new InboxSummaryDto(d.getId(), d.getSource(), d.getStatus(), d.getReceivedAt(), d.getSenderTaxId(),
                    d.getSenderTitle(), d.getPartyId(), p == null ? null : p.getCode(), d.getInvoiceNo(), d.getProfile(),
                    d.getIssueDate(), d.getCurrencyCode(), d.getPayableAmount(), d.getResponseDeadline(),
                    daysLeft(d, today), fails, warns, d.getAssignedTo(), users.get(d.getAssignedTo()));
        });
    }

    public InboxDetailDto get(Long id) {
        return toDetail(find(id));
    }

    public InboxDocument find(Long id) {
        return repository.findById(id).orElseThrow(() -> new NotFoundException("Gelen belge", id));
    }

    /** Satırı kilitleyerek okur; aynı belge üzerindeki kararlar sıraya girer. */
    @Transactional
    public InboxDocument findForUpdate(Long id) {
        return repository.findByIdForUpdate(id).orElseThrow(() -> new NotFoundException("Gelen belge", id));
    }

    @Transactional(readOnly = true)
    public String rawXml(Long id) {
        InboxDocument d = find(id);
        if (d.getRawXml() == null) {
            throw new NotFoundException("Belgenin XML içeriği", id);
        }
        return d.getRawXml();
    }

    // ------------------------------------------------------------------ belge alma

    /**
     * Entegratörden gelen e-Fatura (UBL-TR XML). Gerçekte entegratör çağırır; sahte entegratörle
     * bu uç noktaya XML gönderilerek simüle edilir. Ticari faturada yanıt süresi alındığı günden başlar (parametre, varsayılan 8 gün).
     */
    @Transactional
    public InboxDetailDto receiveEInvoice(String xml) {
        UblInvoiceParser.Parsed p = UblInvoiceParser.parse(xml);
        var existing = repository.findByEttn(p.ettn());
        if (existing.isPresent()) {
            return officialCopy(existing.get(), xml, p);
        }
        return receive(fromUbl(InboxSource.E_INVOICE, xml, p));
    }

    /** E-postayla gelen XML fatura (EPS-04). Dosyası da belgede durur. */
    @Transactional
    public InboxDetailDto receiveFromMail(String xml, Long attachmentId) {
        InboxDocument d = fromUbl(InboxSource.EMAIL, xml, UblInvoiceParser.parse(xml));
        d.setAttachmentId(attachmentId);
        return receive(d);
    }

    /** E-postadaki PDF, aynı e-postadaki XML faturanın okunabilir görüntüsüdür; belgede XML dosyası yerine o gösterilir. */
    @Transactional
    public void showAttachment(Long id, Long attachmentId) {
        find(id).setAttachmentId(attachmentId);
    }

    /**
     * Aynı e-Fatura önce e-postayla gelmiş olabilir. Belge hâlâ açıksa ikinci kayıt açılmaz, resmî e-Faturaya dönüşür ve
     * yanıt süresi başlar. Tutarı değişmiş belge onay bekliyorsa dönüştürülmez: yönetici gördüğü tutarı onaylamalıdır.
     */
    private InboxDetailDto officialCopy(InboxDocument d, String xml, UblInvoiceParser.Parsed p) {
        boolean same = p.senderTaxId().equals(d.getSenderTaxId()) && p.invoiceNo().equals(d.getInvoiceNo())
                && p.currencyCode().equals(d.getCurrencyCode()) && p.payableAmount().compareTo(d.getPayableAmount()) == 0;
        boolean convertible = d.getSource() == InboxSource.EMAIL && d.getStatus().isOpen()
                && (same || d.getStatus() != InboxStatus.PENDING_APPROVAL);
        if (!convertible) {
            throw new BusinessException(ErrorCode.CONFLICT, "Bu ETTN ile belge gelen kutusunda zaten var: " + p.ettn());
        }
        d.replaceLines(List.of());
        repository.saveAndFlush(d);
        applyUbl(d, p);
        d.becomeEInvoice(xml);
        prepare(d);
        recheck(d);
        log.info("E-postayla gelen fatura resmî e-Faturaya dönüştü: id={} no={}", d.getId(), d.getInvoiceNo());
        return toDetail(repository.saveAndFlush(d));
    }

    private static InboxDocument fromUbl(InboxSource source, String xml, UblInvoiceParser.Parsed p) {
        InboxDocument d = new InboxDocument(source);
        applyUbl(d, p);
        d.setRawXml(xml);
        return d;
    }

    private static void applyUbl(InboxDocument d, UblInvoiceParser.Parsed p) {
        d.applyHeader(p.senderTaxId(), truncate(p.senderTitle(), 250), p.invoiceNo(), p.ettn(), p.profile(), p.invoiceType(),
                p.issueDate(), null, p.currencyCode(), p.exchangeRate(), p.taxExclusiveAmount(), p.vatTotal(),
                p.payableAmount());
        d.replaceLines(p.lines().stream().map(l -> new InboxDocumentLine(truncate(l.description(), 500),
                truncate(l.sellerItemCode(), 50), l.quantity(), truncate(l.unitCode(), 5), l.unitPrice(),
                l.lineAmount(), l.vatRate(), l.vatAmount())).toList());
    }

    /** E-postayla gelen PDF'in elle girilen bilgileri (EPS-04). Kaynak ve dosya e-postadan alınır, istekten değil. */
    @Transactional
    public InboxDetailDto createFromMail(ManualInboxRequest req, Long attachmentId) {
        InboxDocument d = new InboxDocument(InboxSource.EMAIL);
        applyManual(d, req);
        d.setAttachmentId(attachmentId);
        return receive(d);
    }

    /** E-posta veya kâğıt ile gelen fatura (FKB-02); dosya önceden /attachments ile yüklenir. */
    @Transactional
    public InboxDetailDto createManual(ManualInboxRequest req) {
        if (req.source() == InboxSource.E_INVOICE) {
            throw ValidationFailedException.of("source", "e-Fatura XML ile alınır (/inbox/e-invoices)");
        }
        InboxDocument d = new InboxDocument(req.source());
        applyManual(d, req);
        if (req.ettn() != null && repository.existsByEttn(req.ettn())) {
            throw new BusinessException(ErrorCode.CONFLICT, "Bu ETTN ile belge gelen kutusunda zaten var");
        }
        return receive(d);
    }

    @Transactional
    public InboxDetailDto updateManual(Long id, ManualInboxRequest req) {
        InboxDocument d = find(id);
        if (d.getSource() == InboxSource.E_INVOICE) {
            throw new BusinessException("e-Fatura içeriği değiştirilemez; yalnızca eşleştirme yapılabilir");
        }
        requireOpen(d);
        if (req.source() == InboxSource.E_INVOICE) {
            throw ValidationFailedException.of("source", "Kaynak e-Fatura yapılamaz");
        }
        String previousTaxId = d.getSenderTaxId();
        d.replaceLines(List.of());
        repository.saveAndFlush(d);
        applyManual(d, req);
        // Gönderen VKN/TCKN düzeltildiyse eski cari eşleşmesi geçersizdir: yeni numarayla yeniden eşleştir.
        if (!Objects.equals(previousTaxId, d.getSenderTaxId())) {
            d.setPartyId(partyService.findByTaxId(d.getSenderTaxId()).map(Party::getId).orElse(null));
        }
        // Satırlar yeniden oluşturuldu; ürün eşleşmeleri belge alınırken olduğu gibi kodla yeniden kurulur.
        matchProducts(d);
        recheck(d);
        return toDetail(repository.saveAndFlush(d));
    }

    /** Yanıt süresi, tedarikçi ve ürün eşleşmeleri. */
    private void prepare(InboxDocument d) {
        if (d.isCommercial()) {
            d.setResponseDeadline(LocalDate.now(TR).plusDays(
                    parameters.getInt(ParameterService.COMMERCIAL_RESPONSE_DAYS, 8)));
        }
        partyService.findByTaxId(d.getSenderTaxId()).ifPresent(p -> d.setPartyId(p.getId()));
        matchProducts(d);
    }

    private InboxDetailDto receive(InboxDocument d) {
        prepare(d);
        InboxDocument saved = repository.save(d);
        recheck(saved);
        saved.changeStatus(InboxStatus.IN_REVIEW);
        workflow.start(saved);
        metrics.inboxReceived(saved.getSource().name());
        log.info("Gelen kutusu: id={} kaynak={} gönderen={} no={} tutar={} {} senaryo={}", saved.getId(),
                saved.getSource(), saved.getSenderTaxId(), saved.getInvoiceNo(), saved.getPayableAmount(),
                saved.getCurrencyCode(), saved.getProfile());
        return toDetail(saved);
    }

    // ------------------------------------------------------------------ eşleştirme ve atama

    /** Satırları satıcı ürün koduyla (ürün kodu veya barkod) aktif ürün kartlarına eşleştirir. */
    private void matchProducts(InboxDocument d) {
        d.getLines().forEach(l -> productService.findActiveByCodeOrBarcode(l.getSellerItemCode())
                .ifPresent(p -> l.matchProduct(p.getId())));
    }

    @Transactional
    public InboxDetailDto matchParty(Long id, Long partyId) {
        InboxDocument d = find(id);
        requireOpen(d);
        Party party = partyService.requireForDocument(partyId, false);
        if (d.getSenderTaxId() != null && !d.getSenderTaxId().equals(party.getTaxId())) {
            throw new BusinessException("Seçilen carinin VKN/TCKN'si (" + party.getTaxId()
                    + ") belgedeki gönderenle (" + d.getSenderTaxId() + ") aynı değil");
        }
        d.setPartyId(party.getId());
        recheck(d);
        return toDetail(d);
    }

    @Transactional
    public InboxDetailDto matchProduct(Long id, Long lineId, Long productId) {
        InboxDocument d = find(id);
        requireOpen(d);
        InboxDocumentLine line = d.getLines().stream().filter(l -> l.getId().equals(lineId)).findFirst()
                .orElseThrow(() -> new NotFoundException("Belge satırı", lineId));
        line.matchProduct(productId == null ? null : productService.requireActive(productId).getId());
        recheck(d);
        return toDetail(d);
    }

    @Transactional
    public InboxDetailDto assign(Long id, Long userId) {
        InboxDocument d = find(id);
        requireOpen(d);
        if (userId != null && userRepository.findById(userId).filter(AppUser::isActive).isEmpty()) {
            throw ValidationFailedException.of("id", "Aktif kullanıcı bulunamadı");
        }
        d.assignTo(userId);
        return toDetail(d);
    }

    @Transactional
    public InboxDetailDto recheck(Long id) {
        InboxDocument d = find(id);
        // Karar verilmiş belgenin kontrolleri, kararın dayandığı kayıttır; sonradan yeniden yazılmaz.
        requireOpen(d);
        recheck(d);
        return toDetail(d);
    }

    void recheck(InboxDocument d) {
        boolean activeSupplier = d.getPartyId() != null && partyService.findByIds(List.of(d.getPartyId())).values()
                .stream().anyMatch(p -> p.isActive() && p.getPartyRole().isSupplier());
        d.replaceChecks(checkService.run(d, activeSupplier, LocalDate.now(TR)));
    }

    static void requireOpen(InboxDocument d) {
        if (!d.getStatus().isOpen()) {
            throw new BusinessException("Belge " + d.getStatus() + " durumunda; değiştirilemez");
        }
    }

    // ------------------------------------------------------------------ yardımcılar

    private void applyManual(InboxDocument d, ManualInboxRequest req) {
        LegalType type = req.senderTaxId().length() == 10 ? LegalType.CORPORATE : LegalType.INDIVIDUAL;
        String taxError = TaxIdValidator.validate(type, req.senderTaxId());
        if (taxError != null) {
            throw ValidationFailedException.of("senderTaxId", taxError);
        }
        if (req.attachmentId() != null) {
            attachmentService.find(req.attachmentId());
        }
        String currency = req.currencyCode() == null ? "TRY" : req.currencyCode();
        BigDecimal rate = "TRY".equals(currency) ? BigDecimal.ONE : req.exchangeRate();
        if (rate == null) {
            throw ValidationFailedException.of("exchangeRate", "Döviz cinsinden faturada kur zorunludur");
        }
        List<InboxDocumentLine> lines = req.lines().stream().map(l -> {
            BigDecimal amount = l.quantity().multiply(l.unitPrice()).setScale(2, RoundingMode.HALF_UP);
            BigDecimal vat = amount.multiply(l.vatRate()).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
            return new InboxDocumentLine(l.description().trim(), blank(l.sellerItemCode()), l.quantity(),
                    l.unitCode() == null ? "C62" : l.unitCode(), l.unitPrice(), amount, l.vatRate(), vat);
        }).toList();
        BigDecimal net = lines.stream().map(InboxDocumentLine::getLineAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal vat = lines.stream().map(InboxDocumentLine::getVatAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        d.applyHeader(req.senderTaxId(), blank(req.senderTitle()), req.invoiceNo().trim(), req.ettn(),
                req.profile(), "SATIS", req.issueDate(), req.dueDate(), currency, rate, net, vat,
                req.payableAmount() != null ? req.payableAmount() : net.add(vat));
        d.setAttachmentId(req.attachmentId());
        d.replaceLines(lines);
    }

    InboxDetailDto toDetail(InboxDocument d) {
        Party p = d.getPartyId() == null ? null : partyService.findByIds(List.of(d.getPartyId())).get(d.getPartyId());
        Map<Long, String> users = userNames();
        String attachmentName = d.getAttachmentId() == null ? null : attachmentService.find(d.getAttachmentId()).getFileName();
        String purchaseNo = d.getPurchaseInvoiceId() == null ? null
                : invoiceRepository.findById(d.getPurchaseInvoiceId()).map(i -> i.getInvoiceNo()).orElse(null);
        Map<Long, com.sau.erp.stock.domain.Product> products = new HashMap<>();
        d.getLines().stream().map(InboxDocumentLine::getMatchedProductId).filter(Objects::nonNull).distinct()
                .forEach(pid -> products.put(pid, productService.find(pid)));
        BigDecimal amountTry = d.getPayableAmount() == null ? BigDecimal.ZERO
                : d.getPayableAmount().multiply(d.getExchangeRate() == null ? BigDecimal.ONE : d.getExchangeRate());
        BigDecimal limit = workflow.approvalLimit();
        return new InboxDetailDto(d.getId(), d.getSource(), d.getStatus(), d.getReceivedAt(), d.getSenderTaxId(),
                d.getSenderTitle(), d.getPartyId(), p == null ? null : p.getCode(), p == null ? null : p.displayName(),
                d.getInvoiceNo(), d.getEttn(), d.getProfile(), d.getInvoiceType(), d.getIssueDate(), d.getDueDate(),
                d.getCurrencyCode(), d.getExchangeRate(), d.getTaxExclusiveAmount(), d.getVatTotal(),
                d.getPayableAmount(), d.getRawXml() != null, d.getAttachmentId(), attachmentName,
                d.getResponseDeadline(), daysLeft(d, LocalDate.now(TR)), d.getResponseSentAt(), d.getRejectReason(),
                d.getObjectionMethod(), d.getObjectionReference(), d.getObjectionDate(),
                d.getAssignedTo(), users.get(d.getAssignedTo()), amountTry.compareTo(limit) > 0, limit,
                d.getApprovalRequestedAt(), d.getDecidedAt(), users.get(d.getDecidedBy()),
                d.getPurchaseInvoiceId(), purchaseNo, d.getVersion(),
                d.getLines().stream().map(l -> {
                    var product = products.get(l.getMatchedProductId());
                    return new InboxDetailDto.Line(l.getId(), l.getLineNo(), l.getDescription(), l.getSellerItemCode(),
                            l.getQuantity(), l.getUnitCode(), l.getUnitPrice(), l.getLineAmount(), l.getVatRate(),
                            l.getVatAmount(), l.getMatchedProductId(), product == null ? null : product.getCode(),
                            product != null && product.tracksExpiry());
                }).toList(),
                d.getChecks().stream().map(c -> new InboxDetailDto.Check(c.getCheckCode(), c.getResult(), c.getMessage()))
                        .toList(), workflow.steps(d),
                responses.find(d.getId()).orElse(null));
    }

    private Map<Long, String> userNames() {
        Map<Long, String> m = new HashMap<>();
        userRepository.findAll().forEach(u -> m.put(u.getId(), u.getFullName()));
        return m;
    }

    static Long daysLeft(InboxDocument d, LocalDate today) {
        return d.getResponseDeadline() == null || !d.getStatus().isOpen() ? null
                : ChronoUnit.DAYS.between(today, d.getResponseDeadline());
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
