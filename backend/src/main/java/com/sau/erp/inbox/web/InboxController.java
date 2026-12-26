package com.sau.erp.inbox.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.inbox.domain.InboxSource;
import com.sau.erp.inbox.domain.InboxStatus;
import com.sau.erp.inbox.dto.EInvoiceUploadRequest;
import com.sau.erp.inbox.dto.IdRequest;
import com.sau.erp.inbox.dto.InboxDetailDto;
import com.sau.erp.inbox.dto.InboxSummaryDto;
import com.sau.erp.inbox.dto.ManualInboxRequest;
import com.sau.erp.inbox.dto.RegisterRequest;
import com.sau.erp.inbox.dto.RejectRequest;
import com.sau.erp.inbox.service.InboxDecisionService;
import com.sau.erp.inbox.service.InboxResponseService;
import com.sau.erp.inbox.service.InboxService;
import com.sau.erp.invoice.service.InvoiceLifecycleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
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
import java.time.ZoneId;
import java.util.Map;

/**
 * Fatura kabul — gelen kutusu (İş Analiz §5.5). Yetki: MUHASEBE belge girer, eşleştirir, kabul/ret eder
 * (limit içinde) ve aktarır; YONETICI limit üstünü onaylar/reddeder; merkez deposundaki DEPO yalnızca görüntüler.
 */
@RestController
@RequestMapping("/api/v1/inbox")
@Tag(name = "Gelen Faturalar", description = "Gelen kutusu, kontroller, kabul/ret, alış faturasına aktarım")
public class InboxController {

    private static final String READERS = "hasAnyRole('MUHASEBE','YONETICI') or (hasRole('DEPO') and @branchScope.central)";
    private static final String CLERK = "hasRole('MUHASEBE')";
    private static final String DECIDERS = "hasAnyRole('MUHASEBE','YONETICI')";

    private final InboxService service;
    private final InboxDecisionService decisions;
    private final InboxResponseService responses;
    private final InvoiceLifecycleService invoices;

    public InboxController(InboxService service, InboxDecisionService decisions, InboxResponseService responses, InvoiceLifecycleService invoices) {
        this.service = service;
        this.decisions = decisions;
        this.responses = responses;
        this.invoices = invoices;
    }

    @GetMapping
    @PreAuthorize(READERS)
    @Operation(summary = "Gelen kutusu (varsayılan: açık belgeler, yanıt süresi yakın olan önce)")
    public ApiResponse<PageResponse<InboxSummaryDto>> search(
            @RequestParam(required = false) InboxStatus status,
            @RequestParam(required = false) InboxSource source,
            @RequestParam(required = false) Long assignedTo,
            @RequestParam(defaultValue = "true") boolean openOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.search(status, source, assignedTo, openOnly, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READERS)
    public ApiResponse<InboxDetailDto> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id));
    }

    @GetMapping("/{id}/xml")
    @PreAuthorize(READERS)
    @Operation(summary = "Gelen e-Faturanın UBL XML'i")
    public ResponseEntity<String> xml(@PathVariable Long id) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_XML).body(service.rawXml(id));
    }

    @PostMapping("/e-invoices")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(DECIDERS)
    @Operation(summary = "Entegratörden e-Fatura al (mock: UBL-TR XML gönderilir)")
    public ApiResponse<InboxDetailDto> receiveEInvoice(@Valid @RequestBody EInvoiceUploadRequest request) {
        return ApiResponse.ok(service.receiveEInvoice(request.xml()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CLERK)
    @Operation(summary = "E-posta / kâğıt fatura girişi")
    public ApiResponse<InboxDetailDto> createManual(@Valid @RequestBody ManualInboxRequest request) {
        return ApiResponse.ok(service.createManual(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize(CLERK)
    @Operation(summary = "E-posta / kâğıt belgeyi düzelt (açık durumdayken)")
    public ApiResponse<InboxDetailDto> updateManual(@PathVariable Long id, @Valid @RequestBody ManualInboxRequest request) {
        return ApiResponse.ok(service.updateManual(id, request));
    }

    @PostMapping("/{id}/match-party")
    @PreAuthorize(CLERK)
    @Operation(summary = "Gönderen ile tedarikçi kartını eşleştir (FKB-03)")
    public ApiResponse<InboxDetailDto> matchParty(@PathVariable Long id, @Valid @RequestBody IdRequest request) {
        return ApiResponse.ok(service.matchParty(id, request.id()));
    }

    @PostMapping("/{id}/lines/{lineId}/match-product")
    @PreAuthorize(CLERK)
    @Operation(summary = "Satırı ürün kartıyla eşleştir")
    public ApiResponse<InboxDetailDto> matchProduct(@PathVariable Long id, @PathVariable Long lineId,
                                                    @Valid @RequestBody IdRequest request) {
        return ApiResponse.ok(service.matchProduct(id, lineId, request.id()));
    }

    @PostMapping("/{id}/assign")
    @PreAuthorize(DECIDERS)
    @Operation(summary = "Sorumlu kişiye ata (FKB-09)")
    public ApiResponse<InboxDetailDto> assign(@PathVariable Long id, @Valid @RequestBody IdRequest request) {
        return ApiResponse.ok(service.assign(id, request.id()));
    }

    @PostMapping("/{id}/recheck")
    @PreAuthorize(DECIDERS)
    @Operation(summary = "Kontrolleri yeniden çalıştır")
    public ApiResponse<InboxDetailDto> recheck(@PathVariable Long id) {
        return ApiResponse.ok(service.recheck(id));
    }

    @PostMapping("/{id}/accept")
    @PreAuthorize(DECIDERS)
    @Operation(summary = "Kabul (limit üstü → yönetici onayına; ticari faturada kabul yanıtı gönderilir)")
    public ApiResponse<InboxDetailDto> accept(@PathVariable Long id) {
        return ApiResponse.ok(responses.accept(id));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize(DECIDERS)
    @Operation(summary = "Ret (gerekçe zorunlu; ticaride ret yanıtı gönderilir, temelde itiraz bilgisi istenir)")
    public ApiResponse<InboxDetailDto> reject(@PathVariable Long id, @Valid @RequestBody RejectRequest request) {
        return ApiResponse.ok(responses.reject(id, request));
    }

    @PostMapping("/{id}/resend-response")
    @PreAuthorize(DECIDERS)
    @Operation(summary = "Entegratörün geri çevirdiği kabul/ret yanıtını yeniden gönder (ENT-03)")
    public ApiResponse<InboxDetailDto> resendResponse(@PathVariable Long id) {
        return ApiResponse.ok(responses.resend(id));
    }

    @PostMapping("/{id}/register")
    @PreAuthorize(CLERK)
    @Operation(summary = "Alış faturasına aktar: stok girişi ve cari alacak (FKB-08)")
    public ApiResponse<InboxDetailDto> register(@PathVariable Long id, @RequestBody(required = false) RegisterRequest request) {
        return ApiResponse.ok(decisions.register(id, request));
    }

    @PostMapping("/auto-accept-expired")
    @PreAuthorize("hasRole('YONETICI')")
    @Operation(summary = "Süresi dolan ticari faturaları kabul edilmiş say (günlük görevi elle çalıştırır)")
    public ApiResponse<Map<String, Integer>> autoAcceptExpired(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        LocalDate day = asOf != null ? asOf : LocalDate.now(ZoneId.of("Europe/Istanbul"));
        int incoming = decisions.autoAcceptExpired(day);
        int outgoing = invoices.autoAcceptExpiredSales(day.atStartOfDay(ZoneId.of("Europe/Istanbul")).toInstant());
        return ApiResponse.ok(Map.of("incoming", incoming, "outgoing", outgoing));
    }
}
