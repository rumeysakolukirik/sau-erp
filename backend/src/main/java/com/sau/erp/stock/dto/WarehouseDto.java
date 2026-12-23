package com.sau.erp.stock.dto;

import com.sau.erp.stock.domain.Region;
import com.sau.erp.stock.domain.Warehouse;
import com.sau.erp.stock.domain.WarehouseKind;

/** Depo veya şube; bölge yalnızca şubede doludur. */
public record WarehouseDto(Long id, String code, String name, String address, WarehouseKind kind, Long regionId,
                           String regionName, boolean active) {

    public static WarehouseDto from(Warehouse w, Region region) {
        return new WarehouseDto(w.getId(), w.getCode(), w.getName(), w.getAddress(), w.getKind(), w.getRegionId(),
                region == null ? null : region.getName(), w.isActive());
    }
}
