package com.sau.erp.transfer.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.math.BigDecimal;

/** Önerinin dayandığı sayılar. Onaylayan ekranda bunları görür, karar sonrası değişmez. */
@Embeddable
public record TransferCalculation(
        @Column(name = "days_left") Integer daysLeft,
        @Column(name = "from_stock", precision = 18, scale = 4) BigDecimal fromStock,
        @Column(name = "from_daily_sales", precision = 18, scale = 4) BigDecimal fromDailySales,
        @Column(name = "to_stock", precision = 18, scale = 4) BigDecimal toStock,
        @Column(name = "to_daily_sales", precision = 18, scale = 4) BigDecimal toDailySales,
        @Column(name = "waste_before", precision = 18, scale = 4) BigDecimal wasteBefore,
        @Column(name = "waste_after", precision = 18, scale = 4) BigDecimal wasteAfter,
        @Column(name = "unit_cost", precision = 18, scale = 4) BigDecimal unitCost,
        @Column(name = "transport_cost_try", precision = 18, scale = 2) BigDecimal transportCostTry,
        @Column(name = "saved_try", precision = 18, scale = 2) BigDecimal savedTry) {
}
