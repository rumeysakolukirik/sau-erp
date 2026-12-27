package com.sau.erp.trace;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.ratelimit.RateLimitGroup;
import com.sau.erp.common.ratelimit.RateLimited;
import com.sau.erp.common.security.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/** "Neden bu rakam?": her uç nokta, rakamın göründüğü ekranla aynı rollere açıktır. */
@RateLimited(RateLimitGroup.REPORT)
@RestController
@RequestMapping("/api/v1/trace")
@Tag(name = "Neden bu rakam?")
public class TraceController {

    private static final String FINANCE = "hasAnyRole('MUHASEBE','YONETICI')";

    private final TraceService service;

    public TraceController(TraceService service) {
        this.service = service;
    }

    @GetMapping("/parties/{id}/balance")
    @PreAuthorize("hasAnyRole('MUHASEBE','YONETICI','SATIS')")
    @Operation(summary = "Cari bakiyeyi oluşturan hareketler, belgeleri ve onaylayanları (IZ-01)")
    public ApiResponse<TraceDto> partyBalance(@PathVariable Long id) {
        return ApiResponse.ok(service.partyBalance(id));
    }

    @GetMapping("/products/{id}/stock")
    @PreAuthorize(Roles.STOCK_READERS)
    @Operation(summary = "Stok miktarını oluşturan hareketler; depo verilmezse görülebilen bütün depolar (IZ-01)")
    public ApiResponse<TraceDto> stock(@PathVariable Long id, @RequestParam(required = false) Long warehouseId) {
        return ApiResponse.ok(service.stock(id, warehouseId));
    }

    @GetMapping("/products/{id}/cost")
    @PreAuthorize(FINANCE)
    @Operation(summary = "Ortalama maliyetin adım adım oluşması (IZ-01, MAL-01)")
    public ApiResponse<TraceDto> cost(@PathVariable Long id) {
        return ApiResponse.ok(service.cost(id));
    }

    @GetMapping("/margins/{groupBy}/{id}")
    @PreAuthorize(FINANCE)
    @Operation(summary = "Kârı oluşturan satış satırları: groupBy = invoice | product | party (IZ-01, MAL-02)")
    public ApiResponse<TraceDto> margin(@PathVariable String groupBy, @PathVariable Long id,
                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(service.margin(groupBy, id, from, to));
    }
}
