package com.sau.erp.stock.dto;

import com.sau.erp.stock.domain.WarehouseKind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record WarehouseRequest(
        @NotBlank @Size(max = 20) @Pattern(regexp = "[A-Za-z0-9._-]+", message = "Kod yalnızca harf, rakam, . _ - içerebilir")
        String code,
        @NotBlank @Size(max = 100) String name,
        @Size(max = 500) String address,
        WarehouseKind kind,
        Long regionId) {
}
