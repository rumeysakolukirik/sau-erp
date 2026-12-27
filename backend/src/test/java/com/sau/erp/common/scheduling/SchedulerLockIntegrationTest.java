package com.sau.erp.common.scheduling;

import com.sau.erp.inbox.service.InboxScheduler;
import com.sau.erp.support.IntegrationTestBase;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** Zamanlanmış görev kilidi (ShedLock, V19). İki uygulama kopyası, aynı veritabanına bağlı iki Spring context'idir. */
class SchedulerLockIntegrationTest extends IntegrationTestBase {

    private static final AtomicInteger RUNS = new AtomicInteger();

    static class Task {

        @SchedulerLock(name = "test-uzun-kilit", lockAtLeastFor = "PT1M", lockAtMostFor = "PT5M")
        void held() {
            RUNS.incrementAndGet();
        }

        @SchedulerLock(name = "test-kisa-kilit", lockAtMostFor = "PT5M")
        void released() throws InterruptedException {
            RUNS.incrementAndGet();
            Thread.sleep(300);
        }
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired InboxScheduler inboxScheduler;

    private AnnotationConfigApplicationContext first;
    private AnnotationConfigApplicationContext second;

    @BeforeEach
    void iki_kopya_baslat() {
        jdbc.update("delete from shedlock where name like 'test-%'");
        RUNS.set(0);
        first = copy();
        second = copy();
    }

    @AfterEach
    void kopyalari_kapat() {
        first.close();
        second.close();
    }

    @Test
    void ayni_anda_uyanan_iki_kopyadan_yalnizca_biri_calisir() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<?>> calls = new ArrayList<>();
            for (var copy : List.of(first, second)) {
                calls.add(pool.submit(() -> {
                    start.await();
                    copy.getBean(Task.class).released();
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> call : calls) {
                call.get(10, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(RUNS).hasValue(1);
    }

    @Test
    void birkac_saniye_sonra_uyanan_kopya_ayni_isi_yinelemez() {
        first.getBean(Task.class).held();
        second.getBean(Task.class).held();
        assertThat(RUNS).hasValue(1);
    }

    @Test
    void en_az_sure_verilmeyen_gorev_bitince_diger_kopyaya_acilir() throws Exception {
        first.getBean(Task.class).released();
        second.getBean(Task.class).released();
        assertThat(RUNS).hasValue(2);
    }

    @Test
    void coken_kopyanin_kilidi_suresi_dolunca_acilir() {
        jdbc.update("""
                insert into shedlock (name, lock_until, locked_at, locked_by)
                values ('test-uzun-kilit', timezone('utc', now()) + interval '1 minute', timezone('utc', now()), 'coken-kopya')""");
        first.getBean(Task.class).held();
        assertThat(RUNS).hasValue(0);

        jdbc.update("update shedlock set lock_until = timezone('utc', now()) - interval '1 second' where name = 'test-uzun-kilit'");
        second.getBean(Task.class).held();
        assertThat(RUNS).hasValue(1);
    }

    @Test
    void uygulamadaki_gorev_kilit_satirini_yazar() {
        jdbc.update("delete from shedlock where name = 'invoice-auto-accept'");
        inboxScheduler.autoAccept();
        assertThat(jdbc.queryForObject("select lock_until > timezone('utc', now()) from shedlock where name = 'invoice-auto-accept'",
                Boolean.class)).isTrue();
    }

    @Test
    void her_zamanlanmis_gorevin_kendi_kilidi_vardir() {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Component.class));
        List<String> unlocked = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (var bean : scanner.findCandidateComponents("com.sau.erp")) {
            Class<?> type = ClassUtils.resolveClassName(bean.getBeanClassName(), null);
            for (Method m : type.getDeclaredMethods()) {
                if (AnnotatedElementUtils.getMergedRepeatableAnnotations(m, Scheduled.class).isEmpty()) {
                    continue;
                }
                SchedulerLock lock = m.getAnnotation(SchedulerLock.class);
                if (lock == null) {
                    unlocked.add(type.getSimpleName() + "." + m.getName());
                } else {
                    names.add(lock.name());
                }
            }
        }
        assertThat(unlocked).isEmpty();
        assertThat(names).hasSizeGreaterThanOrEqualTo(12).doesNotHaveDuplicates();
    }

    private AnnotationConfigApplicationContext copy() {
        var context = new AnnotationConfigApplicationContext();
        context.registerBean(JdbcTemplate.class, () -> jdbc);
        context.register(SchedulerLockConfig.class, Task.class);
        context.refresh();
        return context;
    }
}
