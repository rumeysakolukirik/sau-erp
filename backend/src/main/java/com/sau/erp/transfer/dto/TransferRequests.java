package com.sau.erp.transfer.dto;

import com.sau.erp.transfer.domain.DifferenceKind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/** Transfer uç noktalarının istek gövdeleri. */
public final class TransferRequests {

    /** Merkezden şubeye dağıtım. */
    public record Create(@NotNull Long fromWarehouseId, @NotNull Long toWarehouseId, @Size(max = 500) String note,
                         @NotEmpty @Valid List<NewLine> lines) {
    }

    public record NewLine(@NotNull Long productId,
                          @NotNull @DecimalMin("0.0001") @Digits(integer = 14, fraction = 4) BigDecimal quantity) {
    }

    public record Reason(@NotBlank @Size(max = 500) String reason) {
    }

    public record Ship(@Size(max = 20) String vehiclePlate) {
    }

    /** Her satır için sayılıp teslim alınan miktar. */
    public record Receive(@NotEmpty @Valid List<ReceivedLine> lines) {
    }

    public record ReceivedLine(@NotNull Long lineId,
                               @NotNull @DecimalMin("0") @Digits(integer = 14, fraction = 4) BigDecimal quantity) {
    }

    public record Explain(@NotNull Long lineId, @NotNull DifferenceKind kind, @NotBlank @Size(max = 500) String note) {
    }

    private TransferRequests() {
    }
}
