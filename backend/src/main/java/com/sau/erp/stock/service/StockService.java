package com.sau.erp.stock.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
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

    private final StockMovementRepository movementRepository;
    private final ProductRepository productRepository;
    private final ProductService productService;
    private final WarehouseService warehouseService;
    private final ParameterService parameters;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final com.sau.erp.common.metrics.BusinessMetrics metrics;

    public StockService(StockMovementRepository movementRepository, ProductRepository productRepository,
                        ProductService productService, WarehouseService warehouseService,
                        ParameterService parameters, CurrentUserService currentUser, AuditService audit,
            com.sau.erp.common.metrics.BusinessMetrics metrics) {
        this.movementRepository = movementRepository;
        this.productRepository = productRepository;
        this.productService = productService;
        this.warehouseService = warehouseService;
        this.parameters = parameters;
        this.currentUser = currentUser;
        this.audit = audit;
        this.metrics = metrics;
    }

    // ------------------------------------------------------------------ sorgular

    public List<StockBalanceDto> balances(Long warehouseId, Long productId) {
        if (productId != null) {
            List<StockBalanceDto> rows = movementRepository.balancesByProduct(productId);
            return warehouseId == null ? rows : rows.stream().filter(r -> r.warehouseId().equals(warehouseId)).toList();
        }
        return warehouseId != null ? movementRepository.balancesByWarehouse(warehouseId) : movementRepository.balances();
    }

    public List<BelowMinDto> belowMinimum() {
        return movementRepository.belowMinimum();
    }

    public PageResponse<StockMovementDto> movements(Long productId, Long warehouseId, int page, int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        if (productId != null) {
            return PageResponse.of(movementRepository.movementsOfProduct(productId, pageable), this::visible);
        }
        if (warehouseId != null) {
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

    @Transactional
    public StockMovementDto addManual(ManualMovementRequest req) {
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
                req.movementDate(), req.movementType(), req.quantity(), req.unitCost(), req.description(), userId));
        audit.record("STOCK_MOVEMENT", m.getId(), "MANUAL_" + req.movementType().name(), null, Map.of(
                "product", product.getCode(), "warehouse", warehouse.getCode(), "quantity", req.quantity()), userId);
        log.info("Elle stok hareketi: {} {} depo={} miktar={}", req.movementType(), product.getCode(),
                warehouse.getCode(), req.quantity());
        return toDto(m, product, warehouse.getCode());
    }

    @Transactional
    public TransferResultDto transfer(TransferRequest req) {
        if (req.fromWarehouseId().equals(req.toWarehouseId())) {
            throw ValidationFailedException.of("toWarehouseId", "Kaynak ve hedef depo aynı olamaz");
        }
        var from = warehouseService.requireActive(req.fromWarehouseId());
        var to = warehouseService.requireActive(req.toWarehouseId());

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
            StockMovement out = movementRepository.save(StockMovement.transfer(p.getId(), from.getId(),
                    req.movementDate(), false, e.getValue(), group, desc, userId));
            StockMovement in = movementRepository.save(StockMovement.transfer(p.getId(), to.getId(),
                    req.movementDate(), true, e.getValue(), group, desc, userId));
            result.add(toDto(out, p, from.getCode()));
            result.add(toDto(in, p, to.getCode()));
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

    /** Faturadan stok hareketi yazar (fatura onayı). Miktar kontrolü çağıran tarafta yapılır. */
    @Transactional
    public void recordInvoiceMovement(Long productId, Long warehouseId, java.time.LocalDate date, MovementType type,
                                      BigDecimal signedQuantity, Long invoiceLineId, String description, Long userId) {
        movementRepository.save(StockMovement.fromInvoice(productId, warehouseId, date, type, signedQuantity,
                invoiceLineId, description, userId));
    }

    /**
     * Fatura satırlarına bağlı stok hareketlerini ters kayıtla geri alır. Geri alma stoktan düşüyorsa
     * (ör. iade faturasının iptali) önce yeterli stok kontrol edilir.
     */
    @Transactional
    public int reverseInvoiceMovements(java.util.Collection<Long> invoiceLineIds, java.time.LocalDate date,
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

    private static StockMovementDto toDto(StockMovement m, Product p, String warehouseCode) {
        return new StockMovementDto(m.getId(), m.getMovementDate(), m.getMovementType(), p.getId(), p.getCode(),
                p.getName(), m.getWarehouseId(), warehouseCode, m.getQuantity(), m.getUnitCost(), m.getDescription(),
                m.getDespatchLineId(), m.getTransferGroup());
    }
}
