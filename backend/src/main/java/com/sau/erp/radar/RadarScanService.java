package com.sau.erp.radar;

import com.sau.erp.common.parameter.ParameterService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tarama: kuralların bulduklarını kayıtlı bulgularla karşılaştırır. Yeni durum için bulgu açar, süreni günceller,
 * ortadan kalkanı kapatır. Aynı veriyle ikinci tarama hiçbir şeyi değiştirmez (RAD-01, RAD-04).
 */
@Service
public class RadarScanService {

    public enum Trigger { NIGHTLY, DOCUMENT, MANUAL }

    /** İki uygulama kopyası aynı anda tarayamaz. */
    private static final long LOCK = 7_310_013L;
    private static final int DETAIL_LENGTH = 600;

    private record Existing(long id, FindingStatus status, BigDecimal amount, long docId, boolean closedByUser) {
    }

    private final JdbcTemplate jdbc;
    private final RadarDetector detector;
    private final ParameterService parameters;

    RadarScanService(JdbcTemplate jdbc, RadarDetector detector, ParameterService parameters) {
        this.jdbc = jdbc;
        this.detector = detector;
        this.parameters = parameters;
    }

    @Transactional
    public void scan(Trigger trigger, LocalDate today) {
        Instant started = Instant.now();
        jdbc.query("select pg_advisory_xact_lock(?)", rs -> { }, LOCK);
        // Kullanıcı kararları tarama bitene kadar bekler; önce kilit, sonra okuma
        Map<String, Existing> existing = new HashMap<>();
        jdbc.query("select id, finding_key, status, amount_try, doc_id, closed_by from radar_finding order by id for update", rs -> {
            existing.put(rs.getString("finding_key"), new Existing(rs.getLong("id"), FindingStatus.valueOf(rs.getString("status")),
                    rs.getBigDecimal("amount_try"), rs.getLong("doc_id"), rs.getObject("closed_by") != null));
        });
        List<Detection> detections = detector.detect(today);
        BigDecimal minImpact = parameters.getDecimal(ParameterService.RADAR_MIN_PRICE_IMPACT, new BigDecimal("500"));
        LocalDate defaultDue = today.plusDays(parameters.getInt(ParameterService.RADAR_RESOLVE_DAYS, 7));

        int opened = 0;
        Set<String> seen = new HashSet<>();
        for (Detection d : detections) {
            seen.add(d.key());
            boolean minor = d.rule().isPriceRule() && d.amountTry().compareTo(minImpact) < 0;
            Existing e = existing.get(d.key());
            if (e == null) {
                insert(d, minor, defaultDue);
                opened++;
            } else if (e.status().isClosed()) {
                // Kullanıcının kapattığı bulgu, tutarı veya belgesi değişmedikçe yeniden açılmaz
                boolean changed = e.amount().compareTo(d.amountTry()) != 0 || e.docId() != d.docId();
                if (!e.closedByUser() || changed) {
                    reopen(e.id(), d, minor, defaultDue);
                    opened++;
                }
            } else {
                refresh(e, d, minor);
            }
        }
        int closed = 0;
        for (var e : existing.entrySet()) {
            if (!e.getValue().status().isClosed() && !seen.contains(e.getKey())) {
                closed += jdbc.update("update radar_finding set status = 'RESOLVED', closed_at = now(), closed_by = null, "
                        + "close_note = 'Durum ortadan kalktı', false_alarm_requested_by = null, false_alarm_reason = null where id = ?",
                        e.getValue().id());
            }
        }
        jdbc.update("insert into radar_scan (trigger_type, status, started_at, finished_at, detected, opened, closed) "
                + "values (?, 'SUCCESS', ?, clock_timestamp(), ?, ?, ?)", trigger.name(), Timestamp.from(started),
                detections.size(), opened, closed);
    }

    @Transactional
    public void recordFailure(Trigger trigger, Instant started, String error) {
        jdbc.update("insert into radar_scan (trigger_type, status, started_at, finished_at, error) "
                + "values (?, 'FAILED', ?, clock_timestamp(), ?)", trigger.name(), Timestamp.from(started), cut(error, 500));
    }

    private void insert(Detection d, boolean minor, LocalDate defaultDue) {
        jdbc.update("insert into radar_finding (rule_code, finding_key, status, minor, amount_try, detail, doc_type, doc_id, "
                        + "doc_no, party_id, due_date, assigned_role) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                d.rule().code(), d.key(), status(d), minor, d.amountTry(), cut(d.detail(), DETAIL_LENGTH), d.docType().name(),
                d.docId(), cut(d.docNo(), 50), d.partyId(), due(d, defaultDue), d.rule().role());
    }

    private void reopen(long id, Detection d, boolean minor, LocalDate defaultDue) {
        jdbc.update("update radar_finding set status = ?, minor = ?, amount_try = ?, detail = ?, doc_type = ?, doc_id = ?, "
                        + "doc_no = ?, due_date = ?, first_seen_at = now(), last_seen_at = now(), assigned_to = null, closed_at = null, "
                        + "closed_by = null, close_note = null, recovered_try = null, false_alarm_reason = null, "
                        + "false_alarm_requested_by = null where id = ?",
                status(d), minor, d.amountTry(), cut(d.detail(), DETAIL_LENGTH), d.docType().name(), d.docId(),
                cut(d.docNo(), 50), due(d, defaultDue), id);
    }

    /** İzlenen bulgu koşulu dolunca açılır. Tutar değişirse bekleyen yanlış alarm isteği düşer: onaylanan artık aynı şey değildir. */
    private void refresh(Existing e, Detection d, boolean minor) {
        boolean changed = e.amount().compareTo(d.amountTry()) != 0 || e.docId() != d.docId();
        String status = e.status() == FindingStatus.WATCHING ? status(d) : e.status().name();
        jdbc.update("update radar_finding set status = ?, minor = ?, amount_try = ?, detail = ?, doc_type = ?, doc_id = ?, doc_no = ?, "
                        + "due_date = coalesce(?, due_date), last_seen_at = now(), "
                        + "false_alarm_reason = case when ? then null else false_alarm_reason end, "
                        + "false_alarm_requested_by = case when ? then null else false_alarm_requested_by end where id = ?",
                status, minor, d.amountTry(), cut(d.detail(), DETAIL_LENGTH), d.docType().name(), d.docId(), cut(d.docNo(), 50),
                d.dueDate(), changed, changed, e.id());
    }

    private static String status(Detection d) {
        return (d.watching() ? FindingStatus.WATCHING : FindingStatus.OPEN).name();
    }

    private static LocalDate due(Detection d, LocalDate defaultDue) {
        return d.dueDate() == null ? defaultDue : d.dueDate();
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
