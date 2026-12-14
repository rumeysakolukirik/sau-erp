package com.sau.erp.stock.service;

import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.stock.domain.Warehouse;
import com.sau.erp.stock.dto.WarehouseDto;
import com.sau.erp.stock.dto.WarehouseRequest;
import com.sau.erp.stock.repository.WarehouseRepository;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class WarehouseService {

    private static final Logger log = LogManager.getLogger(WarehouseService.class);

    private final WarehouseRepository repository;

    public WarehouseService(WarehouseRepository repository) {
        this.repository = repository;
    }

    public List<WarehouseDto> list() {
        return repository.findAllByOrderByCodeAsc().stream().map(WarehouseDto::from).toList();
    }

    public Warehouse find(Long id) {
        return repository.findById(id).orElseThrow(() -> new NotFoundException("Depo", id));
    }

    /** Hareket girilecek depo aktif olmalıdır. */
    public Warehouse requireActive(Long id) {
        Warehouse w = find(id);
        if (!w.isActive()) {
            throw new BusinessException("Pasif depoya hareket girilemez: " + w.getCode());
        }
        return w;
    }

    @Transactional
    public WarehouseDto create(WarehouseRequest req) {
        String code = req.code().trim();
        if (repository.existsByCode(code)) {
            throw new BusinessException(ErrorCode.CONFLICT, "Bu kodla bir depo zaten var: " + code);
        }
        Warehouse w = repository.save(new Warehouse(code, req.name().trim(), trim(req.address())));
        log.info("Depo oluşturuldu: {}", code);
        return WarehouseDto.from(w);
    }

    @Transactional
    public WarehouseDto update(Long id, WarehouseRequest req) {
        Warehouse w = find(id);
        String code = req.code().trim();
        if (repository.existsByCodeAndIdNot(code, id)) {
            throw new BusinessException(ErrorCode.CONFLICT, "Bu kodla bir depo zaten var: " + code);
        }
        w.update(code, req.name().trim(), trim(req.address()));
        return WarehouseDto.from(w);
    }

    @Transactional
    public WarehouseDto setActive(Long id, boolean active) {
        Warehouse w = find(id);
        w.setActive(active);
        log.info("Depo {}: {}", active ? "aktifleştirildi" : "pasife alındı", w.getCode());
        return WarehouseDto.from(w);
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
