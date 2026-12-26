package com.sau.erp.common.parameter;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Parametre Merkezi istek ve yanıtları (PRM-01, PRM-02). */
public final class ParameterDtos {

    private ParameterDtos() {
    }

    /** scheduledValue: ileri tarihli, henüz geçerli olmamış ilk değişiklik. */
    public record ParameterDto(String key, String group, String label, String description, String valueType,
                               BigDecimal minValue, BigDecimal maxValue, List<String> choices, String value,
                               String scheduledValue, LocalDate scheduledFrom) {
    }

    public record HistoryDto(Long id, String value, LocalDate validFrom, String note, Instant changedAt,
                             String changedByName) {
    }

    /** validFrom boşsa değişiklik bugün geçerli olur. */
    public record UpdateRequest(@NotBlank @Size(max = 500) String value, LocalDate validFrom,
                                @Size(max = 300) String note) {
    }
}
