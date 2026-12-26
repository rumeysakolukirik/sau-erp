package com.sau.erp.trace;

import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.security.Roles;
import com.sau.erp.cost.CostDtos.MarginRow;
import com.sau.erp.cost.CostService;
import com.sau.erp.party.domain.Party;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.stock.domain.Product;
import com.sau.erp.stock.dto.StockBalanceDto;
import com.sau.erp.stock.service.BranchScope;
import com.sau.erp.stock.service.ProductService;
import com.sau.erp.stock.service.StockService;
import com.sau.erp.trace.TraceDto.Detail;
import com.sau.erp.trace.TraceDto.Document;
import com.sau.erp.trace.TraceDto.DocumentType;
import com.sau.erp.trace.TraceDto.Kind;
import com.sau.erp.trace.TraceDto.Line;
import com.sau.erp.user.service.CurrentUserService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ekrandaki rakamdan kaynak hareketlere iniş (IZ-01, IZ-02). Hareketler burada tek tek toplanır ve ekranın kendi
 * servisinden gelen rakamla karşılaştırılır; iki yol farklı sonuç verirse kullanıcı farkı görür.
 *
 * <p>Fikrin kaynağı ERPNext'in "Stock Ledger Invariant Check" ve "General Ledger" raporlarıdır (kod alınmadı).
 */
@Service
@Transactional(readOnly = true)
public class TraceService {

    /** Listelenen en yeni hareket sayısı; daha eskiler tek satırda toplanır. */
    static final int MAX_LINES = 500;

    private static final String INVOICE_DOCUMENT = """
             i.id as invoice_id, i.invoice_no, i.direction, coalesce(ia.full_name, ha.full_name) as invoice_approver,
             i.approved_at as invoice_approved_at, ib.id as inbox_id, ib.decided_at as inbox_decided_at
            """;
    private static final String INVOICE_JOINS = """
             left join app_user ia on ia.id = i.approved_by
             left join inbox_document ib on ib.purchase_invoice_id = i.id
             left join app_user ha on ha.id = ib.decided_by
            """;

    private static final String PARTY_LINES = "select t.id, t.txn_date as day, t.source_type as type, t.description, "
            + "t.debit_try - t.credit_try as amount, t.created_at, u.full_name as recorded_by, "
            + "pm.id as payment_id, pm.payment_no, c.id as cheque_id, c.serial_no, " + INVOICE_DOCUMENT
            + " from party_transaction t left join app_user u on u.id = t.created_by "
            + "left join invoice i on i.id = t.invoice_id " + INVOICE_JOINS
            + " left join payment pm on pm.id = t.payment_id left join cheque c on c.id = t.cheque_id ";

    private static final String STOCK_LINES = "select m.id, m.movement_date as day, m.movement_type as type, "
            + "concat_ws(' · ', w.name, m.description) as description, m.quantity as amount, m.created_at, "
            + "u.full_name as recorded_by, d.id as despatch_id, d.despatch_no, da.full_name as despatch_approver, "
            + "da.created_at as despatch_approved_at, bt.id as transfer_id, bt.transfer_no, "
            + "bu.full_name as transfer_approver, bt.decided_at as transfer_decided_at, " + INVOICE_DOCUMENT
            + " from stock_movement m join warehouse w on w.id = m.warehouse_id "
            + "left join app_user u on u.id = m.created_by "
            + "left join despatch_line dl on dl.id = m.despatch_line_id left join despatch d on d.id = dl.despatch_id "
            + "left join lateral (select au.full_name, a.created_at from audit_log a left join app_user au on au.id = a.user_id "
            + "where a.entity_type = 'DESPATCH' and a.entity_id = d.id and a.action = 'APPROVE' order by a.id desc limit 1) da on true "
            + "left join branch_transfer bt on bt.movement_group = m.transfer_group left join app_user bu on bu.id = bt.decided_by "
            + "left join invoice_line il on il.id = m.invoice_line_id left join invoice i on i.id = il.invoice_id " + INVOICE_JOINS;

    private final JdbcTemplate jdbc;
    private final PartyService parties;
    private final ProductService products;
    private final StockService stock;
    private final CostService costs;
    private final BranchScope scope;
    private final CurrentUserService currentUser;

    public TraceService(JdbcTemplate jdbc, PartyService parties, ProductService products, StockService stock,
                        CostService costs, BranchScope scope, CurrentUserService currentUser) {
        this.jdbc = jdbc;
        this.parties = parties;
        this.products = products;
        this.stock = stock;
        this.costs = costs;
        this.scope = scope;
        this.currentUser = currentUser;
    }

    // ------------------------------------------------------------------ cari bakiye

    public TraceDto partyBalance(Long id) {
        Party party = parties.requireStatementAccess(id);
        BigDecimal displayed = parties.riskAfter(id, BigDecimal.ZERO).balance();
        return ledger(Kind.PARTY_BALANCE, party.getCode() + " · " + party.displayName(), "TRY", displayed,
                PARTY_LINES + "where t.party_id = ?", "t.txn_date", "t.id", List.of(id),
                "select count(*) as n, coalesce(sum(t.debit_try - t.credit_try), 0) as total from party_transaction t where t.party_id = ?");
    }

    // ------------------------------------------------------------------ stok

    public TraceDto stock(Long productId, Long warehouseId) {
        Product product = products.find(productId);
        if (warehouseId != null) {
            scope.require(warehouseId);
        }
        List<StockBalanceDto> balances = stock.balances(warehouseId, productId);
        BigDecimal displayed = balances.stream().map(StockBalanceDto::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
        String title = product.getCode() + " · " + product.getName();
        String where = "m.product_id = ?";
        List<Object> args = new ArrayList<>(List.of(productId));
        if (warehouseId != null) {
            where += " and m.warehouse_id = ?";
            args.add(warehouseId);
            title += " · " + jdbc.queryForObject("select name from warehouse where id = ?", String.class, warehouseId);
        } else if (scope.visibleWarehouses() != null) {
            where += " and m.warehouse_id = any(?)";
            args.add(scope.visibleWarehouses().toArray(Long[]::new));
        }
        return ledger(Kind.STOCK, title, product.getUnit().getCode(), displayed, STOCK_LINES + "where " + where,
                "m.movement_date", "m.id", args,
                "select count(*) as n, coalesce(sum(m.quantity), 0) as total from stock_movement m where " + where);
    }

    /** En yeni MAX_LINES hareket ve ondan öncekilerin toplamı; yürüyen rakam eskiden yeniye hesaplanır. */
    private TraceDto ledger(Kind kind, String title, String unit, BigDecimal displayed, String select, String day,
                            String id, List<Object> args, String earlierSum) {
        List<Line> newest = jdbc.query(select + " order by " + day + " desc, " + id + " desc limit " + MAX_LINES,
                (rs, n) -> new Line(rs.getLong("id"), rs.getObject("day", LocalDate.class), rs.getString("type"),
                        rs.getString("description"), rs.getBigDecimal("amount"), null, null, document(rs),
                        rs.getString("recorded_by"), instant(rs, "created_at")), args.toArray());
        long earlierCount = 0;
        BigDecimal earlier = BigDecimal.ZERO;
        if (newest.size() == MAX_LINES) {
            Line oldest = newest.get(newest.size() - 1);
            List<Object> before = new ArrayList<>(args);
            before.add(oldest.date());
            before.add(oldest.id());
            Map<String, Object> rest = jdbc.queryForMap(earlierSum + " and (" + day + ", " + id + ") < (?, ?)", before.toArray());
            earlierCount = ((Number) rest.get("n")).longValue();
            earlier = (BigDecimal) rest.get("total");
        }
        List<Line> lines = new ArrayList<>(newest.size());
        BigDecimal running = earlier;
        for (Line l : newest.reversed()) {
            running = running.add(l.amount());
            lines.add(new Line(l.id(), l.date(), l.type(), l.description(), l.amount(), running, null, l.document(),
                    l.recordedBy(), l.recordedAt()));
        }
        return TraceDto.of(kind, title, unit, displayed, running, earlierCount, earlier, lines);
    }

    // ------------------------------------------------------------------ maliyet

    /** Ortalama maliyetin her hareketten sonraki değeri. Transfer ve ters kaydedilenler ortalamayı değiştirmez, listede yoktur. */
    public TraceDto cost(Long productId) {
        Product product = products.find(productId);
        List<CostService.CostStep> all = costs.steps(productId);
        BigDecimal displayed = costs.ofProduct(productId).averageCost();
        List<CostService.CostStep> steps = all.subList(Math.max(0, all.size() - MAX_LINES), all.size());
        Map<Long, Line> source = stockLines(steps.stream().map(CostService.CostStep::movementId).toList());
        List<Line> lines = new ArrayList<>(steps.size());
        for (CostService.CostStep s : steps) {
            Line m = source.get(s.movementId());
            lines.add(new Line(m.id(), m.date(), m.type(), m.description(), m.amount(), money(s.average()),
                    new Detail(s.quantityAfter(), money(s.unitCost()), null, null), m.document(), m.recordedBy(), m.recordedAt()));
        }
        BigDecimal total = lines.isEmpty() ? null : lines.get(lines.size() - 1).running();
        int hidden = all.size() - steps.size();
        BigDecimal before = hidden == 0 ? null : money(all.get(hidden - 1).average());
        return TraceDto.of(Kind.COST, product.getCode() + " · " + product.getName(), "TRY", orZero(displayed), orZero(total),
                hidden, before, lines);
    }

    private Map<Long, Line> stockLines(Collection<Long> ids) {
        Map<Long, Line> lines = new HashMap<>();
        jdbc.query(STOCK_LINES + "where m.id = any(?)", rs -> {
            lines.put(rs.getLong("id"), new Line(rs.getLong("id"), rs.getObject("day", LocalDate.class),
                    rs.getString("type"), rs.getString("description"), rs.getBigDecimal("amount"), null, null, document(rs),
                    rs.getString("recorded_by"), instant(rs, "created_at")));
        }, (Object) ids.toArray(Long[]::new));
        return lines;
    }

    // ------------------------------------------------------------------ kâr

    public TraceDto margin(String groupBy, Long id, LocalDate from, LocalDate to) {
        MarginRow row = costs.margins(from, to, groupBy).stream().filter(r -> id.equals(r.id())).findFirst()
                .orElseThrow(() -> new NotFoundException("Bu aralıkta satış", id));
        List<CostService.SaleRow> sales = costs.sales(from, to, groupBy).stream().filter(s -> id.equals(s.groupId())).toList();
        Map<Long, Line> invoices = invoiceLines(sales.stream().map(CostService.SaleRow::invoiceId).distinct().toList());
        List<Line> lines = new ArrayList<>(sales.size());
        BigDecimal running = BigDecimal.ZERO;
        for (CostService.SaleRow s : sales.reversed()) {
            running = running.add(s.profit());
            Line inv = invoices.get(s.invoiceId());
            lines.add(new Line(s.lineId(), s.date(), s.isReturn() ? "SALES_RETURN" : "SALE", s.description(), s.profit(),
                    running, new Detail(s.quantity(), money(s.unitCost()), s.net(), s.cost()), inv.document(),
                    inv.recordedBy(), inv.recordedAt()));
        }
        int hidden = Math.max(0, lines.size() - MAX_LINES);
        return TraceDto.of(Kind.MARGIN, row.key() + " · " + row.label(), "TRY", row.profit(), running, hidden,
                hidden == 0 ? BigDecimal.ZERO : lines.get(hidden - 1).running(), lines.subList(hidden, lines.size()));
    }

    private Map<Long, Line> invoiceLines(Collection<Long> ids) {
        Map<Long, Line> lines = new HashMap<>();
        jdbc.query("select i.created_at, u.full_name as recorded_by, " + INVOICE_DOCUMENT + " from invoice i "
                + "left join app_user u on u.id = i.created_by " + INVOICE_JOINS + " where i.id = any(?)", rs -> {
            lines.put(rs.getLong("invoice_id"), new Line(null, null, null, null, null, null, null, invoiceDocument(rs),
                    rs.getString("recorded_by"), instant(rs, "created_at")));
        }, (Object) ids.toArray(Long[]::new));
        return lines;
    }

    // ------------------------------------------------------------------ belge ve yetki (IZ-02)

    /** Hareketin kaynak belgesi; elle girilen hareket veya açılışta null. */
    private Document document(ResultSet rs) throws SQLException {
        if (has(rs, "payment_id")) {
            return visible(DocumentType.PAYMENT, rs.getLong("payment_id"), rs.getString("payment_no"), null, null);
        }
        if (has(rs, "cheque_id")) {
            return visible(DocumentType.CHEQUE, rs.getLong("cheque_id"), rs.getString("serial_no"), null, null);
        }
        if (has(rs, "despatch_id")) {
            return visible(DocumentType.DESPATCH, rs.getLong("despatch_id"), rs.getString("despatch_no"),
                    rs.getString("despatch_approver"), instant(rs, "despatch_approved_at"));
        }
        if (has(rs, "transfer_id")) {
            return visible(DocumentType.TRANSFER, rs.getLong("transfer_id"), rs.getString("transfer_no"),
                    rs.getString("transfer_approver"), instant(rs, "transfer_decided_at"));
        }
        return has(rs, "invoice_id") ? invoiceDocument(rs) : null;
    }

    private Document invoiceDocument(ResultSet rs) throws SQLException {
        // Gelen faturanın ekranı gelen kutusundadır; onayı da orada verilir
        if (has(rs, "inbox_id")) {
            return visible(DocumentType.INBOX, rs.getLong("inbox_id"), rs.getString("invoice_no"),
                    rs.getString("invoice_approver"), instant(rs, "inbox_decided_at"));
        }
        return visible(DocumentType.INVOICE, rs.getLong("invoice_id"), rs.getString("invoice_no"),
                rs.getString("invoice_approver"), instant(rs, "invoice_approved_at"));
    }

    private Document visible(DocumentType type, Long id, String number, String approvedBy, Instant approvedAt) {
        return canOpen(type) ? new Document(type, id, number, approvedBy, approvedAt, false)
                : new Document(type, null, null, null, null, true);
    }

    /** Belgenin kendi ekranındaki yetkinin aynısı. */
    private boolean canOpen(DocumentType type) {
        boolean finance = currentUser.hasRole(Roles.MUHASEBE) || currentUser.hasRole(Roles.YONETICI);
        boolean sales = currentUser.hasRole(Roles.SATIS);
        boolean depot = currentUser.hasRole(Roles.DEPO);
        return finance || switch (type) {
            case INVOICE, PAYMENT -> sales;
            case INBOX -> depot && scope.isCentral();
            case CHEQUE -> false;
            case DESPATCH -> sales || depot;
            case TRANSFER -> depot || currentUser.hasRole(Roles.BOLGE_MUDURU);
        };
    }

    // ------------------------------------------------------------------ yardımcılar

    private static boolean has(ResultSet rs, String column) throws SQLException {
        for (int i = 1; i <= rs.getMetaData().getColumnCount(); i++) {
            if (rs.getMetaData().getColumnLabel(i).equals(column)) {
                return rs.getObject(i) != null;
            }
        }
        return false; // cari sorgusunda irsaliye, stok sorgusunda tahsilat sütunu yoktur
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    private static BigDecimal orZero(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static BigDecimal money(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP);
    }
}
