package com.sau.erp.report.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.ratelimit.RateLimitGroup;
import com.sau.erp.common.ratelimit.RateLimited;
import com.sau.erp.report.dto.AmountRow;
import com.sau.erp.report.dto.DashboardDto;
import com.sau.erp.report.dto.EInvoiceStatusDto;
import com.sau.erp.report.dto.VatSummaryDto;
import com.sau.erp.report.service.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Raporlar (İş Analiz §9). Yetki: YONETICI ve MUHASEBE hepsi; SATIS satış raporu ve pano.
 * Her rapor .../export ile Türkçe Excel uyumlu CSV olarak indirilebilir.
 */
@RateLimited(RateLimitGroup.REPORT)
@RestController
@RequestMapping("/api/v1/reports")
@Tag(name = "Raporlar")
public class ReportController {

    private static final String FINANCE = "hasAnyRole('MUHASEBE','YONETICI')";
    private static final String SALES = "hasAnyRole('MUHASEBE','YONETICI','SATIS')";
    private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    @GetMapping("/dashboard")
    @PreAuthorize(SALES)
    @Operation(summary = "Yönetici panosu (RAP-14)")
    public ApiResponse<DashboardDto> dashboard() {
        return ApiResponse.ok(service.dashboard(LocalDate.now(ZoneId.of("Europe/Istanbul"))));
    }

    @GetMapping("/sales")
    @PreAuthorize(SALES)
    @Operation(summary = "Satış raporu: groupBy = party | product | month (RAP-04)")
    public ApiResponse<List<AmountRow>> sales(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                              @RequestParam(defaultValue = "party") String groupBy) {
        return ApiResponse.ok(service.amounts("SALES", from, to, groupBy));
    }

    @GetMapping("/sales/export")
    @RateLimited(RateLimitGroup.EXPORT)
    @PreAuthorize(SALES)
    public ResponseEntity<byte[]> salesCsv(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                           @RequestParam(defaultValue = "party") String groupBy) {
        return file(service.amountsCsv("SALES", from, to, groupBy), CSV, "satis-" + groupBy + "-" + from + "-" + to + ".csv");
    }

    @GetMapping("/purchases")
    @PreAuthorize(FINANCE)
    @Operation(summary = "Alış raporu: groupBy = party | product | month (RAP-05)")
    public ApiResponse<List<AmountRow>> purchases(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                                  @RequestParam(defaultValue = "party") String groupBy) {
        return ApiResponse.ok(service.amounts("PURCHASE", from, to, groupBy));
    }

    @GetMapping("/purchases/export")
    @RateLimited(RateLimitGroup.EXPORT)
    @PreAuthorize(FINANCE)
    public ResponseEntity<byte[]> purchasesCsv(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                               @RequestParam(defaultValue = "party") String groupBy) {
        return file(service.amountsCsv("PURCHASE", from, to, groupBy), CSV, "alis-" + groupBy + "-" + from + "-" + to + ".csv");
    }

    @GetMapping("/vat")
    @PreAuthorize(FINANCE)
    @Operation(summary = "KDV özeti (RAP-12)")
    public ApiResponse<VatSummaryDto> vat(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                          @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(service.vat(from, to));
    }

    @GetMapping("/vat/export")
    @RateLimited(RateLimitGroup.EXPORT)
    @PreAuthorize(FINANCE)
    public ResponseEntity<byte[]> vatCsv(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return file(service.vatCsv(from, to), CSV, "kdv-ozeti-" + from + "-" + to + ".csv");
    }

    @GetMapping("/einvoice-status")
    @PreAuthorize(FINANCE)
    @Operation(summary = "e-Fatura / e-Arşiv gönderim durumu (RAP-10)")
    public ApiResponse<EInvoiceStatusDto> einvoice(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                   @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(service.einvoiceStatus(from, to));
    }

    @GetMapping("/accountant-export")
    @RateLimited(RateLimitGroup.EXPORT)
    @PreAuthorize(FINANCE)
    @Operation(summary = "Mali müşavir aktarım paketi (ZIP: faturalar, tahsilat/ödeme, KDV, cari bakiyeler) (RAP-13)")
    public ResponseEntity<byte[]> accountant(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return file(service.accountantPackage(from, to), MediaType.parseMediaType("application/zip"),
                "mali-musavir-" + from + "-" + to + ".zip");
    }

    private static ResponseEntity<byte[]> file(byte[] content, MediaType type, String name) {
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name, StandardCharsets.UTF_8).build().toString())
                .body(content);
    }
}
