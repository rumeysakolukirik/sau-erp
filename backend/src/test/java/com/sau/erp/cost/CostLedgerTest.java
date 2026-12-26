package com.sau.erp.cost;

import com.sau.erp.cost.CostLedger.Movement;
import com.sau.erp.cost.CostLedger.SaleLine;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ağırlıklı ortalama maliyet hesabı (MAL-01). */
class CostLedgerTest {

    private static final LocalDate DAY = LocalDate.of(2027, 1, 1);

    private static Movement buy(int day, String quantity, String cost) {
        return new Movement(1, DAY.plusDays(day), new BigDecimal(quantity), cost == null ? null : new BigDecimal(cost), true, null, null, null);
    }

    private static Movement sell(int day, String quantity, long line) {
        return new Movement(1, DAY.plusDays(day), new BigDecimal(quantity).negate(), null, false, line, null, null);
    }

    @Test
    void on_adet_100_arti_on_adet_120_ortalamasi_110() {
        assertThat(new CostLedger(List.of(buy(0, "10", "100"), buy(1, "10", "120"))).average(1L)).isEqualByComparingTo("110");
    }

    @Test
    void satis_ortalamayi_degistirmez_ve_cikis_anindaki_maliyetle_degerlenir() {
        CostLedger l = new CostLedger(List.of(buy(0, "10", "100"), sell(1, "5", 7), buy(2, "5", "200")));
        assertThat(l.saleCost(new SaleLine(7L, null))).isEqualByComparingTo("100");
        assertThat(l.average(1L)).isEqualByComparingTo("150");
        assertThat(l.quantity(1L)).isEqualByComparingTo("10");
        assertThat(l.lastPurchase(1L, DAY.plusDays(1))).isEqualByComparingTo("100");
        assertThat(l.lastPurchase(1L, DAY.plusDays(2))).isEqualByComparingTo("200");
    }

    @Test
    void iade_cikti_maliyetle_geri_girer() {
        Movement back = new Movement(1, DAY.plusDays(3), new BigDecimal("5"), null, false, 8L, null, new SaleLine(7L, null));
        CostLedger l = new CostLedger(List.of(buy(0, "10", "100"), sell(1, "5", 7), buy(2, "5", "200"), back));
        // (10 × 150 + 5 × 100) / 15
        assertThat(l.average(1L)).isEqualByComparingTo("133.333333");
    }

    @Test
    void stok_bitince_veya_eksideyken_yeni_alis_ortalamayi_belirler() {
        assertThat(new CostLedger(List.of(buy(0, "10", "100"), sell(1, "12", 7), buy(2, "10", "130"))).average(1L))
                .isEqualByComparingTo("130");
    }

    @Test
    void fiyati_bilinmeyen_giris_ortalamayi_bozmaz_hic_fiyat_yoksa_maliyet_bilinmez() {
        assertThat(new CostLedger(List.of(buy(0, "10", "100"), buy(1, "10", null))).average(1L)).isEqualByComparingTo("100");
        CostLedger unknown = new CostLedger(List.of(buy(0, "10", null), sell(1, "1", 7)));
        assertThat(unknown.average(1L)).isNull();
        assertThat(unknown.saleCost(new SaleLine(7L, null))).isNull();
    }

    @Test
    void maliyet_alti_once_ortalamaya_sonra_son_alisa_bakar() {
        // 10 × 100 + 10 × 140 → ortalama 120; 130'a satış kârlı görünür ama yerine koymak 140 (doküman 5.1)
        var replacement = CostService.shortfall(new BigDecimal("130"), new BigDecimal("120"), new BigDecimal("140"), BigDecimal.TEN);
        assertThat(replacement.belowAverage()).isFalse();
        assertThat(replacement.amount()).isEqualByComparingTo("100");
        var loss = CostService.shortfall(new BigDecimal("90"), new BigDecimal("120"), new BigDecimal("80"), BigDecimal.TEN);
        assertThat(loss.belowAverage()).isTrue();
        assertThat(loss.amount()).isEqualByComparingTo("300");
        assertThat(CostService.shortfall(new BigDecimal("150"), new BigDecimal("120"), new BigDecimal("140"), BigDecimal.TEN)).isNull();
        assertThat(CostService.shortfall(BigDecimal.ONE, null, null, BigDecimal.TEN)).isNull();
    }
}
