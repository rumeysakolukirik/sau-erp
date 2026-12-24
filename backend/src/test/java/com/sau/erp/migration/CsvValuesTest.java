package com.sau.erp.migration;

import com.sau.erp.common.csv.CsvValues;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CsvValuesTest {

    @Test
    void turkce_ve_noktali_sayilar() {
        assertThat(CsvValues.decimal("1.234,56")).isEqualByComparingTo("1234.56");
        assertThat(CsvValues.decimal("1234.56")).isEqualByComparingTo("1234.56");
        assertThat(CsvValues.decimal(" 15 000,5 ")).isEqualByComparingTo("15000.5");
        assertThat(CsvValues.decimal("-200")).isEqualByComparingTo(new BigDecimal("-200"));
        assertThat(CsvValues.decimal("")).isNull();
        assertThatThrownBy(() -> CsvValues.decimal("12a")).hasMessageContaining("Sayı okunamadı");
    }

    @Test
    void binlik_mi_ondalik_mi_belli_olmayan_sayi_tahmin_edilmez() {
        assertThatThrownBy(() -> CsvValues.decimal("1.500")).hasMessageContaining("1500").hasMessageContaining("virgülle");
        assertThatThrownBy(() -> CsvValues.decimal("-12.750")).hasMessageContaining("binlik mi");
        assertThatThrownBy(() -> CsvValues.decimal("1.234.567")).hasMessageContaining("1234567");
        assertThatThrownBy(() -> CsvValues.decimal("1,234.56")).hasMessageContaining("Sayı okunamadı");
        // Tek anlamlı yazımlar okunmaya devam eder
        assertThat(CsvValues.decimal("1.500,00")).isEqualByComparingTo("1500");
        assertThat(CsvValues.decimal("0.125")).isEqualByComparingTo("0.125");
        assertThat(CsvValues.decimal("95.5")).isEqualByComparingTo("95.5");
        assertThat(CsvValues.decimal("1500.250")).isEqualByComparingTo("1500.25");
    }

    @Test
    void tarih_bicimleri() {
        assertThat(CsvValues.date("31.12.2026")).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(CsvValues.date("1.2.2027")).isEqualTo(LocalDate.of(2027, 2, 1));
        assertThat(CsvValues.date("2027-02-01")).isEqualTo(LocalDate.of(2027, 2, 1));
        assertThat(CsvValues.date("01/02/2027")).isEqualTo(LocalDate.of(2027, 2, 1));
        assertThatThrownBy(() -> CsvValues.date("31.02.2027")).hasMessageContaining("Tarih okunamadı");
    }

    @Test
    void anahtar_ve_evet_hayir() {
        assertThat(CsvValues.key("Müşteri")).isEqualTo("MUSTERI");
        assertThat(CsvValues.key("tedarikçi")).isEqualTo("TEDARIKCI");
        assertThat(CsvValues.key("Gerçek")).isEqualTo("GERCEK");
        assertThat(CsvValues.header("Vade Gün")).isEqualTo("vade_gun");
        assertThat(CsvValues.bool("Evet")).isTrue();
        assertThat(CsvValues.bool("h")).isFalse();
        assertThat(CsvValues.bool("")).isNull();
    }
}
