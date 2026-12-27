package com.sau.erp.inbox.service;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** İletilemeyen kabul/ret yanıtlarını yeniden dener (ENT-03). */
@Component
@ConditionalOnProperty(name = "erp.integrator.scheduler-enabled", matchIfMissing = true)
class InboxResponseScheduler {

    private final InboxResponseService responses;

    InboxResponseScheduler(InboxResponseService responses) {
        this.responses = responses;
    }

    @Scheduled(fixedDelayString = "${erp.integrator.check-delay-ms:30000}", initialDelayString = "${erp.integrator.check-delay-ms:30000}")
    @SchedulerLock(name = "inbox-response-delivery", lockAtLeastFor = "PT25S", lockAtMostFor = "PT10M")
    void deliverDue() {
        responses.deliverDue();
    }
}
