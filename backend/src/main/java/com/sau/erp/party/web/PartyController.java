package com.sau.erp.party.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.idempotency.IdempotencyService;
import com.sau.erp.common.ratelimit.RateLimitGroup;
import com.sau.erp.common.ratelimit.RateLimited;
import com.sau.erp.common.security.Roles;
import com.sau.erp.party.domain.PartyRole;
import com.sau.erp.party.einvoice.TaxpayerStatusService;
import com.sau.erp.party.einvoice.TaxpayerStatusService.TaxpayerStatus;
import com.sau.erp.party.dto.EInvoiceStatusDto;
import com.sau.erp.party.dto.PartyDetailDto;
import com.sau.erp.party.dto.PartyRequest;
import com.sau.erp.party.dto.PartySummaryDto;
import com.sau.erp.party.dto.StatementDto;
import com.sau.erp.party.dto.TransactionDto;
import com.sau.erp.party.dto.TransactionRequest;
import com.sau.erp.party.service.PartyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/parties")
@Tag(name = "Cari", description = "Müşteri/tedarikçi kartları, cari hareketler, ekstre")
public class PartyController {

    private static final String EDITORS = "hasAnyRole('YONETICI','MUHASEBE','SATIS')";
    private static final String FINANCE = "hasAnyRole('YONETICI','MUHASEBE')";

    private final PartyService service;
    private final TaxpayerStatusService taxpayers;

    public PartyController(PartyService service, TaxpayerStatusService taxpayers) {
        this.service = service;
        this.taxpayers = taxpayers;
    }

    @GetMapping
    @RateLimited(RateLimitGroup.SEARCH)
    @PreAuthorize(Roles.ANY_APP_ROLE)
    @Operation(summary = "Cari ara / listele (sayfalı)")
    public ApiResponse<PageResponse<PartySummaryDto>> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) PartyRole role,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.search(q, role, active, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize(Roles.ANY_APP_ROLE)
    @Operation(summary = "Cari detayı (adresler, iletişim, bakiye ve risk)")
    public ApiResponse<PartyDetailDto> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(EDITORS)
    @Operation(summary = "Cari oluştur")
    public ApiResponse<PartyDetailDto> create(@Valid @RequestBody PartyRequest request) {
        return ApiResponse.ok(service.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize(EDITORS)
    @Operation(summary = "Cari güncelle (version zorunlu)")
    public ApiResponse<PartyDetailDto> update(@PathVariable Long id, @Valid @RequestBody PartyRequest request) {
        return ApiResponse.ok(service.update(id, request));
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize(FINANCE)
    @Operation(summary = "Cariyi pasife al (CAR-10)")
    public ApiResponse<PartyDetailDto> deactivate(@PathVariable Long id) {
        return ApiResponse.ok(service.setActive(id, false));
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize(FINANCE)
    @Operation(summary = "Cariyi aktifleştir")
    public ApiResponse<PartyDetailDto> activate(@PathVariable Long id) {
        return ApiResponse.ok(service.setActive(id, true));
    }

    @PostMapping("/{id}/e-invoice-check")
    @PreAuthorize(EDITORS)
    @Operation(summary = "e-Fatura mükellefiyetini sorgula (CAR-04); servise ulaşılamazsa hata döner, önceki sonuç değişmez")
    public ApiResponse<EInvoiceStatusDto> checkEInvoice(@PathVariable Long id) {
        TaxpayerStatus s = taxpayers.query(id);
        return ApiResponse.ok(new EInvoiceStatusDto(s.registered(), s.alias(), s.checkedAt()));
    }

    @GetMapping("/{id}/statement")
    @PreAuthorize(EDITORS)
    @Operation(summary = "Cari ekstre: devreden bakiye, hareketler, yürüyen bakiye (TL)")
    public ApiResponse<StatementDto> statement(
            @PathVariable Long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(service.statement(id, from, to));
    }

    @PostMapping("/{id}/transactions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(FINANCE)
    @Operation(summary = "Elle cari hareket: açılış veya düzeltme (CAR-05)",
            description = "Idempotency-Key aynıysa yeni hareket yazılmaz, ilk hareket döner; istek veya cari farklıysa 409")
    public ApiResponse<TransactionDto> addTransaction(
            @PathVariable Long id,
            @RequestHeader(name = IdempotencyService.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody TransactionRequest request) {
        return ApiResponse.ok(service.addManualTransaction(idempotencyKey, id, request));
    }
}
