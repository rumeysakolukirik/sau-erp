package com.sau.erp.transfer.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.ratelimit.RateLimitGroup;
import com.sau.erp.common.ratelimit.RateLimited;
import com.sau.erp.common.security.Roles;
import com.sau.erp.pdf.PdfService;
import com.sau.erp.stock.service.LotService;
import com.sau.erp.transfer.domain.TransferStatus;
import com.sau.erp.transfer.dto.BranchSalesFileDto;
import com.sau.erp.transfer.dto.TransferDto;
import com.sau.erp.transfer.dto.TransferRequests;
import com.sau.erp.transfer.service.BranchSalesService;
import com.sau.erp.transfer.service.TransferProposalService;
import com.sau.erp.transfer.service.TransferService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/** Şubeler: transfer önerisi, onay, sevk, teslim ve gün sonu satışı. Bölge ve şube sınırı serviste denetlenir. */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Transferler", description = "Şubeler arası transfer ve gün sonu satışı")
public class TransferController {

    private static final String READERS = "hasAnyRole('YONETICI','MUHASEBE','DEPO','BOLGE_MUDURU')";
    private static final String DECIDERS = "hasAnyRole('YONETICI','BOLGE_MUDURU')";
    private static final String DEPOT = "hasRole('" + Roles.DEPO + "')";

    private final TransferService service;
    private final TransferProposalService proposals;
    private final BranchSalesService sales;
    private final PdfService pdf;

    public TransferController(TransferService service, TransferProposalService proposals, BranchSalesService sales, PdfService pdf) {
        this.service = service;
        this.proposals = proposals;
        this.sales = sales;
        this.pdf = pdf;
    }

    @GetMapping("/transfers")
    @PreAuthorize(READERS)
    @Operation(summary = "Son 200 transfer, en yenisi önce")
    public ApiResponse<List<TransferDto>> list(@RequestParam(required = false) List<TransferStatus> status) {
        return ApiResponse.ok(service.list(status));
    }

    @GetMapping("/transfers/{id}")
    @PreAuthorize(READERS)
    @Operation(summary = "Transfer, hesabı ve adımları")
    public ApiResponse<TransferDto> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id));
    }

    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(DEPOT)
    @Operation(summary = "Merkezden şubeye dağıtım hazırla")
    public ApiResponse<TransferDto> create(@Valid @RequestBody TransferRequests.Create request) {
        return ApiResponse.ok(service.create(request));
    }

    @PostMapping("/transfers/refresh")
    @PreAuthorize(DECIDERS)
    @Operation(summary = "Önerileri bugünkü stok ve satışla yenile (TRF-01)")
    public ApiResponse<Map<String, Integer>> refresh() {
        return ApiResponse.ok(Map.of("opened", proposals.refresh(LotService.today())));
    }

    @PostMapping("/transfers/{id}/approve")
    @PreAuthorize(DECIDERS)
    @Operation(summary = "Öneriyi onayla (TRF-02)")
    public ApiResponse<TransferDto> approve(@PathVariable Long id) {
        return ApiResponse.ok(service.approve(id));
    }

    @PostMapping("/transfers/{id}/reject")
    @PreAuthorize(DECIDERS)
    @Operation(summary = "Öneriyi gerekçeyle reddet")
    public ApiResponse<TransferDto> reject(@PathVariable Long id, @Valid @RequestBody TransferRequests.Reason request) {
        return ApiResponse.ok(service.reject(id, request.reason()));
    }

    @PostMapping("/transfers/{id}/cancel")
    @PreAuthorize(DEPOT)
    @Operation(summary = "Sevk edilmemiş transferden vazgeç")
    public ApiResponse<TransferDto> cancel(@PathVariable Long id, @Valid @RequestBody TransferRequests.Reason request) {
        return ApiResponse.ok(service.cancel(id, request.reason()));
    }

    @PostMapping("/transfers/{id}/ship")
    @PreAuthorize(DEPOT)
    @Operation(summary = "Sevk irsaliyesini numarala ve malı çıkar (TRF-03)")
    public ApiResponse<TransferDto> ship(@PathVariable Long id, @Valid @RequestBody TransferRequests.Ship request) {
        return ApiResponse.ok(service.ship(id, request.vehiclePlate()));
    }

    @PostMapping("/transfers/{id}/receive")
    @PreAuthorize(DEPOT)
    @Operation(summary = "Sayılan miktarı teslim al (BR-31)")
    public ApiResponse<TransferDto> receive(@PathVariable Long id, @Valid @RequestBody TransferRequests.Receive request) {
        return ApiResponse.ok(service.receive(id, request));
    }

    @PostMapping("/transfers/{id}/differences")
    @PreAuthorize(DECIDERS)
    @Operation(summary = "Eksik teslimi açıkla: fire, sayım hatası veya gönderene iade (BR-31)")
    public ApiResponse<TransferDto> explain(@PathVariable Long id, @Valid @RequestBody TransferRequests.Explain request) {
        return ApiResponse.ok(service.explain(id, request));
    }

    @GetMapping("/transfers/{id}/pdf")
    @RateLimited(RateLimitGroup.EXPORT)
    @PreAuthorize(READERS)
    @Operation(summary = "Sevk irsaliyesi PDF'i")
    public ResponseEntity<byte[]> pdf(@PathVariable Long id) {
        PdfService.PdfFile file = pdf.transfer(id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(file.name()).build().toString())
                .body(file.content());
    }

    @PostMapping(value = "/branch-sales", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('DEPO','MUHASEBE')")
    @Operation(summary = "Gün sonu satış dosyası (sube_kodu;tarih;urun_kodu;miktar;tutar)")
    public ApiResponse<BranchSalesFileDto> upload(@RequestPart("file") MultipartFile file) throws IOException {
        return ApiResponse.ok(sales.upload(file.getOriginalFilename(), file.getBytes()));
    }

    @GetMapping("/branch-sales")
    @PreAuthorize(READERS)
    @Operation(summary = "İşlenmiş gün sonu dosyaları (son 100)")
    public ApiResponse<List<BranchSalesFileDto>> files() {
        return ApiResponse.ok(sales.files());
    }
}
