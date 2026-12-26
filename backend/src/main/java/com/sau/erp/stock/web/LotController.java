package com.sau.erp.stock.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.security.Roles;
import com.sau.erp.stock.dto.LotStockDto;
import com.sau.erp.stock.dto.WasteRequest;
import com.sau.erp.stock.service.LotService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/stock/lots")
@Tag(name = "Stok - Partiler", description = "Parti ve son tüketim tarihi takibi")
public class LotController {

    /** TETT'si geçen partinin satılma nedeni. */
    public record AllowSaleRequest(@NotBlank @Size(max = 500) String note) {
    }

    private final LotService service;

    public LotController(LotService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(Roles.STOCK_READERS)
    @Operation(summary = "Stoktaki partiler, tarihi en yakın olan önce (status: OK, NEAR, SEPARATED, ALLOWED, EXPIRED)")
    public ApiResponse<List<LotStockDto>> list(@RequestParam(required = false) Long productId,
                                               @RequestParam(required = false) Long warehouseId,
                                               @RequestParam(required = false) String status) {
        return ApiResponse.ok(service.list(productId, warehouseId, status));
    }

    @PostMapping("/waste")
    @PreAuthorize("hasRole('DEPO')")
    @Operation(summary = "İmha: fire hareketi yazar (SKT-04)")
    public ApiResponse<Void> waste(@Valid @RequestBody WasteRequest request) {
        service.waste(request);
        return ApiResponse.ok(null);
    }

    @PostMapping("/{id}/allow-sale")
    @PreAuthorize("hasRole('YONETICI')")
    @Operation(summary = "TETT'si geçen partiyi satışa aç (BR-29)")
    public ApiResponse<Void> allowSale(@PathVariable Long id, @Valid @RequestBody AllowSaleRequest request) {
        service.allowSale(id, request.note());
        return ApiResponse.ok(null);
    }
}
