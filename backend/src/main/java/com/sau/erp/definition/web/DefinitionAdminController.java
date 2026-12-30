package com.sau.erp.definition.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.definition.dto.DefinitionUsageDto;
import com.sau.erp.definition.dto.UnitDto;
import com.sau.erp.definition.dto.UnitRequest;
import com.sau.erp.definition.dto.VatRateDto;
import com.sau.erp.definition.dto.VatRateRequest;
import com.sau.erp.definition.service.DefinitionAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Birim ve KDV oranı değişiklikleri; okuma uçları {@link DefinitionController}'dadır. */
@RestController
@RequestMapping("/api/v1/definitions")
@PreAuthorize("hasRole('YONETICI')")
@Tag(name = "Tanımlar")
public class DefinitionAdminController {

    private final DefinitionAdminService service;

    public DefinitionAdminController(DefinitionAdminService service) {
        this.service = service;
    }

    @GetMapping("/units/{id}/usage")
    @Operation(summary = "Birim nerede kullanılıyor")
    public ApiResponse<DefinitionUsageDto> unitUsage(@PathVariable Long id) {
        return ApiResponse.ok(service.unitUsage(id));
    }

    @PostMapping("/units")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Birim ekle")
    public ApiResponse<UnitDto> createUnit(@Valid @RequestBody UnitRequest request) {
        return ApiResponse.ok(service.createUnit(request));
    }

    @PutMapping("/units/{id}")
    @Operation(summary = "Birim güncelle")
    public ApiResponse<UnitDto> updateUnit(@PathVariable Long id, @Valid @RequestBody UnitRequest request) {
        return ApiResponse.ok(service.updateUnit(id, request));
    }

    @PostMapping("/units/{id}/deactivate")
    @Operation(summary = "Birimi pasife al")
    public ApiResponse<UnitDto> deactivateUnit(@PathVariable Long id) {
        return ApiResponse.ok(service.setUnitActive(id, false));
    }

    @PostMapping("/units/{id}/activate")
    @Operation(summary = "Birimi aktifleştir")
    public ApiResponse<UnitDto> activateUnit(@PathVariable Long id) {
        return ApiResponse.ok(service.setUnitActive(id, true));
    }

    @DeleteMapping("/units/{id}")
    @Operation(summary = "Hiç kullanılmamış birimi sil")
    public ApiResponse<Void> deleteUnit(@PathVariable Long id) {
        service.deleteUnit(id);
        return ApiResponse.ok(null);
    }

    @GetMapping("/vat-rates/{id}/usage")
    @Operation(summary = "KDV oranı nerede kullanılıyor")
    public ApiResponse<DefinitionUsageDto> vatRateUsage(@PathVariable Long id) {
        return ApiResponse.ok(service.vatRateUsage(id));
    }

    @PostMapping("/vat-rates")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "KDV oranı ekle")
    public ApiResponse<VatRateDto> createVatRate(@Valid @RequestBody VatRateRequest request) {
        return ApiResponse.ok(service.createVatRate(request));
    }

    @PutMapping("/vat-rates/{id}")
    @Operation(summary = "KDV oranı güncelle")
    public ApiResponse<VatRateDto> updateVatRate(@PathVariable Long id, @Valid @RequestBody VatRateRequest request) {
        return ApiResponse.ok(service.updateVatRate(id, request));
    }

    @PostMapping("/vat-rates/{id}/deactivate")
    @Operation(summary = "KDV oranını pasife al")
    public ApiResponse<VatRateDto> deactivateVatRate(@PathVariable Long id) {
        return ApiResponse.ok(service.setVatRateActive(id, false));
    }

    @PostMapping("/vat-rates/{id}/activate")
    @Operation(summary = "KDV oranını aktifleştir")
    public ApiResponse<VatRateDto> activateVatRate(@PathVariable Long id) {
        return ApiResponse.ok(service.setVatRateActive(id, true));
    }

    @DeleteMapping("/vat-rates/{id}")
    @Operation(summary = "Hiç kullanılmamış KDV oranını sil")
    public ApiResponse<Void> deleteVatRate(@PathVariable Long id) {
        service.deleteVatRate(id);
        return ApiResponse.ok(null);
    }
}
