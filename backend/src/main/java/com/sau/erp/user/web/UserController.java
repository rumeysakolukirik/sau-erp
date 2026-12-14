package com.sau.erp.user.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.user.dto.UserSummaryDto;
import com.sau.erp.user.repository.AppUserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Sisteme en az bir kez girmiş kullanıcılar (görev atama listeleri için). */
@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Kullanıcılar")
public class UserController {

    private final AppUserRepository repository;

    public UserController(AppUserRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('MUHASEBE','YONETICI')")
    @Operation(summary = "Aktif kullanıcılar")
    public ApiResponse<List<UserSummaryDto>> list() {
        return ApiResponse.ok(repository.findAllByActiveTrueOrderByFullNameAsc().stream()
                .map(u -> new UserSummaryDto(u.getId(), u.getUsername(), u.getFullName())).toList());
    }
}
