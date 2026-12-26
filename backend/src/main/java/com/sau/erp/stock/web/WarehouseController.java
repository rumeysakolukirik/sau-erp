package com.sau.erp.stock.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.security.Roles;
import com.sau.erp.stock.dto.WarehouseDto;
import com.sau.erp.stock.dto.WarehouseRequest;
import com.sau.erp.stock.service.WarehouseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/warehouses")
@Tag(name = "Stok - Depolar")
public class WarehouseController {

    static final String STOCK_ADMIN = "hasAnyRole('DEPO','YONETICI')";

    private final WarehouseService service;

    public WarehouseController(WarehouseService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(Roles.STOCK_READERS)
    @Operation(summary = "Depoları listele")
    public ApiResponse<List<WarehouseDto>> list() {
        return ApiResponse.ok(service.list());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(STOCK_ADMIN)
    @Operation(summary = "Depo oluştur")
    public ApiResponse<WarehouseDto> create(@Valid @RequestBody WarehouseRequest request) {
        return ApiResponse.ok(service.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize(STOCK_ADMIN)
    @Operation(summary = "Depo güncelle")
    public ApiResponse<WarehouseDto> update(@PathVariable Long id, @Valid @RequestBody WarehouseRequest request) {
        return ApiResponse.ok(service.update(id, request));
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize(STOCK_ADMIN)
    public ApiResponse<WarehouseDto> deactivate(@PathVariable Long id) {
        return ApiResponse.ok(service.setActive(id, false));
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize(STOCK_ADMIN)
    public ApiResponse<WarehouseDto> activate(@PathVariable Long id) {
        return ApiResponse.ok(service.setActive(id, true));
    }
}
