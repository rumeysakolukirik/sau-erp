package com.sau.erp.radar;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.radar.RadarDtos.FalseAlarmRequest;
import com.sau.erp.radar.RadarDtos.FindingDto;
import com.sau.erp.radar.RadarDtos.ResolveRequest;
import com.sau.erp.radar.RadarDtos.SummaryDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/radar")
@PreAuthorize("hasAnyRole('MUHASEBE','YONETICI')")
@Tag(name = "Kaçak Radarı", description = "Para kaybı ihtimali olan durumlar ve çözümleri")
public class RadarController {

    private final RadarFindingService service;
    private final RadarRunner runner;

    public RadarController(RadarFindingService service, RadarRunner runner) {
        this.service = service;
        this.runner = runner;
    }

    @GetMapping("/summary")
    @Operation(summary = "Sınıf toplamları, son tarama, yanlış alarm oranı, aylık kazanım")
    public ApiResponse<SummaryDto> summary() {
        return ApiResponse.ok(service.summary());
    }

    @GetMapping("/findings")
    @Operation(summary = "Bulgular; status verilmezse açık ve incelenenler, TL etkisine göre")
    public ApiResponse<PageResponse<FindingDto>> list(@RequestParam(required = false) FindingStatus status,
                                                      @RequestParam(required = false) String rule,
                                                      @RequestParam(required = false) RadarRule.Category category,
                                                      @RequestParam(defaultValue = "false") boolean includeMinor,
                                                      @RequestParam(defaultValue = "0") int page,
                                                      @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.list(status, rule, category, includeMinor, page, size));
    }

    @GetMapping("/findings/{id}")
    public ApiResponse<FindingDto> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id));
    }

    @PostMapping("/scan")
    @Operation(summary = "Taramayı şimdi çalıştır")
    public ApiResponse<SummaryDto> scan() {
        if (!runner.run(RadarScanService.Trigger.MANUAL)) {
            throw new BusinessException("Tarama tamamlanamadı; ayrıntı uygulama günlüğünde");
        }
        return ApiResponse.ok(service.summary());
    }

    @PostMapping("/findings/{id}/take")
    @Operation(summary = "İncelemeye al")
    public ApiResponse<FindingDto> take(@PathVariable Long id) {
        return ApiResponse.ok(service.take(id));
    }

    @PostMapping("/findings/{id}/resolve")
    @Operation(summary = "Çözüldü: not ve varsa kazanılan tutar (RAD-06)")
    public ApiResponse<FindingDto> resolve(@PathVariable Long id, @Valid @RequestBody ResolveRequest request) {
        return ApiResponse.ok(service.resolve(id, request));
    }

    @PostMapping("/findings/{id}/false-alarm")
    @Operation(summary = "Yanlış alarm say; yüksek tutarda ikinci kişinin onayına düşer (RAD-05)")
    public ApiResponse<FindingDto> falseAlarm(@PathVariable Long id, @Valid @RequestBody FalseAlarmRequest request) {
        return ApiResponse.ok(service.falseAlarm(id, request.reason()));
    }

    @PostMapping("/findings/{id}/false-alarm/decision")
    @Operation(summary = "Bekleyen yanlış alarm isteğini onayla veya geri çevir")
    public ApiResponse<FindingDto> decide(@PathVariable Long id, @RequestParam boolean approved) {
        return ApiResponse.ok(service.decideFalseAlarm(id, approved));
    }

    @PostMapping("/findings/{id}/invoice-draft")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('MUHASEBE')")
    @Operation(summary = "KR-01 bulgusundan fatura taslağı (RAD-10)")
    public ApiResponse<Map<String, Long>> invoiceDraft(@PathVariable Long id) {
        return ApiResponse.ok(Map.of("invoiceId", service.invoiceDraft(id)));
    }
}
