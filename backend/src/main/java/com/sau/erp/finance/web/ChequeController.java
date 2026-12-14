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
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.finance.domain.ChequeDirection;
import com.sau.erp.finance.domain.ChequeStatus;
import com.sau.erp.finance.dto.ChequeActionRequest;
import com.sau.erp.finance.dto.ChequeDto;
import com.sau.erp.finance.service.ChequeService;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/cheques")
@Tag(name = "Finans - Çek ve Senet")
public class ChequeController {

    private final ChequeService service;

    public ChequeController(ChequeService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(FinanceRoles.READ)
    @Operation(summary = "Portföy ve vade listesi (RAP-09)")
    public ApiResponse<PageResponse<ChequeDto>> search(
            @RequestParam(required = false) ChequeDirection direction,
            @RequestParam(required = false) ChequeStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueBefore,
            @RequestParam(required = false) Long partyId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.ok(service.search(direction, status, dueBefore, partyId, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize(FinanceRoles.READ)
    public ApiResponse<ChequeDto> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id));
    }

    @PostMapping("/{id}/deposit")
    @PreAuthorize(FinanceRoles.WRITE)
    @Operation(summary = "Tahsile bankaya ver")
    public ApiResponse<ChequeDto> deposit(@PathVariable Long id, @Valid @RequestBody ChequeActionRequest request) {
        return ApiResponse.ok(service.deposit(id, request));
    }

    @PostMapping("/{id}/collect")
    @PreAuthorize(FinanceRoles.WRITE)
    @Operation(summary = "Tahsil edildi (kasa/banka girişi)")
    public ApiResponse<ChequeDto> collect(@PathVariable Long id, @Valid @RequestBody(required = false) ChequeActionRequest request) {
        return ApiResponse.ok(service.collect(id, request));
    }

    @PostMapping("/{id}/bounce")
    @PreAuthorize(FinanceRoles.WRITE)
    @Operation(summary = "Karşılıksız: cari yeniden borçlanır")
    public ApiResponse<ChequeDto> bounce(@PathVariable Long id, @Valid @RequestBody(required = false) ChequeActionRequest request) {
        return ApiResponse.ok(service.bounce(id, request));
    }

    @PostMapping("/{id}/return")
    @PreAuthorize(FinanceRoles.WRITE)
    @Operation(summary = "Karşılıksız çeki müşteriye iade et")
    public ApiResponse<ChequeDto> returnToParty(@PathVariable Long id, @Valid @RequestBody(required = false) ChequeActionRequest request) {
        return ApiResponse.ok(service.returnToParty(id, request));
    }

    @PostMapping("/{id}/pay")
    @PreAuthorize(FinanceRoles.WRITE)
    @Operation(summary = "Kendi çekimizi/senedimizi öde (hesaptan çıkış)")
    public ApiResponse<ChequeDto> pay(@PathVariable Long id, @Valid @RequestBody(required = false) ChequeActionRequest request) {
        return ApiResponse.ok(service.pay(id, request));
    }
}
