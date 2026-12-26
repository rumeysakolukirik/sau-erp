package com.sau.erp.radar;

import com.sau.erp.radar.RadarScanService.Trigger;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Gece taraması (03:00, otomatik kabul görevinden sonra) ve belge onayından sonraki tarama. */
@Component
@ConditionalOnProperty(name = "erp.radar.scheduler-enabled", matchIfMissing = true)
class RadarScheduler {

    private final RadarRunner runner;

    RadarScheduler(RadarRunner runner) {
        this.runner = runner;
    }

    @Scheduled(cron = "${erp.scheduler.radar-cron:0 0 3 * * *}", zone = "Europe/Istanbul")
    void nightly() {
        runner.run(Trigger.NIGHTLY);
    }

    @Scheduled(fixedDelayString = "${erp.radar.document-delay-ms:10000}", initialDelayString = "${erp.radar.document-delay-ms:10000}")
    void afterDocuments() {
        runner.runIfRequested();
    }
}
