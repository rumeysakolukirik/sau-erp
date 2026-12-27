package com.sau.erp.transfer.service;

import com.sau.erp.stock.service.LotService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/** Gece önerileri tazeler (radar taramasından önce) ve yanıtsız kalan önerileri yöneticiye geçirir. */
@Component
@ConditionalOnProperty(name = "erp.transfer.scheduler-enabled", matchIfMissing = true)
class TransferScheduler {

    private final TransferProposalService proposals;

    TransferScheduler(TransferProposalService proposals) {
        this.proposals = proposals;
    }

    @Scheduled(cron = "${erp.scheduler.transfer-cron:0 45 2 * * *}", zone = "Europe/Istanbul")
    @SchedulerLock(name = "transfer-proposals", lockAtLeastFor = "PT5M")
    void nightly() {
        proposals.refresh(LotService.today());
    }

    @Scheduled(fixedDelayString = "${erp.transfer.escalation-delay-ms:600000}", initialDelayString = "${erp.transfer.escalation-delay-ms:60000}")
    @SchedulerLock(name = "transfer-escalation", lockAtLeastFor = "PT8M")
    void overdue() {
        proposals.escalateOverdue(Instant.now());
    }
}
