package com.sau.erp.stock.dto;

import com.sau.erp.stock.domain.DespatchDirection;
import com.sau.erp.stock.domain.DespatchPurpose;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * İrsaliye taslağı. OUT (satış) irsaliyelerinde numara onayda otomatik verilir;
 * IN (alış) irsaliyelerinde tedarikçinin irsaliye numarası girilir (zorunlu). purpose boşsa SALE sayılır.
 * Partiyle izlenen üründe alış satırına lotNo ve expiryDate yazılır; satış satırında lotId boşsa en yakın tarihli parti çıkar.
 */
public record DespatchRequest(
        @NotNull DespatchDirection direction,
        @Size(max = 30) String despatchNo,
        @NotNull Long partyId,
        @NotNull Long warehouseId,
        @NotNull LocalDate despatchDate,
        Long shippingAddressId,
        DespatchPurpose purpose,
        @Size(max = 500) String description,
        @NotEmpty @Valid List<Line> lines,
        Integer version) {

    public record Line(@NotNull Long productId,
                       @NotNull @DecimalMin("0.0001") @Digits(integer = 14, fraction = 4) BigDecimal quantity,
                       @Size(max = 50) String lotNo, LocalDate expiryDate,
                       Long lotId, @Size(max = 300) String lotReason) {
    }
}
