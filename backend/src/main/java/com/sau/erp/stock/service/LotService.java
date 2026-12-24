package com.sau.erp.stock.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.common.text.TrFormat;
import com.sau.erp.cost.CostService;
import com.sau.erp.stock.domain.ExpiryKind;
import com.sau.erp.stock.domain.Product;
import com.sau.erp.stock.domain.StockLot;
import com.sau.erp.stock.domain.StockMovement;
import com.sau.erp.stock.dto.LotStockDto;
import com.sau.erp.stock.dto.WasteRequest;
import com.sau.erp.stock.repository.ProductRepository;
import com.sau.erp.stock.repository.StockLotRepository;
import com.sau.erp.stock.repository.StockMovementRepository;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Parti ve SKT kuralları: girişte parti zorunludur (BR-30), çıkışta tarihi en yakın parti önce gider (SKT-02),
 * STT'si geçen parti satılamaz, TETT'si geçen parti yetkili kararına kalır (BR-29), imha fire hareketidir (SKT-04).
 */
@Service
@Transactional(readOnly = true)
public class LotService {

    private static final Logger log = LogManager.getLogger(LotService.class);
    private static final ZoneId TR = ZoneId.of("Europe/Istanbul");

    /** Bir hareketin partisi ve miktarı; ürün partiyle izlenmiyorsa lotId null'dır. */
    public record Share(Long lotId, BigDecimal quantity, String reason) {
    }

    private final StockLotRepository lots;
    private final StockMovementRepository movements;
    private final ProductRepository products;
    private final WarehouseService warehouses;
    private final BranchScope scope;
    private final CostService costs;
    private final ParameterService parameters;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public LotService(StockLotRepository lots, StockMovementRepository movements, ProductRepository products,
                      WarehouseService warehouses, BranchScope scope, CostService costs, ParameterService parameters,
                      CurrentUserService currentUser, AuditService audit, JdbcTemplate jdbc) {
        this.lots = lots;
        this.movements = movements;
        this.products = products;
        this.warehouses = warehouses;
        this.scope = scope;
        this.costs = costs;
        this.parameters = parameters;
        this.currentUser = currentUser;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    public static LocalDate today() {
        return LocalDate.now(TR);
    }

    // ------------------------------------------------------------------ giriş

    /**
     * Girişin partisi. Aynı ürün ve parti numarası varsa o kullanılır; tarihi farklıysa kayıt durur, çünkü biri yanlıştır.
     *
     * @param notExpiredOn satın almada mal kabul günü; açılış ve sayımda null (eldeki geçmiş mal da kayda girer)
     */
    @Transactional
    public Share receive(Product p, BigDecimal quantity, String lotNo, LocalDate expiryDate, LocalDate notExpiredOn) {
        if (!p.tracksExpiry()) {
            return new Share(null, quantity, null);
        }
        if (lotNo == null || lotNo.isBlank() || expiryDate == null) {
            throw ValidationFailedException.of("lotNo", p.getCode()
                    + " parti ve tarihle izleniyor; parti numarası ve tarih girilmelidir (BR-30)");
        }
        if (notExpiredOn != null && expiryDate.isBefore(notExpiredOn)) {
            throw ValidationFailedException.of("expiryDate", "Tarihi geçmiş mal kabul edilemez: " + p.getCode() + " "
                    + lotNo.trim() + ", " + TrFormat.date(expiryDate));
        }
        products.findByIdForUpdate(p.getId()); // aynı parti iki kez açılmasın
        StockLot lot = lots.findByProductIdAndLotNo(p.getId(), lotNo.trim())
                .orElseGet(() -> lots.save(new StockLot(p.getId(), lotNo.trim(), expiryDate, p.getExpiryKind())));
        if (!lot.getExpiryDate().equals(expiryDate)) {
            throw ValidationFailedException.of("expiryDate", lot.getLotNo() + " partisi " + TrFormat.date(lot.getExpiryDate())
                    + " tarihiyle kayıtlı; aynı partinin iki tarihi olamaz");
        }
        return new Share(lot.getId(), quantity, null);
    }

    // ------------------------------------------------------------------ çıkış

    /**
     * Çıkacak miktarı partilere böler. Parti seçilmediyse tarihi en yakın olandan başlanır (FEFO). Ürün satırı kilitlenir;
     * aynı partiyi aynı anda çıkaran ikinci işlem birincinin bitmesini bekler ve kalan miktarı görür.
     *
     * @param day satışın yapıldığı gün; partinin tarihi buna göre değerlendirilir
     */
    @Transactional
    public List<Share> allocate(Product p, Long warehouseId, BigDecimal quantity, LocalDate day, Long chosenLotId,
                                String reason) {
        if (!p.tracksExpiry()) {
            return List.of(new Share(null, quantity, null));
        }
        products.findByIdForUpdate(p.getId());
        List<StockLot> inStock = lots.findInStock(p.getId(), warehouseId);
        List<StockLot> sellable = inStock.stream().filter(l -> l.sellableOn(day)).toList();
        if (chosenLotId != null) {
            return List.of(chosen(p, warehouseId, quantity, day, chosenLotId, reason, sellable));
        }
        List<Share> result = new ArrayList<>();
        BigDecimal rest = quantity;
        for (StockLot lot : sellable) {
            BigDecimal take = rest.min(lots.balance(lot.getId(), warehouseId));
            result.add(new Share(lot.getId(), take, null));
            rest = rest.subtract(take);
            if (rest.signum() == 0) {
                return result;
            }
        }
        StockLot expired = inStock.stream().filter(l -> !l.sellableOn(day)).findFirst().orElse(null);
        throw new BusinessException("Satılabilir stok yetersiz: " + p.getCode() + " - " + p.getName() + ", "
                + TrFormat.quantity(quantity.subtract(rest)) + " " + p.getUnit().getCode() + " satılabilir, "
                + TrFormat.quantity(quantity) + " isteniyor"
                + (expired == null ? "" : ". " + expiredText(expired)) + " (BR-29)");
    }

    private Share chosen(Product p, Long warehouseId, BigDecimal quantity, LocalDate day, Long lotId, String reason,
                         List<StockLot> sellable) {
        StockLot lot = find(lotId);
        if (!lot.getProductId().equals(p.getId())) {
            throw ValidationFailedException.of("lotId", "Parti bu ürüne ait değil");
        }
        if (!lot.sellableOn(day)) {
            throw new BusinessException(expiredText(lot) + " (BR-29)");
        }
        BigDecimal available = lots.balance(lotId, warehouseId);
        if (available.compareTo(quantity) < 0) {
            throw new BusinessException(lot.getLotNo() + " partisinden depoda " + TrFormat.quantity(available) + " "
                    + p.getUnit().getCode() + " var, " + TrFormat.quantity(quantity) + " isteniyor");
        }
        StockLot first = sellable.get(0);
        boolean skipsEarlier = first.getExpiryDate().isBefore(lot.getExpiryDate());
        if (skipsEarlier && (reason == null || reason.isBlank())) {
            throw ValidationFailedException.of("lotReason", "Tarihi daha yakın olan " + first.getLotNo() + " partisi ("
                    + TrFormat.date(first.getExpiryDate()) + ") dururken başka parti seçmek için gerekçe yazın");
        }
        return new Share(lotId, quantity, skipsEarlier ? reason.trim() : null);
    }

    private static String expiredText(StockLot lot) {
        return lot.getExpiryKind() == ExpiryKind.STT
                ? lot.getLotNo() + " partisinin son tüketim tarihi " + TrFormat.date(lot.getExpiryDate()) + ", satılamaz"
                : lot.getLotNo() + " partisinin tavsiye edilen tarihi " + TrFormat.date(lot.getExpiryDate())
                + ", yönetici kararı bekliyor";
    }

    /** Satış iadesi: mal, satılırken çıktığı partiye geri girer. */
    @Transactional
    public List<Share> returned(Product p, BigDecimal quantity, Long originalInvoiceLineId, Long originalDespatchLineId) {
        if (!p.tracksExpiry()) {
            return List.of(new Share(null, quantity, null));
        }
        List<Long> lines = new ArrayList<>(lots.returnLinesOf(originalInvoiceLineId));
        lines.add(originalInvoiceLineId);
        List<Share> result = new ArrayList<>();
        BigDecimal rest = quantity;
        for (Object[] row : lots.stillSold(lines, originalDespatchLineId == null ? -1L : originalDespatchLineId)) {
            BigDecimal take = rest.min((BigDecimal) row[1]);
            if (take.signum() > 0) {
                result.add(new Share((Long) row[0], take, null));
                rest = rest.subtract(take);
            }
        }
        if (rest.signum() > 0) {
            throw new BusinessException(p.getCode() + " için asıl satışın partisi bulunamadı; iade stoğa girmeden önce "
                    + "partisi sayım farkıyla girilmelidir (BR-30)");
        }
        return result;
    }

    /** Girişin ters kaydı partiyi eksiye düşürmesin. */
    public void ensureReversible(List<StockMovement> originals) {
        for (StockMovement m : originals) {
            if (m.getLotId() != null && m.getQuantity().signum() > 0
                    && lots.balance(m.getLotId(), m.getWarehouseId()).compareTo(m.getQuantity()) < 0) {
                throw new BusinessException(find(m.getLotId()).getLotNo()
                        + " partisinin bir kısmı çıkmış; giriş geri alınamaz");
            }
        }
    }

    /** Sayım eksiği: seçilen parti bu ürünün olmalı ve depoda yeterince bulunmalıdır. */
    @Transactional
    public Long requireInLot(Product p, Long lotId, Long warehouseId, BigDecimal outgoing) {
        products.findByIdForUpdate(p.getId());
        StockLot lot = find(lotId);
        if (!lot.getProductId().equals(p.getId())) {
            throw ValidationFailedException.of("lotId", "Parti bu ürüne ait değil");
        }
        if (lots.balance(lotId, warehouseId).compareTo(outgoing) < 0) {
            throw ValidationFailedException.of("quantity", "Partide bu kadar mal yok");
        }
        return lotId;
    }

    // ------------------------------------------------------------------ fire ve yetkili kararı

    @Transactional
    public void waste(WasteRequest req) {
        StockLot lot = find(req.lotId());
        var warehouse = warehouses.requireActive(req.warehouseId());
        Product p = products.findByIdForUpdate(lot.getProductId()).orElseThrow();
        BigDecimal available = lots.balance(lot.getId(), warehouse.getId());
        if (available.compareTo(req.quantity()) < 0) {
            throw ValidationFailedException.of("quantity", "Partiden bu depoda " + TrFormat.quantity(available) + " "
                    + p.getUnit().getCode() + " var");
        }
        writeWaste(p, lot.getId(), warehouse.getId(), req.quantity(), req.description().trim());
        log.info("Fire: {} parti={} depo={} miktar={}", p.getCode(), lot.getLotNo(), warehouse.getCode(), req.quantity());
    }

    private void writeWaste(Product p, Long lotId, Long warehouseId, BigDecimal quantity, String description) {
        Long userId = currentUser.currentUserId();
        StockMovement m = movements.save(StockMovement.waste(p.getId(), warehouseId, today(), quantity,
                costs.ofProduct(p.getId()).averageCost(), description, userId).withLot(lotId, null));
        audit.record("STOCK_MOVEMENT", m.getId(), "WASTE", null,
                Map.of("product", p.getCode(), "lotId", lotId, "quantity", quantity, "description", description), userId);
    }

    /** TETT'si geçen partinin satılabileceğine yönetici karar verir (BR-29). STT için bu yol yoktur. */
    @Transactional
    public void allowSale(Long lotId, String note) {
        StockLot lot = find(lotId);
        if (lot.getExpiryKind() == ExpiryKind.STT) {
            throw new BusinessException("Son tüketim tarihi geçen ürün satışa açılamaz (BR-29)");
        }
        if (!lot.getExpiryDate().isBefore(today())) {
            throw new BusinessException("Partinin tarihi geçmemiş, karara gerek yok");
        }
        Long userId = currentUser.currentUserId();
        lot.allowSale(note.trim(), userId);
        audit.record("STOCK_LOT", lotId, "ALLOW_SALE", null, Map.of("lotNo", lot.getLotNo(), "note", note.trim()), userId);
    }

    // ------------------------------------------------------------------ liste

    /** Stokta duran partiler, tarihi en yakın olan önce. Durum: OK, NEAR, SEPARATED (TETT, karar bekliyor), ALLOWED, EXPIRED. */
    public List<LotStockDto> list(Long productId, Long warehouseId, String status) {
        LocalDate today = today();
        int warnDays = parameters.getInt(ParameterService.EXPIRY_WARN_DAYS, 10);
        List<LotStockDto> rows = jdbc.query("select l.id, l.lot_no, l.expiry_date, l.expiry_kind, l.sale_allowed_at, l.sale_note, "
                        + "p.id as product_id, p.code, p.name, u.code as unit_code, coalesce(p.expiry_warn_days, ?) as warn_days, "
                        + "w.id as warehouse_id, w.code as warehouse_code, w.name as warehouse_name, sum(m.quantity) as quantity "
                        + "from stock_lot l join stock_movement m on m.lot_id = l.id join product p on p.id = l.product_id "
                        + "join unit u on u.id = p.unit_id join warehouse w on w.id = m.warehouse_id "
                        + "where (?::bigint is null or p.id = ?) and (?::bigint is null or w.id = ?) "
                        + "group by l.id, p.id, u.code, w.id having sum(m.quantity) <> 0 "
                        + "order by l.expiry_date, p.code, w.code, l.id",
                (rs, n) -> {
                    LocalDate expiry = rs.getObject("expiry_date", LocalDate.class);
                    ExpiryKind kind = ExpiryKind.valueOf(rs.getString("expiry_kind"));
                    long days = java.time.temporal.ChronoUnit.DAYS.between(today, expiry);
                    String state = days < 0 ? kind == ExpiryKind.STT ? "EXPIRED"
                            : rs.getObject("sale_allowed_at") == null ? "SEPARATED" : "ALLOWED"
                            : days <= rs.getInt("warn_days") ? "NEAR" : "OK";
                    return new LotStockDto(rs.getLong("id"), rs.getString("lot_no"), expiry, kind, days, state,
                            rs.getString("sale_note"), rs.getLong("product_id"), rs.getString("code"), rs.getString("name"),
                            rs.getString("unit_code"), rs.getLong("warehouse_id"), rs.getString("warehouse_code"),
                            rs.getString("warehouse_name"), rs.getBigDecimal("quantity"));
                }, warnDays, productId, productId, warehouseId, warehouseId);
        Set<String> wanted = status == null ? null : new HashSet<>(List.of(status.split(",")));
        return scope.filter(rows, LotStockDto::warehouseId).stream()
                .filter(r -> wanted == null || wanted.contains(r.status())).toList();
    }

    public StockLot find(Long id) {
        return lots.findById(id).orElseThrow(() -> new NotFoundException("Parti", id));
    }
}
