package com.sau.erp.transfer.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.common.security.Roles;
import com.sau.erp.common.text.TrFormat;
import com.sau.erp.common.workflow.ProcessStepDto;
import com.sau.erp.cost.CostService;
import com.sau.erp.definition.service.CompanyService;
import com.sau.erp.stock.domain.MovementType;
import com.sau.erp.stock.domain.Product;
import com.sau.erp.stock.domain.StockLot;
import com.sau.erp.stock.domain.StockMovement;
import com.sau.erp.stock.domain.Warehouse;
import com.sau.erp.stock.repository.ProductRepository;
import com.sau.erp.stock.repository.StockLotRepository;
import com.sau.erp.stock.repository.StockMovementRepository;
import com.sau.erp.stock.repository.WarehouseRepository;
import com.sau.erp.stock.service.BranchScope;
import com.sau.erp.stock.service.LotService;
import com.sau.erp.stock.service.ProductService;
import com.sau.erp.stock.service.StockService;
import com.sau.erp.stock.service.WarehouseService;
import com.sau.erp.transfer.domain.BranchTransfer;
import com.sau.erp.transfer.domain.BranchTransferLine;
import com.sau.erp.transfer.domain.DifferenceKind;
import com.sau.erp.transfer.domain.TransferOrigin;
import com.sau.erp.transfer.domain.TransferStatus;
import com.sau.erp.transfer.dto.TransferDto;
import com.sau.erp.transfer.dto.TransferRequests;
import com.sau.erp.transfer.repository.BranchTransferRepository;
import com.sau.erp.transfer.workflow.TransferWorkflow;
import com.sau.erp.transfer.workflow.TransferWorkflow.Decision;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Transferin onay, sevk, teslim ve fark açıklama adımları (TRF-02, TRF-03, BR-31). Yoldaki mal iki şubenin de
 * stoğunda görünmez; alıcının stoğuna yalnızca saydığı miktar girer.
 */
@Service
@Transactional(readOnly = true)
public class TransferService {

    private static final Logger log = LogManager.getLogger(TransferService.class);
    private static final Limit LIST_LIMIT = Limit.of(200);

    private final BranchTransferRepository repository;
    private final WarehouseRepository warehouseRepository;
    private final StockLotRepository lotRepository;
    private final StockMovementRepository movements;
    private final WarehouseService warehouses;
    private final ProductService products;
    private final ProductRepository productRepository;
    private final StockService stock;
    private final LotService lots;
    private final CostService costs;
    private final BranchScope scope;
    private final TransferWorkflow workflow;
    private final CompanyService companies;
    private final ParameterService parameters;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public TransferService(BranchTransferRepository repository, WarehouseRepository warehouseRepository,
                           StockLotRepository lotRepository, StockMovementRepository movements, WarehouseService warehouses,
                           ProductService products,
                           ProductRepository productRepository, StockService stock, LotService lots, CostService costs, BranchScope scope,
                           TransferWorkflow workflow, CompanyService companies, ParameterService parameters,
                           CurrentUserService currentUser, AuditService audit) {
        this.repository = repository;
        this.warehouseRepository = warehouseRepository;
        this.lotRepository = lotRepository;
        this.movements = movements;
        this.warehouses = warehouses;
        this.products = products;
        this.productRepository = productRepository;
        this.stock = stock;
        this.lots = lots;
        this.costs = costs;
        this.scope = scope;
        this.workflow = workflow;
        this.companies = companies;
        this.parameters = parameters;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    // ------------------------------------------------------------------ sorgular

    /** Kullanıcının gönderen veya alan tarafını görebildiği son transferler. */
    public List<TransferDto> list(Collection<TransferStatus> statuses) {
        Collection<TransferStatus> wanted = statuses == null || statuses.isEmpty() ? EnumSet.allOf(TransferStatus.class) : statuses;
        List<BranchTransfer> rows = repository.findByStatusInOrderByIdDesc(wanted, LIST_LIMIT).stream().filter(this::visible).toList();
        Names names = names(rows);
        return rows.stream().map(t -> toDto(t, names, List.of())).toList();
    }

    public TransferDto get(Long id) {
        return detail(requireVisible(repository.findById(id)
                .orElseThrow(() -> new NotFoundException("Transfer", id))));
    }

    // ------------------------------------------------------------------ hazırlama ve onay

    /** Merkez, kendi deposundan şubesine mal hazırlar; şubeden çıkış yalnızca onaylı öneriyle olur. */
    @Transactional
    public TransferDto create(TransferRequests.Create req) {
        scope.requireCentral();
        Warehouse from = warehouses.requireActive(req.fromWarehouseId());
        Warehouse to = warehouses.requireActive(req.toWarehouseId());
        if (from.isBranch()) {
            throw ValidationFailedException.of("fromWarehouseId", "Şubeden çıkış yalnızca onaylanan transfer önerisiyle yapılır (TRF-02)");
        }
        if (!to.isBranch()) {
            throw ValidationFailedException.of("toWarehouseId", "Alıcı bir şube olmalıdır");
        }
        Map<Long, BigDecimal> totals = new LinkedHashMap<>();
        req.lines().forEach(l -> totals.merge(l.productId(), l.quantity(), BigDecimal::add));
        Long userId = currentUser.currentUserId();
        BranchTransfer t = BranchTransfer.distribution(from.getId(), to.getId(), blankToNull(req.note()), userId);
        totals.forEach((productId, quantity) -> {
            Product p = products.requireActive(productId);
            if (!p.movesStock()) {
                throw new BusinessException("Stok takibi yapılmayan ürün sevk edilemez: " + p.getCode());
            }
            t.addLine(productId, null, quantity);
        });
        repository.saveAndFlush(t);
        workflow.start(t, false);
        audit.record("BRANCH_TRANSFER", t.getId(), "CREATE", null, Map.of("from", from.getCode(), "to", to.getCode()), userId);
        return detail(t);
    }

    @Transactional
    public TransferDto approve(Long id) {
        BranchTransfer t = lock(id);
        requireDecision(t);
        BranchTransferLine line = t.getLines().get(0);
        BigDecimal available = lotRepository.balance(line.getLotId(), t.getFromWarehouseId());
        if (available.compareTo(line.getQuantity()) < 0) {
            throw new BusinessException("Gönderen şubede bu partiden " + TrFormat.quantity(available)
                    + " kaldı; önerileri yenileyip güncel hesaba bakın");
        }
        Long userId = currentUser.currentUserId();
        workflow.complete(t, approvalStep(t), Decision.ONAY, false);
        t.approve(userId);
        audit.record("BRANCH_TRANSFER", id, "APPROVE", null, Map.of("status", "APPROVED"), userId);
        return detail(t);
    }

    @Transactional
    public TransferDto reject(Long id, String reason) {
        BranchTransfer t = lock(id);
        requireDecision(t);
        Long userId = currentUser.currentUserId();
        workflow.complete(t, approvalStep(t), Decision.RED, false);
        t.reject(reason.trim(), userId);
        audit.record("BRANCH_TRANSFER", id, "REJECT", null, Map.of("status", "REJECTED", "reason", reason.trim()), userId);
        return detail(t);
    }

    /** Sevk edilmemiş transferden vazgeçilir; stok henüz değişmediği için ters kayıt gerekmez. */
    @Transactional
    public TransferDto cancel(Long id, String reason) {
        BranchTransfer t = lock(id);
        requireStatus(t, TransferStatus.APPROVED, "Yalnızca sevk edilmemiş transfer iptal edilebilir");
        requireSender(t);
        Long userId = currentUser.currentUserId();
        workflow.complete(t, TransferWorkflow.SHIPMENT, Decision.IPTAL, false);
        t.cancel(reason.trim(), userId);
        audit.record("BRANCH_TRANSFER", id, "CANCEL", null, Map.of("status", "CANCELLED", "reason", reason.trim()), userId);
        return detail(t);
    }

    // ------------------------------------------------------------------ sevk ve teslim

    /** Sevk irsaliyesini numaralar ve malı gönderenin stoğundan düşer. */
    @Transactional
    public TransferDto ship(Long id, String vehiclePlate) {
        BranchTransfer t = lock(id);
        requireStatus(t, TransferStatus.APPROVED, "Yalnızca onaylanmış transfer sevk edilir (TRF-02)");
        requireSender(t);
        LocalDate today = LotService.today();
        Long userId = currentUser.currentUserId();
        Map<Long, BigDecimal> totals = new LinkedHashMap<>();
        t.getLines().forEach(l -> totals.merge(l.getProductId(), l.getQuantity(), BigDecimal::add));
        stock.ensureAvailable(totals, t.getFromWarehouseId());
        String no = String.format("SVK%d%09d", today.getYear(), repository.nextNumber());
        for (BranchTransferLine line : new ArrayList<>(t.getLines())) {
            Product p = products.find(line.getProductId());
            List<LotService.Share> shares = lots.allocate(p, t.getFromWarehouseId(), line.getQuantity(), today,
                    line.getLotId(), "Onaylı transfer önerisi " + no);
            for (int i = 0; i < shares.size(); i++) {
                LotService.Share s = shares.get(i);
                if (i == 0) {
                    line.ship(s.lotId(), s.quantity());
                } else {
                    t.addLine(p.getId(), s.lotId(), s.quantity());
                }
                movements.save(StockMovement.transfer(p.getId(), t.getFromWarehouseId(), today, false, s.quantity(),
                        t.getMovementGroup(), "Sevk irsaliyesi " + no, userId).withLot(s.lotId(), s.reason()));
            }
        }
        workflow.complete(t, TransferWorkflow.SHIPMENT, Decision.SEVK, false);
        t.ship(no, blankToNull(vehiclePlate), companies.current().getId(), userId);
        audit.record("BRANCH_TRANSFER", id, "SHIP", null, Map.of("status", "SHIPPED", "transferNo", no), userId);
        log.info("Transfer sevk edildi: {} {} satır", no, t.getLines().size());
        repository.flush();
        return detail(t);
    }

    /** Alan şube sayar; stoğa yalnızca sayılan miktar girer, eksik kalan açıklama bekler (BR-31). */
    @Transactional
    public TransferDto receive(Long id, TransferRequests.Receive req) {
        BranchTransfer t = lock(id);
        requireStatus(t, TransferStatus.SHIPPED, "Yalnızca yoldaki transfer teslim alınır");
        scope.require(t.getToWarehouseId());
        Long userId = currentUser.currentUserId();
        if (userId != null && userId.equals(t.getShippedBy())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Malı gönderen kişi teslim alamaz; teslimi alan şube yapar");
        }
        Map<Long, BigDecimal> counted = new HashMap<>();
        req.lines().forEach(l -> counted.put(l.lineId(), l.quantity()));
        for (BranchTransferLine line : t.getLines()) {
            BigDecimal quantity = counted.remove(line.getId());
            if (quantity == null) {
                throw ValidationFailedException.of("lines", line.getLineNo() + ". satırın sayılan miktarını girin");
            }
            if (quantity.compareTo(line.getQuantity()) > 0) {
                throw ValidationFailedException.of("lines", line.getLineNo() + ". satırda gönderilen miktar "
                        + TrFormat.quantity(line.getQuantity()) + "; daha fazlası teslim alınamaz");
            }
            line.receive(quantity);
            if (quantity.signum() > 0) {
                move(t, line, t.getToWarehouseId(), quantity, "Teslim " + t.getTransferNo(), userId);
            }
        }
        if (!counted.isEmpty()) {
            throw ValidationFailedException.of("lines", "Bu transfere ait olmayan satır gönderildi");
        }
        workflow.complete(t, TransferWorkflow.RECEIPT, Decision.TESLIM, t.hasOpenDifference());
        t.receive(userId);
        audit.record("BRANCH_TRANSFER", id, "RECEIVE", null,
                Map.of("status", "RECEIVED", "difference", t.hasOpenDifference()), userId);
        return detail(t);
    }

    /**
     * Eksik kalan mal önce gönderene geri yazılır, sonra nedenine göre fire veya sayım farkı olarak düşülür. Böylece
     * şirket toplamı ve ortalama maliyet, malın nerede kaybolduğu bilinerek kapanır.
     */
    @Transactional
    public TransferDto explain(Long id, TransferRequests.Explain req) {
        BranchTransfer t = lock(id);
        requireStatus(t, TransferStatus.RECEIVED, "Fark yalnızca teslimden sonra açıklanır");
        requireVisible(t);
        BranchTransferLine line = t.getLines().stream().filter(l -> l.getId().equals(req.lineId())).findFirst()
                .orElseThrow(() -> new NotFoundException("Transfer satırı", req.lineId()));
        if (!line.hasOpenDifference()) {
            throw new BusinessException("Bu satırda açıklama bekleyen fark yok");
        }
        Long userId = currentUser.currentUserId();
        String note = req.note().trim();
        BigDecimal missing = line.missing();
        String text = t.getTransferNo() + " eksik teslim: " + note;
        String description = text.substring(0, Math.min(500, text.length()));
        move(t, line, t.getFromWarehouseId(), missing, description, userId);
        LocalDate today = LotService.today();
        if (req.kind() == DifferenceKind.WASTE) {
            movements.save(StockMovement.waste(line.getProductId(), t.getFromWarehouseId(), today, missing,
                    costs.ofProduct(line.getProductId()).averageCost(), description, userId).withLot(line.getLotId(), null));
        } else if (req.kind() == DifferenceKind.COUNT) {
            movements.save(StockMovement.manual(line.getProductId(), t.getFromWarehouseId(), today, MovementType.COUNT_ADJ,
                    missing.negate(), null, description, userId).withLot(line.getLotId(), null));
        }
        line.explain(req.kind(), note, userId);
        if (!t.hasOpenDifference()) {
            workflow.complete(t, TransferWorkflow.DIFFERENCE, Decision.ACIKLANDI, false);
        }
        audit.record("BRANCH_TRANSFER", id, "EXPLAIN", null,
                Map.of("lineId", line.getId(), "kind", req.kind().name(), "quantity", missing, "note", note), userId);
        return detail(t);
    }

    private void move(BranchTransfer t, BranchTransferLine line, Long warehouseId, BigDecimal quantity, String text, Long userId) {
        movements.save(StockMovement.transfer(line.getProductId(), warehouseId, LotService.today(), true, quantity,
                t.getMovementGroup(), text, userId).withLot(line.getLotId(), null));
    }

    // ------------------------------------------------------------------ yetki

    private BranchTransfer lock(Long id) {
        return repository.findByIdForUpdate(id).orElseThrow(() -> new NotFoundException("Transfer", id));
    }

    private boolean visible(BranchTransfer t) {
        return scope.canSee(t.getFromWarehouseId()) || scope.canSee(t.getToWarehouseId());
    }

    private BranchTransfer requireVisible(BranchTransfer t) {
        if (!visible(t)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Bu transfer sizin yetki alanınızda değil");
        }
        return t;
    }

    private void requireSender(BranchTransfer t) {
        scope.require(t.getFromWarehouseId());
    }

    private static void requireStatus(BranchTransfer t, TransferStatus expected, String message) {
        if (t.getStatus() != expected) {
            throw new BusinessException(message);
        }
    }

    /** Süresi geçen öneride karar yöneticinindir; bölge müdürü yalnızca kendi bölgesine karar verir. */
    private void requireDecision(BranchTransfer t) {
        requireStatus(t, TransferStatus.PROPOSED, "Bu transfer karar beklemiyor");
        scope.require(t.getFromWarehouseId());
        if (t.getEscalatedAt() != null && !currentUser.hasRole(Roles.YONETICI)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Yanıt süresi doldu, karar yöneticiye geçti (AKS-02)");
        }
    }

    private static String approvalStep(BranchTransfer t) {
        return t.getEscalatedAt() == null ? TransferWorkflow.REGION_APPROVAL : TransferWorkflow.MANAGER_APPROVAL;
    }

    private List<String> actions(BranchTransfer t) {
        boolean manager = currentUser.hasRole(Roles.YONETICI);
        boolean region = currentUser.hasRole(Roles.BOLGE_MUDURU);
        boolean depot = currentUser.hasRole(Roles.DEPO);
        boolean sender = scope.canSee(t.getFromWarehouseId());
        return switch (t.getStatus()) {
            case PROPOSED -> sender && (manager || region && t.getEscalatedAt() == null) ? List.of("APPROVE", "REJECT") : List.of();
            case APPROVED -> sender && depot ? List.of("SHIP", "CANCEL") : List.of();
            case SHIPPED -> depot && scope.canSee(t.getToWarehouseId())
                    && !t.getShippedBy().equals(currentUser.currentUserId()) ? List.of("RECEIVE") : List.of();
            case RECEIVED -> t.hasOpenDifference() && (manager || region) ? List.of("EXPLAIN") : List.of();
            case REJECTED, CANCELLED -> List.of();
        };
    }

    // ------------------------------------------------------------------ görünüm

    private record Names(Map<Long, Warehouse> warehouses, Map<Long, StockLot> lots, Map<Long, Product> products) {
    }

    private Names names(List<BranchTransfer> rows) {
        List<Long> lotIds = rows.stream().flatMap(t -> t.getLines().stream()).map(BranchTransferLine::getLotId)
                .filter(Objects::nonNull).distinct().toList();
        List<Long> productIds = rows.stream().flatMap(t -> t.getLines().stream()).map(BranchTransferLine::getProductId)
                .distinct().toList();
        return new Names(warehouseRepository.findAll().stream().collect(Collectors.toMap(Warehouse::getId, Function.identity())),
                lotRepository.findAllById(lotIds).stream().collect(Collectors.toMap(StockLot::getId, Function.identity())),
                productRepository.findAllById(productIds).stream().collect(Collectors.toMap(Product::getId, Function.identity())));
    }

    private TransferDto detail(BranchTransfer t) {
        return toDto(t, names(List.of(t)), workflow.steps(t));
    }

    private TransferDto toDto(BranchTransfer t, Names names, List<ProcessStepDto> steps) {
        int hours = parameters.getInt(ParameterService.TRANSFER_APPROVAL_HOURS, 24);
        boolean waiting = t.getStatus() == TransferStatus.PROPOSED && t.getOrigin() == TransferOrigin.PROPOSAL;
        List<TransferDto.Line> lines = t.getLines().stream().map(l -> {
            Product p = names.products().get(l.getProductId());
            StockLot lot = names.lots().get(l.getLotId());
            return new TransferDto.Line(l.getId(), l.getLineNo(), p.getId(), p.getCode(), p.getName(), p.getUnit().getCode(),
                    l.getLotId(), lot == null ? null : lot.getLotNo(), lot == null ? null : lot.getExpiryDate(),
                    l.getQuantity(), l.getReceivedQuantity(), l.missing(), l.getDifferenceKind(), l.getDifferenceNote());
        }).toList();
        return new TransferDto(t.getId(), t.getTransferNo(), t.getOrigin(), t.getStatus(),
                place(names, t.getFromWarehouseId()), place(names, t.getToWarehouseId()), t.getNote(), t.getCalculation(),
                t.getCreatedAt(), t.getEscalatedAt(), waiting ? t.getCreatedAt().plus(Duration.ofHours(hours)) : null,
                t.getRejectReason(), t.getVehiclePlate(), t.getShippedAt(), t.getReceivedAt(), t.hasOpenDifference(), lines,
                actions(t), steps);
    }

    private static TransferDto.Place place(Names names, Long id) {
        Warehouse w = names.warehouses().get(id);
        return new TransferDto.Place(w.getId(), w.getCode(), w.getName(), w.getAddress());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
