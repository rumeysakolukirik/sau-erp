package com.sau.erp.mail;

import com.sau.erp.common.api.PageResponse;
import com.sau.erp.mail.EmailDtos.EmailDetailDto;
import com.sau.erp.mail.EmailDtos.EmailSummaryDto;
import org.springframework.dao.support.DataAccessUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * E-posta kuyruğu (transactional outbox, tablo: email_message). ON CONFLICT ve FOR UPDATE SKIP LOCKED
 * gerektiği için JPA yerine SQL kullanılır; liste sorguları ekleri (PDF) belleğe almaz.
 */
@Repository
public class EmailOutbox {

    static final int MAX_ATTEMPTS = 3;
    /** Gönderim sırasında uygulama kapanırsa kayıt bu süre sonunda yeniden alınır. */
    private static final Duration LEASE = Duration.ofMinutes(10);

    private static final String SUMMARY = """
            select m.id, m.kind, m.status, m.recipient, m.subject, m.attachment_name, m.party_id,
                   coalesce(p.title, nullif(trim(concat(p.first_name, ' ', p.last_name)), '')) as party_name,
                   m.invoice_id, m.attempts, m.last_error, m.created_at, m.sent_at, m.body_text
            from email_message m left join party p on p.id = m.party_id
            """;

    private static final RowMapper<EmailSummaryDto> SUMMARY_MAPPER = (rs, n) -> new EmailSummaryDto(rs.getLong("id"),
            EmailKind.valueOf(rs.getString("kind")), EmailStatus.valueOf(rs.getString("status")),
            rs.getString("recipient"), rs.getString("subject"), rs.getString("attachment_name"),
            rs.getObject("party_id", Long.class), rs.getString("party_name"), rs.getObject("invoice_id", Long.class),
            rs.getInt("attempts"), rs.getString("last_error"), rs.getTimestamp("created_at").toInstant(),
            rs.getTimestamp("sent_at") == null ? null : rs.getTimestamp("sent_at").toInstant());

    /** Gönderilmek üzere alınmış kayıt. */
    record Claimed(long id, String recipient, String subject, String text, String html, String attachmentName,
                   byte[] attachment, int attempt) {
    }

    private final JdbcTemplate jdbc;

    public EmailOutbox(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Çağıran işin transaction'ına yazar: iş geri alınırsa e-posta da gitmez. Aynı olay zaten yazılmışsa boş döner. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Long> add(OutgoingEmail e) {
        List<Long> ids = jdbc.queryForList("""
                insert into email_message (kind, status, event_key, recipient, subject, body_text, body_html,
                                           attachment_name, attachment_data, party_id, invoice_id, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (event_key) do nothing returning id
                """, Long.class, e.kind().name(), e.status().name(), e.eventKey(), e.recipient(), cleanSubject(e.subject()),
                e.text(), e.html(), e.attachmentName(), e.attachment(), e.partyId(), e.invoiceId(), e.createdBy());
        return ids.stream().findFirst();
    }

    /** Konu dış veriden gelebilir (gönderen unvanı); satır sonu e-posta başlığına sızmamalı. */
    static String cleanSubject(String subject) {
        String s = subject.replaceAll("\\p{Cntrl}+", " ").strip();
        return s.length() > 250 ? s.substring(0, 250) : s;
    }

    // ------------------------------------------------------------------ gönderim

    /** Sırası gelenleri alır. SKIP LOCKED sayesinde iki uygulama kopyası aynı e-postayı almaz. */
    @Transactional
    public List<Claimed> claim(int limit) {
        jdbc.update("""
                update email_message set status = 'FAILED', last_error = coalesce(last_error, 'Gönderim yarıda kaldı')
                where status = 'SENDING' and next_attempt_at <= now() and attempts >= ?
                """, MAX_ATTEMPTS);
        return jdbc.query("""
                update email_message set status = 'SENDING', attempts = attempts + 1, next_attempt_at = ?
                where id in (select id from email_message
                             where status in ('PENDING','SENDING') and next_attempt_at <= now()
                             order by next_attempt_at, id limit ? for update skip locked)
                returning id, recipient, subject, body_text, body_html, attachment_name, attachment_data, attempts
                """, (rs, n) -> new Claimed(rs.getLong("id"), rs.getString("recipient"), rs.getString("subject"),
                rs.getString("body_text"), rs.getString("body_html"), rs.getString("attachment_name"),
                rs.getBytes("attachment_data"), rs.getInt("attempts")), Timestamp.from(Instant.now().plus(LEASE)), limit);
    }

    @Transactional
    public void markSent(long id) {
        jdbc.update("update email_message set status = 'SENT', sent_at = now(), last_error = null where id = ?", id);
    }

    @Transactional
    public void markError(long id, String error, Duration retryAfter) {
        jdbc.update("update email_message set status = ?, last_error = ?, next_attempt_at = ? where id = ?",
                (retryAfter == null ? EmailStatus.FAILED : EmailStatus.PENDING).name(), truncate(error, 500),
                Timestamp.from(Instant.now().plus(retryAfter == null ? Duration.ZERO : retryAfter)), id);
    }

    // ------------------------------------------------------------------ taslak ve yeniden deneme

    /** Yalnızca taslak düzenlenebilir; satır sayısı 0 ise kayıt artık taslak değildir. */
    @Transactional
    public boolean updateDraft(long id, String to, String subject, String text, String html) {
        return jdbc.update("""
                update email_message set recipient = ?, subject = ?, body_text = ?, body_html = ?
                where id = ? and status = 'DRAFT'
                """, to, cleanSubject(subject), text, html, id) == 1;
    }

    @Transactional
    public boolean approveDraft(long id, Long userId) {
        return jdbc.update("""
                update email_message set status = 'PENDING', approved_by = ?, next_attempt_at = now()
                where id = ? and status = 'DRAFT'
                """, userId, id) == 1;
    }

    @Transactional
    public boolean cancel(long id, String reason) {
        return jdbc.update("""
                update email_message set status = 'CANCELLED', last_error = coalesce(?, last_error)
                where id = ? and status in ('DRAFT','PENDING','FAILED')
                """, reason, id) == 1;
    }

    @Transactional
    public boolean retry(long id) {
        return jdbc.update("""
                update email_message set status = 'PENDING', attempts = 0, next_attempt_at = now()
                where id = ? and status = 'FAILED'
                """, id) == 1;
    }

    // ------------------------------------------------------------------ sorgular

    public PageResponse<EmailSummaryDto> list(Collection<EmailKind> kinds, EmailStatus status, Long partyId,
                                              Long invoiceId, int page, int size) {
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where m.kind = any (string_to_array(?, ','))");
        args.add(String.join(",", kinds.stream().map(Enum::name).toList()));
        if (status != null) {
            where.append(" and m.status = ?");
            args.add(status.name());
        }
        if (partyId != null) {
            where.append(" and m.party_id = ?");
            args.add(partyId);
        }
        if (invoiceId != null) {
            where.append(" and m.invoice_id = ?");
            args.add(invoiceId);
        }
        long total = jdbc.queryForObject("select count(*) from email_message m" + where, Long.class, args.toArray());
        int limit = Math.clamp(size, 1, 100);
        int index = Math.max(page, 0);
        args.add(limit);
        args.add((long) index * limit);
        List<EmailSummaryDto> items = jdbc.query(SUMMARY + where + " order by m.id desc limit ? offset ?",
                SUMMARY_MAPPER, args.toArray());
        return new PageResponse<>(items, index, limit, total, (int) ((total + limit - 1) / limit));
    }

    public Optional<EmailDetailDto> find(long id) {
        return Optional.ofNullable(DataAccessUtils.singleResult(jdbc.query(SUMMARY + " where m.id = ?",
                (rs, n) -> new EmailDetailDto(SUMMARY_MAPPER.mapRow(rs, n), rs.getString("body_text")), id)));
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
