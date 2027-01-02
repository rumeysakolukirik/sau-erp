package com.sau.erp.radar;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.invoice.dto.FromDespatchRequest;
import com.sau.erp.invoice.service.InvoiceService;
import com.sau.erp.radar.RadarDtos.CategoryTotal;
import com.sau.erp.radar.RadarDtos.FindingDto;
import com.sau.erp.radar.RadarDtos.MonthlyGain;
import com.sau.erp.radar.RadarDtos.ResolveRequest;
import com.sau.erp.radar.RadarDtos.RuleCount;
import com.sau.erp.radar.RadarDtos.ScanDto;
import com.sau.erp.radar.RadarDtos.SummaryDto;
import com.sau.erp.user.service.CurrentUserService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Bulguların listesi, özeti ve kullanıcı kararları (RAD-03, 05, 06, 08, 10). */
@Service
@Transactional(readOnly = true)
public class RadarFindingService {

    private static final Duration SCAN_MAX_AGE = Duration.ofHours(26);
    private static final String SELECT = """
            select f.*, ua.full_name as assigned_name, uc.full_name as closed_name, ur.full_name as requested_name
            from radar_finding f left join app_user ua on ua.id = f.assigned_to
            left join app_user uc on uc.id = f.closed_by left join app_user ur on ur.id = f.false_alarm_requested_by
            """;

    private final JdbcTemplate jdbc;
    private final ParameterService parameters;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final InvoiceService invoices;

    RadarFindingService(JdbcTemplate jdbc, ParameterService parameters, CurrentUserService currentUser, AuditService audit,
                        InvoiceService invoices) {
        this.jdbc = jdbc;
        this.parameters = parameters;
        this.currentUser = currentUser;
        this.audit = audit;
        this.invoices = invoices;
    }

    // ------------------------------------------------------------------ sorgular

    /** status boşsa açık ve incelenenler. Küçük tutarlı fiyat bulguları yalnızca includeMinor ile gelir. */
    public PageResponse<FindingDto> list(FindingStatus status, String ruleCode, RadarRule.Category category,
                                         boolean includeMinor, int page, int size) {
        List<String> rules = new ArrayList<>();
        for (RadarRule r : RadarRule.values()) {
            if ((ruleCode == null || r.code().equals(ruleCode)) && (category == null || r.category() == category)) {
                rules.add(r.code());
            }
        }
        String[] statuses = status == null ? new String[]{"OPEN", "IN_REVIEW"} : new String[]{status.name()};
        String where = " where f.status = any(?) and f.rule_code = any(?) and (? or not f.minor or f.status = 'WATCHING')";
        int limit = Math.min(Math.max(size, 1), 100);
        int p = Math.max(page, 0);
        Object[] filter = {statuses, rules.toArray(String[]::new), includeMinor};
        Long total = jdbc.queryForObject("select count(*) from radar_finding f" + where, Long.class, filter);
        long count = total == null ? 0 : total;
        List<FindingDto> items = jdbc.query(SELECT + where + " order by " + (status != null && status.isClosed()
                ? "f.closed_at desc" : "f.amount_try desc") + ", f.id limit " + limit + " offset " + (long) p * limit, MAPPER, filter);
        return new PageResponse<>(items, p, limit, count, (int) ((count + limit - 1) / limit));
    }

    public FindingDto get(Long id) {
        return jdbc.query(SELECT + " where f.id = ?", MAPPER, id).stream().findFirst()
                .orElseThrow(() -> new NotFoundException("Radar bulgusu", id));
    }

    /**
     * Sınıf toplamları (RAD-08). Aynı belge birden çok kuralda çıkarsa sınıfa bir kez, en büyük tutarıyla girer.
     * Bir kuralın aynı belgedeki farklı bulguları (ör. iki ayrı ürüne zam) farklı paralar olduğu için toplanır.
     */
    public SummaryDto summary() {
        record Doc(RadarRule.Category category, String type, long id) {
        }
        Map<Doc, BigDecimal> perDoc = new HashMap<>();
        Map<RadarRule, RuleCount> perRule = new EnumMap<>(RadarRule.class);
        Map<RadarRule.Category, Long> counts = new EnumMap<>(RadarRule.Category.class);
        jdbc.query("select rule_code, doc_type, doc_id, count(*) as cnt, sum(amount_try) as amount from radar_finding "
                + "where status in ('OPEN','IN_REVIEW') and not minor group by rule_code, doc_type, doc_id", rs -> {
            RadarRule rule = RadarRule.ofCode(rs.getString("rule_code"));
            BigDecimal amount = rs.getBigDecimal("amount");
            long cnt = rs.getLong("cnt");
            perDoc.merge(new Doc(rule.category(), rs.getString("doc_type"), rs.getLong("doc_id")), amount, BigDecimal::max);
            perRule.merge(rule, new RuleCount(rule.code(), rule.title(), cnt, amount), (a, b) -> new RuleCount(a.ruleCode(),
                    a.ruleTitle(), a.count() + b.count(), a.amountTry().add(b.amountTry())));
            counts.merge(rule.category(), cnt, Long::sum);
        });
        Map<RadarRule.Category, BigDecimal> amounts = new EnumMap<>(RadarRule.Category.class);
        perDoc.forEach((d, amount) -> amounts.merge(d.category(), amount, BigDecimal::add));
        List<CategoryTotal> totals = new ArrayList<>();
        for (RadarRule.Category c : RadarRule.Category.values()) {
            totals.add(new CategoryTotal(c, amounts.getOrDefault(c, BigDecimal.ZERO), counts.getOrDefault(c, 0L)));
        }
        Instant lastSuccess = jdbc.query("select max(finished_at) from radar_scan where status = 'SUCCESS'",
                rs -> rs.next() && rs.getTimestamp(1) != null ? rs.getTimestamp(1).toInstant() : null);
        return new SummaryDto(totals, List.copyOf(perRule.values()), count("status = 'WATCHING'"),
                count("minor and status in ('OPEN','IN_REVIEW')"), falseAlarmPercent(), gains(), lastScan(), lastSuccess,
                lastSuccess == null || lastSuccess.isBefore(Instant.now().minus(SCAN_MAX_AGE)));
    }

    private long count(String filter) {
        Long n = jdbc.queryForObject("select count(*) from radar_finding where " + filter, Long.class);
        return n == null ? 0 : n;
    }

    private BigDecimal falseAlarmPercent() {
        long falseAlarms = count("status = 'FALSE_ALARM'");
        long decided = count("closed_by is not null");
        return decided == 0 ? null : BigDecimal.valueOf(falseAlarms * 100)
                .divide(BigDecimal.valueOf(decided), 1, RoundingMode.HALF_UP);
    }

    /** Son 12 ayın kazanımı (RAD-06). */
    private List<MonthlyGain> gains() {
        return jdbc.query("select to_char(closed_at at time zone 'Europe/Istanbul', 'YYYY-MM') as month, "
                        + "sum(recovered_try) as amount, count(*) as cnt from radar_finding "
                        + "where status = 'RESOLVED' and recovered_try > 0 and closed_at > now() - interval '12 months' "
                        + "group by 1 order by 1 desc",
                (rs, n) -> new MonthlyGain(rs.getString("month"), rs.getBigDecimal("amount"), rs.getLong("cnt")));
    }

    private ScanDto lastScan() {
        return jdbc.query("select * from radar_scan order by id desc limit 1", (rs, n) -> new ScanDto(
                rs.getString("trigger_type"), rs.getString("status"), instant(rs, "started_at"), instant(rs, "finished_at"),
                rs.getInt("detected"), rs.getInt("opened"), rs.getInt("closed"), rs.getString("error")))
                .stream().findFirst().orElse(null);
    }

    // ------------------------------------------------------------------ kararlar

    @Transactional
    public FindingDto take(Long id) {
        requireActive(id);
        Long userId = currentUser.currentUserId();
        jdbc.update("update radar_finding set status = 'IN_REVIEW', assigned_to = ? where id = ?", userId, id);
        audit.record("RADAR", id, "TAKE", null, null, userId);
        return get(id);
    }

    @Transactional
    public FindingDto resolve(Long id, ResolveRequest req) {
        requireActive(id);
        Long userId = currentUser.currentUserId();
        BigDecimal recovered = req.recoveredTry() == null ? BigDecimal.ZERO : req.recoveredTry();
        jdbc.update("update radar_finding set status = 'RESOLVED', closed_at = now(), closed_by = ?, close_note = ?, "
                + "recovered_try = ?, false_alarm_reason = null, false_alarm_requested_by = null where id = ?",
                userId, req.note().trim(), recovered, id);
        audit.record("RADAR", id, "RESOLVE", null, Map.of("note", req.note().trim(), "recoveredTry", recovered), userId);
        return get(id);
    }

    /** Yanlış alarm (RAD-05). Parametredeki tutarın üstünde ikinci bir kişinin onayı gerekir. */
    @Transactional
    public FindingDto falseAlarm(Long id, String reason) {
        FindingDto f = requireActive(id);
        if (f.falseAlarmRequestedById() != null) {
            throw new BusinessException("Bu bulgu için yanlış alarm isteği zaten onay bekliyor");
        }
        Long userId = currentUser.currentUserId();
        BigDecimal limit = parameters.getDecimal(ParameterService.RADAR_SECOND_PERSON_LIMIT, new BigDecimal("50000"));
        boolean secondPerson = f.amountTry().compareTo(limit) > 0;
        if (secondPerson) {
            jdbc.update("update radar_finding set status = 'IN_REVIEW', false_alarm_reason = ?, false_alarm_requested_by = ? where id = ?",
                    reason.trim(), userId, id);
        } else {
            jdbc.update("update radar_finding set false_alarm_reason = ? where id = ?", reason.trim(), id);
            closeAsFalseAlarm(id, userId);
        }
        audit.record("RADAR", id, secondPerson ? "FALSE_ALARM_REQUEST" : "FALSE_ALARM", null, Map.of("reason", reason.trim()), userId);
        return get(id);
    }

    @Transactional
    public FindingDto decideFalseAlarm(Long id, boolean approved) {
        FindingDto f = requireActive(id);
        if (f.falseAlarmRequestedById() == null) {
            throw new BusinessException("Onay bekleyen yanlış alarm isteği yok");
        }
        Long userId = currentUser.currentUserId();
        if (approved && f.falseAlarmRequestedById().equals(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Yanlış alarm isteğini, isteyenden farklı biri onaylamalıdır");
        }
        if (approved) {
            closeAsFalseAlarm(id, userId);
        } else {
            jdbc.update("update radar_finding set false_alarm_reason = null, false_alarm_requested_by = null where id = ?", id);
        }
        audit.record("RADAR", id, approved ? "FALSE_ALARM" : "FALSE_ALARM_DECLINED", null,
                Map.of("reason", f.falseAlarmReason(), "requestedBy", f.falseAlarmRequestedById()), userId);
        return get(id);
    }

    private void closeAsFalseAlarm(Long id, Long userId) {
        jdbc.update("update radar_finding set status = 'FALSE_ALARM', closed_at = now(), closed_by = ? where id = ?", userId, id);
    }

    /**
     * KR-01 bulgusundan fatura taslağı (RAD-10). Taslak stok ve cariyi değiştirmez; bulgu, fatura onaylanınca
     * kendiliğinden kapanır. İrsaliyenin taslağı zaten varsa yenisi açılmaz.
     */
    @Transactional
    public Long invoiceDraft(Long id) {
        FindingDto f = requireActive(id);
        if (!RadarRule.KR_01.code().equals(f.ruleCode())) {
            throw ValidationFailedException.of("id", "Fatura taslağı yalnızca faturalanmamış irsaliye bulgusundan hazırlanır");
        }
        List<Long> drafts = jdbc.queryForList("select i.id from invoice i join invoice_despatch x on x.invoice_id = i.id "
                + "where x.despatch_id = ? and i.status = 'DRAFT' order by i.id limit 1", Long.class, f.docId());
        Long invoiceId = drafts.isEmpty() ? invoices.fromDespatches(new FromDespatchRequest(List.of(f.docId()),
                LocalDate.now(ZoneId.of("Europe/Istanbul")), null)).id() : drafts.get(0);
        Long userId = currentUser.currentUserId();
        jdbc.update("update radar_finding set status = 'IN_REVIEW', assigned_to = ? where id = ?", userId, id);
        audit.record("RADAR", id, "INVOICE_DRAFT", null, Map.of("invoiceId", invoiceId), userId);
        return invoiceId;
    }

    /** Bulguyu kilitler; kapanmışsa hata verir. */
    private FindingDto requireActive(Long id) {
        jdbc.queryForList("select id from radar_finding where id = ? for update", id);
        FindingDto f = get(id);
        if (f.status().isClosed()) {
            throw new BusinessException("Bulgu zaten kapatılmış");
        }
        return f;
    }

    private static final RowMapper<FindingDto> MAPPER = (rs, n) -> {
        RadarRule rule = RadarRule.ofCode(rs.getString("rule_code"));
        long docId = rs.getLong("doc_id");
        String docType = rs.getString("doc_type");
        return new FindingDto(rs.getLong("id"), rule.code(), rule.title(), rule.category(),
                FindingStatus.valueOf(rs.getString("status")), rs.getBoolean("minor"), rs.getBigDecimal("amount_try"),
                rs.getString("detail"), rule.suggestion(), docType, docId, rs.getString("doc_no"),
                Detection.DocType.valueOf(docType).link(docId), rs.getObject("due_date", LocalDate.class),
                rs.getString("assigned_role"), rs.getString("assigned_name"), instant(rs, "first_seen_at"),
                instant(rs, "last_seen_at"), rs.getString("false_alarm_reason"),
                rs.getObject("false_alarm_requested_by", Long.class), rs.getString("requested_name"), instant(rs, "closed_at"),
                rs.getString("closed_name"), rs.getString("close_note"), rs.getBigDecimal("recovered_try"));
    };

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
