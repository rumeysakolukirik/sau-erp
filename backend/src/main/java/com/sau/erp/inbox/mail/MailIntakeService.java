package com.sau.erp.inbox.mail;

import com.sau.erp.attachment.AttachmentService;
import com.sau.erp.audit.AuditService;
import com.sau.erp.common.api.ApiError;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.inbox.dto.InboxDetailDto;
import com.sau.erp.inbox.dto.ManualInboxRequest;
import com.sau.erp.inbox.service.InboxService;
import com.sau.erp.inbox.service.UblInvoiceParser;
import com.sau.erp.party.domain.Party;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * E-posta eklerini gelen kutusuna taşır (EPS-04). XML faturanın alanları okunur ve belge açılır; PDF'in dosyası saklanır,
 * bilgilerini muhasebe tamamlar. Gönderen bir tedarikçi kartında yazılı değilse ek karantinada bekler.
 */
@Service
public class MailIntakeService {

    private static final Logger log = LogManager.getLogger(MailIntakeService.class);
    private static final Set<String> PROFILES = Set.of("TEMELFATURA", "TICARIFATURA", "EARSIVFATURA");

    private record Outcome(MailFileStatus status, String reason, Long documentId) {
        static Outcome imported(Long documentId) {
            return new Outcome(MailFileStatus.IMPORTED, null, documentId);
        }

        static Outcome of(MailFileStatus status, String reason) {
            return new Outcome(status, reason, null);
        }
    }

    private record StoredFile(long id, long mailId, MailFileType type, MailFileStatus status, long attachmentId, String fileName) {
    }

    private final JdbcTemplate jdbc;
    private final InboxService inbox;
    private final PartyService parties;
    private final AttachmentService attachments;
    private final AuditService audit;
    private final CurrentUserService currentUser;

    public MailIntakeService(JdbcTemplate jdbc, InboxService inbox, PartyService parties, AttachmentService attachments,
                             AuditService audit, CurrentUserService currentUser) {
        this.jdbc = jdbc;
        this.inbox = inbox;
        this.parties = parties;
        this.attachments = attachments;
        this.audit = audit;
        this.currentUser = currentUser;
    }

    boolean isKnown(String messageKey) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from inbox_mail where message_key = ?)", Boolean.class, messageKey));
    }

    /**
     * Bir e-postayı tek transaction'da işler. İlk iş e-postanın kaydını açmaktır: aynı e-postayı aynı anda okuyan ikinci
     * kopya tekil anahtarda bekler ve boş döner.
     *
     * @return işlenen ek sayısı; e-posta daha önce alındıysa 0
     */
    @Transactional
    public int process(IncomingMail mail) {
        List<Party> senders = mail.senderForged() ? List.of() : parties.findActiveSuppliersByEmail(mail.senderAddress());
        List<Long> ids = jdbc.queryForList("""
                insert into inbox_mail (message_key, sender_address, sender_name, subject, sent_at, party_id)
                values (?, ?, ?, ?, ?, ?) on conflict (message_key) do nothing returning id
                """, Long.class, mail.key(), cut(mail.senderAddress(), 320), cut(mail.senderName(), 250),
                cut(mail.subject(), 500), Timestamp.from(mail.sentAt()), senders.size() == 1 ? senders.get(0).getId() : null);
        if (ids.isEmpty()) {
            return 0;
        }
        long mailId = ids.get(0);
        // Önce XML: aynı e-postadaki PDF çoğunlukla o faturanın görüntüsüdür ve belgeye eklenir
        List<IncomingMail.File> files = mail.files().stream()
                .sorted(Comparator.comparing(f -> MailFileType.of(f.name()))).toList();
        for (IncomingMail.File f : files) {
            receiveFile(mailId, f, senders, mail.senderForged());
        }
        log.info("E-posta alındı: id={} ek={} gönderenTanındı={}", mailId, files.size(), !senders.isEmpty());
        return files.size();
    }

    private void receiveFile(long mailId, IncomingMail.File f, List<Party> senders, boolean forged) {
        MailFileType type = MailFileType.of(f.name());
        if (type == MailFileType.OTHER) {
            insert(mailId, f.name(), type, null, null, Outcome.of(MailFileStatus.REJECTED, "Yalnızca XML ve PDF alınır"));
            return;
        }
        if (f.content() == null) {
            insert(mailId, f.name(), type, null, null, Outcome.of(MailFileStatus.REJECTED, "Dosya en fazla 10 MB olabilir"));
            return;
        }
        String sha = sha256(f.content());
        if (!AttachmentService.matchesType(f.content(), type.contentType())) {
            insert(mailId, f.name(), type, sha, null, Outcome.of(MailFileStatus.REJECTED,
                    "Dosyanın içeriği uzantısıyla (" + type + ") uyuşmuyor"));
            return;
        }
        if (alreadyReceived(sha)) {
            insert(mailId, f.name(), type, sha, null, Outcome.of(MailFileStatus.DUPLICATE, "Aynı dosya daha önce geldi"));
            return;
        }
        long attachmentId = attachments.store(f.name(), type.contentType(), f.content()).id();
        String unknown = forged ? "Posta sunucusu gönderen adresini doğrulayamadı; adres taklit edilmiş olabilir"
                : senders.isEmpty() ? "Gönderen adresi hiçbir tedarikçi kartında yazılı değil" : null;
        Outcome outcome;
        if (type == MailFileType.XML) {
            outcome = importXml(f.content(), attachmentId, unknown, senders);
        } else {
            outcome = unknown != null ? Outcome.of(MailFileStatus.QUARANTINED, unknown) : importPdf(mailId, attachmentId);
        }
        insert(mailId, f.name(), type, sha, attachmentId, outcome);
    }

    /** @param senders gönderenin eşleştiği tedarikçiler; null ise gönderen denetlenmez (kullanıcı onayladı) */
    private Outcome importXml(byte[] content, long attachmentId, String unknown, List<Party> senders) {
        String xml;
        UblInvoiceParser.Parsed p;
        try {
            xml = XmlBytes.decode(content);
            p = UblInvoiceParser.parse(xml);
        } catch (ValidationFailedException e) {
            return Outcome.of(MailFileStatus.REJECTED, e.violations().stream().map(ApiError.FieldViolation::message)
                    .findFirst().orElse(e.getMessage()));
        } catch (IllegalArgumentException e) {
            return Outcome.of(MailFileStatus.REJECTED, e.getMessage());
        }
        List<Long> existing = findDocument(p.ettn(), p.senderTaxId(), p.invoiceNo());
        if (!existing.isEmpty()) {
            return new Outcome(MailFileStatus.DUPLICATE, p.invoiceNo() + " numaralı fatura gelen kutusunda zaten var", existing.get(0));
        }
        if (unknown != null) {
            return Outcome.of(MailFileStatus.QUARANTINED, unknown);
        }
        if (senders != null && senders.stream().noneMatch(s -> p.senderTaxId().equals(s.getTaxId()))) {
            return Outcome.of(MailFileStatus.QUARANTINED, "Faturayı kesen VKN/TCKN (" + p.senderTaxId()
                    + "), gönderen adresin kayıtlı olduğu tedarikçiye ait değil");
        }
        String unsupported = unsupported(p);
        if (unsupported != null) {
            return Outcome.of(MailFileStatus.WAITING, unsupported + "; bilgileri elle girin");
        }
        return Outcome.imported(inbox.receiveFromMail(xml, attachmentId).id());
    }

    /** Fatura okunuyor ama gelen kutusunun alanlarına sığmıyorsa nedeni; sığıyorsa null. */
    private String unsupported(UblInvoiceParser.Parsed p) {
        if (!PROFILES.contains(p.profile())) {
            return "Desteklenmeyen fatura senaryosu: " + cut(p.profile(), 50);
        }
        if (!p.senderTaxId().matches("\\d{10,11}") || p.invoiceNo().isEmpty() || p.invoiceNo().length() > 30
                || p.invoiceType().length() > 20) {
            return "Faturanın numarası, türü veya gönderen VKN/TCKN'si beklenen biçimde değil";
        }
        boolean currency = Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from currency where code = ?)", Boolean.class, p.currencyCode()));
        return currency ? null : "Tanımlı olmayan para birimi: " + cut(p.currencyCode(), 10);
    }

    /** E-postada tek bir XML fatura varsa PDF onun görüntüsüdür; yoksa bilgileri elle girilir. */
    private Outcome importPdf(long mailId, long attachmentId) {
        List<Map<String, Object>> xml = jdbc.queryForList("""
                select status, inbox_document_id from inbox_mail_file
                where mail_id = ? and file_type = 'XML' and status <> 'REJECTED'
                """, mailId);
        if (xml.size() == 1 && xml.get(0).get("inbox_document_id") != null) {
            long documentId = ((Number) xml.get(0).get("inbox_document_id")).longValue();
            if (MailFileStatus.IMPORTED.name().equals(xml.get(0).get("status"))) {
                inbox.showAttachment(documentId, attachmentId);
                return Outcome.imported(documentId);
            }
            return new Outcome(MailFileStatus.DUPLICATE, "Faturası gelen kutusunda zaten var", documentId);
        }
        return Outcome.of(MailFileStatus.WAITING, "PDF'in bilgileri elle girilecek");
    }

    // ------------------------------------------------------------------ kullanıcı kararları

    /** Kullanıcı göndereni tanıdı: aynı e-postanın karantinadaki bütün ekleri işlenir, önce XML. */
    @Transactional
    public void release(long fileId) {
        StoredFile chosen = lock(fileId, Set.of(MailFileStatus.QUARANTINED));
        List<Long> ids = jdbc.queryForList("select id from inbox_mail_file where mail_id = ? and status = 'QUARANTINED' "
                + "order by file_type desc, id", Long.class, chosen.mailId());
        ids.forEach(id -> releaseFile(lock(id, Set.of(MailFileStatus.QUARANTINED))));
    }

    private void releaseFile(StoredFile f) {
        Outcome outcome = f.type() == MailFileType.XML
                ? importXml(attachments.content(attachments.find(f.attachmentId())), f.attachmentId(), null, null)
                : importPdf(f.mailId(), f.attachmentId());
        decide(f, outcome, "MAIL_RELEASE");
    }

    /** Fatura olmayan eki listeden kaldırır; dosya ve iz kalır. */
    @Transactional
    public void dismiss(long fileId) {
        StoredFile f = lock(fileId, Set.of(MailFileStatus.QUARANTINED, MailFileStatus.WAITING));
        decide(f, Outcome.of(MailFileStatus.DISMISSED, "Fatura değil"), "MAIL_DISMISS");
    }

    /** PDF'in bilgileri girildi: dosyasıyla birlikte gelen kutusuna alınır. */
    @Transactional
    public InboxDetailDto complete(long fileId, ManualInboxRequest request) {
        StoredFile f = lock(fileId, Set.of(MailFileStatus.WAITING));
        List<Long> existing = findDocument(request.ettn(), request.senderTaxId(), request.invoiceNo().trim());
        if (!existing.isEmpty()) {
            throw new BusinessException(request.invoiceNo().trim() + " numaralı fatura gelen kutusunda zaten var");
        }
        InboxDetailDto document = inbox.createFromMail(request, f.attachmentId());
        decide(f, Outcome.imported(document.id()), "MAIL_COMPLETE");
        return document;
    }

    private StoredFile lock(long fileId, Set<MailFileStatus> expected) {
        List<StoredFile> found = jdbc.query("select id, mail_id, file_type, status, attachment_id, file_name "
                        + "from inbox_mail_file where id = ? for update",
                (rs, n) -> new StoredFile(rs.getLong("id"), rs.getLong("mail_id"), MailFileType.valueOf(rs.getString("file_type")),
                        MailFileStatus.valueOf(rs.getString("status")), rs.getLong("attachment_id"), rs.getString("file_name")), fileId);
        if (found.isEmpty()) {
            throw new NotFoundException("E-posta eki", fileId);
        }
        if (!expected.contains(found.get(0).status())) {
            throw new BusinessException("Bu ek için daha önce karar verilmiş");
        }
        return found.get(0);
    }

    private void decide(StoredFile f, Outcome o, String action) {
        Long userId = currentUser.currentUserId();
        jdbc.update("update inbox_mail_file set status = ?, reason = ?, inbox_document_id = ?, decided_at = now(), decided_by = ? where id = ?",
                o.status().name(), cut(o.reason(), 500), o.documentId(), userId, f.id());
        audit.record("INBOX_MAIL", f.id(), action, Map.of("status", f.status().name()),
                Map.of("status", o.status().name(), "file", f.fileName()), userId);
    }

    // ------------------------------------------------------------------ yardımcılar

    private void insert(long mailId, String name, MailFileType type, String sha, Long attachmentId, Outcome o) {
        jdbc.update("""
                insert into inbox_mail_file (mail_id, file_name, file_type, sha256, attachment_id, status, reason, inbox_document_id)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """, mailId, name, type.name(), sha, attachmentId, o.status().name(), cut(o.reason(), 500), o.documentId());
    }

    /** Aynı dosya e-postayla geldi ya da elle yüklenip bir gelen belgeye bağlandıysa. */
    private boolean alreadyReceived(String sha) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from inbox_mail_file where sha256 = ? and status in ('IMPORTED','WAITING','QUARANTINED'))
                    or exists(select 1 from inbox_document d join attachment a on a.id = d.attachment_id
                              where a.sha256 = ? and d.status <> 'REJECTED')
                """, Boolean.class, sha, sha));
    }

    /** Aynı ETTN ya da aynı gönderenden aynı numara (BR-12). Reddedilen belge yalnızca ETTN ile eşleşir. */
    private List<Long> findDocument(UUID ettn, String taxId, String invoiceNo) {
        List<Long> found = new ArrayList<>();
        if (ettn != null) {
            found.addAll(jdbc.queryForList("select id from inbox_document where ettn = ?", Long.class, ettn));
        }
        found.addAll(jdbc.queryForList("select id from inbox_document where sender_tax_id = ? and invoice_no = ? "
                + "and status <> 'REJECTED' order by id", Long.class, taxId, invoiceNo));
        return found;
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String cut(String s, int max) {
        if (s == null) {
            return null;
        }
        String clean = s.replace("\u0000", "");
        return clean.length() <= max ? clean : clean.substring(0, max);
    }
}
