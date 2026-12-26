package com.sau.erp.common.ratelimit;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RateLimitPropertiesTest {

    @Test
    void siniri_yazilmayan_grup_acilista_hata_verir() {
        assertThatThrownBy(() -> new RateLimitProperties(true, Map.of(RateLimitGroup.EXPORT, 20)))
                .hasMessageContaining("CLIENT_ERROR");
    }

    @Test
    void sifir_sinir_kabul_edilmez() {
        assertThatThrownBy(() -> new RateLimitProperties(true, Map.of(RateLimitGroup.CLIENT_ERROR, 10,
                RateLimitGroup.EXPORT, 0, RateLimitGroup.REPORT, 60, RateLimitGroup.SEARCH, 120)))
                .hasMessageContaining("EXPORT");
    }
}
