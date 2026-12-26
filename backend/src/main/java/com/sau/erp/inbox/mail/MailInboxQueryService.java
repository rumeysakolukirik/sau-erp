package com.sau.erp.inbox.mail;

import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.inbox.mail.MailInboxDtos.MailFileDto;
import com.sau.erp.inbox.mail.MailInboxDtos.MailStateDto;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

/** "Postadan gelenler" ekranının sorguları. */
@Service
@Transactional(readOnly = true)
@EnableConfigurationProperties(MailInboxProperties.class)
public class MailInboxQueryService {

    private static final String OPEN = "f.status in ('WAITING','QUARANTINED')";
    private static final String SELECT = """
            select f.id, f.file_name, f.file_type, f.status, f.reason, f.attachment_id, f.inbox_document_id, d.invoice_no,
                   m.sender_address, m.sender_name, m.subject, m.sent_at, p.id as party_id, p.code as party_code, p.tax_id,
                   coalesce(p.title, nullif(trim(concat(p.first_name, ' ', p.last_name)), '')) as party_name
            from inbox_mail_file f join inbox_mail m on m.id = f.mail_id
            left join party p on p.id = m.party_id left join inbox_document d on d.id = f.inbox_document_id
            """;

    private static final RowMapper<MailFileDto> MAPPER = (rs, n) -> new MailFileDto(rs.getLong("id"), rs.getString("file_name"),
            MailFileType.valueOf(rs.getString("file_type")), MailFileStatus.valueOf(rs.getString("status")), rs.getString("reason"),
            rs.getObject("attachment_id", Long.class), rs.getObject("inbox_document_id", Long.class), rs.getString("invoice_no"),
            rs.getString("sender_address"), rs.getString("sender_name"), rs.getString("subject"),
            rs.getTimestamp("sent_at").toInstant(), rs.getObject("party_id", Long.class), rs.getString("party_code"),
            rs.getString("party_name"), rs.getString("tax_id"));

    private final JdbcTemplate jdbc;
    private final MailInboxProperties properties;

    public MailInboxQueryService(JdbcTemplate jdbc, MailInboxProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    public PageResponse<MailFileDto> list(boolean openOnly, int page, int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        String where = openOnly ? " where " + OPEN : "";
        List<MailFileDto> items = jdbc.query(SELECT + where + " order by m.sent_at desc, f.id desc limit ? offset ?", MAPPER,
                pageable.getPageSize(), pageable.getOffset());
        long total = count(where);
        return PageResponse.of(new PageImpl<>(items, pageable, total), f -> f);
    }

    public MailFileDto get(long id) {
        return jdbc.query(SELECT + " where f.id = ?", MAPPER, id).stream().findFirst()
                .orElseThrow(() -> new NotFoundException("E-posta eki", id));
    }

    public MailStateDto state() {
        long open = count(" where " + OPEN);
        return jdbc.queryForObject("select last_attempt_at, last_success_at, last_error from inbox_mail_state",
                (rs, n) -> new MailStateDto(properties.configured(), properties.folder(), instant(rs, "last_attempt_at"),
                        instant(rs, "last_success_at"), rs.getString("last_error"), open));
    }

    private long count(String where) {
        Long n = jdbc.queryForObject("select count(*) from inbox_mail_file f" + where, Long.class);
        return n == null ? 0 : n;
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
