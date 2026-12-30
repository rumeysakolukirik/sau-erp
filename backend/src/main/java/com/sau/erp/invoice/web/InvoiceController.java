package com.sau.erp.invoice.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.ratelimit.RateLimitGroup;
import com.sau.erp.common.ratelimit.RateLimited;
import com.sau.erp.invoice.domain.InvoiceStatus;
import com.sau.erp.invoice.dto.DisputeRequest;
import com.sau.erp.invoice.dto.FromDespatchRequest;
import com.sau.erp.invoice.dto.InvoiceDetailDto;
import com.sau.erp.invoice.dto.InvoiceRequest;
import com.sau.erp.invoice.dto.InvoiceSummaryDto;
import com.sau.erp.invoice.dto.ReceiverResponseRequest;
import com.sau.erp.invoice.dto.ReturnRequest;
import com.sau.erp.invoice.service.InvoiceDeliveryService;
import com.sau.erp.invoice.service.InvoiceApprovalService;
import com.sau.erp.invoice.service.InvoiceCancellationService;
import com.sau.erp.invoice.service.InvoiceLifecycleService;
import com.sau.erp.invoice.service.InvoiceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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

import java.time.LocalDate;

/**
 * Satış faturası. Yetki (İş Analiz §3.2): taslak SATIS ve MUHASEBE; onay, gönderim ve iptal
 * MUHASEBE ve YONETICI; okuma MUHASEBE, SATIS, YONETICI. DEPO'nun fatura erişimi yoktur.
 */
@RestController
@RequestMapping("/api/v1/invoices")
@Tag(name = "Fatura", description = "Satış faturası, e-Fatura / e-Arşiv, gönderim, iade")
public class InvoiceController {

    private static final String READERS = "hasAnyRole('MUHASEBE','SATIS','YONETICI')";
    private static final String DRAFTERS = "hasAnyRole('MUHASEBE','SATIS')";
    private static final String APPROVERS = "hasAnyRole('MUHASEBE','YONETICI')";

    private final InvoiceService service;
    private final InvoiceApprovalService approval;
    private final InvoiceCancellationService cancellation;
    private final InvoiceLifecycleService lifecycle;
    private final InvoiceDeliveryService delivery;

    public InvoiceController(InvoiceService service, InvoiceApprovalService approval,
                             InvoiceCancellationService cancellation,
                             InvoiceLifecycleService lifecycle, InvoiceDeliveryService delivery) {
        this.service = service;
        this.approval = approval;
        this.cancellation = cancellation;
        this.lifecycle = lifecycle;
        this.delivery = delivery;
    }

    @GetMapping
    @RateLimited(RateLimitGroup.SEARCH)
    @PreAuthorize(READERS)
    @Operation(summary = "Satış faturaları (sayfalı): fatura no / cari arama, durum, cari ve fatura tarihi aralığı")
    public ApiResponse<PageResponse<InvoiceSummaryDto>> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) InvoiceStatus status,
            @RequestParam(required = false) Long partyId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.search(q, status, partyId, from, to, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READERS)
    @Operation(summary = "Fatura detayı: kalemler, durum tarihçesi, gönderim denemeleri")
    public ApiResponse<InvoiceDetailDto> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id));
    }

    @GetMapping("/{id}/ubl")
    @PreAuthorize(READERS)
    @Operation(summary = "UBL-TR XML (onaylı fatura)")
    public ResponseEntity<String> ubl(@PathVariable Long id) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_XML).body(lifecycle.ublXml(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(DRAFTERS)
    @Operation(summary = "Fatura taslağı oluştur")
    public ApiResponse<InvoiceDetailDto> create(@Valid @RequestBody InvoiceRequest request) {
        return ApiResponse.ok(service.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize(DRAFTERS)
    @Operation(summary = "Taslağı güncelle (version zorunlu)")
    public ApiResponse<InvoiceDetailDto> update(@PathVariable Long id, @Valid @RequestBody InvoiceRequest request) {
        return ApiResponse.ok(service.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(DRAFTERS)
    @Operation(summary = "Taslağı sil")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        service.deleteDraft(id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/from-despatches")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(DRAFTERS)
    @Operation(summary = "Onaylı satış irsaliyelerinden fatura taslağı (FKS-11)")
    public ApiResponse<InvoiceDetailDto> fromDespatches(@Valid @RequestBody FromDespatchRequest request) {
        return ApiResponse.ok(service.fromDespatches(request));
    }

    @PostMapping("/{id}/returns")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(DRAFTERS)
    @Operation(summary = "Bu faturaya bağlı iade taslağı (FKS-09)")
    public ApiResponse<InvoiceDetailDto> createReturn(@PathVariable Long id, @Valid @RequestBody ReturnRequest request) {
        return ApiResponse.ok(service.createReturn(id, request));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize(APPROVERS)
    @Operation(summary = "Onayla: e-Fatura/e-Arşiv seçimi, numara, ETTN, stok ve cari hareketleri")
    public ApiResponse<InvoiceDetailDto> approve(@PathVariable Long id) {
        return ApiResponse.ok(approval.approve(id));
    }

    @PostMapping("/{id}/send")
    @PreAuthorize(APPROVERS)
    @Operation(summary = "Entegratöre gönder / yeniden gönder")
    public ApiResponse<InvoiceDetailDto> send(@PathVariable Long id) {
        return ApiResponse.ok(delivery.send(id));
    }

    @PostMapping("/{id}/refresh-status")
    @PreAuthorize(READERS)
    @Operation(summary = "Entegratörden teslim durumunu sorgula")
    public ApiResponse<InvoiceDetailDto> refreshStatus(@PathVariable Long id) {
        return ApiResponse.ok(delivery.refreshStatus(id));
    }

    @PostMapping("/{id}/receiver-response")
    @PreAuthorize(APPROVERS)
    @Operation(summary = "Ticari faturaya alıcı yanıtı: kabul / ret (mock entegratör)")
    public ApiResponse<InvoiceDetailDto> receiverResponse(@PathVariable Long id,
                                                          @Valid @RequestBody ReceiverResponseRequest request) {
        return ApiResponse.ok(lifecycle.receiverResponse(id, request));
    }

    @PostMapping("/{id}/dispute")
    @PreAuthorize(APPROVERS)
    @Operation(summary = "İtirazlı işaretle: vade hatırlatması gitmez (BR-24)")
    public ApiResponse<InvoiceDetailDto> dispute(@PathVariable Long id, @Valid @RequestBody DisputeRequest request) {
        return ApiResponse.ok(lifecycle.dispute(id, request.note()));
    }

    @DeleteMapping("/{id}/dispute")
    @PreAuthorize(APPROVERS)
    @Operation(summary = "İtiraz işaretini kaldır")
    public ApiResponse<InvoiceDetailDto> resolveDispute(@PathVariable Long id) {
        return ApiResponse.ok(lifecycle.dispute(id, null));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(APPROVERS)
    @Operation(summary = "İptal (gönderilmiş e-Fatura hariç); stok ve cari ters kaydı")
    public ApiResponse<InvoiceDetailDto> cancel(@PathVariable Long id,
                                                @RequestParam(required = false) String reason) {
        return ApiResponse.ok(cancellation.cancel(id, reason));
    }
}
