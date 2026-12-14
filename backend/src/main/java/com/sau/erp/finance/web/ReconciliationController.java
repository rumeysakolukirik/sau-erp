package com.sau.erp.finance.web;

import com.sau.erp.common.api.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.sau.erp.finance.dto.ReconciliationDto;
import com.sau.erp.finance.dto.ReconciliationRequest;
import com.sau.erp.finance.dto.ReconciliationResponseRequest;
import com.sau.erp.finance.service.ReconciliationService;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Cari - Mutabakat")
public class ReconciliationController {

    private final ReconciliationService service;

    public ReconciliationController(ReconciliationService service) {
        this.service = service;
    }

    @GetMapping("/parties/{partyId}/reconciliations")
    @PreAuthorize(FinanceRoles.READ)
    public ApiResponse<List<ReconciliationDto>> list(@PathVariable Long partyId) {
        return ApiResponse.ok(service.list(partyId));
    }

    @PostMapping("/parties/{partyId}/reconciliations")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(FinanceRoles.WRITE)
    @Operation(summary = "Dönem sonu bakiyesiyle mutabakat gönder (CAR-09)")
    public ApiResponse<ReconciliationDto> create(@PathVariable Long partyId,
                                                 @Valid @RequestBody ReconciliationRequest request) {
        return ApiResponse.ok(service.create(partyId, request.periodEnd()));
    }

    @PostMapping("/reconciliations/{id}/respond")
    @PreAuthorize(FinanceRoles.WRITE)
    @Operation(summary = "Karşı tarafın yanıtı: onay / itiraz")
    public ApiResponse<ReconciliationDto> respond(@PathVariable Long id,
                                                  @Valid @RequestBody ReconciliationResponseRequest request) {
        return ApiResponse.ok(service.respond(id, request));
    }
}
