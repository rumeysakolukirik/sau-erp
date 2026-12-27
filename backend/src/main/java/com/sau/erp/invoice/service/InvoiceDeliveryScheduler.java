package com.sau.erp.invoice.service;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Yoldaki faturaların durumunu düzenli aralıklarla sorgular (ENT-01). */
@Component
@ConditionalOnProperty(name = "erp.integrator.scheduler-enabled", matchIfMissing = true)
class InvoiceDeliveryScheduler {

    private final InvoiceDeliveryService delivery;

    InvoiceDeliveryScheduler(InvoiceDeliveryService delivery) {
        this.delivery = delivery;
    }

    @Scheduled(fixedDelayString = "${erp.integrator.check-delay-ms:30000}", initialDelayString = "${erp.integrator.check-delay-ms:30000}")
    @SchedulerLock(name = "invoice-delivery-check", lockAtLeastFor = "PT25S", lockAtMostFor = "PT10M")
    void checkOpen() {
        delivery.checkOpen();
    }
}
