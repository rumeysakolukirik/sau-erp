package com.sau.erp.inbox.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Alış faturasına aktarım (FKB-08). receiveStock=false: mal daha önce alış irsaliyesiyle stoğa girdiyse
 * fatura tekrar stok girişi yapmaz. warehouseId, stok girişi yapılacaksa zorunludur.
 *
 * @param lots partiyle izlenen ürünlerin parti ve tarihleri; bir satır birden çok partiye bölünebilir (BR-30)
 */
public record RegisterRequest(Long warehouseId, Boolean receiveStock, @Valid List<LineLot> lots) {

    /** quantity boşsa satırın tamamı bu partidendir. */
    public record LineLot(@NotNull Long lineId, @Size(max = 50) String lotNo, LocalDate expiryDate,
                          @DecimalMin("0.0001") BigDecimal quantity) {
    }

    public List<LineLot> lotsOf(Long lineId) {
        return lots == null ? List.of() : lots.stream().filter(l -> l.lineId().equals(lineId)).toList();
    }
}
