package com.sau.erp.desk;

import com.sau.erp.common.ReturnedAmountSql;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.common.security.Roles;
import com.sau.erp.common.text.TrFormat;
import com.sau.erp.radar.RadarRule;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Bugün Masası (BGN-01): her rolün önündeki işleri tek listede toplar. Sıra: yasal süresi yaklaşan, TL etkisi
 * büyük olan, uzun süredir bekleyen. Hem ana sayfa hem de sabah özeti (EPS-03) bu listeyi kullanır.
 */
@Service
@Transactional(readOnly = true)
public class WorkItemService {

    private static final int CHEQUE_DAYS = 7;
    private static final int PER_TYPE = 20;
    private static final int NO_RESPONSE_WARN_MINUTES = 15;
    private static final String PARTY_NAME = "coalesce(p.title, concat(p.first_name, ' ', p.last_name))";

    static final Comparator<WorkItem> ORDER = Comparator
            .comparing(WorkItem::legalDeadline, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(WorkItem::amountTry, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(Comparator.comparingLong(WorkItem::waitingDays).reversed());

    private final JdbcTemplate jdbc;
    private final ParameterService parameters;

    public WorkItemService(JdbcTemplate jdbc, ParameterService parameters) {
        this.jdbc = jdbc;
        this.parameters = parameters;
    }

    /** @param warehouses kullanıcının görebildiği depolar; sınır yoksa null (BranchScope) */
    public List<WorkItem> forUser(Set<String> roles, Set<Long> warehouses, LocalDate today) {
        boolean manager = roles.contains(Roles.YONETICI);
        boolean accounting = roles.contains(Roles.MUHASEBE);
        boolean sales = roles.contains(Roles.SATIS);
        boolean warehouse = roles.contains(Roles.DEPO);

        List<WorkItem> items = new ArrayList<>();
        if (accounting) {
            items.addAll(inbox("d.status in ('NEW','IN_REVIEW')", "Gelen fatura karar bekliyor", today));
        }
        if (manager) {
            items.addAll(inbox("d.status = 'PENDING_APPROVAL'", "Gelen fatura onayınızı bekliyor", today));
        }
        if (accounting || sales) {
            items.addAll(uninvoicedDespatches(today));
        }
        if (accounting || manager) {
            items.addAll(draftInvoices(today));
            items.addAll(cheques(today));
        }
        if (accounting) {
            items.addAll(mailFiles(today));
            items.addAll(sendErrors(today));
            items.addAll(slowDeliveries(today));
            items.addAll(undeliveredResponses(today));
            items.addAll(reminderDrafts(today));
            items.addAll(exchangeDifferences(today));
        }
        boolean finance = manager || accounting || sales;
        boolean region = roles.contains(Roles.BOLGE_MUDURU);
        if (finance) {
            items.addAll(overdueReceivables(today));
        }
        if (accounting || manager) {
            items.addAll(failedEmails(today, manager));
            items.addAll(radarFindings(roles, today));
        }
        if (accounting || manager) {
            items.addAll(mailboxError());
        }
        if (manager) {
            items.addAll(missedRadarScan());
        }
        if (warehouse) {
            items.addAll(draftDespatches(today, warehouses));
            if (warehouses == null) {
                items.addAll(lowStock()); // asgari stok şirket toplamıdır, şubenin işi değildir
            }
            items.addAll(expiredLots("l.expiry_kind = 'STT'", "Tarihi geçen ürün imha edilmeli", today, warehouses));
        }
        if (manager) {
            items.addAll(expiredLots("l.expiry_kind = 'TETT' and l.sale_allowed_at is null",
                    "Tavsiye edilen tarihi geçen ürün karar bekliyor", today, warehouses));
        }
        if (region) {
            items.addAll(transfers("t.status = 'PROPOSED' and t.escalated_at is null", "from",
                    "Transfer önerisi onayınızı bekliyor", today, warehouses));
        }
        if (manager) {
            items.addAll(transfers("t.status = 'PROPOSED' and t.escalated_at is not null", "from",
                    "Yanıtlanmayan transfer önerisi size geçti", today, warehouses));
        }
        if (region || manager) {
            items.addAll(transfers("t.status = 'RECEIVED' and exists (select 1 from branch_transfer_line d where d.transfer_id = t.id "
                            + "and d.received_quantity < d.quantity and d.difference_kind is null)", "to",
                    "Eksik teslim açıklama bekliyor", today, warehouses));
        }
        if (warehouse) {
            items.addAll(transfers("t.status = 'APPROVED'", "from", "Transfer sevk edilecek", today, warehouses));
            items.addAll(transfers("t.status = 'SHIPPED'", "to", "Yoldaki mal teslim alınacak", today, warehouses));
        }
        return items.stream().map(i -> finance || region ? i : i.withoutAmount()).sorted(ORDER).toList();
    }

    private List<WorkItem> inbox(String filter, String title, LocalDate today) {
        return jdbc.query("select d.id, d.sender_title, d.invoice_no, d.response_deadline, d.due_date, "
                        + "d.payable_amount * coalesce(d.exchange_rate, 1) as amount, "
                        + "(d.received_at at time zone 'Europe/Istanbul')::date as since from inbox_document d "
                        + "where " + filter + " order by d.response_deadline nulls last, amount desc limit " + PER_TYPE,
                (rs, n) -> {
                    LocalDate deadline = rs.getObject("response_deadline", LocalDate.class);
                    return new WorkItem("INBOX", title,
                            rs.getString("sender_title") + " · " + rs.getString("invoice_no")
                                    + (deadline == null ? "" : " · son yanıt günü " + TrFormat.date(deadline)),
                            deadline, rs.getBigDecimal("amount"), since(rs.getObject("since", LocalDate.class), today),
                            "/gelen-kutusu/" + rs.getLong("id"))
                            .due(deadline != null ? deadline : rs.getObject("due_date", LocalDate.class));
                });
    }

    private List<WorkItem> mailFiles(LocalDate today) {
        return jdbc.query("select count(*) as cnt, min((m.fetched_at at time zone 'Europe/Istanbul')::date) as since "
                        + "from inbox_mail_file f join inbox_mail m on m.id = f.mail_id "
                        + "where f.status in ('WAITING','QUARANTINED') having count(*) > 0",
                (rs, n) -> new WorkItem("MAIL_FILE", "E-postayla gelen fatura işlem bekliyor",
                        rs.getLong("cnt") + " dosyanın bilgisi girilecek veya göndereni onaylanacak", null, null,
                        since(rs.getObject("since", LocalDate.class), today), "/gelen-kutusu/posta"));
    }

    private List<WorkItem> mailboxError() {
        return jdbc.query("select last_error from inbox_mail_state where last_error is not null",
                (rs, n) -> new WorkItem("MAILBOX_ERROR", "Fatura posta kutusunda sorun var", rs.getString("last_error"),
                        null, null, 0, "/gelen-kutusu/posta"));
    }

    /** Teslim edilip faturası kesilmemiş satış irsaliyeleri. Yasal süre: BR-05. Tutar, ürün satış fiyatıyla tahmindir. */
    private List<WorkItem> uninvoicedDespatches(LocalDate today) {
        int waitDays = parameters.getInt(ParameterService.UNINVOICED_DESPATCH_DAYS, 5);
        int legalDays = parameters.getInt(ParameterService.MAX_DAYS_AFTER_DESPATCH, 7);
        return jdbc.query("select d.id, d.despatch_no, d.despatch_date, " + PARTY_NAME + " as name, "
                        + "sum((l.quantity - l.invoiced_quantity) * pr.sales_price) filter (where pr.currency_code = 'TRY') as amount "
                        + "from despatch d join party p on p.id = d.party_id join despatch_line l on l.despatch_id = d.id "
                        + "join product pr on pr.id = l.product_id "
                        + "where d.direction = 'OUT' and d.status = 'APPROVED' and d.purpose = 'SALE' and d.despatch_date <= ? "
                        + "and l.quantity > l.invoiced_quantity "
                        + "group by d.id, d.despatch_no, d.despatch_date, p.title, p.first_name, p.last_name "
                        + "order by d.despatch_date limit " + PER_TYPE,
                (rs, n) -> {
                    LocalDate day = rs.getObject("despatch_date", LocalDate.class);
                    return new WorkItem("UNINVOICED_DESPATCH", "İrsaliyenin faturası kesilmedi",
                            rs.getString("name") + " · " + rs.getString("despatch_no") + " · fatura için son gün "
                                    + TrFormat.date(day.plusDays(legalDays)),
                            day.plusDays(legalDays), rs.getBigDecimal("amount"), since(day, today),
                            "/irsaliyeler/" + rs.getLong("id"));
                }, today.minusDays(waitDays));
    }

    private List<WorkItem> draftInvoices(LocalDate today) {
        return jdbc.query("select i.id, " + PARTY_NAME + " as name, i.payable_amount * i.exchange_rate as amount, "
                        + "(i.created_at at time zone 'Europe/Istanbul')::date as since "
                        + "from invoice i join party p on p.id = i.party_id "
                        + "where i.direction = 'SALES' and i.status = 'DRAFT' order by amount desc limit " + PER_TYPE,
                item("DRAFT_INVOICE", "Satış faturası onay bekliyor", "/faturalar/", today));
    }

    private List<WorkItem> sendErrors(LocalDate today) {
        return jdbc.query("select i.id, concat(" + PARTY_NAME + ", ' · ', i.invoice_no) as name, "
                        + "i.payable_amount * i.exchange_rate as amount, i.issue_date as since "
                        + "from invoice i join party p on p.id = i.party_id "
                        + "where i.direction = 'SALES' and i.status = 'ERROR' "
                        + "and not exists (select 1 from einvoice_submission s where s.invoice_id = i.id and s.status = 'PENDING') "
                        + "order by amount desc limit " + PER_TYPE,
                item("SEND_ERROR", "Fatura gönderilemedi, yeniden deneyin", "/faturalar/", today));
    }

    /** Program kendiliğinden sorgulamayı sürdürür; süre uzayınca muhasebenin haberi olur (ENT-01, ENT-02). */
    private List<WorkItem> slowDeliveries(LocalDate today) {
        String select = "select i.id, concat(" + PARTY_NAME + ", ' · ', i.invoice_no) as name, "
                + "i.payable_amount * i.exchange_rate as amount, (s.sent_at at time zone 'Europe/Istanbul')::date as since "
                + "from invoice i join party p on p.id = i.party_id join einvoice_submission s on s.invoice_id = i.id "
                + "where i.direction = 'SALES' and s.sent_at < now() - make_interval(mins => ?) and ";
        List<WorkItem> items = new ArrayList<>(jdbc.query(
                select + "s.status = 'PENDING' order by amount desc limit " + PER_TYPE,
                item("SEND_UNKNOWN", "Entegratörden yanıt alınamıyor", "/faturalar/", today), NO_RESPONSE_WARN_MINUTES));
        items.addAll(jdbc.query(
                select + "s.status = 'SUCCESS' and i.status = 'SENT' order by amount desc limit " + PER_TYPE,
                item("SEND_SLOW", "Fatura alıcıya henüz ulaşmadı", "/faturalar/", today),
                parameters.getInt(ParameterService.DELIVERY_WARN_HOURS, 24) * 60));
        return items;
    }

    /** İletilemeyen ret yanıtı süre dolunca kabul sayılır; bu yüzden yasal son günüyle görünür (ENT-03, BR-11). */
    private List<WorkItem> undeliveredResponses(LocalDate today) {
        return jdbc.query("select d.id, d.sender_title, d.invoice_no, d.response_deadline, r.accepted, r.status, "
                        + "d.payable_amount * coalesce(d.exchange_rate, 1) as amount, "
                        + "(r.created_at at time zone 'Europe/Istanbul')::date as since "
                        + "from inbox_response r join inbox_document d on d.id = r.inbox_document_id "
                        + "where r.status = 'FAILED' or (r.status = 'PENDING' and r.created_at < now() - make_interval(mins => ?)) "
                        + "order by d.response_deadline limit " + PER_TYPE,
                (rs, n) -> new WorkItem("INBOX_RESPONSE",
                        (rs.getBoolean("accepted") ? "Kabul" : "Ret") + ("FAILED".equals(rs.getString("status"))
                                ? " yanıtı iletilemedi, yeniden gönderin" : " yanıtı hâlâ iletilemiyor"),
                        rs.getString("sender_title") + " · " + rs.getString("invoice_no"),
                        rs.getObject("response_deadline", LocalDate.class), rs.getBigDecimal("amount"),
                        since(rs.getObject("since", LocalDate.class), today), "/gelen-kutusu/" + rs.getLong("id"))
                        .due(rs.getObject("response_deadline", LocalDate.class)),
                NO_RESPONSE_WARN_MINUTES);
    }

    /** Kur farkı faturası gerekip gerekmediğine muhasebe karar verir (BR-27). */
    private List<WorkItem> exchangeDifferences(LocalDate today) {
        return jdbc.query("select pm.id, concat(" + PARTY_NAME + ", ' · ', pm.payment_no) as name, "
                        + "sum(abs(d.difference_try)) as amount, "
                        + "min((d.created_at at time zone 'Europe/Istanbul')::date) as since "
                        + "from exchange_difference d join payment pm on pm.id = d.payment_id join party p on p.id = pm.party_id "
                        + "where d.decision = 'PENDING' and d.cancelled_at is null "
                        + "group by pm.id, p.id order by amount desc limit " + PER_TYPE,
                item("EXCHANGE_DIFFERENCE", "Kur farkı için karar bekliyor", "/finans/fisler/", today));
    }

    private List<WorkItem> cheques(LocalDate today) {
        return jdbc.query("select c.id, concat(c.serial_no, ' · ', " + PARTY_NAME + ", ' · vade ', to_char(c.due_date, 'DD.MM.YYYY')) as name, "
                        + "case when c.currency_code = 'TRY' then c.amount end as amount, c.due_date as since "
                        + "from cheque c join party p on p.id = c.party_id "
                        + "where c.status in ('PORTFOLIO','IN_BANK','ISSUED') and c.due_date <= ? order by c.due_date limit " + PER_TYPE,
                (rs, n) -> new WorkItem("CHEQUE", "Çek veya senet vadesi yaklaşıyor ya da geçti", rs.getString("name"), null,
                        rs.getBigDecimal("amount"), since(rs.getObject("since", LocalDate.class), today), "/finans/cekler")
                        .due(rs.getObject("since", LocalDate.class)),
                today.plusDays(CHEQUE_DAYS));
    }

    /** Vadesi geçen alacaklar cari bazında toplanır: tahsilatçı fatura değil müşteri arar. */
    private List<WorkItem> overdueReceivables(LocalDate today) {
        return jdbc.query("select p.id, concat(" + PARTY_NAME + ", ' · ', count(*), ' fatura') as name, "
                        + "sum((i.payable_amount - coalesce(a.allocated, 0) - coalesce(rt.returned, 0)) * i.exchange_rate) as amount, "
                        + "min(i.due_date) as since from invoice i join party p on p.id = i.party_id "
                        + "left join (select invoice_id, sum(amount) allocated from payment_allocation group by invoice_id) a on a.invoice_id = i.id"
                        + ReturnedAmountSql.JOIN
                        + "where i.direction = 'SALES' and i.invoice_type <> 'IADE' and i.status in ('APPROVED','SENT','DELIVERED','ACCEPTED') "
                        + "and i.due_date < ? and i.payable_amount > coalesce(a.allocated, 0) + coalesce(rt.returned, 0) and i.disputed_at is null "
                        + "group by p.id, p.title, p.first_name, p.last_name order by amount desc limit " + PER_TYPE,
                item("OVERDUE", "Vadesi geçmiş alacak", "/cari/", today), today);
    }

    private List<WorkItem> reminderDrafts(LocalDate today) {
        return jdbc.query("select count(*) as cnt, min((created_at at time zone 'Europe/Istanbul')::date) as since "
                        + "from email_message where kind = 'DUE_REMINDER' and status = 'DRAFT' having count(*) > 0",
                (rs, n) -> new WorkItem("REMINDER_DRAFT", "Vade hatırlatmaları onayınızı bekliyor",
                        rs.getLong("cnt") + " taslak e-posta hazır", null, null,
                        since(rs.getObject("since", LocalDate.class), today), "/e-postalar?durum=DRAFT"));
    }

    private List<WorkItem> failedEmails(LocalDate today, boolean includeNotifications) {
        return jdbc.query("select count(*) as cnt, min((created_at at time zone 'Europe/Istanbul')::date) as since "
                        + "from email_message where status = 'FAILED'"
                        + (includeNotifications ? "" : " and kind in ('INVOICE','STATEMENT','DUE_REMINDER')")
                        + " having count(*) > 0",
                (rs, n) -> new WorkItem("FAILED_EMAIL", "Gönderilemeyen e-posta var",
                        rs.getLong("cnt") + " e-posta üç denemede de gitmedi", null, null,
                        since(rs.getObject("since", LocalDate.class), today), "/e-postalar?durum=FAILED"));
    }

    /**
     * Sorumlusu bu rol olan radar bulguları. KR-01, KR-06 ve KR-10 zaten yukarıdaki listelerde (faturasız irsaliye, vadesi
     * geçmiş alacak, gelen fatura) olduğu için tekrarlanmaz; ölü stok (KR-08) günlük iş değildir, yalnızca radarda durur.
     * Küçük fiyat bulguları haftada bir, pazartesi tek satırda hatırlatılır.
     */
    private List<WorkItem> radarFindings(Set<String> roles, LocalDate today) {
        String[] assigned = roles.toArray(String[]::new);
        List<WorkItem> items = new ArrayList<>(jdbc.query("select id, rule_code, detail, amount_try, due_date, "
                        + "(first_seen_at at time zone 'Europe/Istanbul')::date as since from radar_finding "
                        + "where status in ('OPEN','IN_REVIEW') and not minor and rule_code in ('KR-02','KR-03','KR-04','KR-07','KR-11') "
                        + "and assigned_role = any(?) order by amount_try desc limit " + PER_TYPE,
                (rs, n) -> new WorkItem("RADAR", "Radar: " + RadarRule.ofCode(rs.getString("rule_code")).title(),
                        rs.getString("detail"), null, rs.getBigDecimal("amount_try"),
                        since(rs.getObject("since", LocalDate.class), today), "/radar?bulgu=" + rs.getLong("id"))
                        .due(rs.getObject("due_date", LocalDate.class)),
                (Object) assigned));
        if (today.getDayOfWeek() == DayOfWeek.MONDAY) {
            items.addAll(jdbc.query("select count(*) as cnt, sum(amount_try) as amount from radar_finding "
                            + "where minor and status in ('OPEN','IN_REVIEW','WATCHING') and assigned_role = any(?) having count(*) > 0",
                    (rs, n) -> new WorkItem("RADAR", "Haftalık özet: küçük fiyat farkları", rs.getLong("cnt")
                            + " bulgu alt sınırın altında", null, rs.getBigDecimal("amount"), 0, "/radar?kucuk=1"),
                    (Object) assigned));
        }
        return items;
    }

    /** Gece taraması çalışmadıysa yönetici hem ana sayfada hem sabah özetinde görür. */
    private List<WorkItem> missedRadarScan() {
        return jdbc.query("select max(finished_at) as last from radar_scan where status = 'SUCCESS' "
                        + "having max(finished_at) is null or max(finished_at) < now() - interval '26 hours'",
                (rs, n) -> new WorkItem("RADAR_MISSED", "Kaçak Radarı taraması çalışmadı", rs.getTimestamp("last") == null
                        ? "Henüz başarılı tarama yok" : "Son başarılı tarama " + TrFormat.date(rs.getTimestamp("last").toInstant()
                        .atZone(ZoneId.of("Europe/Istanbul")).toLocalDate()), null, null, 0, "/radar"));
    }

    /** Tarihi geçmiş ama hâlâ stokta duran partiler (BR-29). */
    private List<WorkItem> expiredLots(String filter, String title, LocalDate today, Set<Long> warehouses) {
        return jdbc.query("select l.id, l.lot_no, l.expiry_date, p.name, w.name as warehouse, u.code as unit, sum(m.quantity) as qty "
                        + "from stock_lot l join stock_movement m on m.lot_id = l.id join product p on p.id = l.product_id "
                        + "join unit u on u.id = p.unit_id join warehouse w on w.id = m.warehouse_id "
                        + "where " + filter + " and l.expiry_date < ? and (? or w.id = any(?)) "
                        + "group by l.id, p.name, w.id, u.code having sum(m.quantity) > 0 order by l.expiry_date limit " + PER_TYPE,
                (rs, n) -> new WorkItem("EXPIRED_LOT", title, rs.getString("name") + " · " + rs.getString("warehouse") + " · "
                        + TrFormat.quantity(rs.getBigDecimal("qty")) + " " + rs.getString("unit") + " · parti "
                        + rs.getString("lot_no"), null, null, since(rs.getObject("expiry_date", LocalDate.class), today),
                        "/stok/partiler?parti=" + rs.getLong("id")),
                today, warehouses == null, array(warehouses));
    }

    /** @param side işi yapacak taraf: "from" gönderen, "to" alan şube */
    private List<WorkItem> transfers(String filter, String side, String title, LocalDate today, Set<Long> warehouses) {
        int hours = parameters.getInt(ParameterService.TRANSFER_APPROVAL_HOURS, 24);
        return jdbc.query("select t.id, case when t.status = 'PROPOSED' and t.escalated_at is null "
                        + "then ((t.created_at + make_interval(hours => ?)) at time zone 'Europe/Istanbul')::date end as answer_by, "
                        + "case when t.status = 'PROPOSED' then t.saved_try end as saved_try, f.name as from_name, w.name as to_name, "
                        + "(coalesce(t.received_at, t.shipped_at, t.decided_at, t.created_at) at time zone 'Europe/Istanbul')::date as since, "
                        + "(select string_agg(p.name || ' ' || trim_scale(l.quantity) || ' ' || lower(u.name), ', ' order by l.line_no) "
                        + " from branch_transfer_line l join product p on p.id = l.product_id join unit u on u.id = p.unit_id "
                        + " where l.transfer_id = t.id) as goods "
                        + "from branch_transfer t join warehouse f on f.id = t.from_warehouse_id join warehouse w on w.id = t.to_warehouse_id "
                        + "where " + filter + " and (? or t." + side + "_warehouse_id = any(?)) order by t.id limit " + PER_TYPE,
                (rs, n) -> new WorkItem("TRANSFER", title, "Gönderen " + rs.getString("from_name") + ", alan "
                        + rs.getString("to_name") + " · " + rs.getString("goods"), null, rs.getBigDecimal("saved_try"),
                        since(rs.getObject("since", LocalDate.class), today), "/stok/transferler/" + rs.getLong("id"))
                        .due(rs.getObject("answer_by", LocalDate.class)),
                hours, warehouses == null, array(warehouses));
    }

    private static Long[] array(Set<Long> ids) {
        return ids == null ? new Long[0] : ids.toArray(Long[]::new);
    }

    private List<WorkItem> draftDespatches(LocalDate today, Set<Long> warehouses) {
        return jdbc.query("select d.id, concat(" + PARTY_NAME + ", ' · ', d.despatch_no) as name, null::numeric as amount, "
                        + "d.despatch_date as since from despatch d join party p on p.id = d.party_id "
                        + "where d.status = 'DRAFT' and (? or d.warehouse_id = any(?)) order by d.despatch_date limit " + PER_TYPE,
                item("DRAFT_DESPATCH", "İrsaliye onay bekliyor", "/irsaliyeler/", today), warehouses == null, array(warehouses));
    }

    private List<WorkItem> lowStock() {
        return jdbc.query("select p.id, p.code, p.name, coalesce(sum(m.quantity), 0) as qty, p.min_stock from product p "
                        + "left join stock_movement m on m.product_id = p.id "
                        + "where p.is_active and p.track_stock and p.min_stock > 0 "
                        + "group by p.id having coalesce(sum(m.quantity), 0) < p.min_stock order by p.code limit " + PER_TYPE,
                (rs, n) -> new WorkItem("LOW_STOCK", "Stok asgari seviyenin altında",
                        rs.getString("code") + " " + rs.getString("name") + " · mevcut " + TrFormat.quantity(rs.getBigDecimal("qty"))
                                + ", asgari " + TrFormat.quantity(rs.getBigDecimal("min_stock")), null, null, 0,
                        "/stok/urunler/" + rs.getLong("id")));
    }

    /** id, name, amount, since sütunlarını okuyan ortak eşleyici. */
    private static RowMapper<WorkItem> item(String type, String title, String linkPrefix, LocalDate today) {
        return (rs, n) -> {
            BigDecimal amount = rs.getBigDecimal("amount");
            return new WorkItem(type, title, rs.getString("name"), null, amount,
                    since(rs.getObject("since", LocalDate.class), today), linkPrefix + rs.getLong("id"));
        };
    }

    private static long since(LocalDate day, LocalDate today) {
        return Math.max(0, ChronoUnit.DAYS.between(day, today));
    }
}
