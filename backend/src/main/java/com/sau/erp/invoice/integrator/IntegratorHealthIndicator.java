package com.sau.erp.invoice.integrator;

import com.sau.erp.common.health.ExternalHealthIndicator;
import org.springframework.boot.actuate.health.Health;
import org.springframework.stereotype.Component;

/** e-Fatura entegratörüne ulaşılabiliyor mu; belge göndermez. */
@Component
class IntegratorHealthIndicator extends ExternalHealthIndicator {

    private final IntegratorClient client;

    IntegratorHealthIndicator(IntegratorClient client) {
        this.client = client;
    }

    @Override
    protected Health check() {
        client.checkConnection();
        return Health.up().withDetail("saglayici", client.name()).build();
    }
}
