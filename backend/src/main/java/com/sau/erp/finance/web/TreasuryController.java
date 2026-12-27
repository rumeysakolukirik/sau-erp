package com.sau.erp.finance.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.idempotency.IdempotencyService;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.sau.erp.finance.dto.AccountDto;
import com.sau.erp.finance.dto.AccountRequest;
import com.sau.erp.finance.dto.AccountStatementDto;
import com.sau.erp.finance.dto.TransferRequest;
import com.sau.erp.finance.dto.TreasuryMovementRequest;
import com.sau.erp.finance.service.TreasuryService;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/treasury-accounts")
@Tag(name = "Finans - Kasa ve Banka")
public class TreasuryController {

    private final TreasuryService service;

    public TreasuryController(TreasuryService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(FinanceRoles.READ)
    @Operation(summary = "Kasa ve banka hesapları, güncel bakiyeleriyle")
    public ApiResponse<List<AccountDto>> list() {
        return ApiResponse.ok(service.list());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(FinanceRoles.WRITE)
    @Operation(summary = "Hesap oluştur (bankada IBAN doğrulanır)")
    public ApiResponse<AccountDto> create(@Valid @RequestBody AccountRequest request) {
        return ApiResponse.ok(service.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize(FinanceRoles.WRITE)
    public ApiResponse<AccountDto> update(@PathVariable Long id, @Valid @RequestBody AccountRequest request) {
        return ApiResponse.ok(service.update(id, request));
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize(FinanceRoles.WRITE)
    public ApiResponse<AccountDto> deactivate(@PathVariable Long id) {
        return ApiResponse.ok(service.setActive(id, false));
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize(FinanceRoles.WRITE)
    public ApiResponse<AccountDto> activate(@PathVariable Long id) {
        return ApiResponse.ok(service.setActive(id, true));
    }

    @GetMapping("/{id}/statement")
    @PreAuthorize(FinanceRoles.READ)
    @Operation(summary = "Hesap ekstresi (FIN-09)")
    public ApiResponse<AccountStatementDto> statement(
            @PathVariable Long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(service.statement(id, from, to));
    }

    @PostMapping("/{id}/movements")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(FinanceRoles.WRITE)
    @Operation(summary = "Masraf / gelir / açılış hareketi (FIN-08)")
    public ApiResponse<AccountStatementDto.Line> addMovement(@PathVariable Long id,
                                                             @Valid @RequestBody TreasuryMovementRequest request) {
        return ApiResponse.ok(service.addManual(id, request));
    }

    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(FinanceRoles.WRITE)
    @Operation(summary = "Virman (aynı para birimli hesaplar arası)",
            description = "Idempotency-Key aynıysa yeni virman yazılmaz, ilk virman döner; istek farklıysa 409")
    public ApiResponse<Map<String, UUID>> transfer(
            @RequestHeader(name = IdempotencyService.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        return ApiResponse.ok(Map.of("transferGroup", service.transfer(idempotencyKey, request)));
    }
}
