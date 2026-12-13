package com.sau.erp.definition.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.security.Roles;
import com.sau.erp.definition.dto.CurrencyDto;
import com.sau.erp.definition.dto.UnitDto;
import com.sau.erp.definition.dto.VatRateDto;
import com.sau.erp.definition.service.DefinitionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/definitions")
@PreAuthorize(Roles.ANY_APP_ROLE)
@Tag(name = "Tanımlar", description = "Birim, KDV oranı ve para birimi tanımları")
public class DefinitionController {

    private final DefinitionService service;

    public DefinitionController(DefinitionService service) {
        this.service = service;
    }

    @GetMapping("/units")
    @Operation(summary = "Birimleri listele")
    public ApiResponse<List<UnitDto>> listUnits() {
        return ApiResponse.ok(service.listUnits());
    }

    @GetMapping("/units/{id}")
    @Operation(summary = "Birim detayı")
    public ApiResponse<UnitDto> getUnit(@PathVariable Long id) {
        return ApiResponse.ok(service.getUnit(id));
    }

    @GetMapping("/vat-rates")
    @Operation(summary = "KDV oranlarını listele")
    public ApiResponse<List<VatRateDto>> listVatRates(
            @RequestParam(defaultValue = "false") boolean activeOnly) {
        return ApiResponse.ok(service.listVatRates(activeOnly));
    }

    @GetMapping("/currencies")
    @Operation(summary = "Para birimlerini listele")
    public ApiResponse<List<CurrencyDto>> listCurrencies() {
        return ApiResponse.ok(service.listCurrencies());
    }
}
