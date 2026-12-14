package com.sau.erp.migration;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.security.Roles;
import com.sau.erp.migration.MigrationDtos.BatchDto;
import com.sau.erp.migration.MigrationDtos.EntityInfo;
import com.sau.erp.user.service.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/**
 * Veri geçişi (GEC-01..06). Deneme (dryRun) MUHASEBE ve YONETICI; gerçek aktarım ve geri alma yalnızca YONETICI.
 */
@RestController
@RequestMapping("/api/v1/migration")
@Tag(name = "Veri geçişi")
@PreAuthorize("hasAnyRole('MUHASEBE','YONETICI')")
public class MigrationController {

    private final MigrationService service;
    private final CurrentUserService currentUser;

    public MigrationController(MigrationService service, CurrentUserService currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping("/entities")
    @Operation(summary = "Aktarılabilir veri türleri ve sütunları")
    public ApiResponse<List<EntityInfo>> entities() {
        return ApiResponse.ok(Arrays.stream(MigrationEntity.values())
                .map(e -> new EntityInfo(e, e.label(), e.columnNames(), e.requiredColumns(), e.controlTotal()))
                .toList());
    }

    @GetMapping("/templates/{entity}")
    @Operation(summary = "CSV şablonu (başlık + örnek satır)")
    public ResponseEntity<byte[]> template(@PathVariable MigrationEntity entity) {
        return ResponseEntity.ok().contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("sablon-" + entity.name().toLowerCase() + ".csv").build().toString())
                .body(service.template(entity));
    }

    @PostMapping(value = "/{entity}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "CSV doğrula (dryRun=true, varsayılan) veya aktar (dryRun=false)")
    public ApiResponse<BatchDto> run(@PathVariable MigrationEntity entity, @RequestPart("file") MultipartFile file,
                                     @RequestParam(defaultValue = "true") boolean dryRun) throws IOException {
        if (!dryRun && !currentUser.hasRole(Roles.YONETICI)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Veri aktarımını yalnızca yönetici yapabilir");
        }
        return ApiResponse.ok(service.run(entity, file.getOriginalFilename(), file.getBytes(), dryRun));
    }

    @GetMapping("/batches")
    @Operation(summary = "Aktarım paketleri (son 100)")
    public ApiResponse<List<BatchDto>> batches() {
        return ApiResponse.ok(service.list());
    }

    @GetMapping("/batches/{id}")
    @Operation(summary = "Paket detayı ve satır hataları")
    public ApiResponse<BatchDto> batch(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id));
    }

    @PostMapping("/batches/{id}/rollback")
    @PreAuthorize("hasRole('YONETICI')")
    @Operation(summary = "Aktarılmış paketi geri al (kayıtlar kullanılmamışsa)")
    public ApiResponse<BatchDto> rollback(@PathVariable Long id) {
        return ApiResponse.ok(service.rollback(id));
    }
}
