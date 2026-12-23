package com.sau.erp.radar;

import com.sau.erp.audit.AuditService.AuditedEvent;
import com.sau.erp.radar.RadarScanService.Trigger;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Taramayı başlatır. Belge onaylanınca yalnızca "tarama gerekli" işareti konur; taramayı birkaç saniye sonra
 * zamanlanmış görev yapar. Böylece onay işlemi beklemez, art arda gelen onaylar tek taramada toplanır ve
 * radardaki bir hata belge onayını bozamaz.
 */
@Component
public class RadarRunner {

    private static final Logger log = LogManager.getLogger(RadarRunner.class);
    private static final Set<String> DOCUMENTS = Set.of("INVOICE", "DESPATCH", "INBOX", "PAYMENT", "BRANCH_SALES", "BRANCH_TRANSFER");

    private final RadarScanService service;
    /** Açılışta bir kez taranır: uygulama gece kapalıysa bulgular yine güncel olur. */
    private final AtomicBoolean requested = new AtomicBoolean(true);

    RadarRunner(RadarScanService service) {
        this.service = service;
    }

    @TransactionalEventListener
    void onDocument(AuditedEvent e) {
        if (DOCUMENTS.contains(e.entityType())) {
            requested.set(true);
        }
    }

    void runIfRequested() {
        if (requested.getAndSet(false)) {
            run(Trigger.DOCUMENT);
        }
    }

    /** @return tarama başarılı mı; hata radar_scan tablosuna yazılır */
    public boolean run(Trigger trigger) {
        Instant started = Instant.now();
        try {
            service.scan(trigger, LocalDate.now(ZoneId.of("Europe/Istanbul")));
            return true;
        } catch (RuntimeException e) {
            log.error("Radar taraması başarısız ({})", trigger, e);
            service.recordFailure(trigger, started, e.getClass().getSimpleName() + ": " + e.getMessage());
            return false;
        }
    }
}
