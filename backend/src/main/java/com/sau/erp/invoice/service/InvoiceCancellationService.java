package com.sau.erp.invoice.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.invoice.domain.DocumentKind;
import com.sau.erp.invoice.domain.EInvoiceSubmission;
import com.sau.erp.invoice.domain.Invoice;
import com.sau.erp.invoice.domain.InvoiceLine;
import com.sau.erp.invoice.domain.InvoiceStatus;
import com.sau.erp.invoice.domain.InvoiceStatusHistory;
import com.sau.erp.invoice.dto.InvoiceDetailDto;
import com.sau.erp.invoice.repository.EInvoiceSubmissionRepository;
import com.sau.erp.invoice.repository.InvoiceStatusHistoryRepository;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.stock.service.DespatchService;
import com.sau.erp.stock.service.StockService;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Fatura iptali ve onaylı faturanın stok, cari ve irsaliye etkisinin ters kayıtla geri alınması. */
@Service
@Transactional
public class InvoiceCancellationService {

    private static final Logger log = LogManager.getLogger(InvoiceCancellationService.class);
    private static final ZoneId TR = ZoneId.of("Europe/Istanbul");
    /** Gönderilmiş e-Fatura iptal edilemez; bu durumlarda iade faturası düzenlenir. */
    private static final Set<InvoiceStatus> E_INVOICE_DELIVERED =
            EnumSet.of(InvoiceStatus.SENT, InvoiceStatus.DELIVERED, InvoiceStatus.ACCEPTED);

    private final InvoiceService invoiceService;
    private final EInvoiceSubmissionRepository submissionRepository;
    private final InvoiceStatusHistoryRepository historyRepository;
    private final PartyService partyService;
    private final StockService stockService;
    private final DespatchService despatchService;
    private final ParameterService parameters;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public InvoiceCancellationService(InvoiceService invoiceService, EInvoiceSubmissionRepository submissionRepository,
                                      InvoiceStatusHistoryRepository historyRepository, PartyService partyService,
                                      StockService stockService, DespatchService despatchService,
                                      ParameterService parameters, CurrentUserService currentUser, AuditService audit,
                                      JdbcTemplate jdbc) {
        this.invoiceService = invoiceService;
        this.submissionRepository = submissionRepository;
        this.historyRepository = historyRepository;
        this.partyService = partyService;
        this.stockService = stockService;
        this.despatchService = despatchService;
        this.parameters = parameters;
        this.currentUser = currentUser;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    /**
     * İptal. Taslak doğrudan iptal edilir. e-Arşiv onaylı/gönderilmiş haliyle iptal edilebilir.
     * e-Fatura yalnızca alıcıya gönderilmeden (onaylı veya hata) iptal edilebilir; gönderilmişse iade düzenlenir.
     */
    public InvoiceDetailDto cancel(Long id, String reason) {
        Invoice inv = invoiceService.findForUpdate(id);
        if (submissionRepository.existsByInvoiceIdAndStatus(id, EInvoiceSubmission.Status.PENDING)) {
            throw new BusinessException("Gönderimin sonucu henüz belli değil; fatura alıcıya ulaşmış olabilir. "
                    + "Sonuç belli olunca iptal edin veya iade faturası düzenleyin (ENT-02)");
        }
        InvoiceStatus from = inv.getStatus();
        Long userId = currentUser.currentUserId();
        switch (from) {
            case CANCELLED, REJECTED -> throw new BusinessException("Fatura zaten " + from + " durumunda");
            case DRAFT -> { }
            default -> {
                if (inv.getDocumentKind() == DocumentKind.E_INVOICE && E_INVOICE_DELIVERED.contains(from)) {
                    throw new BusinessException("Alıcıya iletilmiş e-Fatura iptal edilemez; iade faturası düzenleyin");
                }
                requireArchiveCancelWindow(inv);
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
     * Onaylı faturanın stok, cari ve irsaliye etkisini ters kayıtla geri alır; iadesi veya kapaması olan fatura geri
     * alınamaz. Denetim burada durur ki iptal ve alıcının reddi aynı kurala uysun. Çağıran, faturayı kilitlemiş olmalıdır.
     */
    public void reverse(Invoice inv, String description, Long userId) {
        // İade edilen kısım zaten geri alındı; asıl fatura da ters kaydedilirse stok ve cari iki kez düzelir
        Integer activeReturns = jdbc.queryForObject("""
                select count(*) from invoice
                where original_invoice_id = ? and status not in ('CANCELLED', 'REJECTED')
                """, Integer.class, inv.getId());
        if (activeReturns != null && activeReturns > 0) {
            throw new BusinessException("Faturaya bağlı iade faturası var; önce iadeyi iptal edin veya taslağı silin");
        }
        Integer allocations = jdbc.queryForObject("select count(*) from payment_allocation where invoice_id = ?",
                Integer.class, inv.getId());
        if (allocations != null && allocations > 0) {
            throw new BusinessException("Faturaya tahsilat/ödeme kapatılmış; önce kapamayı kaldırın (BR-10)");
        }
        LocalDate today = LocalDate.now(TR);
        List<Long> lineIds = inv.getLines().stream().map(InvoiceLine::getId).toList();
        int stock = stockService.reverseInvoiceMovements(lineIds, today, description, userId);
        int party = partyService.reverseInvoice(inv.getId(), today, description, userId);
        despatchService.applyInvoiced(inv.despatchDeltas(BigDecimal.ONE.negate()));
        log.info("Fatura ters kaydı: {} stok={} cari={}", inv.getInvoiceNo(), stock, party);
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
                    + delivered.plusDays(days).format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
                    + " tarihinde doldu; iade faturası düzenleyin (BR-17)");
        }
    }

    private void history(Invoice inv, InvoiceStatus from, InvoiceStatus to, String note, Long userId) {
        historyRepository.save(new InvoiceStatusHistory(inv.getId(), from, to, note, userId));
    }
}
