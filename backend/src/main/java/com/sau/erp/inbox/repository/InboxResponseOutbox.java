package com.sau.erp.inbox.repository;

import com.sau.erp.inbox.domain.InboxResponseStatus;
import com.sau.erp.inbox.dto.InboxDetailDto;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Kabul/ret yanıtlarının kuyruğu (transactional outbox, tablo: inbox_response). FOR UPDATE SKIP LOCKED gerektiği için
 * e-posta kuyruğundaki gibi SQL kullanılır.
 */
@Repository
public class InboxResponseOutbox {

    /** Gönderilmek üzere alınmış yanıt. */
    public record Claimed(long id, long documentId, UUID ettn, boolean accepted, String reason, int attempt) {
    }

    private final JdbcTemplate jdbc;

    public InboxResponseOutbox(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Kararın işlemine yazar: karar geri alınırsa yanıt da gitmez. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(long documentId, UUID ettn, boolean accepted, String reason) {
        jdbc.update("insert into inbox_response (inbox_document_id, ettn, accepted, reason) values (?, ?, ?, ?)",
                documentId, ettn, accepted, reason);
    }

    /**
     * Sırası gelen bir yanıtı alır. SKIP LOCKED ve ileri alınan next_attempt_at sayesinde iki uygulama kopyası aynı
     * yanıtı aynı anda göndermez.
     *
     * @param documentId yalnızca bu belgenin yanıtı; null ise sıradaki
     * @param lease      gönderim yarıda kalırsa yanıtın yeniden alınabileceği süre
     */
    @Transactional
    public Optional<Claimed> claim(Long documentId, Duration lease) {
        return jdbc.query("""
                update inbox_response set attempts = attempts + 1, next_attempt_at = ?
                where id = (select id from inbox_response
                            where status = 'PENDING' and next_attempt_at <= now()
                              and (?::bigint is null or inbox_document_id = ?::bigint)
                            order by next_attempt_at, id limit 1 for update skip locked)
                returning id, inbox_document_id, ettn, accepted, reason, attempts
                """, (rs, n) -> new Claimed(rs.getLong("id"), rs.getLong("inbox_document_id"),
                rs.getObject("ettn", UUID.class), rs.getBoolean("accepted"), rs.getString("reason"),
                rs.getInt("attempts")), Timestamp.from(Instant.now().plus(lease)), documentId, documentId)
                .stream().findFirst();
    }

    /** @return false: diğer uygulama kopyası bu arada sonuçlandırdı */
    @Transactional
    public boolean markSent(long id, String code, String message) {
        return jdbc.update("""
                update inbox_response set status = 'SENT', sent_at = now(), response_code = ?, response_message = ?
                where id = ? and status <> 'SENT'
                """, code, message, id) == 1;
    }

    @Transactional
    public void markFailed(Claimed c, String code, String message) {
        jdbc.update("""
                update inbox_response set status = 'FAILED', response_code = ?, response_message = ?
                where id = ? and status = 'PENDING' and attempts = ?
                """, code, message, c.id(), c.attempt());
    }

    @Transactional
    public void retryLater(Claimed c, String message, Duration after) {
        jdbc.update("""
                update inbox_response set response_message = ?, next_attempt_at = ?
                where id = ? and status = 'PENDING' and attempts = ?
                """, message, Timestamp.from(Instant.now().plus(after)), c.id(), c.attempt());
    }

    /** Geri çevrilmiş yanıtı yeniden kuyruğa alır. */
    @Transactional
    public boolean requeue(long documentId) {
        return jdbc.update("""
                update inbox_response set status = 'PENDING', attempts = 0, next_attempt_at = now(),
                                          response_code = null, response_message = null
                where inbox_document_id = ? and status = 'FAILED'
                """, documentId) == 1;
    }

    public Optional<InboxDetailDto.Response> find(long documentId) {
        return jdbc.query("""
                select status, accepted, attempts, response_message, sent_at from inbox_response where inbox_document_id = ?
                """, (rs, n) -> new InboxDetailDto.Response(InboxResponseStatus.valueOf(rs.getString("status")),
                rs.getBoolean("accepted"), rs.getInt("attempts"), rs.getString("response_message"),
                rs.getTimestamp("sent_at") == null ? null : rs.getTimestamp("sent_at").toInstant()), documentId)
                .stream().findFirst();
    }
}
