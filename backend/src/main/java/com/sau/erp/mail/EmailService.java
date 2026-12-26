package com.sau.erp.mail;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.security.Roles;
import com.sau.erp.common.text.TrFormat;
import com.sau.erp.invoice.domain.Company;
import com.sau.erp.invoice.domain.InvoiceStatus;
import com.sau.erp.invoice.dto.InvoiceDetailDto;
import com.sau.erp.invoice.repository.CompanyRepository;
import com.sau.erp.invoice.service.InvoiceService;
import com.sau.erp.mail.EmailDtos.DraftRequest;
import com.sau.erp.mail.EmailDtos.EmailDetailDto;
import com.sau.erp.mail.EmailDtos.EmailSummaryDto;
import com.sau.erp.mail.EmailDtos.SendRequest;
import com.sau.erp.party.dto.StatementDto;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.pdf.PdfService;
import com.sau.erp.user.service.CurrentUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Müşteriye e-posta: fatura ve ekstre gönderimi (EPS-01), hatırlatma taslağının onayı (EPS-02), gönderim kayıtları. */
@Service
@Transactional
public class EmailService {

    private static final List<EmailKind> ALL = List.of(EmailKind.values());

    private final EmailOutbox outbox;
    private final InvoiceService invoices;
    private final PartyService parties;
    private final PdfService pdf;
    private final CompanyRepository companies;
    private final ReminderService reminders;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public EmailService(EmailOutbox outbox, InvoiceService invoices, PartyService parties, PdfService pdf,
                        CompanyRepository companies, ReminderService reminders, CurrentUserService currentUser,
                        AuditService audit) {
        this.outbox = outbox;
        this.invoices = invoices;
        this.parties = parties;
        this.pdf = pdf;
        this.companies = companies;
        this.reminders = reminders;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    // ------------------------------------------------------------------ gönderim

    public EmailDetailDto sendInvoice(Long invoiceId, SendRequest req) {
        InvoiceDetailDto inv = invoices.get(invoiceId);
        if (!inv.status().isPosted() || inv.status() == InvoiceStatus.REJECTED || inv.status() == InvoiceStatus.CANCELLED) {
            throw new BusinessException("Yalnızca onaylanmış ve geçerli fatura e-postayla gönderilir (durum: " + inv.status() + ")");
        }
        PdfService.PdfFile file = pdf.invoice(invoiceId);
        String company = companyTitle();
        EmailTemplate body = new EmailTemplate()
                .title("Faturanız ektedir")
                .paragraph("Sayın " + inv.partyName() + ",\n" + company + " tarafından düzenlenen faturanın PDF görüntüsü ektedir.")
                .facts("Fatura no", inv.invoiceNo(), "Tarih", TrFormat.date(inv.issueDate()),
                        "Vade", inv.dueDate() == null ? null : TrFormat.date(inv.dueDate()),
                        "Ödenecek tutar", TrFormat.money(inv.payableAmount(), inv.currencyCode()));
        note(body, req.note());
        return send(EmailKind.INVOICE, req.to(), company + " faturası " + inv.invoiceNo(), body, file, inv.partyId(), invoiceId);
    }

    public EmailDetailDto sendStatement(Long partyId, LocalDate from, LocalDate to, SendRequest req) {
        StatementDto s = parties.statement(partyId, from, to);
        PdfService.PdfFile file = pdf.statement(partyId, s.from(), s.to());
        String company = companyTitle();
        int sign = s.closingBalance().signum();
        EmailTemplate body = new EmailTemplate()
                .title("Cari hesap ekstreniz ektedir")
                .paragraph("Sayın " + s.partyName() + ",\n" + company + " nezdindeki hesabınızın ekstresi ektedir. "
                        + "Kayıtlarınızla farklı bir hareket görürseniz bize bildirin.")
                .facts("Dönem", TrFormat.date(s.from()) + " - " + TrFormat.date(s.to()),
                        "Son bakiye", TrFormat.money(s.closingBalance().abs(), "TRY")
                                + (sign > 0 ? " (borcunuz)" : sign < 0 ? " (alacağınız)" : ""));
        note(body, req.note());
        return send(EmailKind.STATEMENT, req.to(), company + " cari hesap ekstresi (" + TrFormat.date(s.to()) + ")", body,
                file, partyId, null);
    }

    private EmailDetailDto send(EmailKind kind, String to, String subject, EmailTemplate body, PdfService.PdfFile file,
                                Long partyId, Long invoiceId) {
        Long userId = currentUser.currentUserId();
        long id = outbox.add(new OutgoingEmail(kind, EmailStatus.PENDING, null, to.strip(), subject, body.text(), body.html(),
                file.name(), file.content(), partyId, invoiceId, userId)).orElseThrow();
        audit.record("EMAIL", id, "QUEUE", null, Map.of("kind", kind.name(), "to", to.strip()), userId);
        return find(id);
    }

    // ------------------------------------------------------------------ taslak, iptal, yeniden deneme

    public EmailDetailDto updateDraft(Long id, DraftRequest req) {
        requireVisible(id);
        requireChanged(outbox.updateDraft(id, req.to().strip(), req.subject(), req.body().strip(),
                EmailTemplate.htmlFromText(req.body())), "Yalnızca taslak e-posta düzenlenebilir");
        return find(id);
    }

    /** Taslağı onaylar. Fatura bu arada ödendiyse veya itiraz edildiyse göndermez, taslağı nedeniyle iptal eder. */
    public EmailDetailDto approveDraft(Long id) {
        EmailSummaryDto draft = requireVisible(id).email();
        if (draft.status() != EmailStatus.DRAFT) {
            throw new BusinessException("Yalnızca taslak e-posta onaylanabilir");
        }
        Long userId = currentUser.currentUserId();
        String obsolete = draft.kind() == EmailKind.DUE_REMINDER ? reminders.reasonNotToSend(draft.invoiceId()) : null;
        if (obsolete != null) {
            requireChanged(outbox.cancel(id, obsolete), "E-posta başka bir işlemde değişti, sayfayı yenileyin");
            audit.record("EMAIL", id, "CANCEL", null, Map.of("reason", obsolete), userId);
            return find(id);
        }
        if (draft.recipient() == null) {
            throw new BusinessException("Alıcı adresi boş; önce taslağa bir e-posta adresi yazın");
        }
        requireChanged(outbox.approveDraft(id, userId), "E-posta başka bir işlemde değişti, sayfayı yenileyin");
        audit.record("EMAIL", id, "APPROVE", null, Map.of("to", draft.recipient()), userId);
        return find(id);
    }

    public EmailDetailDto cancel(Long id) {
        requireVisible(id);
        requireChanged(outbox.cancel(id, null), "Gönderilmiş veya gönderilmekte olan e-posta iptal edilemez");
        audit.record("EMAIL", id, "CANCEL", null, null, currentUser.currentUserId());
        return find(id);
    }

    public EmailDetailDto retry(Long id) {
        requireVisible(id);
        requireChanged(outbox.retry(id), "Yalnızca gönderilemeyen e-posta yeniden denenebilir");
        audit.record("EMAIL", id, "RETRY", null, null, currentUser.currentUserId());
        return find(id);
    }

    // ------------------------------------------------------------------ sorgular

    @Transactional(readOnly = true)
    public PageResponse<EmailSummaryDto> list(EmailStatus status, int page, int size) {
        return outbox.list(visibleKinds(), status, null, null, page, size);
    }

    /** Cari kartta gönderim sonucu (EPS-01). */
    @Transactional(readOnly = true)
    public List<EmailSummaryDto> ofParty(Long partyId) {
        parties.get(partyId);   // yoksa 404
        return outbox.list(EmailKind.CUSTOMER, null, partyId, null, 0, 20).items();
    }

    @Transactional(readOnly = true)
    public List<EmailSummaryDto> ofInvoice(Long invoiceId) {
        invoices.find(invoiceId);
        return outbox.list(EmailKind.CUSTOMER, null, null, invoiceId, 0, 20).items();
    }

    @Transactional(readOnly = true)
    public EmailDetailDto get(Long id) {
        return requireVisible(id);
    }

    private EmailDetailDto find(Long id) {
        return outbox.find(id).orElseThrow(() -> new NotFoundException("E-posta", id));
    }

    /** Çalışan bildirimlerini (kişisel adres içerir) yalnızca yönetici görür. */
    private EmailDetailDto requireVisible(Long id) {
        return outbox.find(id).filter(e -> visibleKinds().contains(e.email().kind()))
                .orElseThrow(() -> new NotFoundException("E-posta", id));
    }

    private List<EmailKind> visibleKinds() {
        return currentUser.hasRole(Roles.YONETICI) ? ALL : EmailKind.CUSTOMER;
    }

    private static void requireChanged(boolean changed, String message) {
        if (!changed) {
            throw new BusinessException(message);
        }
    }

    private static void note(EmailTemplate body, String note) {
        if (note != null && !note.isBlank()) {
            body.paragraph(note.strip());
        }
    }

    private String companyTitle() {
        return companies.findFirstByOrderByIdAsc().map(Company::getTitle)
                .orElseThrow(() -> new BusinessException("Şirket bilgileri tanımlı değil (company)"));
    }
}
