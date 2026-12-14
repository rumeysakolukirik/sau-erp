package com.sau.erp.stock.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.security.Roles;
import com.sau.erp.stock.domain.DespatchDirection;
import com.sau.erp.stock.domain.DespatchStatus;
import com.sau.erp.stock.dto.DespatchDetailDto;
import com.sau.erp.stock.dto.DespatchRequest;
import com.sau.erp.stock.dto.DespatchSummaryDto;
import com.sau.erp.stock.service.DespatchService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/despatches")
@Tag(name = "Stok - İrsaliyeler", description = "Satış (OUT) ve alış (IN) irsaliyeleri")
public class DespatchController {

    private static final String EDITORS = "hasAnyRole('DEPO','SATIS')";

    private final DespatchService service;

    public DespatchController(DespatchService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(Roles.ANY_APP_ROLE)
    @Operation(summary = "İrsaliye listesi (sayfalı)")
    public ApiResponse<PageResponse<DespatchSummaryDto>> search(
            @RequestParam(required = false) DespatchDirection direction,
            @RequestParam(required = false) DespatchStatus status,
            @RequestParam(required = false) Long partyId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.search(direction, status, partyId, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize(Roles.ANY_APP_ROLE)
    public ApiResponse<DespatchDetailDto> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(EDITORS)
    @Operation(summary = "İrsaliye taslağı oluştur (SATIS yalnızca OUT)")
    public ApiResponse<DespatchDetailDto> create(@Valid @RequestBody DespatchRequest request) {
        return ApiResponse.ok(service.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize(EDITORS)
    @Operation(summary = "Taslak irsaliyeyi güncelle (version zorunlu)")
    public ApiResponse<DespatchDetailDto> update(@PathVariable Long id, @Valid @RequestBody DespatchRequest request) {
        return ApiResponse.ok(service.update(id, request));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('DEPO')")
    @Operation(summary = "Onayla: stok hareketlerini üretir, satış irsaliyesine numara verir")
    public ApiResponse<DespatchDetailDto> approve(@PathVariable Long id) {
        return ApiResponse.ok(service.approve(id));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasRole('DEPO')")
    @Operation(summary = "İptal: onaylıysa stok hareketleri ters kayıtla geri alınır")
    public ApiResponse<DespatchDetailDto> cancel(@PathVariable Long id) {
        return ApiResponse.ok(service.cancel(id));
    }
}
