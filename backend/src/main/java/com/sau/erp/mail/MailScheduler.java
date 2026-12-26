package com.sau.erp.mail;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;

/** E-posta kuyruğu, günlük özet (EPS-03) ve vade hatırlatma taslakları (EPS-02) için zamanlanmış görevler. */
@Component
@ConditionalOnProperty(name = "erp.mail.scheduler-enabled", matchIfMissing = true)
class MailScheduler {

    private static final ZoneId TR = ZoneId.of("Europe/Istanbul");

    private final EmailDispatcher dispatcher;
    private final NotificationService notifications;
    private final ReminderService reminders;

    MailScheduler(EmailDispatcher dispatcher, NotificationService notifications, ReminderService reminders) {
        this.dispatcher = dispatcher;
        this.notifications = notifications;
        this.reminders = reminders;
    }

    @Scheduled(fixedDelayString = "${erp.mail.dispatch-delay-ms:15000}", initialDelayString = "${erp.mail.dispatch-delay-ms:15000}")
    @SchedulerLock(name = "email-dispatch", lockAtLeastFor = "PT10S", lockAtMostFor = "PT5M")
    void dispatch() {
        dispatcher.dispatchDue();
    }

    /** Özetten önce çalışır ki yeni taslaklar o sabahın özetinde görünsün. */
    @Scheduled(cron = "${erp.scheduler.reminder-cron:0 0 8 * * *}", zone = "Europe/Istanbul")
    @SchedulerLock(name = "due-reminders", lockAtLeastFor = "PT5M")
    void prepareReminders() {
        reminders.prepare(LocalDate.now(TR));
    }

    @Scheduled(cron = "${erp.scheduler.daily-summary-cron:0 30 8 * * *}", zone = "Europe/Istanbul")
    @SchedulerLock(name = "daily-summary", lockAtLeastFor = "PT5M")
    void dailySummary() {
        notifications.sendDailySummaries(LocalDate.now(TR));
    }
}
