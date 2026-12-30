package com.sau.erp.inbox.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.api.ApiError.FieldViolation;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.common.security.Roles;
import com.sau.erp.common.text.TrFormat;
import com.sau.erp.definition.domain.UnitOfMeasure;
import com.sau.erp.definition.repository.UnitOfMeasureRepository;
import com.sau.erp.inbox.domain.CheckCode;
import com.sau.erp.inbox.domain.CheckOutcome;
import com.sau.erp.inbox.domain.InboxDocument;
import com.sau.erp.inbox.domain.InboxDocumentLine;
import com.sau.erp.inbox.domain.InboxStatus;
import com.sau.erp.inbox.dto.InboxDetailDto;
import com.sau.erp.inbox.dto.RegisterRequest;
import com.sau.erp.inbox.dto.RejectRequest;
import com.sau.erp.inbox.repository.InboxDocumentRepository;
import com.sau.erp.inbox.repository.InboxResponseOutbox;
import com.sau.erp.inbox.workflow.ApprovalWorkflow;
import com.sau.erp.invoice.domain.DocumentKind;
import com.sau.erp.invoice.domain.Invoice;
import com.sau.erp.invoice.domain.InvoiceDirection;
import com.sau.erp.invoice.domain.InvoiceLine;
import com.sau.erp.invoice.domain.InvoiceProfile;
import com.sau.erp.invoice.domain.InvoiceType;
import com.sau.erp.invoice.repository.InvoiceRepository;
import com.sau.erp.mail.NotificationService;
import com.sau.erp.party.domain.Party;
import com.sau.erp.party.domain.TransactionSource;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.stock.domain.Product;
import com.sau.erp.stock.service.ProductService;
import com.sau.erp.stock.service.StockService;
import com.sau.erp.stock.service.WarehouseService;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Gelen fatura kararları: kabul / ret (FKB-05..07, BR-11, BR-13), alış faturasına aktarım (FKB-08)
 * ve süresi dolan ticari faturaların otomatik kabulü.
 *
 * <p>Her karar önce belgenin satırını kilitler: aynı anda gelen kabul ve ret sıraya girer, ikincisi verilmiş kararı görür.
 * Ticari faturanın yanıtı burada yalnızca kuyruğa yazılır; gönderim {@link InboxResponseService} içindedir (ENT-03).
 */
@Service
@Transactional
public class InboxDecisionService {

    private static final Logger log = LogManager.getLogger(InboxDecisionService.class);

    private final InboxDocumentRepository repository;
    private final InboxService inboxService;
    private final ApprovalWorkflow workflow;
    private final InboxResponseOutbox responses;
    private final PartyService partyService;
    private final ProductService productService;
    private final WarehouseService warehouseService;
    private final StockService stockService;
    private final InvoiceRepository invoiceRepository;
    private final UnitOfMeasureRepository unitRepository;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final com.sau.erp.common.metrics.BusinessMetrics metrics;
    private final NotificationService notifications;
    private final ParameterService parameters;

    public InboxDecisionService(InboxDocumentRepository repository, InboxService inboxService,
                                ApprovalWorkflow workflow, InboxResponseOutbox responses, PartyService partyService,
                                ProductService productService, WarehouseService warehouseService,
                                StockService stockService, InvoiceRepository invoiceRepository,
                                UnitOfMeasureRepository unitRepository, CurrentUserService currentUser,
                                AuditService audit,
            com.sau.erp.common.metrics.BusinessMetrics metrics, NotificationService notifications,
                                ParameterService parameters) {
        this.repository = repository;
        this.inboxService = inboxService;
        this.workflow = workflow;
        this.responses = responses;
        this.partyService = partyService;
        this.productService = productService;
        this.warehouseService = warehouseService;
        this.stockService = stockService;
        this.invoiceRepository = invoiceRepository;
        this.unitRepository = unitRepository;
        this.currentUser = currentUser;
        this.audit = audit;
        this.metrics = metrics;
        this.notifications = notifications;
        this.parameters = parameters;
    }

    public InboxDetailDto accept(Long id) {
        InboxDocument d = lockUndecided(id);
        inboxService.recheck(d);
        List<String> blocking = d.getChecks().stream()
                .filter(c -> c.getResult() == CheckOutcome.FAIL && c.getCheckCode() != CheckCode.DEADLINE)
                .map(c -> c.getMessage()).toList();
        if (!blocking.isEmpty()) {
            throw new BusinessException("Kontrol hataları giderilmeden kabul edilemez: " + String.join(" · ", blocking));
        }
        boolean manager = currentUser.hasRole(Roles.YONETICI);
        BigDecimal amountTry = d.getPayableAmount().multiply(d.getExchangeRate() == null ? BigDecimal.ONE : d.getExchangeRate());
        InboxStatus next = workflow.onAccept(d, amountTry, manager);
        Long userId = currentUser.currentUserId();
        if (next == InboxStatus.PENDING_APPROVAL) {
            d.requestApproval(userId);
            metrics.inboxDecided("pending_approval");
            audit.record("INBOX", id, "APPROVAL_REQUESTED", null, Map.of("amountTry", amountTry), userId);
            notifications.approvalRequested(d, amountTry);
            log.info("Gelen fatura yönetici onayına gönderildi: id={} tutar={} TL", id, amountTry);
            return inboxService.toDetail(d);
        }
        boolean expired = isExpired(d);
        if (d.isCommercial() && !expired) {
            responses.add(id, d.getEttn(), true, null);
        }
        d.decide(InboxStatus.ACCEPTED, null, userId);
        notifications.approvalDecided(d, userId);
        metrics.inboxDecided("accepted");
        audit.record("INBOX", id, "ACCEPT", null, Map.of("amountTry", amountTry, "commercialResponse",
                d.isCommercial() && !expired), userId);
        log.info("Gelen fatura kabul edildi: id={} gönderen={} no={}", id, d.getSenderTaxId(), d.getInvoiceNo());
        return inboxService.toDetail(d);
    }

    public InboxDetailDto reject(Long id, RejectRequest req) {
        String reason = req.reason().trim();
        InboxDocument d = lockUndecided(id);
        workflow.checkReject(d, currentUser.hasRole(Roles.YONETICI));
        if (d.isCommercial()) {
            if (isExpired(d)) {
                throw new BusinessException("Ticari faturanın yanıt süresi doldu; fatura kabul edilmiş sayılır (BR-11)");
            }
            responses.add(id, d.getEttn(), false, reason);
        } else if (d.isBasicEInvoice()) {
            recordObjection(d, req);
        }
        Long userId = currentUser.currentUserId();
        workflow.onReject(d);
        d.decide(InboxStatus.REJECTED, reason, userId);
        notifications.approvalDecided(d, userId);
        metrics.inboxDecided("rejected");
        audit.record("INBOX", id, "REJECT", null, Map.of("reason", reason), userId);
        log.info("Gelen fatura reddedildi: id={} gerekçe={}", id, reason);
        return inboxService.toDetail(d);
    }

    /** Kabul edilmiş belgeden alış faturası: tutarlar tedarikçinin belgesindeki gibidir. */
    public InboxDetailDto register(Long id, RegisterRequest req) {
        InboxDocument d = inboxService.findForUpdate(id);
        if (d.getStatus() != InboxStatus.ACCEPTED) {
            throw new BusinessException("Yalnızca kabul edilmiş belge alış faturasına aktarılır (durum: " + d.getStatus() + ")");
        }
        Party party = partyService.requireForDocument(d.getPartyId(), false);
        boolean receiveStock = req == null || req.receiveStock() == null || req.receiveStock();

        Map<String, UnitOfMeasure> unitsByUbl = new HashMap<>();
        unitRepository.findAllByOrderByActiveDescIdAsc().forEach(u -> unitsByUbl.putIfAbsent(u.getUblCode(), u));
        UnitOfMeasure fallback = unitsByUbl.get("C62");

        Map<Long, Product> products = new HashMap<>();
        List<InvoiceLine> lines = new ArrayList<>();
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        for (InboxDocumentLine l : d.getLines()) {
            Product p = l.getMatchedProductId() == null ? null
                    : products.computeIfAbsent(l.getMatchedProductId(), productService::requireActive);
            Long unitId = p != null ? p.getUnit().getId()
                    : unitsByUbl.getOrDefault(l.getUnitCode(), fallback).getId();
            InvoiceLine line = new InvoiceLine(p == null ? null : p.getId(), l.getDescription(), l.getQuantity(), unitId,
                    l.getUnitPrice(), BigDecimal.ZERO, l.getVatRate(), null, null,
                    l.getVatRate().signum() == 0 ? "351" : null, null, null);
            line.setAmounts(BigDecimal.ZERO, l.getLineAmount(), l.getVatAmount(), BigDecimal.ZERO);
            lines.add(line);
            net = net.add(l.getLineAmount());
            vat = vat.add(l.getVatAmount());
        }
        boolean needsWarehouse = receiveStock && products.values().stream().anyMatch(Product::movesStock);
        if (needsWarehouse) {
            if (req == null || req.warehouseId() == null) {
                throw ValidationFailedException.of("warehouseId", "Stok girişi için depo seçilmelidir");
            }
            warehouseService.requireActive(req.warehouseId());
        }

        Long userId = currentUser.currentUserId();
        Invoice inv = new Invoice(InvoiceDirection.PURCHASE, invoiceType(d.getInvoiceType()), userId);
        LocalDate due = d.getDueDate() != null ? d.getDueDate() : d.getIssueDate().plusDays(party.getPaymentTermDays());
        inv.applyHeader(party.getId(), null, needsWarehouse ? req.warehouseId() : null, d.getIssueDate(), due,
                d.getCurrencyCode(), d.getExchangeRate() == null ? BigDecimal.ONE : d.getExchangeRate(),
                profile(d.getProfile()), "Gelen kutusu #" + d.getId());
        inv.replaceLines(lines);
        BigDecimal withholding = net.add(vat).subtract(d.getPayableAmount()).max(BigDecimal.ZERO);
        inv.setTotals(net, BigDecimal.ZERO, net, vat, withholding, d.getPayableAmount());
        inv.setInboxDocumentId(d.getId());
        DocumentKind kind = "EARSIVFATURA".equals(d.getProfile()) ? DocumentKind.E_ARCHIVE
                : d.getSource() == com.sau.erp.inbox.domain.InboxSource.E_INVOICE ? DocumentKind.E_INVOICE : DocumentKind.PAPER;
        inv.registerPurchase(d.getInvoiceNo(), d.getEttn(), kind, userId);
        inv = invoiceRepository.saveAndFlush(inv);

        String desc = "Alış faturası " + d.getInvoiceNo() + " · " + party.getCode();
        int moved = 0;
        if (needsWarehouse) {
            for (int i = 0; i < inv.getLines().size(); i++) {
                InvoiceLine line = inv.getLines().get(i);
                Product p = line.getProductId() == null ? null : products.get(line.getProductId());
                if (p != null && p.movesStock()) {
                    for (RegisterRequest.LineLot lot : lotsOf(p, req, d.getLines().get(i))) {
                        stockService.recordPurchase(p, req.warehouseId(), d.getIssueDate(), lot.quantity(), line.getId(),
                                lot.lotNo(), lot.expiryDate(), desc, userId);
                        moved++;
                    }
                }
            }
        }
        partyService.postInvoice(party.getId(), inv.getId(), d.getIssueDate(), due, TransactionSource.PURCHASE_INVOICE,
                desc, BigDecimal.ZERO, d.getPayableAmount(), inv.getCurrencyCode(), inv.getExchangeRate(), userId);
        workflow.onRegistered(d);
        d.register(inv.getId());
        audit.record("INBOX", id, "REGISTER", null, Map.of("purchaseInvoiceId", inv.getId(), "stockMovements", moved), userId);
        log.info("Alış faturası kaydedildi: gelen={} fatura={} cari={} stok hareketi={}", id, inv.getId(), party.getCode(), moved);
        return inboxService.toDetail(d);
    }

    /** Satırın partileri; miktarların toplamı fatura satırına eşit olmalıdır. */
    private static List<RegisterRequest.LineLot> lotsOf(Product p, RegisterRequest req, InboxDocumentLine line) {
        List<RegisterRequest.LineLot> lots = p.tracksExpiry() ? req.lotsOf(line.getId()) : List.of();
        if (lots.size() <= 1) {
            RegisterRequest.LineLot only = lots.isEmpty() ? null : lots.get(0);
            if (only == null || only.quantity() == null) {
                return List.of(new RegisterRequest.LineLot(line.getId(), only == null ? null : only.lotNo(),
                        only == null ? null : only.expiryDate(), line.getQuantity()));
            }
        }
        BigDecimal total = lots.stream().map(l -> l.quantity() == null ? BigDecimal.ZERO : l.quantity())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.compareTo(line.getQuantity()) != 0) {
            throw ValidationFailedException.of("lots", p.getCode() + ": partilerin toplamı "
                    + TrFormat.quantity(total) + ", faturadaki miktar " + TrFormat.quantity(line.getQuantity()));
        }
        return lots;
    }

    /** Yanıt süresi dolmuş ticari faturaları kabul edilmiş sayar (BR-11). Zamanlanmış görev çağırır. */
    public int autoAcceptExpired(LocalDate today) {
        int count = 0;
        for (Long id : repository.findExpiredCommercial(today)) {
            InboxDocument d = inboxService.findForUpdate(id);
            if (!d.getStatus().isOpen()) {
                continue; // kilit beklenirken kullanıcı karar verdi
            }
            String before = d.getStatus().name();
            workflow.onExpired(d);
            d.decide(InboxStatus.ACCEPTED, null, null);
            notifications.approvalDecided(d, null);
            audit.record("INBOX", id, "AUTO_ACCEPT", Map.of("status", before),
                    Map.of("reason", "Yanıt süresi doldu (BR-11)"), null);
            count++;
        }
        if (count > 0) {
            log.info("Süresi dolan {} ticari gelen fatura kabul edilmiş sayıldı", count);
        }
        return count;
    }

    /** Yanıt süresinin dolmasına {@code inbox.dueSoonDays} gün veya daha az kalan açık belgeler. */
    @Transactional(readOnly = true)
    public List<Long> findDueSoon(LocalDate today) {
        return repository.findDueSoon(today, today.plusDays(parameters.getInt(ParameterService.DUE_SOON_DAYS, 2)));
    }

    /** Belgenin beklediği adımın hatırlatmasını çalıştırır; aynı adım için ikinci e-posta gitmez. */
    public void remindDeadline(Long id) {
        InboxDocument d = inboxService.findForUpdate(id);
        if (d.getStatus().isOpen()) {
            workflow.onDeadlineNear(d);
        }
    }

    private static void recordObjection(InboxDocument d, RejectRequest req) {
        List<FieldViolation> errors = new ArrayList<>();
        if (req.objectionMethod() == null) {
            errors.add(new FieldViolation("objectionMethod",
                    "Temel e-Fatura sistemden reddedilemez; itirazın yapıldığı yolu seçin (BR-25)"));
        }
        if (req.objectionReference() == null || req.objectionReference().isBlank()) {
            errors.add(new FieldViolation("objectionReference", "KEP, noter veya gönderi numarası zorunludur"));
        }
        if (req.objectionDate() == null || req.objectionDate().isAfter(LocalDate.now(InboxService.TR))) {
            errors.add(new FieldViolation("objectionDate", "İtiraz tarihi girilmeli ve ileri bir tarih olmamalıdır"));
        }
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
        d.recordObjection(req.objectionMethod(), req.objectionReference().trim(), req.objectionDate());
    }

    private InboxDocument lockUndecided(Long id) {
        InboxDocument d = inboxService.findForUpdate(id);
        if (!d.getStatus().isOpen()) {
            throw new BusinessException("Bu faturaya zaten karar verilmiş (durum: " + d.getStatus() + ")");
        }
        return d;
    }

    private static boolean isExpired(InboxDocument d) {
        return d.getResponseDeadline() != null && d.getResponseDeadline().isBefore(LocalDate.now(InboxService.TR));
    }

    private static InvoiceType invoiceType(String type) {
        try {
            return type == null ? InvoiceType.SATIS : InvoiceType.valueOf(type);
        } catch (IllegalArgumentException e) {
            return InvoiceType.SATIS;
        }
    }

    private static InvoiceProfile profile(String profile) {
        try {
            return profile == null ? null : InvoiceProfile.valueOf(profile);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
