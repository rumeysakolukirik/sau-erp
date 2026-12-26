package com.sau.erp.radar;

import com.sau.erp.radar.PriceRiseRule.Purchase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Sessiz zam (KR-02) ve numara benzerliği (KR-04) hesapları. */
class RadarRulesTest {

    private static final LocalDate JAN = LocalDate.of(2027, 1, 1);
    private static final BigDecimal MIN = new BigDecimal("500");
    private final PriceRiseRule rule = new PriceRiseRule(new BigDecimal("5"), new BigDecimal("2.2"));

    private static Purchase buy(long id, LocalDate day, String price, String quantity) {
        return new Purchase(id, "F" + id, day, new BigDecimal(price), new BigDecimal(quantity), BigDecimal.ONE);
    }

    @Test
    void uc_ay_sonra_108_olagan_118_zam_sayilir_ve_once_izlenir() {
        LocalDate apr = LocalDate.of(2027, 4, 1);
        assertThat(rule.expected(new BigDecimal("100"), JAN, apr)).isBetween(new BigDecimal("106"), new BigDecimal("107"));
        assertThat(rule.find(List.of(buy(1, JAN, "100", "10"), buy(2, apr, "108", "10")), null)).isEmpty();
        var rise = rule.find(List.of(buy(1, JAN, "100", "10"), buy(2, apr, "118", "10")), null).orElseThrow();
        assertThat(rise.watching(MIN)).isTrue();
        assertThat(rise.impactTry()).isBetween(new BigDecimal("110"), new BigDecimal("120"));
    }

    @Test
    void zam_surerse_veya_etkisi_buyukse_bulguya_donusur_eski_fiyata_donerse_kapanir() {
        Purchase first = buy(1, JAN, "100", "10");
        Purchase high = buy(2, JAN.plusDays(10), "120", "10");
        assertThat(rule.find(List.of(first, high, buy(3, JAN.plusDays(20), "120", "10")), null).orElseThrow())
                .satisfies(r -> assertThat(r.watching(MIN)).isFalse())
                .satisfies(r -> assertThat(r.first().docId()).isEqualTo(2))
                .satisfies(r -> assertThat(r.last().docId()).isEqualTo(3));
        assertThat(rule.find(List.of(first, buy(2, JAN.plusDays(10), "120", "1000")), null).orElseThrow().watching(MIN)).isFalse();
        assertThat(rule.find(List.of(first, high, buy(3, JAN.plusDays(20), "101", "10")), null)).isEmpty();
    }

    @Test
    void kullanicinin_kapattigi_fiyat_yeni_olagan_fiyat_olur() {
        List<Purchase> purchases = List.of(buy(1, JAN, "100", "10"), buy(2, JAN.plusDays(10), "120", "10"),
                buy(3, JAN.plusDays(20), "121", "10"));
        assertThat(rule.find(purchases, 2L)).isEmpty();
        assertThat(rule.find(purchases, null)).isPresent();
    }

    @ParameterizedTest
    @CsvSource({"ABC2027000000123,ABC2027000000132,true", "ABC2027000000123,ABC-2027000000123,true",
            "A123,A1234,true", "ABC2027000000123,ABC2027000000999,false", "ABC2027000000123,XYZ2027000000123,false"})
    void numara_en_cok_iki_karakter_farkliysa_benzerdir(String a, String b, boolean similar) {
        assertThat(SimilarNumber.similar(a, b)).isEqualTo(similar);
    }
}
