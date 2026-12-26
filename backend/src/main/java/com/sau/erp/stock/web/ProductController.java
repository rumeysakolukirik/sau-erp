package com.sau.erp.stock.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.ratelimit.RateLimitGroup;
import com.sau.erp.common.ratelimit.RateLimited;
import com.sau.erp.common.security.Roles;
import com.sau.erp.stock.domain.ProductType;
import com.sau.erp.stock.dto.ProductDetailDto;
import com.sau.erp.stock.dto.ProductRequest;
import com.sau.erp.stock.dto.ProductSummaryDto;
import com.sau.erp.stock.service.ProductService;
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
@RequestMapping("/api/v1/products")
@Tag(name = "Stok - Ürünler", description = "Ürün ve hizmet kartları")
public class ProductController {

    private final ProductService service;

    public ProductController(ProductService service) {
        this.service = service;
    }

    @GetMapping
    @RateLimited(RateLimitGroup.SEARCH)
    @PreAuthorize(Roles.STOCK_READERS)
    @Operation(summary = "Ürün ara / listele (sayfalı)")
    public ApiResponse<PageResponse<ProductSummaryDto>> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) ProductType type,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.search(q, type, active, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize(Roles.STOCK_READERS)
    @Operation(summary = "Ürün detayı ve depo bazında stok")
    public ApiResponse<ProductDetailDto> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WarehouseController.STOCK_ADMIN)
    @Operation(summary = "Ürün/hizmet oluştur")
    public ApiResponse<ProductDetailDto> create(@Valid @RequestBody ProductRequest request) {
        return ApiResponse.ok(service.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize(WarehouseController.STOCK_ADMIN)
    @Operation(summary = "Ürün güncelle (version zorunlu)")
    public ApiResponse<ProductDetailDto> update(@PathVariable Long id, @Valid @RequestBody ProductRequest request) {
        return ApiResponse.ok(service.update(id, request));
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize(WarehouseController.STOCK_ADMIN)
    public ApiResponse<ProductDetailDto> deactivate(@PathVariable Long id) {
        return ApiResponse.ok(service.setActive(id, false));
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize(WarehouseController.STOCK_ADMIN)
    public ApiResponse<ProductDetailDto> activate(@PathVariable Long id) {
        return ApiResponse.ok(service.setActive(id, true));
    }
}
