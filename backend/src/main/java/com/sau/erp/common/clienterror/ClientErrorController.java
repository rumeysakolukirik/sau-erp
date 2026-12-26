package com.sau.erp.common.clienterror;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.logging.RequestContext;
import com.sau.erp.common.ratelimit.RateLimitGroup;
import com.sau.erp.common.ratelimit.RateLimited;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Web arayüzünde çöken sayfayı loglar. Kullanıcıya dönen iz numarası, log kaydının trace.id değeridir;
 * destek veren kişi OpenSearch'te bu numarayla hatayı bulur.
 */
@RestController
@RequestMapping("/api/v1/client-errors")
@Tag(name = "Sistem", description = "Arayüz hata bildirimi")
public class ClientErrorController {

    private static final Logger log = LoggerFactory.getLogger(ClientErrorController.class);

    public record ClientErrorRequest(@NotBlank @Size(max = 500) String message,
                                     @NotBlank @Size(max = 200) String path,
                                     @Size(max = 1000) String component) {
    }

    public record ClientErrorReceipt(String traceId) {
    }

    @PostMapping
    @RateLimited(RateLimitGroup.CLIENT_ERROR)
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Çöken sayfayı bildir; iz numarası döner")
    public ApiResponse<ClientErrorReceipt> report(@Valid @RequestBody ClientErrorRequest request) {
        log.error("Arayüz hatası: sayfa={} mesaj={} bileşen={}",
                oneLine(request.path()), oneLine(request.message()), oneLine(request.component()));
        return ApiResponse.ok(new ClientErrorReceipt(RequestContext.traceOrRequestId()));
    }

    /** İstemciden gelen metin log satırını bölüp sahte kayıt oluşturamasın. */
    static String oneLine(String text) {
        return text == null ? "" : text.replaceAll("[\\p{Cntrl}\\u2028\\u2029]+", " ");
    }
}
