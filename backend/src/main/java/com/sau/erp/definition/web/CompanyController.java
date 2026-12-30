package com.sau.erp.definition.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.security.Roles;
import com.sau.erp.definition.dto.CompanyDto;
import com.sau.erp.definition.dto.CompanyRequest;
import com.sau.erp.definition.service.CompanyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/definitions/company")
@Tag(name = "Tanımlar")
public class CompanyController {

    private final CompanyService service;

    public CompanyController(CompanyService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(Roles.ANY_APP_ROLE)
    @Operation(summary = "Geçerli şirket bilgisi")
    public ApiResponse<CompanyDto> get() {
        return ApiResponse.ok(service.get());
    }

    @PutMapping
    @PreAuthorize("hasRole('YONETICI')")
    @Operation(summary = "Şirket bilgisini değiştir", description = "Yeni sürüm ekler; kesilmiş belgeler etkilenmez")
    public ApiResponse<CompanyDto> update(@Valid @RequestBody CompanyRequest request) {
        return ApiResponse.ok(service.update(request));
    }
}
