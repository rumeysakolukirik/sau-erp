package com.sau.erp.cost;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.ratelimit.RateLimitGroup;
import com.sau.erp.common.ratelimit.RateLimited;
import com.sau.erp.common.security.Roles;
import com.sau.erp.cost.CostDtos.CostCheckDto;
import com.sau.erp.cost.CostDtos.MarginRow;
import com.sau.erp.cost.CostDtos.ProductCostDto;
import com.sau.erp.user.service.CurrentUserService;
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
import java.util.List;

/** Maliyet ve kârlılık. Tutarları yalnızca MUHASEBE ve YONETICI görür. */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Maliyet ve kârlılık")
public class CostController {

    private static final String FINANCE = "hasAnyRole('MUHASEBE','YONETICI')";

    private final CostService service;
    private final CurrentUserService currentUser;

    public CostController(CostService service, CurrentUserService currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping("/products/{id}/cost")
    @PreAuthorize(FINANCE)
    @Operation(summary = "Ağırlıklı ortalama maliyet ve son alış fiyatı, TL (MAL-01)")
    public ApiResponse<ProductCostDto> product(@PathVariable Long id) {
        return ApiResponse.ok(service.ofProduct(id));
    }

    @GetMapping("/invoices/{id}/cost-check")
    @PreAuthorize("hasAnyRole('MUHASEBE','YONETICI','SATIS')")
    @Operation(summary = "Maliyet altı satış uyarısı; SATIS rolüne tutar verilmez (MAL-03)")
    public ApiResponse<CostCheckDto> check(@PathVariable Long id) {
        return ApiResponse.ok(service.check(id, currentUser.hasRole(Roles.MUHASEBE) || currentUser.hasRole(Roles.YONETICI)));
    }

    @GetMapping("/reports/margins")
    @RateLimited(RateLimitGroup.REPORT)
    @PreAuthorize(FINANCE)
    @Operation(summary = "Kâr marjı: groupBy = invoice | product | party (MAL-02)")
    public ApiResponse<List<MarginRow>> margins(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                                @RequestParam(defaultValue = "product") String groupBy) {
        return ApiResponse.ok(service.margins(from, to, groupBy));
    }
}
