package com.sau.erp.common.parameter;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.parameter.ParameterDtos.HistoryDto;
import com.sau.erp.common.parameter.ParameterDtos.ParameterDto;
import com.sau.erp.common.parameter.ParameterDtos.UpdateRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/parameters")
@Tag(name = "Parametre Merkezi", description = "Limit, süre ve seçeneklerin yönetimi")
public class ParameterController {

    private static final String READERS = "hasAnyRole('YONETICI','MUHASEBE')";

    private final ParameterAdminService service;

    public ParameterController(ParameterAdminService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(READERS)
    @Operation(summary = "Parametreler (asOf verilirse o günkü değerlerle)")
    public ApiResponse<List<ParameterDto>> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return ApiResponse.ok(service.list(asOf));
    }

    @GetMapping("/{key}/history")
    @PreAuthorize(READERS)
    @Operation(summary = "Değişiklik geçmişi")
    public ApiResponse<List<HistoryDto>> history(@PathVariable String key) {
        return ApiResponse.ok(service.history(key));
    }

    @PutMapping("/{key}")
    @PreAuthorize("hasRole('YONETICI')")
    @Operation(summary = "Değeri değiştir (bugünden veya ileri bir tarihten itibaren)")
    public ApiResponse<ParameterDto> update(@PathVariable String key, @Valid @RequestBody UpdateRequest request) {
        return ApiResponse.ok(service.update(key, request));
    }
}
