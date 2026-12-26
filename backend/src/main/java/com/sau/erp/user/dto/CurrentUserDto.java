package com.sau.erp.user.dto;

import java.util.List;

/**
 * warehouseId doluysa kullanıcı yalnızca o şubede çalışır (SUB-01).
 * Oturumdaki kullanıcı: frontend menüsü ve yetki kontrolleri bu bilgiyle çalışır.
 */
public record CurrentUserDto(Long id, String username, String fullName, String email, List<String> roles,
                             Long warehouseId) {
}
