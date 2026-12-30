package com.sau.erp.stock.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.api.ApiError.FieldViolation;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.definition.domain.UnitOfMeasure;
import com.sau.erp.definition.domain.VatRate;
import com.sau.erp.definition.repository.CurrencyRepository;
import com.sau.erp.definition.repository.UnitOfMeasureRepository;
import com.sau.erp.definition.repository.VatRateRepository;
import com.sau.erp.common.security.Roles;
import com.sau.erp.stock.domain.Product;
import com.sau.erp.stock.domain.ProductType;
import com.sau.erp.stock.dto.ProductDetailDto;
import com.sau.erp.stock.dto.ProductRequest;
import com.sau.erp.stock.dto.ProductSummaryDto;
import com.sau.erp.stock.dto.StockBalanceDto;
import com.sau.erp.stock.repository.ProductRepository;
import com.sau.erp.stock.repository.StockMovementRepository;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Ürün/hizmet kartı (STK-01, STK-04). */
@Service
@Transactional(readOnly = true)
public class ProductService {

    private static final Logger log = LogManager.getLogger(ProductService.class);

    private final ProductRepository repository;
    private final StockMovementRepository movementRepository;
    private final UnitOfMeasureRepository unitRepository;
    private final VatRateRepository vatRateRepository;
    private final CurrencyRepository currencyRepository;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final BranchScope scope;

    public ProductService(ProductRepository repository, StockMovementRepository movementRepository,
                          UnitOfMeasureRepository unitRepository, VatRateRepository vatRateRepository,
                          CurrencyRepository currencyRepository, CurrentUserService currentUser, AuditService audit,
                          BranchScope scope) {
        this.repository = repository;
        this.movementRepository = movementRepository;
        this.unitRepository = unitRepository;
        this.vatRateRepository = vatRateRepository;
        this.currencyRepository = currencyRepository;
        this.currentUser = currentUser;
        this.audit = audit;
        this.scope = scope;
    }

    public PageResponse<ProductSummaryDto> search(String q, ProductType type, Boolean active, int page, int size) {
        var types = type == null ? EnumSet.allOf(ProductType.class) : EnumSet.of(type);
        List<Boolean> actives = active == null ? List.of(true, false) : List.of(active);
        String pattern = com.sau.erp.common.text.SearchPatterns.contains(q);
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by("code"));
        return PageResponse.of(repository.search(types, actives, pattern, pageable), ProductSummaryDto::from);
    }

    public ProductDetailDto get(Long id) {
        Product p = find(id);
        ProductDetailDto dto = ProductDetailDto.from(p,
                scope.filter(movementRepository.balancesByProduct(id), StockBalanceDto::warehouseId));
        return canSeePurchasePrice() ? dto : dto.withoutPurchasePrice();
    }

    /** Satış dışında bir rolü daha olan kullanıcı alış fiyatını görür; kartı düzenleyen DEPO rolüne de gerekir. */
    private boolean canSeePurchasePrice() {
        return currentUser.hasRole(Roles.MUHASEBE) || currentUser.hasRole(Roles.YONETICI)
                || currentUser.hasRole(Roles.DEPO) || currentUser.hasRole(Roles.BOLGE_MUDURU);
    }

    public Product find(Long id) {
        return repository.findById(id).orElseThrow(() -> new NotFoundException("Ürün", id));
    }

    /** Tedarikçi ürün kodu ile otomatik eşleştirme: ürün kodu veya barkod (aktif ürünler). */
    public java.util.Optional<Product> findActiveByCodeOrBarcode(String code) {
        if (code == null || code.isBlank()) {
            return java.util.Optional.empty();
        }
        return repository.findFirstByCodeOrBarcode(code.trim(), code.trim()).filter(Product::isActive);
    }

    /** Belgeye eklenecek ürün aktif olmalıdır (BR-15). */
    public Product requireActive(Long id) {
        Product p = find(id);
        if (!p.isActive()) {
            throw new BusinessException("Pasif ürünle belge düzenlenemez: " + p.getCode() + " (BR-15)");
        }
        return p;
    }

    @Transactional
    public ProductDetailDto create(ProductRequest req) {
        scope.requireCentral();
        Refs refs = validate(req, null, null);
        Long userId = currentUser.currentUserId();
        Product p = new Product(req.code().trim(), userId);
        apply(p, req, refs);
        p = repository.save(p);
        audit.record("PRODUCT", p.getId(), "CREATE", null, snapshot(p), userId);
        log.info("Ürün oluşturuldu: {} {}", p.getCode(), p.getName());
        return ProductDetailDto.from(p, List.of());
    }

    @Transactional
    public ProductDetailDto update(Long id, ProductRequest req) {
        scope.requireCentral();
        if (req.version() == null) {
            throw ValidationFailedException.of("version", "Güncellemede kayıt sürümü (version) zorunludur");
        }
        Product p = find(id);
        if (!p.getVersion().equals(req.version())) {
            throw new BusinessException(ErrorCode.CONCURRENT_UPDATE,
                    "Kayıt siz düzenlerken başka biri tarafından değiştirildi. Lütfen sayfayı yenileyin.");
        }
        Refs refs = validate(req, id, p.getUnit().getId());
        var stock = movementRepository.balancesByProduct(id);
        boolean hasMovements = !stock.isEmpty();
        if (hasMovements && !p.getUnit().getId().equals(req.unitId())) {
            throw ValidationFailedException.of("unitId", "Stokta miktarı olan ürünün birimi değiştirilemez");
        }
        if (hasMovements && req.productType() == ProductType.SERVICE) {
            throw ValidationFailedException.of("productType", "Stokta miktarı olan ürün hizmete çevrilemez");
        }
        if (hasMovements && req.expiryKind() != p.getExpiryKind()) {
            throw ValidationFailedException.of("expiryKind",
                    "Stokta miktarı olan ürünün tarih takibi değiştirilemez; eldeki malın partisi belli olmaz (BR-30)");
        }
        Map<String, Object> before = snapshot(p);
        Long userId = currentUser.currentUserId();
        apply(p, req, refs);
        p.touch(userId);
        repository.flush();
        audit.record("PRODUCT", id, "UPDATE", before, snapshot(p), userId);
        return ProductDetailDto.from(p, stock);
    }

    @Transactional
    public ProductDetailDto setActive(Long id, boolean active) {
        scope.requireCentral();
        Product p = find(id);
        if (p.isActive() != active) {
            Long userId = currentUser.currentUserId();
            p.setActive(active);
            p.touch(userId);
            audit.record("PRODUCT", id, active ? "ACTIVATE" : "DEACTIVATE",
                    Map.of("active", !active), Map.of("active", active), userId);
        }
        return ProductDetailDto.from(p, movementRepository.balancesByProduct(id));
    }

    private record Refs(UnitOfMeasure unit, VatRate vatRate) {
    }

    /** Pasif birim yeni seçilemez; ürünün kendi birimi sonradan pasife alındıysa ürün o birimle kalabilir. */
    private Refs validate(ProductRequest req, Long selfId, Long currentUnitId) {
        List<FieldViolation> errors = new ArrayList<>();
        UnitOfMeasure unit = unitRepository.findById(req.unitId()).orElse(null);
        if (unit == null) errors.add(new FieldViolation("unitId", "Tanımlı olmayan birim"));
        else if (!unit.isActive() && !unit.getId().equals(currentUnitId)) {
            errors.add(new FieldViolation("unitId", "Pasif birim seçilemez"));
        }
        VatRate vat = vatRateRepository.findById(req.vatRateId()).orElse(null);
        if (vat == null) errors.add(new FieldViolation("vatRateId", "Tanımlı olmayan KDV oranı"));
        else if (!vat.isActive()) errors.add(new FieldViolation("vatRateId", "Pasif KDV oranı seçilemez"));
        String currency = req.currencyCode() == null ? "TRY" : req.currencyCode();
        if (!currencyRepository.existsById(currency)) {
            errors.add(new FieldViolation("currencyCode", "Tanımlı olmayan para birimi: " + currency));
        }
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
        String code = req.code().trim();
        if (selfId == null ? repository.existsByCode(code) : repository.existsByCodeAndIdNot(code, selfId)) {
            throw new BusinessException(ErrorCode.CONFLICT, "Bu kodla bir ürün zaten var: " + code);
        }
        String barcode = trim(req.barcode());
        if (barcode != null && (selfId == null ? repository.existsByBarcode(barcode)
                : repository.existsByBarcodeAndIdNot(barcode, selfId))) {
            throw new BusinessException(ErrorCode.CONFLICT, "Bu barkod başka bir üründe kayıtlı: " + barcode);
        }
        return new Refs(unit, vat);
    }

    private static void apply(Product p, ProductRequest req, Refs refs) {
        p.apply(req.code().trim(), req.name().trim(), req.productType(), refs.unit(), refs.vatRate(),
                trim(req.barcode()), req.purchasePrice(), req.salesPrice(),
                req.currencyCode() == null ? "TRY" : req.currencyCode(),
                req.trackStock() == null || req.trackStock(), req.minStock(), req.expiryKind(), req.expiryWarnDays());
    }

    private static Map<String, Object> snapshot(Product p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", p.getCode());
        m.put("name", p.getName());
        m.put("productType", p.getProductType().name());
        m.put("unit", p.getUnit().getCode());
        m.put("vatRate", p.getVatRate().getRate());
        m.put("salesPrice", p.getSalesPrice());
        m.put("trackStock", p.isTrackStock());
        m.put("expiryKind", p.getExpiryKind() == null ? null : p.getExpiryKind().name());
        m.put("active", p.isActive());
        return m;
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
