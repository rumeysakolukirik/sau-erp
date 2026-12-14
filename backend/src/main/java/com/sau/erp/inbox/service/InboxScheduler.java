package com.sau.erp.inbox.service;

import com.sau.erp.invoice.service.InvoiceLifecycleService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;

/** Günlük görev: 8 günlük yanıt süresi dolan ticari faturalar (gelen ve giden) kabul edilmiş sayılır (BR-11). */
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
    public void autoAccept() {
        int incoming = inbox.autoAcceptExpired(LocalDate.now(InboxService.TR));
        int outgoing = invoices.autoAcceptExpiredSales(Instant.now());
        log.info("Otomatik kabul görevi: gelen={} giden={}", incoming, outgoing);
    }
}
