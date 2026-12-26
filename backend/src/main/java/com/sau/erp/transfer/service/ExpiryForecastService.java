package com.sau.erp.transfer.service;

import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.cost.CostLedger;
import com.sau.erp.transfer.service.TransferPlanner.Lot;
import com.sau.erp.transfer.service.TransferPlanner.Shelf;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Şubelerdeki tarihli malın satış hızıyla birlikte fotoğrafı (SKT-03). Kaçak Radarı (KR-11) ve transfer önerisi aynı
 * sayıları kullanır, böylece iki ekran farklı miktar göstermez.
 */
@Service
@Transactional(readOnly = true)
public class ExpiryForecastService {

    /** Bir ürünün bütün şubelerdeki durumu. unitCost bilinmiyorsa null'dır. */
    public record ProductShelves(long productId, String code, String name, String unit, int warnDays,
                                 BigDecimal unitCost, List<Shelf> shelves) {
    }

    private record Place(long productId, long warehouseId) {
    }

    /**
     * Satış hızı: gün sonu dosyası gelen günlerin ortalaması. Dosyası gelmeyen gün bilinmiyor, stoğu olmayan gün ise
     * satılamadığı için sayılmaz (iş analizi 5.8). Günün stoğu, gün başındaki mal ile o gün gelen maldır.
     */
    private static final String SPEED = """
            select t.product_id, t.warehouse_id, sum(t.sold) as sold, count(*) as days from (
                select k.product_id, d.warehouse_id, coalesce(s.quantity, 0) as sold,
                       (select coalesce(sum(m.quantity), 0) from stock_movement m
                        where m.product_id = k.product_id and m.warehouse_id = d.warehouse_id
                          and (m.movement_date < d.sale_date or (m.movement_date = d.sale_date and m.quantity > 0))) as available
                from (select distinct warehouse_id, sale_date from branch_sale where sale_date between ? and ?) d
                join (select distinct m.warehouse_id, m.product_id from stock_movement m
                      join product p on p.id = m.product_id where p.expiry_kind is not null) k on k.warehouse_id = d.warehouse_id
                left join branch_sale s on s.warehouse_id = d.warehouse_id and s.sale_date = d.sale_date
                                       and s.product_id = k.product_id) t
            where t.sold > 0 or t.available > 0
            group by t.product_id, t.warehouse_id""";

    /** Onaylanan ve yoldaki mal alıcının stoğuna, sevki bekleyen mal gönderenden düşülerek hesaba katılır. */
    private static final String LOTS = """
            select l.product_id, x.warehouse_id, l.id, l.expiry_date, sum(x.quantity) as quantity from (
                select warehouse_id, lot_id, quantity from stock_movement where lot_id is not null
                union all
                select t.from_warehouse_id, tl.lot_id, -tl.quantity from branch_transfer t
                join branch_transfer_line tl on tl.transfer_id = t.id where t.status = 'APPROVED' and tl.lot_id is not null
                union all
                select t.to_warehouse_id, tl.lot_id, tl.quantity from branch_transfer t
                join branch_transfer_line tl on tl.transfer_id = t.id
                where t.status in ('APPROVED','SHIPPED') and tl.lot_id is not null) x
            join stock_lot l on l.id = x.lot_id join warehouse w on w.id = x.warehouse_id and w.kind = 'BRANCH'
            group by l.product_id, x.warehouse_id, l.id having sum(x.quantity) > 0""";

    private final JdbcTemplate jdbc;
    private final ParameterService parameters;

    public ExpiryForecastService(JdbcTemplate jdbc, ParameterService parameters) {
        this.jdbc = jdbc;
        this.parameters = parameters;
    }

    /** Satış hızı bilinen şubeler. Hiç gün sonu dosyası gelmemiş şube için tahmin yapılmaz. */
    public List<ProductShelves> snapshot(LocalDate today, CostLedger ledger) {
        int salesDays = parameters.getInt(ParameterService.TRANSFER_SALES_DAYS, 28);
        Map<Place, BigDecimal> speeds = new LinkedHashMap<>();
        jdbc.query(SPEED, rs -> {
            speeds.put(new Place(rs.getLong("product_id"), rs.getLong("warehouse_id")),
                    rs.getBigDecimal("sold").divide(rs.getBigDecimal("days"), 4, RoundingMode.HALF_UP));
        }, today.minusDays(salesDays), today);
        Map<Place, List<Lot>> lots = new HashMap<>();
        jdbc.query(LOTS, rs -> {
            lots.computeIfAbsent(new Place(rs.getLong("product_id"), rs.getLong("warehouse_id")), k -> new ArrayList<>())
                    .add(new Lot(rs.getLong("id"), rs.getObject("expiry_date", LocalDate.class), rs.getBigDecimal("quantity")));
        });
        Map<Long, Long> regions = new HashMap<>();
        jdbc.query("select id, region_id from warehouse where kind = 'BRANCH' and is_active",
                rs -> { regions.put(rs.getLong("id"), rs.getLong("region_id")); });

        Map<Long, List<Shelf>> shelves = new HashMap<>();
        speeds.forEach((place, speed) -> {
            Long region = regions.get(place.warehouseId());
            if (region != null) {
                shelves.computeIfAbsent(place.productId(), k -> new ArrayList<>()).add(new Shelf(place.warehouseId(), region,
                        speed, lots.getOrDefault(place, List.of())));
            }
        });
        int defaultWarn = parameters.getInt(ParameterService.EXPIRY_WARN_DAYS, 10);
        return jdbc.query("select p.id, p.code, p.name, lower(u.name) as unit, coalesce(p.expiry_warn_days, ?) as warn from product p "
                        + "join unit u on u.id = p.unit_id where p.id = any(?) order by p.id",
                (rs, n) -> new ProductShelves(rs.getLong("id"), rs.getString("code"), rs.getString("name"), rs.getString("unit"),
                        rs.getInt("warn"), ledger.average(rs.getLong("id")), shelves.get(rs.getLong("id"))),
                defaultWarn, shelves.keySet().toArray(Long[]::new));
    }

    public Map<Long, String> branchNames() {
        Map<Long, String> names = new HashMap<>();
        jdbc.query("select id, name from warehouse where kind = 'BRANCH'", rs -> {
            names.put(rs.getLong("id"), rs.getString("name"));
        });
        return names;
    }

    public String lotNo(long lotId) {
        return jdbc.queryForObject("select lot_no from stock_lot where id = ?", String.class, lotId);
    }

    public TransferPlanner planner(LocalDate today) {
        return new TransferPlanner(today, parameters.getInt(ParameterService.TRANSFER_TRANSIT_DAYS, 0));
    }
}
