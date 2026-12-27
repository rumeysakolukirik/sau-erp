package com.sau.erp.stock.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.idempotency.IdempotencyService;
import com.sau.erp.common.security.Roles;
import com.sau.erp.stock.dto.BelowMinDto;
import com.sau.erp.stock.dto.ManualMovementRequest;
import com.sau.erp.stock.dto.StockBalanceDto;
import com.sau.erp.stock.dto.StockMovementDto;
import com.sau.erp.stock.dto.TransferRequest;
import com.sau.erp.stock.dto.TransferResultDto;
import com.sau.erp.stock.service.StockService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/stock")
@Tag(name = "Stok - Hareketler", description = "Anlık stok, hareket geçmişi, elle hareket, transfer")
public class StockController {

    private final StockService service;

    public StockController(StockService service) {
        this.service = service;
    }

    @GetMapping("/balances")
    @PreAuthorize(Roles.STOCK_READERS)
    @Operation(summary = "Ürün + depo bazında anlık stok (STK-07)")
    public ApiResponse<List<StockBalanceDto>> balances(@RequestParam(required = false) Long warehouseId,
                                                       @RequestParam(required = false) Long productId) {
        return ApiResponse.ok(service.balances(warehouseId, productId));
    }

    @GetMapping("/below-minimum")
    @PreAuthorize(Roles.ANY_APP_ROLE)
    @Operation(summary = "Minimum stok altındaki ürünler")
    public ApiResponse<List<BelowMinDto>> belowMinimum() {
        return ApiResponse.ok(service.belowMinimum());
    }

    @GetMapping("/movements")
    @PreAuthorize(Roles.STOCK_READERS)
    @Operation(summary = "Stok hareket geçmişi (ürün veya depo bazında, STK-09)")
    public ApiResponse<PageResponse<StockMovementDto>> movements(
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.ok(service.movements(productId, warehouseId, page, size));
    }

    @PostMapping("/movements")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('DEPO')")
    @Operation(summary = "Elle stok hareketi: açılış veya sayım farkı",
            description = "Idempotency-Key aynıysa yeni hareket yazılmaz, ilk hareket döner; istek farklıysa 409")
    public ApiResponse<StockMovementDto> addManual(
            @RequestHeader(name = IdempotencyService.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody ManualMovementRequest request) {
        return ApiResponse.ok(service.addManual(idempotencyKey, request));
    }

    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('DEPO')")
    @Operation(summary = "Depolar arası transfer")
    public ApiResponse<TransferResultDto> transfer(@Valid @RequestBody TransferRequest request) {
        return ApiResponse.ok(service.transfer(request));
    }
}
