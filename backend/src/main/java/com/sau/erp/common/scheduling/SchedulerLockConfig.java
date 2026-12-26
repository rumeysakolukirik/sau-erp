package com.sau.erp.common.scheduling;

import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Zamanlanmış görevi, çalışan uygulama kopyalarından yalnızca biri yapar (ShedLock, tablo: shedlock).
 *
 * <p>Bu kilit boşa yapılan çift işi önler; verinin doğruluğu ona bağlı değildir. Çift kaydı yine işin kendi
 * korumaları engeller (SKIP LOCKED, advisory lock, @Version, tekil anahtar).
 *
 * <p>{@code lockAtLeastFor}: iş kısa sürse de kilit bu kadar tutulur, birkaç saniye sonra uyanan kopya işi yinelemez.
 * Aralıklı görevde aralıktan biraz kısa seçilir. {@code lockAtMostFor}: kopya çökerse kilit bu süre sonunda açılır.
 */
@Configuration
@EnableSchedulerLock(defaultLockAtMostFor = "PT30M")
class SchedulerLockConfig {

    @Bean
    LockProvider lockProvider(JdbcTemplate jdbc) {
        return new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder()
                .withJdbcTemplate(jdbc)
                .usingDbTime()
                .build());
    }
}
