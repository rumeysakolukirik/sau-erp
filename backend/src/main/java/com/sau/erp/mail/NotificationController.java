package com.sau.erp.mail;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.security.Roles;
import com.sau.erp.mail.EmailDtos.NotificationSettingsDto;
import com.sau.erp.mail.EmailDtos.NotificationSettingsRequest;
import com.sau.erp.mail.EmailDtos.QueuedDto;
import com.sau.erp.user.service.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.ZoneId;

/** Kullanıcının kendi bildirim ayarları; başka kullanıcının ayarına erişim yoktur. */
@RestController
@RequestMapping("/api/v1/me/notifications")
@PreAuthorize(Roles.STOCK_READERS)
@Tag(name = "Bildirimler", description = "Kendi e-posta adresim ve aboneliklerim")
public class NotificationController {

    private final NotificationService service;
    private final CurrentUserService currentUser;

    public NotificationController(NotificationService service, CurrentUserService currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping
    @Operation(summary = "Bildirim ayarlarım")
    public ApiResponse<NotificationSettingsDto> get() {
        return ApiResponse.ok(service.settings(currentUser.currentUserId()));
    }

    @PutMapping
    @Operation(summary = "Adresimi ve aboneliklerimi değiştir")
    public ApiResponse<NotificationSettingsDto> update(@Valid @RequestBody NotificationSettingsRequest request) {
        return ApiResponse.ok(service.updateSettings(currentUser.currentUserId(), request));
    }

    @PostMapping("/test")
    @Operation(summary = "Kendime deneme e-postası gönder")
    public ApiResponse<QueuedDto> test() {
        return ApiResponse.ok(service.sendTest(currentUser.currentUserId()));
    }

    @PostMapping("/summary")
    @Operation(summary = "Bugünün özetini şimdi gönder")
    public ApiResponse<QueuedDto> summary() {
        return ApiResponse.ok(service.sendSummaryNow(currentUser.currentUserId(), LocalDate.now(ZoneId.of("Europe/Istanbul"))));
    }
}
