package com.sau.erp.stock.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.common.idempotency.IdempotencyService;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.common.security.Roles;
import com.sau.erp.stock.domain.MovementType;
import com.sau.erp.stock.domain.Product;
import com.sau.erp.stock.domain.StockMovement;
import com.sau.erp.stock.dto.BelowMinDto;
import com.sau.erp.stock.dto.ManualMovementRequest;
import com.sau.erp.stock.dto.StockBalanceDto;
import com.sau.erp.stock.dto.StockMovementDto;
import com.sau.erp.stock.dto.TransferRequest;
import com.sau.erp.stock.dto.TransferResultDto;
import com.sau.erp.stock.repository.ProductRepository;
import com.sau.erp.stock.repository.StockMovementRepository;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** Stok hareketleri, anlık stok ve negatif stok kontrolü (STK-03, STK-07, STK-08, STK-09, BR-14). */
@Service
@Transactional(readOnly = true)
public class StockService {

    private static final Logger log = LogManager.getLogger(StockService.class);
    private static final IdempotencyService.Operation MANUAL_MOVEMENT =
            new IdempotencyService.Operation("POST /api/v1/stock/movements", 201);

    private final StockMovementRepository movementRepository;
    private final ProductRepository productRepository;
    private final ProductService productService;
    private final WarehouseService warehouseService;
    private final ParameterService parameters;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final com.sau.erp.common.metrics.BusinessMetrics metrics;
    private final LotService lots;
    private final BranchScope scope;
    private final IdempotencyService idempotency;

    public StockService(StockMovementRepository movementRepository, ProductRepository productRepository,
                        ProductService productService, WarehouseService warehouseService,
                        ParameterService parameters, CurrentUserService currentUser, AuditService audit,
            com.sau.erp.common.metrics.BusinessMetrics metrics, LotService lots, BranchScope scope,
                        IdempotencyService idempotency) {
        this.movementRepository = movementRepository;
        this.productRepository = productRepository;
        this.productService = productService;
        this.warehouseService = warehouseService;
        this.parameters = parameters;
        this.currentUser = currentUser;
        this.audit = audit;
        this.metrics = metrics;
        this.lots = lots;
        this.scope = scope;
        this.idempotency = idempotency;
    }

    // ------------------------------------------------------------------ sorgular

    public List<StockBalanceDto> balances(Long warehouseId, Long productId) {
        if (productId != null) {
            List<StockBalanceDto> rows = movementRepository.balancesByProduct(productId);
            return visibleRows(warehouseId == null ? rows
                    : rows.stream().filter(r -> r.warehouseId().equals(warehouseId)).toList());
        }
        return visibleRows(warehouseId != null ? movementRepository.balancesByWarehouse(warehouseId)
                : movementRepository.balances());
    }

    private List<StockBalanceDto> visibleRows(List<StockBalanceDto> rows) {
        return scope.filter(rows, StockBalanceDto::warehouseId);
    }

    public List<BelowMinDto> belowMinimum() {
        return movementRepository.belowMinimum();
    }

    public PageResponse<StockMovementDto> movements(Long productId, Long warehouseId, int page, int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        if (productId != null) {
            var visible = scope.visibleWarehouses();
            return PageResponse.of(visible == null ? movementRepository.movementsOfProduct(productId, pageable)
                    : movementRepository.movementsOfProductIn(productId, visible, pageable), this::visible);
        }
        if (warehouseId != null) {
            scope.require(warehouseId);
            return PageResponse.of(movementRepository.movementsOfWarehouse(warehouseId, pageable), this::visible);
        }
        throw ValidationFailedException.of("productId", "Ürün veya depo seçilmelidir");
    }

    private StockMovementDto visible(StockMovementDto m) {
        boolean seesCost = currentUser.hasRole(Roles.DEPO) || currentUser.hasRole(Roles.MUHASEBE)
                || currentUser.hasRole(Roles.YONETICI);
        return seesCost ? m : m.withoutCost();
    }

    // ------------------------------------------------------------------ komutlar

    /** Aynı anahtarla gelen ikinci istek yeni hareket yazmaz, ilk hareketi döner. */
    @Transactional
    public StockMovementDto addManual(String idempotencyKey, ManualMovementRequest req) {
        return idempotency.execute(idempotencyKey, MANUAL_MOVEMENT, req, () -> addManual(req), StockMovementDto::id,
                this::movement);
    }

    private StockMovementDto movement(long id) {
        StockMovement m = movementRepository.findById(id).orElseThrow(() -> new NotFoundException("Stok hareketi", id));
        return toDto(m, productService.find(m.getProductId()), warehouseService.find(m.getWarehouseId()).getCode());
    }

    private StockMovementDto addManual(ManualMovementRequest req) {
        if (!req.movementType().isManual()) {
            throw ValidationFailedException.of("movementType",
                    "Elle yalnızca açılış (OPENING) veya sayım farkı (COUNT_ADJ) girilebilir");
        }
        if (req.quantity().signum() == 0) {
            throw ValidationFailedException.of("quantity", "Miktar sıfır olamaz");
        }
        if (req.movementType() == MovementType.OPENING && req.quantity().signum() < 0) {
            throw ValidationFailedException.of("quantity", "Açılış miktarı pozitif olmalıdır");
        }
        Product product = stockProduct(req.productId());
        var warehouse = warehouseService.requireActive(req.warehouseId());
        if (req.quantity().signum() < 0) {
            ensureAvailable(Map.of(product.getId(), req.quantity().negate()), warehouse.getId());
        }
        Long userId = currentUser.currentUserId();
        StockMovement m = movementRepository.save(StockMovement.manual(product.getId(), warehouse.getId(),
                req.movementDate(), req.movementType(), req.quantity(), req.unitCost(), req.description(), userId)
                .withLot(manualLot(product, warehouse.getId(), req), null));
        audit.record("STOCK_MOVEMENT", m.getId(), "MANUAL_" + req.movementType().name(), null, Map.of(
                "product", product.getCode(), "warehouse", warehouse.getCode(), "quantity", req.quantity()), userId);
        log.info("Elle stok hareketi: {} {} depo={} miktar={}", req.movementType(), product.getCode(),
                warehouse.getCode(), req.quantity());
        return toDto(m, product, warehouse.getCode());
    }

    /** Fazla veya açılış partiye girer; eksik, sayılan partiden düşer (tarihi geçmiş olsa da sayılabilir). */
    private Long manualLot(Product product, Long warehouseId, ManualMovementRequest req) {
        if (!product.tracksExpiry()) {
            return null;
        }
        if (req.quantity().signum() > 0 && req.lotId() == null) {
            return lots.receive(product, req.quantity(), req.lotNo(), req.expiryDate(), null).lotId();
        }
        if (req.lotId() == null) {
            throw ValidationFailedException.of("lotId", "Eksik çıkan partiyi seçin (BR-30)");
        }
        return lots.requireInLot(product, req.lotId(), warehouseId, req.quantity().negate());
    }

    @Transactional
    public TransferResultDto transfer(TransferRequest req) {
        if (req.fromWarehouseId().equals(req.toWarehouseId())) {
            throw ValidationFailedException.of("toWarehouseId", "Kaynak ve hedef depo aynı olamaz");
        }
        var from = warehouseService.requireActive(req.fromWarehouseId());
        var to = warehouseService.requireActive(req.toWarehouseId());
        if (from.isBranch()) {
            throw new BusinessException("Şubeden çıkış yetkili onayı ister; mal bu ekrandan gönderilemez");
        }
        if (to.isBranch()) {
            throw new BusinessException("Şubeye mal sevk irsaliyesiyle gönderilir; Transferler ekranından hazırlayın (TRF-03)");
        }

        Map<Long, BigDecimal> totals = new LinkedHashMap<>();
        Map<Long, Product> products = new LinkedHashMap<>();
        for (TransferRequest.Line line : req.lines()) {
            Product p = products.computeIfAbsent(line.productId(), this::stockProduct);
            totals.merge(p.getId(), line.quantity(), BigDecimal::add);
        }
        ensureAvailable(totals, from.getId());

        UUID group = UUID.randomUUID();
        Long userId = currentUser.currentUserId();
        String desc = req.description() == null ? "Transfer " + from.getCode() + " → " + to.getCode() : req.description();
        List<StockMovementDto> result = new ArrayList<>();
        for (var e : totals.entrySet()) {
            Product p = products.get(e.getKey());
            for (LotService.Share s : lots.allocate(p, from.getId(), e.getValue(), LotService.today(), null, null)) {
                StockMovement out = movementRepository.save(StockMovement.transfer(p.getId(), from.getId(),
                        req.movementDate(), false, s.quantity(), group, desc, userId).withLot(s.lotId(), null));
                StockMovement in = movementRepository.save(StockMovement.transfer(p.getId(), to.getId(),
                        req.movementDate(), true, s.quantity(), group, desc, userId).withLot(s.lotId(), null));
                result.add(toDto(out, p, from.getCode()));
                result.add(toDto(in, p, to.getCode()));
            }
        }
        log.info("Depo transferi {}: {} → {}, {} kalem", group, from.getCode(), to.getCode(), totals.size());
        return new TransferResultDto(group, result);
    }

    /**
     * Depodan çıkacak miktarların mevcut olduğunu doğrular (BR-14). Parametre "stock.allowNegative"
     * açıksa kontrol yapılmaz. Eşzamanlı çıkışları sıraya sokmak için ürün satırları kimlik sırasıyla kilitlenir.
     *
     * @param outgoing ürün kimliği → çıkacak (pozitif) miktar
     */
    @Transactional
    public void ensureAvailable(Map<Long, BigDecimal> outgoing, Long warehouseId) {
        if (parameters.getBoolean(ParameterService.STOCK_ALLOW_NEGATIVE, false)) {
            return;
        }
        for (var e : new TreeMap<>(outgoing).entrySet()) {
            Product p = productRepository.findByIdForUpdate(e.getKey())
                    .orElseThrow(() -> new NotFoundException("Ürün", e.getKey()));
            if (!p.movesStock()) {
                continue;
            }
            BigDecimal available = movementRepository.balance(p.getId(), warehouseId);
            if (available.compareTo(e.getValue()) < 0) {
                metrics.stockShortage();
                throw new BusinessException("Yetersiz stok: " + p.getCode() + " - " + p.getName()
                        + " depoda " + available.stripTrailingZeros().toPlainString() + " "
                        + p.getUnit().getCode() + " var, " + e.getValue().stripTrailingZeros().toPlainString()
                        + " isteniyor (BR-14)");
            }
        }
    }

    /** Faturadan satış çıkışı (fatura onayı): tarihi en yakın partiden başlar. Miktar kontrolü çağıran tarafta yapılır. */
    @Transactional
    public void recordInvoiceSale(Product p, Long warehouseId, LocalDate date, BigDecimal quantity, Long invoiceLineId,
                                  String description, Long userId) {
        for (LotService.Share s : lots.allocate(p, warehouseId, quantity, LotService.today(), null, null)) {
            save(p, warehouseId, date, MovementType.SALE, s.quantity().negate(), invoiceLineId, description, userId, s);
        }
    }

    /** İade faturası: mal, satıldığı partiye geri girer. */
    @Transactional
    public void recordInvoiceReturn(Product p, Long warehouseId, LocalDate date, BigDecimal quantity, Long invoiceLineId,
                                    Long originalLineId, Long originalDespatchLineId, String description, Long userId) {
        for (LotService.Share s : lots.returned(p, quantity, originalLineId, originalDespatchLineId)) {
            save(p, warehouseId, date, MovementType.SALES_RETURN, s.quantity(), invoiceLineId, description, userId, s);
        }
    }

    /** Alış faturasıyla gelen mal; partiyle izlenen üründe parti ve tarih zorunludur. */
    @Transactional
    public void recordPurchase(Product p, Long warehouseId, LocalDate date, BigDecimal quantity, Long invoiceLineId,
                               String lotNo, LocalDate expiryDate, String description, Long userId) {
        save(p, warehouseId, date, MovementType.PURCHASE, quantity, invoiceLineId, description, userId,
                lots.receive(p, quantity, lotNo, expiryDate, date));
    }

    private void save(Product p, Long warehouseId, LocalDate date, MovementType type, BigDecimal signedQuantity,
                      Long invoiceLineId, String description, Long userId, LotService.Share share) {
        movementRepository.save(StockMovement.fromInvoice(p.getId(), warehouseId, date, type, signedQuantity,
                invoiceLineId, description, userId).withLot(share.lotId(), share.reason()));
    }

    /**
     * Fatura satırlarına bağlı stok hareketlerini ters kayıtla geri alır. Geri alma stoktan düşüyorsa
     * (ör. iade faturasının iptali) önce yeterli stok kontrol edilir.
     */
    @Transactional
    public int reverseInvoiceMovements(java.util.Collection<Long> invoiceLineIds, LocalDate date,
                                       String description, Long userId) {
        if (invoiceLineIds.isEmpty()) {
            return 0;
        }
        List<StockMovement> originals = movementRepository.findByInvoiceLineIdInAndReversalOfIdIsNull(invoiceLineIds)
                .stream().filter(m -> m.getMovementType() != MovementType.REVERSAL).toList();
        Map<Long, Map<Long, BigDecimal>> outgoingByWarehouse = new java.util.HashMap<>();
        for (StockMovement m : originals) {
            if (m.getQuantity().signum() > 0) {
                outgoingByWarehouse.computeIfAbsent(m.getWarehouseId(), w -> new LinkedHashMap<>())
                        .merge(m.getProductId(), m.getQuantity(), BigDecimal::add);
            }
        }
        outgoingByWarehouse.forEach((warehouseId, out) -> ensureAvailable(out, warehouseId));
        lots.ensureReversible(originals);
        originals.forEach(m -> movementRepository.save(m.reversal(date, description, userId)));
        return originals.size();
    }

    /** Hareket girilebilecek ürün: aktif ve stok takipli olmalı (STK-04). */
    private Product stockProduct(Long productId) {
        Product p = productService.requireActive(productId);
        if (!p.movesStock()) {
            throw new BusinessException("Hizmet veya stok takibi yapılmayan ürüne stok hareketi girilemez: " + p.getCode());
        }
        return p;
    }

    private StockMovementDto toDto(StockMovement m, Product p, String warehouseCode) {
        var lot = m.getLotId() == null ? null : lots.find(m.getLotId());
        return new StockMovementDto(m.getId(), m.getMovementDate(), m.getMovementType(), p.getId(), p.getCode(),
                p.getName(), m.getWarehouseId(), warehouseCode, m.getQuantity(), m.getUnitCost(), m.getDescription(),
                m.getDespatchLineId(), m.getTransferGroup(), lot == null ? null : lot.getLotNo(),
                lot == null ? null : lot.getExpiryDate());
    }
}
