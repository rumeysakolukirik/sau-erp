package com.sau.erp.stock.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.common.security.Roles;
import com.sau.erp.party.domain.Party;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.stock.domain.Despatch;
import com.sau.erp.stock.domain.DespatchDirection;
import com.sau.erp.stock.domain.DespatchLine;
import com.sau.erp.stock.domain.DespatchPurpose;
import com.sau.erp.stock.domain.DespatchStatus;
import com.sau.erp.stock.domain.MovementType;
import com.sau.erp.stock.domain.Product;
import com.sau.erp.stock.domain.StockMovement;
import com.sau.erp.stock.domain.Warehouse;
import com.sau.erp.stock.dto.DespatchDetailDto;
import com.sau.erp.stock.dto.DespatchRequest;
import com.sau.erp.stock.dto.DespatchSummaryDto;
import com.sau.erp.stock.dto.DespatchLineForInvoice;
import com.sau.erp.stock.repository.DespatchLineRepository;
import com.sau.erp.stock.repository.DespatchRepository;
import com.sau.erp.stock.repository.StockMovementRepository;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * İrsaliye (STK-05, STK-06). Taslak stok etkilemez; onay stok hareketi üretir; onaylı irsaliyenin
 * iptali ters kayıt üretir. Faturaya aktarılmış (INVOICED) irsaliye iptal edilemez.
 */
@Service
@Transactional(readOnly = true)
public class DespatchService {

    private static final Logger log = LogManager.getLogger(DespatchService.class);
    private static final String DRAFT_PREFIX = "TASLAK-";

    private final DespatchRepository repository;
    private final DespatchLineRepository lineRepository;
    private final StockMovementRepository movementRepository;
    private final StockService stockService;
    private final LotService lots;
    private final BranchScope scope;
    private final ProductService productService;
    private final WarehouseService warehouseService;
    private final PartyService partyService;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public DespatchService(DespatchRepository repository, DespatchLineRepository lineRepository,
                           StockMovementRepository movementRepository,
                           StockService stockService, LotService lots, BranchScope scope, ProductService productService,
                           WarehouseService warehouseService, PartyService partyService,
                           CurrentUserService currentUser, AuditService audit) {
        this.repository = repository;
        this.lineRepository = lineRepository;
        this.movementRepository = movementRepository;
        this.stockService = stockService;
        this.lots = lots;
        this.scope = scope;
        this.productService = productService;
        this.warehouseService = warehouseService;
        this.partyService = partyService;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    // ------------------------------------------------------------------ sorgular

    public PageResponse<DespatchSummaryDto> search(DespatchDirection direction, DespatchStatus status, Long partyId,
                                                   int page, int size) {
        var directions = direction == null ? EnumSet.allOf(DespatchDirection.class) : EnumSet.of(direction);
        var statuses = status == null ? EnumSet.allOf(DespatchStatus.class) : EnumSet.of(status);
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Order.desc("despatchDate"), Sort.Order.desc("id")));
        Set<Long> visible = scope.visibleWarehouses();
        var result = repository.search(directions, statuses, partyId == null ? 0L : partyId, visible == null,
                visible == null ? Set.of() : visible, pageable);

        Map<Long, Party> parties = partyService.findByIds(result.getContent().stream().map(Despatch::getPartyId).toList());
        Map<Long, String> warehouses = warehouseService.list().stream()
                .collect(Collectors.toMap(w -> w.id(), w -> w.code()));
        return PageResponse.of(result, d -> {
            Party p = parties.get(d.getPartyId());
            return new DespatchSummaryDto(d.getId(), d.getDespatchNo(), d.getDirection(), d.getStatus(),
                    d.getDespatchDate(), d.getPartyId(), p == null ? null : p.getCode(),
                    p == null ? null : p.displayName(), d.getWarehouseId(), warehouses.get(d.getWarehouseId()),
                    d.getLines().size());
        });
    }

    public DespatchDetailDto get(Long id) {
        return toDetail(find(id));
    }

    // ------------------------------------------------------------------ komutlar

    @Transactional
    public DespatchDetailDto create(DespatchRequest req) {
        checkDirectionRole(req.direction());
        Long userId = currentUser.currentUserId();
        String number = resolveNumber(req, null);
        Despatch d = new Despatch(req.direction(), number, userId);
        applyRequest(d, req);
        d = repository.save(d);
        log.info("İrsaliye taslağı: id={} yön={} no={}", d.getId(), d.getDirection(), d.getDespatchNo());
        return toDetail(d);
    }

    @Transactional
    public DespatchDetailDto update(Long id, DespatchRequest req) {
        Despatch d = find(id);
        if (d.getStatus() != DespatchStatus.DRAFT) {
            throw new BusinessException("Yalnızca taslak irsaliye düzenlenebilir (durum: " + d.getStatus() + ")");
        }
        if (req.version() == null) {
            throw ValidationFailedException.of("version", "Güncellemede kayıt sürümü (version) zorunludur");
        }
        if (!d.getVersion().equals(req.version())) {
            throw new BusinessException(ErrorCode.CONCURRENT_UPDATE,
                    "Kayıt siz düzenlerken başka biri tarafından değiştirildi. Lütfen sayfayı yenileyin.");
        }
        if (req.direction() != d.getDirection()) {
            throw ValidationFailedException.of("direction", "İrsaliye yönü değiştirilemez");
        }
        checkDirectionRole(d.getDirection());
        d.setDespatchNo(resolveNumber(req, d));
        // Satır no tekilliği (despatch_id, line_no) için eski satırlar önce silinir
        d.replaceLines(List.of());
        repository.saveAndFlush(d);
        applyRequest(d, req);
        d.touch(currentUser.currentUserId());
        return toDetail(repository.saveAndFlush(d));
    }

    /** Onay: stok hareketlerini üretir. Satış irsaliyesine kalıcı numara burada verilir. */
    @Transactional
    public DespatchDetailDto approve(Long id) {
        Despatch d = find(id);
        if (d.getStatus() != DespatchStatus.DRAFT) {
            throw new BusinessException("Yalnızca taslak irsaliye onaylanabilir (durum: " + d.getStatus() + ")");
        }
        boolean outgoing = d.getDirection() == DespatchDirection.OUT;
        Party party = partyService.requireForDocument(d.getPartyId(), outgoing);
        Warehouse warehouse = warehouseService.requireActive(d.getWarehouseId());

        Map<Long, Product> products = new HashMap<>();
        Map<Long, BigDecimal> outTotals = new LinkedHashMap<>();
        for (DespatchLine line : d.getLines()) {
            Product p = products.computeIfAbsent(line.getProductId(), productService::requireActive);
            if (p.movesStock() && outgoing) {
                outTotals.merge(p.getId(), line.getQuantity(), BigDecimal::add);
            }
        }
        if (!outTotals.isEmpty()) {
            stockService.ensureAvailable(outTotals, warehouse.getId());
        }
        if (outgoing && d.getDespatchNo().startsWith(DRAFT_PREFIX)) {
            d.setDespatchNo(String.format("IRS%d%09d", d.getDespatchDate().getYear(), repository.nextOutNumber()));
        }

        Long userId = currentUser.currentUserId();
        String desc = (outgoing ? "Satış irsaliyesi " : "Alış irsaliyesi ") + d.getDespatchNo() + " · " + party.getCode();
        int moved = 0;
        for (DespatchLine line : d.getLines()) {
            if (products.get(line.getProductId()).movesStock()) {
                Product p = products.get(line.getProductId());
                List<LotService.Share> shares = outgoing
                        ? lots.allocate(p, warehouse.getId(), line.getQuantity(), LotService.today(), line.getLotId(), line.getLotReason())
                        : List.of(lots.receive(p, line.getQuantity(), line.getLotNo(), line.getExpiryDate(), d.getDespatchDate()));
                for (LotService.Share s : shares) {
                    movementRepository.save(StockMovement.fromDespatch(line.getProductId(), warehouse.getId(),
                            d.getDespatchDate(), outgoing, s.quantity(), line.getId(), desc, userId)
                            .withLot(s.lotId(), s.reason()));
                    moved++;
                }
            }
        }
        d.changeStatus(DespatchStatus.APPROVED, userId);
        audit.record("DESPATCH", id, "APPROVE", Map.of("status", "DRAFT"),
                Map.of("status", "APPROVED", "despatchNo", d.getDespatchNo(), "movements", moved), userId);
        log.info("İrsaliye onaylandı: {} {} cari={} depo={} hareket={}", d.getDirection(), d.getDespatchNo(),
                party.getCode(), warehouse.getCode(), moved);
        return toDetail(d);
    }

    /** İptal: taslak doğrudan, onaylı irsaliye stok ters kaydıyla iptal edilir. */
    @Transactional
    public DespatchDetailDto cancel(Long id) {
        Despatch d = find(id);
        Long userId = currentUser.currentUserId();
        switch (d.getStatus()) {
            case CANCELLED -> throw new BusinessException("İrsaliye zaten iptal edilmiş");
            case INVOICED -> throw new BusinessException("Faturaya aktarılmış irsaliye iptal edilemez; önce fatura iptal edilmeli");
            case DRAFT -> d.changeStatus(DespatchStatus.CANCELLED, userId);
            case APPROVED -> {
                // Kısmen faturalanmış irsaliye iptal edilirse faturalanan mal da stoğa geri döner
                // (faturanın irsaliyeli satırları stok hareketi üretmez): önce fatura iptal edilmeli.
                if (d.getLines().stream().anyMatch(l -> l.getInvoicedQuantity().signum() > 0)) {
                    throw new BusinessException("Kısmen faturalanmış irsaliye iptal edilemez; önce ilgili fatura iptal edilmeli: "
                            + d.getDespatchNo());
                }
                Set<Long> lineIds = d.getLines().stream().map(DespatchLine::getId).collect(Collectors.toSet());
                List<StockMovement> originals = movementRepository.findByDespatchLineIdInAndReversalOfIdIsNull(lineIds)
                        .stream().filter(m -> m.getMovementType() != MovementType.REVERSAL).toList();
                if (d.getDirection() == DespatchDirection.IN) {
                    // Alış irsaliyesinin iptali stoktan düşer: yeterli stok kalmış olmalı
                    Map<Long, BigDecimal> out = new LinkedHashMap<>();
                    originals.forEach(m -> out.merge(m.getProductId(), m.getQuantity(), BigDecimal::add));
                    stockService.ensureAvailable(out, d.getWarehouseId());
                    lots.ensureReversible(originals);
                }
                String desc = "İptal: irsaliye " + d.getDespatchNo();
                LocalDate today = LocalDate.now();
                originals.forEach(m -> movementRepository.save(m.reversal(today, desc, userId)));
                d.changeStatus(DespatchStatus.CANCELLED, userId);
            }
        }
        audit.record("DESPATCH", id, "CANCEL", null, Map.of("status", "CANCELLED", "despatchNo", d.getDespatchNo()), userId);
        log.info("İrsaliye iptal edildi: {} {}", d.getDirection(), d.getDespatchNo());
        return toDetail(d);
    }

    // ------------------------------------------------------------------ fatura entegrasyonu (FKS-11, STK-06)

    /**
     * Faturaya aktarılacak irsaliye satırları. Yalnızca onaylı satış irsaliyeleri, aynı cariye ait olmalı;
     * tamamen faturalanmış satırlar atlanır.
     */
    public List<DespatchLineForInvoice> linesForInvoicing(java.util.Collection<Long> despatchIds) {
        if (despatchIds == null || despatchIds.isEmpty()) {
            throw ValidationFailedException.of("despatchIds", "En az bir irsaliye seçilmelidir");
        }
        List<Despatch> despatches = repository.findAllById(despatchIds);
        if (despatches.size() != new java.util.HashSet<>(despatchIds).size()) {
            throw new NotFoundException("İrsaliye", despatchIds);
        }
        Long partyId = despatches.get(0).getPartyId();
        List<DespatchLineForInvoice> result = new java.util.ArrayList<>();
        for (Despatch d : despatches) {
            if (d.getDirection() != DespatchDirection.OUT || d.getStatus() != DespatchStatus.APPROVED) {
                throw new BusinessException("Yalnızca onaylı ve faturalanmamış satış irsaliyeleri faturaya aktarılabilir: "
                        + d.getDespatchNo() + " (" + d.getStatus() + ")");
            }
            if (!d.getPartyId().equals(partyId)) {
                throw new BusinessException("Seçilen irsaliyeler aynı cariye ait olmalıdır");
            }
            for (DespatchLine l : d.getLines()) {
                if (l.remainingQuantity().signum() > 0) {
                    result.add(new DespatchLineForInvoice(d.getId(), d.getDespatchNo(), d.getDespatchDate(),
                            d.getPartyId(), d.getWarehouseId(), l.getId(), l.getProductId(), l.remainingQuantity()));
                }
            }
        }
        return result;
    }

    /** Fatura onayında (+) / iptalinde (-) irsaliye satırlarının faturalanan miktarını günceller. */
    @Transactional
    public void applyInvoiced(Map<Long, BigDecimal> deltaByDespatchLine) {
        if (deltaByDespatchLine.isEmpty()) {
            return;
        }
        Long userId = currentUser.currentUserId();
        Set<Despatch> touched = new java.util.HashSet<>();
        for (DespatchLine line : lineRepository.findWithDespatch(deltaByDespatchLine.keySet())) {
            Despatch d = line.getDespatch();
            if (deltaByDespatchLine.get(line.getId()).signum() > 0 && d.getStatus() != DespatchStatus.APPROVED
                    && d.getStatus() != DespatchStatus.INVOICED) {
                // Taslak fatura hazırlandıktan sonra irsaliye iptal edildiyse fatura onayında yakalanır
                throw new BusinessException("İrsaliye " + d.getDespatchNo() + " " + d.getStatus()
                        + " durumunda; faturaya aktarılamaz");
            }
            try {
                line.addInvoiced(deltaByDespatchLine.get(line.getId()));
            } catch (IllegalStateException e) {
                throw new BusinessException("İrsaliye " + line.getDespatch().getDespatchNo() + " satır "
                        + line.getLineNo() + ": faturalanan miktar irsaliye miktarını aşıyor");
            }
            touched.add(line.getDespatch());
        }
        // touch: irsaliye satırı değişse de başlığın sürümü (version) artsın. Böylece aynı anda yapılan
        // irsaliye iptali ile fatura onayından ikincisi iyimser kilit hatası (409) alır.
        touched.forEach(d -> {
            d.refreshInvoicedStatus(userId);
            d.touch(userId);
        });
    }

    // ------------------------------------------------------------------ yardımcılar

    private Despatch find(Long id) {
        Despatch d = repository.findById(id).orElseThrow(() -> new NotFoundException("İrsaliye", id));
        scope.require(d.getWarehouseId());
        return d;
    }

    /** SATIS yalnızca satış (OUT) irsaliyesi hazırlayabilir. */
    private void checkDirectionRole(DespatchDirection direction) {
        if (direction == DespatchDirection.IN && !currentUser.hasRole(Roles.DEPO)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Alış irsaliyesini yalnızca depo rolü girebilir");
        }
    }

    private String resolveNumber(DespatchRequest req, Despatch existing) {
        if (req.direction() == DespatchDirection.OUT) {
            return existing != null ? existing.getDespatchNo() : DRAFT_PREFIX + UUID.randomUUID().toString().substring(0, 8);
        }
        String no = req.despatchNo() == null ? "" : req.despatchNo().trim();
        if (no.isEmpty()) {
            throw ValidationFailedException.of("despatchNo", "Alış irsaliyesinde tedarikçinin irsaliye numarası zorunludur");
        }
        boolean taken = existing == null
                ? repository.existsByDirectionAndPartyIdAndDespatchNo(DespatchDirection.IN, req.partyId(), no)
                : repository.existsByDirectionAndPartyIdAndDespatchNoAndIdNot(DespatchDirection.IN, req.partyId(), no, existing.getId());
        if (taken) {
            throw new BusinessException(ErrorCode.CONFLICT, "Bu tedarikçiden aynı numaralı irsaliye zaten kayıtlı: " + no);
        }
        return no;
    }

    private void applyRequest(Despatch d, DespatchRequest req) {
        boolean outgoing = req.direction() == DespatchDirection.OUT;
        Party party = partyService.requireForDocument(req.partyId(), outgoing);
        warehouseService.requireActive(req.warehouseId());
        if (req.shippingAddressId() != null
                && party.getAddresses().stream().noneMatch(a -> a.getId().equals(req.shippingAddressId()))) {
            throw ValidationFailedException.of("shippingAddressId", "Sevk adresi seçilen cariye ait değil");
        }
        List<DespatchLine> lines = req.lines().stream().map(l -> {
            Product p = productService.requireActive(l.productId());
            DespatchLine line = new DespatchLine(p.getId(), l.quantity(), p.getUnit().getId());
            if (!p.tracksExpiry()) {
                return line;
            }
            return outgoing ? line.withChosenLot(l.lotId(), l.lotReason()) : line.withIncomingLot(l.lotNo(), l.expiryDate());
        }).toList();
        d.applyHeader(party.getId(), req.warehouseId(), req.despatchDate(), req.shippingAddressId(),
                req.purpose() == null || !outgoing ? DespatchPurpose.SALE : req.purpose(),
                req.description() == null || req.description().isBlank() ? null : req.description().trim());
        d.replaceLines(lines);
    }

    private DespatchDetailDto toDetail(Despatch d) {
        Party party = partyService.findByIds(List.of(d.getPartyId())).get(d.getPartyId());
        Warehouse w = warehouseService.find(d.getWarehouseId());
        List<DespatchDetailDto.Line> lines = d.getLines().stream().map(l -> {
            Product p = productService.find(l.getProductId());
            var chosen = l.getLotId() == null ? null : lots.find(l.getLotId());
            return new DespatchDetailDto.Line(l.getId(), l.getLineNo(), p.getId(), p.getCode(), p.getName(),
                    p.getUnit().getCode(), l.getQuantity(), l.getInvoicedQuantity(), p.movesStock(), p.getExpiryKind(),
                    chosen == null ? l.getLotNo() : chosen.getLotNo(),
                    chosen == null ? l.getExpiryDate() : chosen.getExpiryDate(), l.getLotId(), l.getLotReason());
        }).toList();
        return new DespatchDetailDto(d.getId(), d.getDespatchNo(), d.getDirection(), d.getStatus(), d.getDespatchDate(),
                d.getPartyId(), party == null ? null : party.getCode(), party == null ? null : party.displayName(),
                w.getId(), w.getCode(), w.getName(), d.getShippingAddressId(), d.getPurpose(), d.getDescription(), d.getVersion(),
                lines, d.getCreatedAt());
    }
}
