package com.sau.erp.pdf;

import com.sau.erp.common.ratelimit.RateLimitGroup;
import com.sau.erp.common.ratelimit.RateLimited;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RateLimited(RateLimitGroup.EXPORT)
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAnyRole('MUHASEBE','SATIS','YONETICI')")
@Tag(name = "PDF", description = "Fatura ve ekstre görüntüsü")
public class PdfController {

    private final PdfService service;

    public PdfController(PdfService service) {
        this.service = service;
    }

    @GetMapping("/invoices/{id}/pdf")
    @Operation(summary = "Fatura PDF'i (FKS-12)")
    public ResponseEntity<byte[]> invoice(@PathVariable Long id) {
        return respond(service.invoice(id));
    }

    @GetMapping("/parties/{id}/statement/pdf")
    @Operation(summary = "Cari ekstre PDF'i")
    public ResponseEntity<byte[]> statement(
            @PathVariable Long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return respond(service.statement(id, from, to));
    }

    private static ResponseEntity<byte[]> respond(PdfService.PdfFile file) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(file.name()).build().toString())
                .body(file.content());
    }
}
