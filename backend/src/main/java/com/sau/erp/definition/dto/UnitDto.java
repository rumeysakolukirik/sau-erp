package com.sau.erp.definition.dto;

import com.sau.erp.definition.domain.UnitOfMeasure;

public record UnitDto(Long id, String code, String name, String ublCode) {

    public static UnitDto from(UnitOfMeasure u) {
        return new UnitDto(u.getId(), u.getCode(), u.getName(), u.getUblCode());
    }
}
