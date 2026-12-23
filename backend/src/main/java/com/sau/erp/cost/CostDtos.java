package com.sau.erp.cost;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.util.List;

public final class CostDtos {

    private CostDtos() {
    }

    /** Ürünün bugünkü maliyeti. averageCost null ise maliyetli giriş yoktur. */
    public record ProductCostDto(BigDecimal quantity, BigDecimal averageCost, BigDecimal lastPurchasePrice,
                                 BigDecimal stockValue) {
    }

    /**
     * Fatura maliyet kontrolü (MAL-03). SATIS rolüne yalnızca belowCost döner; tutarlar yoktur.
     *
     * @param totalDifferenceTry satır farklarının toplamı
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CostCheckDto(boolean belowCost, BigDecimal totalDifferenceTry, List<Line> lines) {

        /** kind: BELOW_AVERAGE (zarar) veya BELOW_REPLACEMENT (yerine koyma zararı). */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public record Line(int lineNo, String description, String kind, BigDecimal unitPriceTry, BigDecimal averageCost,
                           BigDecimal lastPurchasePrice, BigDecimal differenceTry) {

            Line withoutCost() {
                return new Line(lineNo, description, null, null, null, null, null);
            }
        }
    }

    /**
     * Kâr marjı satırı (MAL-02).
     *
     * @param netAmount     maliyeti bilinen satışların KDV hariç tutarı (iade düşülmüş)
     * @param marginPercent kâr / satış; satış sıfırsa null
     * @param unknownCostNet maliyeti bilinmeyen (hizmet veya alışı girilmemiş) satış; kâra katılmaz
     */
    public record MarginRow(Long id, String key, String label, BigDecimal netAmount, BigDecimal costAmount,
                            BigDecimal profit, BigDecimal marginPercent, BigDecimal unknownCostNet) {
    }
}
