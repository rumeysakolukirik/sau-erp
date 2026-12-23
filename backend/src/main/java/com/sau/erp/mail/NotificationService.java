package com.sau.erp.mail;

import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.security.Roles;
import com.sau.erp.common.text.TrFormat;
import com.sau.erp.desk.WorkItem;
import com.sau.erp.desk.WorkItemService;
import com.sau.erp.inbox.domain.InboxDocument;
import com.sau.erp.inbox.domain.InboxStatus;
import com.sau.erp.mail.EmailDtos.NotificationSettingsDto;
import com.sau.erp.mail.EmailDtos.NotificationSettingsRequest;
import com.sau.erp.mail.EmailDtos.QueuedDto;
import com.sau.erp.stock.service.BranchScope;
import com.sau.erp.user.domain.AppUser;
import com.sau.erp.user.repository.AppUserRepository;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Çalışanlara giden e-posta bildirimleri: onay bekleyen fatura, onay sonucu ve günlük özet (EPS-03).
 * Alıcı bulunamaması iş akışını durdurmaz; yalnızca loglanır.
 */
@Service
@Transactional
public class NotificationService {

    private static final Logger log = LogManager.getLogger(NotificationService.class);
    private static final int SUMMARY_ITEMS = 5;
    /** Bu süredir giriş yapmamış kullanıcının rolü güncel sayılmaz (rolü Keycloak'ta kaldırılmış olabilir). */
    private static final int ACTIVE_WITHIN_DAYS = 90;

    private final EmailOutbox outbox;
    private final AppUserRepository users;
    private final CurrentUserService currentUser;
    private final WorkItemService workItems;
    private final BranchScope scope;
    private final MailProperties properties;

    public NotificationService(EmailOutbox outbox, AppUserRepository users, CurrentUserService currentUser,
                               WorkItemService workItems, BranchScope scope, MailProperties properties) {
        this.outbox = outbox;
        this.users = users;
        this.currentUser = currentUser;
        this.workItems = workItems;
        this.scope = scope;
        this.properties = properties;
    }

    // ------------------------------------------------------------------ gelen fatura onayı

    /** Limit üstü gelen fatura yönetici onayına düştüğünde yöneticilere haber verir. */
    public void approvalRequested(InboxDocument d, BigDecimal amountTry) {
        AppUser requester = d.getApprovalRequestedBy() == null ? null : users.findById(d.getApprovalRequestedBy()).orElse(null);
        EmailTemplate body = new EmailTemplate()
                .title("Onayınızı bekleyen fatura var")
                .paragraph((requester == null ? "Muhasebe" : requester.getFullName())
                        + " bu faturayı kontrol etti. Tutar limitin üstünde olduğu için son karar sizin.")
                .facts("Gönderen", d.getSenderTitle(),
                        "Fatura no", d.getInvoiceNo(),
                        "Fatura tarihi", TrFormat.date(d.getIssueDate()),
                        "Tutar", TrFormat.money(d.getPayableAmount(), d.getCurrencyCode()),
                        "TL karşılığı", "TRY".equals(d.getCurrencyCode()) ? null : TrFormat.money(amountTry, "TRY"),
                        "Son yanıt günü", d.getResponseDeadline() == null ? null : TrFormat.date(d.getResponseDeadline()))
                .button("Faturayı aç", properties.link("/gelen-kutusu/" + d.getId()));
        int queued = 0;
        for (AppUser u : recipients(Roles.YONETICI)) {
            if (!u.isNotifyApprovals() || u.getId().equals(d.getApprovalRequestedBy())) {
                continue;
            }
            outbox.add(OutgoingEmail.notification(EmailKind.APPROVAL_REQUEST, "inbox-approval:" + d.getId() + ":" + u.getId(),
                    address(u), "Onay bekliyor: " + d.getSenderTitle() + ", "
                            + TrFormat.money(d.getPayableAmount(), d.getCurrencyCode()), body, d.getApprovalRequestedBy()));
            queued++;
        }
        if (queued == 0) {
            log.warn("Onay bildirimi gönderilecek yönetici adresi yok: gelen fatura id={}", d.getId());
        }
    }

    /** Onaya gönderilen fatura karara bağlanınca, onaya gönderen kişiye sonucu bildirir. */
    public void approvalDecided(InboxDocument d, Long deciderId) {
        Long requesterId = d.getApprovalRequestedBy();
        if (requesterId == null || requesterId.equals(deciderId)) {
            return;
        }
        AppUser requester = users.findById(requesterId).orElse(null);
        if (requester == null || !requester.isActive() || !requester.isNotifyApprovals() || address(requester) == null) {
            return;
        }
        boolean rejected = d.getStatus() == InboxStatus.REJECTED;
        String result = rejected ? "Reddedildi" : "Kabul edildi";
        String decider = deciderId == null ? "Yanıt süresi dolduğu için fatura kabul edilmiş sayıldı."
                : users.findById(deciderId).map(AppUser::getFullName).orElse("Yönetici")
                        + (rejected ? " faturayı reddetti." : " faturayı kabul etti. Alış faturasına aktarabilirsiniz.");
        EmailTemplate body = new EmailTemplate()
                .title(result + ": " + d.getInvoiceNo())
                .paragraph(decider)
                .facts("Gönderen", d.getSenderTitle(),
                        "Tutar", TrFormat.money(d.getPayableAmount(), d.getCurrencyCode()),
                        "Gerekçe", rejected ? d.getRejectReason() : null)
                .button("Faturayı aç", properties.link("/gelen-kutusu/" + d.getId()));
        outbox.add(OutgoingEmail.notification(EmailKind.APPROVAL_RESULT, "inbox-result:" + d.getId() + ":" + requesterId,
                address(requester), result + ": " + d.getSenderTitle() + " " + d.getInvoiceNo(), body, deciderId));
    }

    /** Yanıt süresi yaklaşan faturayı bekleten role haber verir; belge birine atanmışsa inceleme adımında yalnızca ona. */
    public void deadlineNear(InboxDocument d) {
        boolean manager = d.getStatus() == InboxStatus.PENDING_APPROVAL;
        EmailTemplate body = new EmailTemplate()
                .title("Yanıt süresi dolmak üzere")
                .paragraph("Bu faturaya " + TrFormat.date(d.getResponseDeadline())
                        + " gününe kadar karar verilmezse fatura kabul edilmiş sayılır.")
                .facts("Gönderen", d.getSenderTitle(),
                        "Fatura no", d.getInvoiceNo(),
                        "Tutar", TrFormat.money(d.getPayableAmount(), d.getCurrencyCode()),
                        "Bekleyen adım", manager ? "Yönetici onayı" : "Muhasebe incelemesi")
                .button("Faturayı aç", properties.link("/gelen-kutusu/" + d.getId()));
        List<AppUser> waiting = recipients(manager ? Roles.YONETICI : Roles.MUHASEBE);
        if (!manager && waiting.stream().anyMatch(u -> u.getId().equals(d.getAssignedTo()))) {
            waiting = waiting.stream().filter(u -> u.getId().equals(d.getAssignedTo())).toList();
        }
        for (AppUser u : waiting) {
            if (u.isNotifyApprovals()) {
                outbox.add(OutgoingEmail.notification(EmailKind.DEADLINE,
                        "inbox-deadline:" + d.getId() + ":" + d.getStatus() + ":" + u.getId(), address(u),
                        "Son yanıt günü " + TrFormat.date(d.getResponseDeadline()) + ": " + d.getSenderTitle(), body, null));
            }
        }
    }

    // ------------------------------------------------------------------ transfer önerisi

    /** Yeni öneriyi bölge müdürüne, süresi geçen öneriyi yöneticiye bildirir (TRF-02, AKS-02). */
    public void transferProposed(Long transferId, Long fromWarehouseId, String summary, BigDecimal savedTry, boolean overdue) {
        EmailTemplate body = new EmailTemplate()
                .title(overdue ? "Yanıtlanmayan transfer önerisi size geçti" : "Onayınızı bekleyen transfer önerisi var")
                .paragraph(summary + ". Mal bugünkü satış hızıyla tarihine kadar bitmiyor.")
                .facts("Kurtarılacak tutar", TrFormat.money(savedTry, "TRY"))
                .button("Hesabı gör ve karar ver", properties.link("/stok/transferler/" + transferId));
        for (AppUser u : recipients(overdue ? Roles.YONETICI : Roles.BOLGE_MUDURU)) {
            Set<Long> visible = scope.visibleWarehouses(roles(u), u);
            if (u.isNotifyApprovals() && (visible == null || visible.contains(fromWarehouseId))) {
                outbox.add(OutgoingEmail.notification(EmailKind.APPROVAL_REQUEST,
                        "transfer:" + transferId + ":" + (overdue ? "overdue:" : "") + u.getId(), address(u),
                        "Onay bekliyor: " + summary, body, null));
            }
        }
    }

    // ------------------------------------------------------------------ günlük özet

    /** Aboneliği açık her kullanıcıya rolüne göre ilk işleri gönderir. Aynı gün ikinci kez çalışsa da tekrar göndermez. */
    public int sendDailySummaries(LocalDate day) {
        int queued = 0;
        for (AppUser u : recipients(null)) {
            if (u.isNotifyDailySummary() && queueSummary(u, day, "daily:" + day + ":" + u.getId())) {
                queued++;
            }
        }
        log.info("Günlük özet: {} kullanıcıya hazırlandı", queued);
        return queued;
    }

    private boolean queueSummary(AppUser u, LocalDate day, String eventKey) {
        List<WorkItem> items = workItems.forUser(roles(u), scope.visibleWarehouses(roles(u), u), day);
        if (items.isEmpty()) {
            return false;
        }
        EmailTemplate body = new EmailTemplate()
                .title("Günaydın " + u.getFullName())
                .paragraph(items.size() > SUMMARY_ITEMS
                        ? "Bugün sizi bekleyen " + items.size() + " iş var. İlk " + SUMMARY_ITEMS + " tanesi:"
                        : "Bugün sizi bekleyen " + items.size() + " iş var:");
        items.stream().limit(SUMMARY_ITEMS)
                .forEach(i -> body.item(i.title(), i.detailWithAmount(), properties.link(i.link())));
        body.button("Bugün Masası'nı aç", properties.link("/"));
        body.paragraph("Bu özeti Bildirim ayarları sayfasından kapatabilirsiniz.");
        return outbox.add(OutgoingEmail.notification(EmailKind.DAILY_SUMMARY, eventKey, address(u),
                "Bugün " + items.size() + " iş sizi bekliyor (" + TrFormat.date(day) + ")", body, null)).isPresent();
    }

    // ------------------------------------------------------------------ kullanıcının kendi ayarları

    @Transactional(readOnly = true)
    public NotificationSettingsDto settings(Long userId) {
        return toDto(find(userId));
    }

    public NotificationSettingsDto updateSettings(Long userId, NotificationSettingsRequest req) {
        AppUser u = find(userId);
        String email = req.email() == null || req.email().isBlank() ? null : req.email().strip();
        u.applyNotificationSettings(email, req.approvals(), req.dailySummary());
        return toDto(u);
    }

    /** Deneme e-postası; dakikada en fazla bir tane. */
    public QueuedDto sendTest(Long userId) {
        AppUser u = find(userId);
        if (address(u) == null) {
            return new QueuedDto(false, "Önce gerçek bir e-posta adresi kaydedin");
        }
        EmailTemplate body = new EmailTemplate()
                .title("E-posta bildirimleri çalışıyor")
                .paragraph("Bu bir deneme mesajıdır. Onay istekleri ve günlük özet bu adrese gelecek.")
                .button("Bildirim ayarları", properties.link("/bildirimler"));
        return queued(outbox.add(OutgoingEmail.notification(EmailKind.TEST, "test:" + userId + ":" + minute(),
                address(u), "SAÜ ERP deneme e-postası", body, userId)).isPresent());
    }

    /** Özetin şimdi gönderilmesi (ayar ekranındaki düğme); dakikada en fazla bir tane. */
    public QueuedDto sendSummaryNow(Long userId, LocalDate day) {
        AppUser u = find(userId);
        if (address(u) == null) {
            return new QueuedDto(false, "Önce gerçek bir e-posta adresi kaydedin");
        }
        if (workItems.forUser(roles(u), scope.visibleWarehouses(roles(u), u), day).isEmpty()) {
            return new QueuedDto(false, "Bugün sizi bekleyen iş yok, özet gönderilmedi");
        }
        return queued(queueSummary(u, day, "summary-now:" + userId + ":" + minute()));
    }

    private static QueuedDto queued(boolean added) {
        return new QueuedDto(added, added ? "E-posta sıraya alındı, birkaç saniye içinde gönderilir"
                : "Bir dakika içinde ikinci kez gönderilemez, biraz bekleyin");
    }

    // ------------------------------------------------------------------ yardımcılar

    /** Adresi olan, yakın zamanda giriş yapmış aktif kullanıcılar; role null ise tüm roller. */
    private List<AppUser> recipients(String role) {
        Instant since = Instant.now().minus(ACTIVE_WITHIN_DAYS, ChronoUnit.DAYS);
        return users.findByActiveTrueAndLastLoginAtAfterOrderById(since).stream()
                .filter(u -> address(u) != null)
                .filter(u -> role == null || roles(u).contains(role))
                .toList();
    }

    private static Set<String> roles(AppUser u) {
        return u.getLastRoles() == null || u.getLastRoles().isBlank() ? Set.of() : Set.of(u.getLastRoles().split(","));
    }

    /** Bildirimin gideceği adres. Deneme dizinindeki .local adresleri gerçek değildir. */
    private static String address(AppUser u) {
        String a = u.getNotificationEmail() != null ? u.getNotificationEmail() : u.getEmail();
        return a == null || a.isBlank() || a.toLowerCase(Locale.ROOT).endsWith(".local") ? null : a;
    }

    private static NotificationSettingsDto toDto(AppUser u) {
        return new NotificationSettingsDto(u.getNotificationEmail(), address(u), u.isNotifyApprovals(), u.isNotifyDailySummary());
    }

    private AppUser find(Long id) {
        return users.findById(id).orElseThrow(() -> new NotFoundException("Kullanıcı", id));
    }

    private static long minute() {
        return Instant.now().getEpochSecond() / 60;
    }
}
