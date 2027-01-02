package com.sau.erp.radar;

import com.sau.erp.common.ReturnedAmountSql;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.common.text.TrFormat;
import com.sau.erp.cost.CostLedger;
import com.sau.erp.cost.CostLedger.SaleLine;
import com.sau.erp.cost.CostService;
import com.sau.erp.transfer.service.ExpiryForecastService;
import com.sau.erp.transfer.service.TransferPlanner;
import com.sau.erp.radar.Detection.DocType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Kaçak Radarı kurallarını çalıştırır (RAD-01, RAD-02). Yalnızca okur ve aynı veriyle hep aynı sonucu verir;
 * bulguların açılıp kapanmasını {@link RadarScanService} yönetir.
 */
@Component
class RadarDetector {

    private static final BigDecimal TWO_POINT_TWO = new BigDecimal("2.2");
    private static final String PARTY = "coalesce(p.title, concat(p.first_name, ' ', p.last_name))";
    private static final String OPEN_SALES = "('APPROVED','SENT','DELIVERED','ACCEPTED')";
    private static final String POSTED_SALES = "('APPROVED','SENT','DELIVERED','ACCEPTED','ERROR')";

    private final JdbcTemplate jdbc;
    private final ParameterService parameters;
    private final CostService costs;
    private final ExpiryForecastService forecasts;

    RadarDetector(JdbcTemplate jdbc, ParameterService parameters, CostService costs,
                  ExpiryForecastService forecasts) {
        this.jdbc = jdbc;
        this.parameters = parameters;
        this.costs = costs;
        this.forecasts = forecasts;
    }

    List<Detection> detect(LocalDate today) {
        CostLedger ledger = costs.ledger();
        List<Detection> all = new ArrayList<>();
        all.addAll(uninvoicedDespatches(today));
        all.addAll(priceRises());
        all.addAll(salesBelowCost(ledger));
        all.addAll(similarInvoices());
        all.addAll(idleReceivables(today));
        all.addAll(unallocatedCollections(today));
        all.addAll(deadStock(ledger, today));
        all.addAll(incomingDeadlines(today));
        all.addAll(disputedArchiveDeadlines(today));
        all.addAll(expiringStock(ledger, today));
        return all;
    }

    /** KR-01. Tutar, ürünün satış fiyatıyla tahmindir; dövizli fiyatlar kur bilinmediği için katılmaz. */
    private List<Detection> uninvoicedDespatches(LocalDate today) {
        int waitDays = parameters.getInt(ParameterService.UNINVOICED_DESPATCH_DAYS, 5);
        int legalDays = parameters.getInt(ParameterService.MAX_DAYS_AFTER_DESPATCH, 7);
        return jdbc.query("select d.id, d.despatch_no, d.despatch_date, d.party_id, " + PARTY + " as name, "
                        + "coalesce(sum((l.quantity - l.invoiced_quantity) * pr.sales_price) filter (where pr.currency_code = 'TRY'), 0) as amount "
                        + "from despatch d join party p on p.id = d.party_id join despatch_line l on l.despatch_id = d.id "
                        + "join product pr on pr.id = l.product_id "
                        + "where d.direction = 'OUT' and d.status = 'APPROVED' and d.purpose = 'SALE' and d.despatch_date <= ? "
                        + "and l.quantity > l.invoiced_quantity group by d.id, p.id order by d.id",
                (rs, n) -> {
                    LocalDate day = rs.getObject("despatch_date", LocalDate.class);
                    return new Detection(RadarRule.KR_01, "KR-01:" + rs.getLong("id"), DocType.DESPATCH, rs.getLong("id"),
                            rs.getString("despatch_no"), rs.getLong("party_id"), money(rs.getBigDecimal("amount")),
                            rs.getString("name") + ": " + TrFormat.date(day) + " tarihli irsaliye faturaya dönmedi",
                            day.plusDays(legalDays), false);
                }, today.minusDays(waitDays));
    }

    /** KR-02. Belge dövizi üzerinden karşılaştırılır; kur artışı zam sayılmaz. */
    private List<Detection> priceRises() {
        PriceRiseRule rule = new PriceRiseRule(parameters.getDecimal(ParameterService.RADAR_PRICE_RISE, new BigDecimal("5")),
                parameters.getDecimal(ParameterService.RADAR_MONTHLY_INCREASE, TWO_POINT_TWO));
        BigDecimal minImpact = parameters.getDecimal(ParameterService.RADAR_MIN_PRICE_IMPACT, new BigDecimal("500"));
        record Series(long partyId, long productId, String currency) {
            String key() {
                return "KR-02:" + partyId + ":" + productId + ":" + currency + ":";
            }
        }
        record Info(String party, String product) {
        }
        Map<Series, List<PriceRiseRule.Purchase>> series = new LinkedHashMap<>();
        Map<Series, Info> info = new HashMap<>();
        jdbc.query("select i.party_id, l.product_id, i.currency_code, i.inbox_document_id, i.invoice_no, i.issue_date, "
                + "max(i.exchange_rate) as rate, sum(l.line_amount) / sum(l.quantity) as price, sum(l.quantity) as qty, "
                + "max(" + PARTY + ") as party, max(pr.code || ' ' || pr.name) as product "
                + "from invoice i join invoice_line l on l.invoice_id = i.id join party p on p.id = i.party_id "
                + "join product pr on pr.id = l.product_id "
                + "where i.direction = 'PURCHASE' and i.status = 'REGISTERED' and i.invoice_type <> 'IADE' "
                + "and i.inbox_document_id is not null "
                + "group by i.id, l.product_id order by i.issue_date, i.id", rs -> {
            Series s = new Series(rs.getLong("party_id"), rs.getLong("product_id"), rs.getString("currency_code"));
            series.computeIfAbsent(s, k -> new ArrayList<>()).add(new PriceRiseRule.Purchase(rs.getLong("inbox_document_id"),
                    rs.getString("invoice_no"), rs.getObject("issue_date", LocalDate.class), rs.getBigDecimal("price"),
                    rs.getBigDecimal("qty"), rs.getBigDecimal("rate")));
            info.putIfAbsent(s, new Info(rs.getString("party"), rs.getString("product")));
        });
        Map<String, Long> accepted = new HashMap<>();
        jdbc.query("select finding_key, doc_id from radar_finding where rule_code = 'KR-02' and closed_by is not null "
                + "order by closed_at", rs -> {
            String key = rs.getString("finding_key");
            accepted.put(key.substring(0, key.lastIndexOf(':') + 1), rs.getLong("doc_id"));
        });
        List<Detection> found = new ArrayList<>();
        series.forEach((s, purchases) -> rule.find(purchases, accepted.get(s.key())).ifPresent(r -> found.add(new Detection(
                RadarRule.KR_02, s.key() + r.first().docId(), DocType.INBOX, r.last().docId(), r.last().docNo(), s.partyId(),
                r.impactTry(), info.get(s).party() + ": " + info.get(s).product() + " birim fiyatı "
                + price(r.baseline().price(), s.currency()) + " idi (" + TrFormat.date(r.baseline().day()) + "), beklenen "
                + price(r.expected(), s.currency()) + ", gelen " + price(r.last().price(), s.currency())
                + (r.count() > 1 ? " · art arda " + r.count() + " alışta" : ""), null, r.watching(minImpact)))));
        return found;
    }

    /** KR-03. Fatura başına tek bulgu; iade edilen miktar düşülür. */
    private List<Detection> salesBelowCost(CostLedger ledger) {
        final class Loss {
            private long partyId;
            private String invoiceNo;
            private String party;
            private BigDecimal amount = BigDecimal.ZERO;
            private boolean belowAverage;
            private final List<String> products = new ArrayList<>();
        }
        Map<Long, Loss> losses = new LinkedHashMap<>();
        jdbc.query("select i.id, i.invoice_no, i.issue_date, i.party_id, " + PARTY + " as party, pr.code, l.product_id, "
                + "l.id as line_id, l.despatch_line_id, l.line_amount * i.exchange_rate / l.quantity as price, "
                + "l.quantity - coalesce((select sum(rl.quantity) from invoice_line rl join invoice ri on ri.id = rl.invoice_id "
                + "  where rl.original_line_id = l.id and ri.status in " + POSTED_SALES + "), 0) as qty "
                + "from invoice i join invoice_line l on l.invoice_id = i.id join product pr on pr.id = l.product_id "
                + "join party p on p.id = i.party_id "
                + "where i.direction = 'SALES' and i.invoice_type <> 'IADE' and i.status in " + POSTED_SALES
                + " order by i.id, l.line_no", rs -> {
            BigDecimal quantity = rs.getBigDecimal("qty");
            if (quantity.signum() <= 0) {
                return;
            }
            BigDecimal average = ledger.saleCost(new SaleLine(rs.getLong("line_id"), rs.getObject("despatch_line_id", Long.class)));
            BigDecimal last = ledger.lastPurchase(rs.getLong("product_id"), rs.getObject("issue_date", LocalDate.class));
            CostService.Shortfall s = CostService.shortfall(rs.getBigDecimal("price"), average, last, quantity);
            if (s == null) {
                return;
            }
            Loss loss = losses.computeIfAbsent(rs.getLong("id"), k -> new Loss());
            loss.partyId = rs.getLong("party_id");
            loss.invoiceNo = rs.getString("invoice_no");
            loss.party = rs.getString("party");
            loss.amount = loss.amount.add(s.amount());
            loss.belowAverage |= s.belowAverage();
            loss.products.add(rs.getString("code") + " " + price(rs.getBigDecimal("price"), "TRY") + " (maliyet "
                    + price(s.belowAverage() ? average : last, "TRY") + ")");
        });
        List<Detection> found = new ArrayList<>();
        losses.forEach((id, l) -> found.add(new Detection(RadarRule.KR_03, "KR-03:" + id, DocType.INVOICE, id, l.invoiceNo,
                l.partyId, l.amount, l.party + ": " + (l.belowAverage ? "ortalama maliyetin altında satış"
                : "yerine koyma zararı, son alış fiyatının altında satış") + " · " + String.join(", ", l.products), null, false)));
        return found;
    }

    /** KR-04. Reddedilmemiş, aynı gönderen ve tutardaki iki gelen fatura. */
    private List<Detection> similarInvoices() {
        int days = parameters.getInt(ParameterService.RADAR_DUPLICATE_DAYS, 10);
        List<Detection> found = new ArrayList<>();
        jdbc.query("select b.id, a.id as other_id, a.invoice_no as other_no, b.invoice_no, b.party_id, b.sender_title, "
                + "b.payable_amount * coalesce(b.exchange_rate, 1) as amount "
                + "from inbox_document a join inbox_document b on b.id > a.id and b.sender_tax_id = a.sender_tax_id "
                + "and b.payable_amount = a.payable_amount and b.currency_code = a.currency_code "
                + "and abs(b.issue_date - a.issue_date) <= ? and b.invoice_no <> a.invoice_no "
                + "where a.status <> 'REJECTED' and b.status <> 'REJECTED' order by a.id, b.id", rs -> {
            if (SimilarNumber.similar(rs.getString("invoice_no"), rs.getString("other_no"))) {
                found.add(new Detection(RadarRule.KR_04, "KR-04:" + rs.getLong("other_id") + ":" + rs.getLong("id"),
                        DocType.INBOX, rs.getLong("id"), rs.getString("invoice_no"), rs.getObject("party_id", Long.class),
                        money(rs.getBigDecimal("amount")), rs.getString("sender_title") + ": aynı tutarda "
                        + rs.getString("other_no") + " numaralı fatura da var", null, false));
            }
        }, days);
        return found;
    }

    /** KR-06. İşlem: kapama, durum veya itiraz değişikliği, müşteriye giden e-posta. */
    private List<Detection> idleReceivables(LocalDate today) {
        int days = parameters.getInt(ParameterService.RADAR_IDLE_DAYS, 15);
        return jdbc.query("select * from (select i.id, i.invoice_no, i.due_date, i.party_id, " + PARTY + " as name, "
                        + "(i.payable_amount - coalesce((select sum(a.amount) from payment_allocation a where a.invoice_id = i.id), 0) "
                        + "- coalesce(rt.returned, 0)) * i.exchange_rate as amount, greatest(i.due_date, "
                        + "(select max((a.allocated_at at time zone 'Europe/Istanbul')::date) from payment_allocation a where a.invoice_id = i.id), "
                        + "(select max((h.changed_at at time zone 'Europe/Istanbul')::date) from invoice_status_history h where h.invoice_id = i.id), "
                        + "(select max((m.sent_at at time zone 'Europe/Istanbul')::date) from email_message m where m.invoice_id = i.id)) as last_action "
                        + "from invoice i join party p on p.id = i.party_id" + ReturnedAmountSql.JOIN
                        + "where i.direction = 'SALES' and i.invoice_type <> 'IADE' "
                        + "and i.status in " + OPEN_SALES + " and i.due_date < ?) t "
                        + "where t.amount > 0 and t.last_action <= ? order by t.id",
                (rs, n) -> new Detection(RadarRule.KR_06, "KR-06:" + rs.getLong("id"), DocType.INVOICE, rs.getLong("id"),
                        rs.getString("invoice_no"), rs.getLong("party_id"), money(rs.getBigDecimal("amount")),
                        rs.getString("name") + ": vadesi " + TrFormat.date(rs.getObject("due_date", LocalDate.class))
                                + ", son işlem " + TrFormat.date(rs.getObject("last_action", LocalDate.class)), null, false),
                today, today.minusDays(days));
    }

    /** KR-07. Aynı gün girilen fişe kapama için zaman tanınır; karşılıksız veya iade edilen çek sayılmaz. */
    private List<Detection> unallocatedCollections(LocalDate today) {
        return jdbc.query("select * from (select t.id, t.payment_no, t.payment_date, t.party_id, " + PARTY + " as name, "
                        + "(t.amount - coalesce((select sum(a.amount) from payment_allocation a where a.payment_id = t.id), 0)) "
                        + "* t.exchange_rate as amount from payment t join party p on p.id = t.party_id "
                        + "left join cheque c on c.id = t.cheque_id "
                        + "where t.direction = 'COLLECTION' and t.status = 'POSTED' and not t.is_advance and t.payment_date < ? "
                        + "and (c.id is null or c.status not in ('BOUNCED','RETURNED'))) x where x.amount > 0 order by x.id",
                (rs, n) -> new Detection(RadarRule.KR_07, "KR-07:" + rs.getLong("id"), DocType.PAYMENT, rs.getLong("id"),
                        rs.getString("payment_no"), rs.getLong("party_id"), money(rs.getBigDecimal("amount")),
                        rs.getString("name") + ": " + TrFormat.date(rs.getObject("payment_date", LocalDate.class))
                                + " tarihli tahsilatın bu tutarı hiçbir faturaya kapanmadı", null, false), today);
    }

    /** KR-08. Transfer ve sayım düzeltmesi hareket sayılmaz: mal yer değiştirir ama satılmaz. */
    private List<Detection> deadStock(CostLedger ledger, LocalDate today) {
        int days = parameters.getInt(ParameterService.RADAR_DEAD_STOCK_DAYS, 180);
        return jdbc.query("select pr.id, pr.code, pr.name, sum(m.quantity) as qty, "
                        + "max(m.movement_date) filter (where m.movement_type not in ('TRANSFER_IN','TRANSFER_OUT','COUNT_ADJ','REVERSAL')) as last_day "
                        + "from product pr join stock_movement m on m.product_id = pr.id where pr.track_stock group by pr.id "
                        + "having sum(m.quantity) > 0 and max(m.movement_date) filter (where m.movement_type not in "
                        + "('TRANSFER_IN','TRANSFER_OUT','COUNT_ADJ','REVERSAL')) <= ? order by pr.id",
                (rs, n) -> {
                    BigDecimal average = ledger.average(rs.getLong("id"));
                    BigDecimal quantity = rs.getBigDecimal("qty");
                    return new Detection(RadarRule.KR_08, "KR-08:" + rs.getLong("id"), DocType.PRODUCT, rs.getLong("id"),
                            rs.getString("code"), null, average == null ? money(BigDecimal.ZERO) : money(average.multiply(quantity)),
                            rs.getString("name") + ": " + TrFormat.quantity(quantity) + " birim stok, son hareket "
                                    + TrFormat.date(rs.getObject("last_day", LocalDate.class))
                                    + (average == null ? " · maliyeti bilinmiyor" : ""), null, false);
                }, today.minusDays(days));
    }

    /** KR-10, kabul veya ret süresi. */
    private List<Detection> incomingDeadlines(LocalDate today) {
        int days = parameters.getInt(ParameterService.RADAR_DEADLINE_DAYS, 2);
        return jdbc.query("select id, coalesce(invoice_no, '#' || id) as invoice_no, coalesce(sender_title, sender_tax_id, 'Gönderen bilinmiyor') as sender_title, "
                        + "party_id, response_deadline, coalesce(payable_amount, 0) * coalesce(exchange_rate, 1) as amount from inbox_document "
                        + "where status in ('NEW','IN_REVIEW','PENDING_APPROVAL') and response_deadline between ? and ? order by id",
                (rs, n) -> new Detection(RadarRule.KR_10, "KR-10:INBOX:" + rs.getLong("id"), DocType.INBOX, rs.getLong("id"),
                        rs.getString("invoice_no"), rs.getObject("party_id", Long.class), money(rs.getBigDecimal("amount")),
                        rs.getString("sender_title") + ": yanıt verilmezse fatura kabul edilmiş sayılır",
                        rs.getObject("response_deadline", LocalDate.class), false), today, today.plusDays(days));
    }

    /** KR-10, e-Arşiv iptal süresi. Her faturada alarm vermemesi için yalnızca müşterinin itiraz ettikleri aranır. */
    private List<Detection> disputedArchiveDeadlines(LocalDate today) {
        int days = parameters.getInt(ParameterService.RADAR_DEADLINE_DAYS, 2);
        List<Detection> found = new ArrayList<>();
        jdbc.query("select i.id, i.invoice_no, i.party_id, " + PARTY + " as name, i.payable_amount * i.exchange_rate as amount, "
                + "(max(h.changed_at) at time zone 'Europe/Istanbul')::date as delivered from invoice i "
                + "join party p on p.id = i.party_id join invoice_status_history h on h.invoice_id = i.id "
                + "and h.to_status in ('SENT','DELIVERED') and h.from_status is distinct from h.to_status "
                + "where i.direction = 'SALES' and i.document_kind = 'E_ARCHIVE' and i.status in ('SENT','DELIVERED') "
                + "and i.disputed_at is not null group by i.id, p.id order by i.id", rs -> {
            LocalDate delivered = rs.getObject("delivered", LocalDate.class);
            LocalDate deadline = delivered.plusDays(Integer.parseInt(
                    parameters.get(ParameterService.E_ARCHIVE_CANCEL_DAYS, "8", delivered)));
            if (!deadline.isBefore(today) && !deadline.isAfter(today.plusDays(days))) {
                found.add(new Detection(RadarRule.KR_10, "KR-10:INVOICE:" + rs.getLong("id"), DocType.INVOICE, rs.getLong("id"),
                        rs.getString("invoice_no"), rs.getLong("party_id"), money(rs.getBigDecimal("amount")),
                        rs.getString("name") + ": itirazlı e-Arşiv faturanın iptal süresi doluyor", deadline, false));
            }
        });
        return found;
    }

    /** KR-11. Şubenin satış hızıyla tarihine kadar bitmeyecek miktar; onaylanan transfer hesaba katılmıştır (SKT-03). */
    private List<Detection> expiringStock(CostLedger ledger, LocalDate today) {
        List<Detection> found = new ArrayList<>();
        Map<Long, String> branches = forecasts.branchNames();
        TransferPlanner planner = forecasts.planner(today);
        for (ExpiryForecastService.ProductShelves p : forecasts.snapshot(today, ledger)) {
            for (TransferPlanner.Shelf shelf : p.shelves()) {
                for (TransferPlanner.Forecast f : planner.forecast(shelf)) {
                    if (f.leftover().signum() == 0 || f.daysLeft() > p.warnDays()) {
                        continue;
                    }
                    BigDecimal amount = p.unitCost() == null ? BigDecimal.ZERO : f.leftover().multiply(p.unitCost());
                    found.add(new Detection(RadarRule.KR_11, "KR-11:" + f.lot().id() + ":" + shelf.warehouseId(), DocType.LOT,
                            f.lot().id(), forecasts.lotNo(f.lot().id()), null, money(amount), branches.get(shelf.warehouseId()) + ": " + p.name() + ", tarihi "
                            + TrFormat.date(f.lot().expiry()) + " · " + TrFormat.quantity(f.lot().quantity()) + " " + p.unit()
                            + " var, günde " + TrFormat.quantity(shelf.dailySales()) + " satılıyor, " + f.daysLeft() + " günde "
                            + TrFormat.quantity(f.sellable()) + " satılır, " + TrFormat.quantity(f.leftover()) + " elde kalır"
                            + (p.unitCost() == null ? " · maliyeti bilinmiyor" : ""), f.lot().expiry(), false));
                }
            }
        }
        return found;
    }

    private static String price(BigDecimal v, String currency) {
        return TrFormat.money(v, currency);
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
