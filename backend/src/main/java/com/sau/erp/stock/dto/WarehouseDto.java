package com.sau.erp.stock.dto;

import com.sau.erp.stock.domain.Warehouse;

public record WarehouseDto(Long id, String code, String name, String address, boolean active) {

    public static WarehouseDto from(Warehouse w) {
        return new WarehouseDto(w.getId(), w.getCode(), w.getName(), w.getAddress(), w.isActive());
    }
}
