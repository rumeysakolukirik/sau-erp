package com.sau.erp.cost;

import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.cost.CostDtos.CostCheckDto;
import com.sau.erp.cost.CostDtos.MarginRow;
import com.sau.erp.cost.CostDtos.ProductCostDto;
import com.sau.erp.cost.CostLedger.SaleLine;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Ortalama maliyet, kâr marjı ve maliyet altı satış uyarısı (MAL-01..03). */
@Service
@Transactional(readOnly = true)
public class CostService {

    private static final ZoneId TR = ZoneId.of("Europe/Istanbul");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final String POSTED = "('APPROVED','SENT','DELIVERED','ACCEPTED','ERROR')";

    /**
     * Transferler şirket toplamını değiştirmez; ters kaydedilen hareket hiç olmamış sayılır. İrsaliyeyle gelen malın
     * fiyatı, stok girişi yapmadan kaydedilen alış faturasından bulunur (aynı tedarikçi ve ürün, en yakın tarih).
     */
    private static final String MOVEMENTS = """
            select m.id, m.product_id, m.movement_date, m.movement_type, m.quantity, m.unit_cost, m.invoice_line_id,
                   m.despatch_line_id, il.line_amount * i.exchange_rate / il.quantity as invoice_cost,
                   il.original_line_id, ol.despatch_line_id as original_despatch_line_id, dp.cost as despatch_cost
            from stock_movement m
            left join invoice_line il on il.id = m.invoice_line_id
            left join invoice i on i.id = il.invoice_id
            left join invoice_line ol on ol.id = il.original_line_id
            left join lateral (
                select pl.line_amount * pi.exchange_rate / pl.quantity as cost
                from despatch_line dl
                join despatch d on d.id = dl.despatch_id
                join invoice pi on pi.party_id = d.party_id and pi.direction = 'PURCHASE' and pi.status = 'REGISTERED'
                               and abs(pi.issue_date - d.despatch_date) <= ?
                join invoice_line pl on pl.invoice_id = pi.id and pl.product_id = dl.product_id
                where dl.id = m.despatch_line_id
                  and not exists (select 1 from stock_movement x where x.invoice_line_id = pl.id)
                order by abs(pi.issue_date - d.despatch_date), pi.id limit 1
            ) dp on m.movement_type = 'PURCHASE' and m.despatch_line_id is not null
            where m.movement_type not in ('TRANSFER_IN','TRANSFER_OUT','REVERSAL')
              and not exists (select 1 from stock_movement r where r.reversal_of_id = m.id)
            """;

    private final JdbcTemplate jdbc;
    private final ParameterService parameters;

    public CostService(JdbcTemplate jdbc, ParameterService parameters) {
        this.jdbc = jdbc;
        this.parameters = parameters;
    }

    // ------------------------------------------------------------------ maliyet

    /** Tüm ürünlerin maliyeti (rapor ve radar taraması için). */
    public CostLedger ledger() {
        return new CostLedger(jdbc.query(MOVEMENTS + " order by m.movement_date, m.id",
                (rs, n) -> movement(rs), matchDays()));
    }

    private CostLedger ledger(Collection<Long> productIds) {
        return new CostLedger(jdbc.query(MOVEMENTS + " and m.product_id = any(?) order by m.movement_date, m.id",
                (rs, n) -> movement(rs), matchDays(), productIds.toArray(Long[]::new)));
    }

    private int matchDays() {
        return parameters.getInt("inbox.despatchMatchDays", 7);
    }

    private static CostLedger.Movement movement(ResultSet rs) throws SQLException {
        String type = rs.getString("movement_type");
        boolean purchase = "PURCHASE".equals(type);
        BigDecimal cost = rs.getBigDecimal("unit_cost");
        if (cost == null && purchase) {
            cost = rs.getObject("invoice_line_id") != null ? rs.getBigDecimal("invoice_cost") : rs.getBigDecimal("despatch_cost");
        }
        Long originalLine = rs.getObject("original_line_id", Long.class);
        SaleLine returnOf = "SALES_RETURN".equals(type) && originalLine != null
                ? new SaleLine(originalLine, rs.getObject("original_despatch_line_id", Long.class)) : null;
        return new CostLedger.Movement(rs.getLong("product_id"), rs.getObject("movement_date", LocalDate.class),
                rs.getBigDecimal("quantity"), cost, purchase, rs.getObject("invoice_line_id", Long.class),
                rs.getObject("despatch_line_id", Long.class), returnOf);
    }

    /** Ortalamayı oluşturan hareketler, eskiden yeniye (IZ-01). */
    public record CostStep(Long movementId, BigDecimal unitCost, BigDecimal quantityAfter, BigDecimal average) {
    }

    public List<CostStep> steps(Long productId) {
        List<Long> ids = new ArrayList<>();
        List<CostLedger.Movement> movements = jdbc.query(
                MOVEMENTS + " and m.product_id = ? order by m.movement_date, m.id", (rs, n) -> {
                    ids.add(rs.getLong("id"));
                    return movement(rs);
                }, matchDays(), productId);
        List<CostStep> steps = new ArrayList<>(ids.size());
        new CostLedger(movements, s -> steps.add(new CostStep(ids.get(steps.size()), s.unitCost(), s.quantity(), s.average())));
        return steps;
    }

    public ProductCostDto ofProduct(Long productId) {
        CostLedger ledger = ledger(List.of(productId));
        BigDecimal average = ledger.average(productId);
        BigDecimal quantity = ledger.quantity(productId);
        return new ProductCostDto(quantity, money(average), money(ledger.lastPurchase(productId, LocalDate.now(TR))),
                average == null ? null : money(average.multiply(quantity.max(BigDecimal.ZERO))));
    }

    // ------------------------------------------------------------------ maliyet altı satış (MAL-03)

    /** @param withCost maliyet ve fark gösterilsin mi (MUHASEBE ve YONETICI) */
    public CostCheckDto check(Long invoiceId, boolean withCost) {
        List<Map<String, Object>> header = jdbc.queryForList(
                "select status, invoice_type from invoice where id = ? and direction = 'SALES'", invoiceId);
        if (header.isEmpty()) {
            throw new NotFoundException("Satış faturası", invoiceId);
        }
        boolean draft = "DRAFT".equals(header.get(0).get("status"));
        if ("IADE".equals(header.get(0).get("invoice_type"))) {
            return new CostCheckDto(false, null, List.of());
        }
        List<SoldLine> lines = jdbc.query("select l.line_no, l.description, l.product_id, l.id, l.despatch_line_id, "
                        + "i.issue_date, l.quantity, l.line_amount * i.exchange_rate / l.quantity as price "
                        + "from invoice_line l join invoice i on i.id = l.invoice_id "
                        + "where i.id = ? and l.product_id is not null order by l.line_no",
                (rs, n) -> new SoldLine(rs.getInt("line_no"), rs.getString("description"), rs.getLong("product_id"),
                        new SaleLine(rs.getLong("id"), rs.getObject("despatch_line_id", Long.class)),
                        rs.getObject("issue_date", LocalDate.class), rs.getBigDecimal("quantity"), rs.getBigDecimal("price")),
                invoiceId);
        CostLedger ledger = ledger(lines.stream().map(SoldLine::productId).distinct().toList());
        List<CostCheckDto.Line> found = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (SoldLine l : lines) {
            // Taslakta irsaliyesiz mal henüz çıkmadı: bugünkü ortalamayla karşılaştırılır
            BigDecimal average = draft && l.line().despatchLineId() == null ? ledger.average(l.productId())
                    : ledger.saleCost(l.line());
            BigDecimal last = ledger.lastPurchase(l.productId(), l.day());
            Shortfall s = shortfall(l.price(), average, last, l.quantity());
            if (s != null) {
                found.add(new CostCheckDto.Line(l.lineNo(), l.description(), s.belowAverage() ? "BELOW_AVERAGE"
                        : "BELOW_REPLACEMENT", money(l.price()), money(average), money(last), s.amount()));
                total = total.add(s.amount());
            }
        }
        if (withCost) {
            return new CostCheckDto(!found.isEmpty(), total, found);
        }
        List<CostCheckDto.Line> hidden = found.stream().filter(l -> "BELOW_AVERAGE".equals(l.kind()))
                .map(CostCheckDto.Line::withoutCost).toList();
        return new CostCheckDto(!hidden.isEmpty(), null, hidden);
    }

    private record SoldLine(int lineNo, String description, Long productId, SaleLine line, LocalDate day,
                            BigDecimal quantity, BigDecimal price) {
    }

    /** @param belowAverage ortalama maliyetin altında (zarar); değilse yalnızca son alış fiyatının altında */
    public record Shortfall(boolean belowAverage, BigDecimal amount) {
    }

    /** (Maliyet − fiyat) × miktar. Önce ortalama maliyete, o tutuyorsa son alış fiyatına bakılır; zarar yoksa null. */
    public static Shortfall shortfall(BigDecimal price, BigDecimal average, BigDecimal lastPurchase, BigDecimal quantity) {
        for (BigDecimal cost : new BigDecimal[]{average, lastPurchase}) {
            if (cost != null) {
                BigDecimal amount = cost.subtract(price).multiply(quantity).setScale(2, RoundingMode.HALF_UP);
                if (amount.signum() > 0) {
                    return new Shortfall(cost == average, amount);
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ kâr marjı (MAL-02)

    /** groupBy: invoice | product | party. İade, asıl satışın maliyetiyle düşülür. */
    public List<MarginRow> margins(LocalDate from, LocalDate to, String groupBy) {
        if (from.isAfter(to)) {
            throw ValidationFailedException.of("from", "Başlangıç tarihi bitişten sonra olamaz");
        }
        Map<String, Totals> groups = new LinkedHashMap<>();
        for (SaleRow r : sales(from, to, groupBy)) {
            Totals t = groups.computeIfAbsent(r.key() + "|" + r.label(), k -> new Totals(r.groupId(), r.key(), r.label()));
            if (r.unitCost() == null) {
                t.unknown = t.unknown.add(r.net());
            } else {
                t.net = t.net.add(r.net());
                t.cost = t.cost.add(r.cost());
            }
        }
        return groups.values().stream().map(Totals::toRow)
                .sorted(Comparator.comparing(MarginRow::profit)).toList();
    }

    /**
     * Kâr raporuna giren satış satırı. Tutarlar satır satır kuruşa yuvarlanır; böylece rapor toplamı, "Neden bu rakam?"
     * izindeki satırların toplamına kuruşu kuruşuna eşittir (IZ-01). İadede miktar ve tutarlar eksidir.
     *
     * @param unitCost bilinmiyorsa null; bu satır kâra katılmaz
     */
    public record SaleRow(Long groupId, String key, String label, Long invoiceId, Long lineId, LocalDate date,
                          String description, boolean isReturn, BigDecimal quantity, BigDecimal net, BigDecimal unitCost,
                          BigDecimal cost) {

        public BigDecimal profit() {
            return unitCost == null ? BigDecimal.ZERO : net.subtract(cost);
        }
    }

    /** Dönemin satış ve iade satırları, yeniden eskiye. */
    public List<SaleRow> sales(LocalDate from, LocalDate to, String groupBy) {
        String columns = switch (groupBy) {
            case "invoice" -> "i.id as gid, i.invoice_no as k, coalesce(pa.title, concat(pa.first_name, ' ', pa.last_name)) as label";
            case "product" -> "p.id as gid, coalesce(p.code, '-') as k, coalesce(p.name, l.description) as label";
            case "party" -> "pa.id as gid, pa.code as k, coalesce(pa.title, concat(pa.first_name, ' ', pa.last_name)) as label";
            default -> throw ValidationFailedException.of("groupBy", "invoice, product veya party olmalıdır");
        };
        CostLedger ledger = ledger();
        return jdbc.query("select " + columns + ", i.id as invoice_id, i.issue_date, i.invoice_type, l.id as line_id, "
                + "l.description, l.despatch_line_id, l.original_line_id, "
                + "ol.despatch_line_id as original_despatch_line_id, l.quantity, l.line_amount * i.exchange_rate as net "
                + "from invoice_line l join invoice i on i.id = l.invoice_id join party pa on pa.id = i.party_id "
                + "left join product p on p.id = l.product_id left join invoice_line ol on ol.id = l.original_line_id "
                + "where i.direction = 'SALES' and i.status in " + POSTED + " and i.issue_date between ? and ? "
                + "order by i.issue_date desc, i.id desc, l.line_no", (rs, n) -> {
            boolean isReturn = "IADE".equals(rs.getString("invoice_type"));
            Long original = rs.getObject("original_line_id", Long.class);
            BigDecimal unitCost = ledger.saleCost(isReturn && original != null
                    ? new SaleLine(original, rs.getObject("original_despatch_line_id", Long.class))
                    : new SaleLine(rs.getLong("line_id"), rs.getObject("despatch_line_id", Long.class)));
            BigDecimal quantity = isReturn ? rs.getBigDecimal("quantity").negate() : rs.getBigDecimal("quantity");
            BigDecimal net = isReturn ? rs.getBigDecimal("net").negate() : rs.getBigDecimal("net");
            return new SaleRow(rs.getObject("gid", Long.class), rs.getString("k"), rs.getString("label"),
                    rs.getLong("invoice_id"), rs.getLong("line_id"), rs.getObject("issue_date", LocalDate.class),
                    rs.getString("description"), isReturn, quantity, money(net), unitCost,
                    unitCost == null ? null : money(unitCost.multiply(quantity)));
        }, from, to);
    }

    private static final class Totals {
        private final Long id;
        private final String key;
        private final String label;
        private BigDecimal net = BigDecimal.ZERO;
        private BigDecimal cost = BigDecimal.ZERO;
        private BigDecimal unknown = BigDecimal.ZERO;

        private Totals(Long id, String key, String label) {
            this.id = id;
            this.key = key;
            this.label = label;
        }

        private MarginRow toRow() {
            BigDecimal n = money(net);
            BigDecimal c = money(cost);
            BigDecimal profit = n.subtract(c);
            return new MarginRow(id, key, label, n, c, profit, n.signum() == 0 ? null
                    : profit.multiply(HUNDRED).divide(n.abs(), 1, RoundingMode.HALF_UP), money(unknown));
        }
    }

    private static BigDecimal money(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP);
    }
}
