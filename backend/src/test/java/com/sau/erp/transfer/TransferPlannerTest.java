package com.sau.erp.transfer;

import com.sau.erp.transfer.service.TransferPlanner;
import com.sau.erp.transfer.service.TransferPlanner.Lot;
import com.sau.erp.transfer.service.TransferPlanner.Proposal;
import com.sau.erp.transfer.service.TransferPlanner.Route;
import com.sau.erp.transfer.service.TransferPlanner.Shelf;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** İş analizi 5.8 örneği ve sınır durumları (SKT-03, TRF-01). */
class TransferPlannerTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 1, 4);
    private static final long A = 1;
    private static final long B = 2;
    private static final long C = 3;

    private final TransferPlanner planner = new TransferPlanner(TODAY, 0);

    private static Lot lot(long id, int days, int quantity) {
        return new Lot(id, TODAY.plusDays(days), BigDecimal.valueOf(quantity));
    }

    private static Shelf shelf(long branch, long region, double sales, Lot... lots) {
        return new Shelf(branch, region, BigDecimal.valueOf(sales), List.of(lots));
    }

    private static List<Proposal> plan(TransferPlanner planner, Shelf... shelves) {
        return planner.plan(List.of(shelves), 10, BigDecimal.ZERO, Set.of());
    }

    @Test
    void a_subesinde_75_koli_kalir_b_subesine_70_koli_onerilir() {
        Shelf a = shelf(A, 1, 5, lot(10, 9, 120));
        Shelf b = shelf(B, 1, 10, lot(10, 9, 20));

        var forecast = planner.forecast(a).get(0);
        assertThat(forecast.sellable()).isEqualByComparingTo("45");
        assertThat(forecast.leftover()).isEqualByComparingTo("75");

        List<Proposal> proposals = plan(planner, a, b);
        assertThat(proposals).hasSize(1);
        Proposal p = proposals.get(0);
        assertThat(p.fromWarehouseId()).isEqualTo(A);
        assertThat(p.toWarehouseId()).isEqualTo(B);
        assertThat(p.quantity()).isEqualByComparingTo("70");
        assertThat(p.wasteBefore()).isEqualByComparingTo("75");
        assertThat(p.wasteAfter()).isEqualByComparingTo("5");
    }

    @Test
    void yolda_gecen_gun_alicinin_satis_gununden_duser() {
        Proposal p = plan(new TransferPlanner(TODAY, 3), shelf(A, 1, 5, lot(10, 9, 120)), shelf(B, 1, 10)).get(0);
        assertThat(p.quantity()).isEqualByComparingTo("60");
        assertThat(plan(new TransferPlanner(TODAY, 9), shelf(A, 1, 5, lot(10, 9, 120)), shelf(B, 1, 10))).isEmpty();
    }

    @Test
    void baska_bolgeye_ve_kendisi_de_satamayan_subeye_oneri_cikmaz() {
        Shelf a = shelf(A, 1, 5, lot(10, 9, 120));
        assertThat(plan(planner, a, shelf(B, 2, 10))).isEmpty();
        assertThat(plan(planner, a, shelf(B, 1, 2, lot(11, 9, 40)))).isEmpty();
    }

    @Test
    void alicinin_daha_ileri_tarihli_mali_da_elde_kalmaz() {
        // B, 12 günde 120 satar ve ileri tarihli 100 kolisi var: yalnızca 20 koliye yer vardır
        Proposal p = plan(planner, shelf(A, 1, 5, lot(10, 9, 120)), shelf(B, 1, 10, lot(12, 12, 100))).get(0);
        assertThat(p.quantity()).isEqualByComparingTo("20");
    }

    @Test
    void kalan_miktar_ikinci_subeye_dagitilir() {
        List<Proposal> p = plan(planner, shelf(A, 1, 5, lot(10, 9, 120)), shelf(B, 1, 5), shelf(C, 1, 6));
        assertThat(p).extracting(Proposal::toWarehouseId).containsExactly(C, B);
        assertThat(p.get(0).quantity()).isEqualByComparingTo("54");
        assertThat(p.get(1).quantity()).isEqualByComparingTo("21");
        assertThat(p.get(1).wasteAfter()).isEqualByComparingTo("0");
    }

    @Test
    void once_yakin_tarihli_parti_satilir() {
        var f = planner.forecast(shelf(A, 1, 10, lot(2, 8, 60), lot(1, 3, 40)));
        assertThat(f).extracting(x -> x.lot().id()).containsExactly(1L, 2L);
        assertThat(f.get(0).leftover()).isEqualByComparingTo("10");
        assertThat(f.get(1).leftover()).isEqualByComparingTo("10");
    }

    @Test
    void tasima_masrafini_karsilamayan_tarihi_uzak_ve_reddedilen_yol_onerilmez() {
        Shelf a = shelf(A, 1, 5, lot(10, 9, 50));
        Shelf b = shelf(B, 1, 10);
        assertThat(planner.plan(List.of(a, b), 10, BigDecimal.valueOf(5), Set.of())).hasSize(1);
        assertThat(planner.plan(List.of(a, b), 10, BigDecimal.valueOf(6), Set.of())).isEmpty();
        assertThat(planner.plan(List.of(a, b), 8, BigDecimal.ZERO, Set.of())).isEmpty();
        assertThat(planner.plan(List.of(a, b, shelf(C, 1, 2)), 10, BigDecimal.ZERO, Set.of(new Route(10, A, B))))
                .extracting(Proposal::toWarehouseId).containsExactly(C);
    }

    @Test
    void tarihi_gecen_parti_hesaba_girmez() {
        assertThat(planner.forecast(shelf(A, 1, 5, lot(10, -1, 120)))).isEmpty();
    }
}
