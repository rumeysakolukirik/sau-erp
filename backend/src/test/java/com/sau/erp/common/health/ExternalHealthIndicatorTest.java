package com.sau.erp.common.health;

import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Health;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class ExternalHealthIndicatorTest {

    @Test
    void sik_sorulsa_da_dis_sunucuya_bir_kez_baglanilir() {
        AtomicInteger checks = new AtomicInteger();
        var indicator = new ExternalHealthIndicator() {
            @Override
            protected Health check() {
                checks.incrementAndGet();
                throw new IllegalStateException("kapalı");
            }
        };
        for (int i = 0; i < 5; i++) {
            assertThat(indicator.health().getStatus()).isEqualTo(ExternalHealthIndicator.UNREACHABLE);
        }
        assertThat(checks).hasValue(1);
        assertThat(indicator.health().getDetails()).containsEntry("neden", "kapalı").containsKey("denendi");
    }
}
