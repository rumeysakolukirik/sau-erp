package com.sau.erp.finance.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class ExchangeDifferenceTest {

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    @Test
    void fark_kapanan_tutarla_kur_farkinin_carpimidir() {
        assertThat(ExchangeDifferenceService.differenceTry(bd("100"), bd("0"), bd("35"), bd("0"), bd("30")))
                .isEqualByComparingTo("500.00");
        assertThat(ExchangeDifferenceService.differenceTry(bd("100"), bd("0"), bd("30"), bd("0"), bd("30")))
                .isEqualByComparingTo("0");
    }

    @Test
    void parca_parca_kapanan_faturada_kurus_kaybolmaz() {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal before = BigDecimal.ZERO;
        for (String part : new String[]{"33.33", "33.33", "33.34"}) {
            total = total.add(ExchangeDifferenceService.differenceTry(bd(part), before, bd("35.123457"), before, bd("30.987651")));
            before = before.add(bd(part));
        }
        assertThat(total).isEqualByComparingTo(
                ExchangeDifferenceService.differenceTry(bd("100"), bd("0"), bd("35.123457"), bd("0"), bd("30.987651")));
    }
}
