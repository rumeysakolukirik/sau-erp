package com.sau.erp.inbox.service;

import com.sau.erp.invoice.service.InvoiceLifecycleService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;

/** Günlük görevler: süresi dolan ticari faturalar kabul edilmiş sayılır (BR-11), süresi yaklaşanlar hatırlatılır (AKS-01). */
@Component
public class InboxScheduler {

    private static final Logger log = LogManager.getLogger(InboxScheduler.class);

    private final InboxDecisionService inbox;
    private final InvoiceLifecycleService invoices;

    public InboxScheduler(InboxDecisionService inbox, InvoiceLifecycleService invoices) {
        this.inbox = inbox;
        this.invoices = invoices;
    }

    @Scheduled(cron = "${erp.scheduler.auto-accept-cron:0 15 2 * * *}", zone = "Europe/Istanbul")
    @SchedulerLock(name = "invoice-auto-accept", lockAtLeastFor = "PT5M")
    public void autoAccept() {
        int incoming = inbox.autoAcceptExpired(LocalDate.now(InboxService.TR));
        int outgoing = invoices.autoAcceptExpiredSales(Instant.now());
        log.info("Otomatik kabul görevi: gelen={} giden={}", incoming, outgoing);
    }

    @Scheduled(cron = "${erp.scheduler.inbox-reminder-cron:0 10 8 * * *}", zone = "Europe/Istanbul")
    @SchedulerLock(name = "inbox-deadline-reminders", lockAtLeastFor = "PT5M")
    public void remindDeadlines() {
        for (Long id : inbox.findDueSoon(LocalDate.now(InboxService.TR))) {
            try {
                inbox.remindDeadline(id);
            } catch (RuntimeException e) {
                log.error("Yanıt süresi hatırlatması yapılamadı: gelen fatura id={}", id, e);
            }
        }
    }
}
