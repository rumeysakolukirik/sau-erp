package com.sau.erp.mail;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.mail.EmailDtos.DraftRequest;
import com.sau.erp.mail.EmailDtos.EmailDetailDto;
import com.sau.erp.mail.EmailDtos.EmailSummaryDto;
import com.sau.erp.mail.EmailDtos.PreparedDto;
import com.sau.erp.mail.EmailDtos.SendRequest;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "E-posta", description = "Müşteriye gönderim, hatırlatma taslakları ve gönderim kayıtları")
public class EmailController {

    private static final String SENDERS = "hasAnyRole('MUHASEBE','SATIS','YONETICI')";
    private static final String MANAGERS = "hasAnyRole('MUHASEBE','YONETICI')";

    private final EmailService service;
    private final ReminderService reminders;

    public EmailController(EmailService service, ReminderService reminders) {
        this.service = service;
        this.reminders = reminders;
    }

    @PostMapping("/invoices/{id}/email")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize(SENDERS)
    @Operation(summary = "Faturayı PDF ekiyle e-postaya sıraya al (EPS-01)")
    public ApiResponse<EmailDetailDto> sendInvoice(@PathVariable Long id, @Valid @RequestBody SendRequest request) {
        return ApiResponse.ok(service.sendInvoice(id, request));
    }

    @GetMapping("/invoices/{id}/emails")
    @PreAuthorize(SENDERS)
    @Operation(summary = "Bu faturayla ilgili gönderimler")
    public ApiResponse<List<EmailSummaryDto>> ofInvoice(@PathVariable Long id) {
        return ApiResponse.ok(service.ofInvoice(id));
    }

    @PostMapping("/parties/{id}/statement/email")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize(SENDERS)
    @Operation(summary = "Cari ekstreyi PDF ekiyle e-postaya sıraya al (EPS-01)")
    public ApiResponse<EmailDetailDto> sendStatement(
            @PathVariable Long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @Valid @RequestBody SendRequest request) {
        return ApiResponse.ok(service.sendStatement(id, from, to, request));
    }

    @GetMapping("/parties/{id}/emails")
    @PreAuthorize(SENDERS)
    @Operation(summary = "Cariye giden e-postalar ve sonuçları")
    public ApiResponse<List<EmailSummaryDto>> ofParty(@PathVariable Long id) {
        return ApiResponse.ok(service.ofParty(id));
    }

    @GetMapping("/emails")
    @PreAuthorize(MANAGERS)
    @Operation(summary = "Giden e-postalar (çalışan bildirimlerini yalnızca yönetici görür)")
    public ApiResponse<PageResponse<EmailSummaryDto>> list(@RequestParam(required = false) EmailStatus status,
                                                           @RequestParam(defaultValue = "0") int page,
                                                           @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.list(status, page, size));
    }

    @GetMapping("/emails/{id}")
    @PreAuthorize(MANAGERS)
    @Operation(summary = "E-posta içeriği")
    public ApiResponse<EmailDetailDto> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/emails/{id}")
    @PreAuthorize(MANAGERS)
    @Operation(summary = "Taslağı düzenle")
    public ApiResponse<EmailDetailDto> updateDraft(@PathVariable Long id, @Valid @RequestBody DraftRequest request) {
        return ApiResponse.ok(service.updateDraft(id, request));
    }

    @PostMapping("/emails/{id}/approve")
    @PreAuthorize(MANAGERS)
    @Operation(summary = "Taslağı onayla ve gönder (fatura kapandıysa veya itirazlıysa iptal eder)")
    public ApiResponse<EmailDetailDto> approve(@PathVariable Long id) {
        return ApiResponse.ok(service.approveDraft(id));
    }

    @PostMapping("/emails/{id}/cancel")
    @PreAuthorize(MANAGERS)
    @Operation(summary = "Gönderilmemiş e-postayı iptal et")
    public ApiResponse<EmailDetailDto> cancel(@PathVariable Long id) {
        return ApiResponse.ok(service.cancel(id));
    }

    @PostMapping("/emails/{id}/retry")
    @PreAuthorize(MANAGERS)
    @Operation(summary = "Gönderilemeyen e-postayı yeniden dene")
    public ApiResponse<EmailDetailDto> retry(@PathVariable Long id) {
        return ApiResponse.ok(service.retry(id));
    }

    @PostMapping("/emails/reminders/prepare")
    @PreAuthorize(MANAGERS)
    @Operation(summary = "Vade hatırlatma taslaklarını şimdi hazırla (normalde her sabah 08:00)")
    public ApiResponse<PreparedDto> prepareReminders(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day) {
        return ApiResponse.ok(new PreparedDto(reminders.prepare(day != null ? day : LocalDate.now(ZoneId.of("Europe/Istanbul")))));
    }
}
