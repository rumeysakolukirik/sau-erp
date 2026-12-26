package com.sau.erp.stock.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.security.Roles;
import com.sau.erp.stock.domain.Region;
import com.sau.erp.stock.repository.RegionRepository;
import com.sau.erp.stock.service.UserScopeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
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

/** Bölgeler ve kullanıcıların yetki alanı (SUB-01). */
@RestController
@RequestMapping("/api/v1/regions")
@Tag(name = "Stok - Bölgeler")
public class RegionController {

    public record RegionDto(Long id, String code, String name) {
    }

    public record RegionRequest(@NotBlank @Size(max = 20) String code, @NotBlank @Size(max = 100) String name) {
    }

    /** İkisi de boşsa kullanıcı merkez çalışanı sayılır. */
    public record ScopeRequest(Long regionId, Long warehouseId) {
    }

    private final RegionRepository repository;
    private final UserScopeService scopes;

    public RegionController(RegionRepository repository, UserScopeService scopes) {
        this.repository = repository;
        this.scopes = scopes;
    }

    @GetMapping
    @PreAuthorize(Roles.STOCK_READERS)
    public ApiResponse<List<RegionDto>> list() {
        return ApiResponse.ok(repository.findAllByOrderByCodeAsc().stream()
                .map(r -> new RegionDto(r.getId(), r.getCode(), r.getName())).toList());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('YONETICI')")
    @Operation(summary = "Bölge ekle")
    public ApiResponse<RegionDto> create(@Valid @RequestBody RegionRequest request) {
        String code = request.code().trim();
        if (repository.existsByCode(code)) {
            throw new BusinessException(ErrorCode.CONFLICT, "Bu kodla bir bölge zaten var: " + code);
        }
        Region r = repository.save(new Region(code, request.name().trim()));
        return ApiResponse.ok(new RegionDto(r.getId(), r.getCode(), r.getName()));
    }

    @GetMapping("/users")
    @PreAuthorize("hasRole('YONETICI')")
    @Operation(summary = "Bölge müdürü ve depo çalışanlarının yetki alanları")
    public ApiResponse<List<UserScopeService.UserScope>> users() {
        return ApiResponse.ok(scopes.list());
    }

    @PutMapping("/users/{userId}")
    @PreAuthorize("hasRole('YONETICI')")
    @Operation(summary = "Bölge müdürüne bölge, şube çalışanına şube ata")
    public ApiResponse<Void> assign(@PathVariable Long userId, @RequestBody ScopeRequest request) {
        scopes.assign(userId, request.regionId(), request.warehouseId());
        return ApiResponse.ok(null);
    }
}
