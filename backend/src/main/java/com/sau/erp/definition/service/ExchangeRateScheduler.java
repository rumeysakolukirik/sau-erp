package com.sau.erp.definition.service;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * TCMB kuru iş günleri 15.30'da açıklar. 16.00'da alınır; gelmediyse 17.00 ve 18.00'de yeniden denenir. Açılıştaki
 * çalışma, uygulama kapalıyken kaçan günleri tamamlar.
 */
@Component
@ConditionalOnProperty(name = "erp.exchange-rate.scheduler-enabled", matchIfMissing = true)
class ExchangeRateScheduler {

    private static final String ZONE = "Europe/Istanbul";

    private final ExchangeRateService rates;

    ExchangeRateScheduler(ExchangeRateService rates) {
        this.rates = rates;
    }

    @Scheduled(cron = "${erp.scheduler.exchange-rate-cron:0 0 16-18 * * MON-FRI}", zone = ZONE)
    @Scheduled(initialDelayString = "${erp.exchange-rate.startup-delay-ms:15000}")
    @SchedulerLock(name = "exchange-rate-refresh", lockAtLeastFor = "PT5M")
    void refresh() {
        rates.refresh(LocalDate.now(ZoneId.of(ZONE)));
    }
}
