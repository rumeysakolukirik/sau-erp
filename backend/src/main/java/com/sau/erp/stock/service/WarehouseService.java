package com.sau.erp.stock.service;

import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.stock.domain.Region;
import com.sau.erp.stock.domain.Warehouse;
import com.sau.erp.stock.domain.WarehouseKind;
import com.sau.erp.stock.dto.WarehouseDto;
import com.sau.erp.stock.dto.WarehouseRequest;
import com.sau.erp.stock.repository.RegionRepository;
import com.sau.erp.stock.repository.WarehouseRepository;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class WarehouseService {

    private static final Logger log = LogManager.getLogger(WarehouseService.class);

    private final WarehouseRepository repository;

    private final RegionRepository regions;
    private final BranchScope scope;

    public WarehouseService(WarehouseRepository repository, RegionRepository regions, BranchScope scope) {
        this.repository = repository;
        this.regions = regions;
        this.scope = scope;
    }

    public List<WarehouseDto> list() {
        Map<Long, Region> byId = regions.findAll().stream().collect(Collectors.toMap(Region::getId, r -> r));
        return scope.filter(repository.findAllByOrderByCodeAsc(), Warehouse::getId).stream()
                .map(w -> WarehouseDto.from(w, byId.get(w.getRegionId()))).toList();
    }

    public Warehouse find(Long id) {
        return repository.findById(id).orElseThrow(() -> new NotFoundException("Depo", id));
    }

    /** Hareket girilecek depo aktif ve kullanıcının yetki alanında olmalıdır. */
    public Warehouse requireActive(Long id) {
        Warehouse w = find(id);
        if (!w.isActive()) {
            throw new BusinessException("Pasif depoya hareket girilemez: " + w.getCode());
        }
        scope.require(id);
        return w;
    }

    private void place(Warehouse w, WarehouseRequest req) {
        WarehouseKind kind = req.kind() == null ? w.getKind() : req.kind();
        Long regionId = req.regionId() == null && req.kind() == null ? w.getRegionId() : req.regionId();
        if (kind == WarehouseKind.BRANCH && (regionId == null || !regions.existsById(regionId))) {
            throw ValidationFailedException.of("regionId", "Şube için bölge seçilmelidir");
        }
        w.place(kind, regionId);
    }

    private WarehouseDto dto(Warehouse w) {
        return WarehouseDto.from(w, w.getRegionId() == null ? null : regions.findById(w.getRegionId()).orElse(null));
    }

    @Transactional
    public WarehouseDto create(WarehouseRequest req) {
        scope.requireCentral();
        String code = req.code().trim();
        if (repository.existsByCode(code)) {
            throw new BusinessException(ErrorCode.CONFLICT, "Bu kodla bir depo zaten var: " + code);
        }
        Warehouse w = new Warehouse(code, req.name().trim(), trim(req.address()));
        place(w, req);
        repository.save(w);
        log.info("Depo oluşturuldu: {}", code);
        return dto(w);
    }

    @Transactional
    public WarehouseDto update(Long id, WarehouseRequest req) {
        scope.requireCentral();
        Warehouse w = find(id);
        String code = req.code().trim();
        if (repository.existsByCodeAndIdNot(code, id)) {
            throw new BusinessException(ErrorCode.CONFLICT, "Bu kodla bir depo zaten var: " + code);
        }
        w.update(code, req.name().trim(), trim(req.address()));
        place(w, req);
        return dto(w);
    }

    @Transactional
    public WarehouseDto setActive(Long id, boolean active) {
        scope.requireCentral();
        Warehouse w = find(id);
        w.setActive(active);
        log.info("Depo {}: {}", active ? "aktifleştirildi" : "pasife alındı", w.getCode());
        return dto(w);
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
