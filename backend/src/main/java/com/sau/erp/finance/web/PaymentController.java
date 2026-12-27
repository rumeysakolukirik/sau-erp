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
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.ratelimit.RateLimitGroup;
import com.sau.erp.common.ratelimit.RateLimited;
import com.sau.erp.finance.domain.Payment;
import com.sau.erp.finance.domain.PaymentDirection;
import com.sau.erp.finance.dto.AgingRowDto;
import com.sau.erp.finance.dto.AllocateRequest;
import com.sau.erp.finance.dto.ExchangeDecisionRequest;
import com.sau.erp.finance.dto.OpenInvoiceDto;
import com.sau.erp.finance.dto.PaymentDto;
import com.sau.erp.finance.dto.PaymentRequest;
import com.sau.erp.finance.service.PaymentAllocationService;
import com.sau.erp.finance.service.PaymentService;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Finans - Tahsilat ve Ödeme", description = "Fişler, fatura kapama, açık faturalar, yaşlandırma")
public class PaymentController {

    private final PaymentService service;
    private final PaymentAllocationService allocations;

    public PaymentController(PaymentService service, PaymentAllocationService allocations) {
        this.service = service;
        this.allocations = allocations;
    }

    @GetMapping("/payments")
    @PreAuthorize(FinanceRoles.READ_WITH_SALES)
    public ApiResponse<PageResponse<PaymentDto>> search(
            @RequestParam(required = false) PaymentDirection direction,
            @RequestParam(required = false) Payment.Status status,
            @RequestParam(required = false) Long partyId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.search(direction, status, partyId, page, size));
    }

    @GetMapping("/payments/{id}")
    @PreAuthorize(FinanceRoles.READ_WITH_SALES)
    public ApiResponse<PaymentDto> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id));
    }

    @PostMapping("/payments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(FinanceRoles.WRITE)
    @Operation(summary = "Tahsilat / ödeme fişi (isteğe bağlı kapama ile)",
            description = "Idempotency-Key aynıysa yeni fiş oluşmaz, ilk fiş döner; istek farklıysa 409")
    public ApiResponse<PaymentDto> create(@RequestHeader(name = IdempotencyService.HEADER, required = false) String idempotencyKey,
                                          @Valid @RequestBody PaymentRequest request) {
        return ApiResponse.ok(service.create(idempotencyKey, request));
    }

    @PostMapping("/payments/{id}/allocations")
    @PreAuthorize(FinanceRoles.WRITE)
    @Operation(summary = "Kapanmamış tutarı faturalara dağıt (elle veya otomatik)")
    public ApiResponse<PaymentDto> allocate(@PathVariable Long id, @Valid @RequestBody AllocateRequest request) {
        return ApiResponse.ok(service.allocate(id, request));
    }

    @DeleteMapping("/payments/{id}/allocations/{allocationId}")
    @PreAuthorize(FinanceRoles.WRITE)
    @Operation(summary = "Kapamayı kaldır")
    public ApiResponse<PaymentDto> removeAllocation(@PathVariable Long id, @PathVariable Long allocationId) {
        return ApiResponse.ok(service.removeAllocation(id, allocationId));
    }

    @PostMapping("/payments/{id}/exchange-differences/{differenceId}/decision")
    @PreAuthorize(FinanceRoles.WRITE)
    @Operation(summary = "Kur farkı faturası gerekip gerekmediğine karar ver (BR-27)")
    public ApiResponse<PaymentDto> decideExchangeDifference(@PathVariable Long id, @PathVariable Long differenceId,
                                                            @Valid @RequestBody ExchangeDecisionRequest request) {
        return ApiResponse.ok(service.decideExchangeDifference(id, differenceId, request));
    }

    @PutMapping("/payments/{id}/advance")
    @PreAuthorize(FinanceRoles.WRITE)
    @Operation(summary = "Tahsilatı avans olarak işaretle veya işareti kaldır (KR-07)")
    public ApiResponse<PaymentDto> markAdvance(@PathVariable Long id, @RequestParam boolean value) {
        return ApiResponse.ok(service.markAdvance(id, value));
    }

    @PostMapping("/payments/{id}/cancel")
    @PreAuthorize(FinanceRoles.WRITE)
    @Operation(summary = "Fişi iptal et (kapama kaldırılır, ters kayıt)")
    public ApiResponse<PaymentDto> cancel(@PathVariable Long id, @RequestParam(required = false) String reason) {
        return ApiResponse.ok(service.cancel(id, reason));
    }

    @GetMapping("/parties/{partyId}/open-invoices")
    @PreAuthorize(FinanceRoles.READ_WITH_SALES)
    @Operation(summary = "Carinin kapanmamış faturaları (FIN-05)")
    public ApiResponse<List<OpenInvoiceDto>> openInvoices(@PathVariable Long partyId,
                                                          @RequestParam(defaultValue = "COLLECTION") PaymentDirection direction) {
        return ApiResponse.ok(allocations.openInvoices(partyId, direction));
    }

    @GetMapping("/finance/aging")
    @RateLimited(RateLimitGroup.REPORT)
    @PreAuthorize(FinanceRoles.READ)
    @Operation(summary = "Alacak / borç yaşlandırma (RAP-03)")
    public ApiResponse<List<AgingRowDto>> aging(
            @RequestParam(defaultValue = "COLLECTION") PaymentDirection direction,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return ApiResponse.ok(service.aging(direction, asOf));
    }
}
