package com.sau.erp.user.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.user.dto.CurrentUserDto;
import com.sau.erp.user.service.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Oturum", description = "Giriş yapmış kullanıcı bilgisi")
public class CurrentUserController {

    private final CurrentUserService service;

    public CurrentUserController(CurrentUserService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Oturumdaki kullanıcı ve rolleri")
    public ApiResponse<CurrentUserDto> me(JwtAuthenticationToken authentication) {
        return ApiResponse.ok(service.syncAndGet(authentication));
    }
}
