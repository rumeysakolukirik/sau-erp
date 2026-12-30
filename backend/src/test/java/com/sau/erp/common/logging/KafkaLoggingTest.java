package com.sau.erp.common.logging;

import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.ConfigurationSource;
import org.apache.logging.log4j.core.config.xml.XmlConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/** Kafka yalnızca log taşır: kapalı olması uygulamayı yavaşlatmamalıdır (log4j2-spring.xml, "kafka" profili). */
class KafkaLoggingTest {

    /** Spring Boot'un, {@code <SpringProfile>} etiketleri için ortamı LoggerContext'e koyduğu anahtar. */
    private static final String ENVIRONMENT_KEY = "org.springframework.boot.logging.log4j2.Log4J2LoggingSystem.environment";

    @Test
    void kafka_kapaliyken_log_yazan_is_parcacigi_beklemez() throws Exception {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("docker", "kafka");
        LoggerContext context = new LoggerContext("kafka-kapali");
        context.putObject(ENVIRONMENT_KEY, environment);
        try {
            context.start(new XmlConfiguration(context, new ConfigurationSource(
                    new ByteArrayInputStream(configuration().getBytes(StandardCharsets.UTF_8)))));
            assertThat(context.getConfiguration().getRootLogger().getAppenders()).containsOnlyKeys("KafkaAsync");
            Logger logger = context.getLogger("kafka-kapali");

            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
                for (int i = 0; i < 200; i++) {
                    logger.info("istek {}", i);
                }
            });
        } finally {
            context.stop(1, TimeUnit.SECONDS);
        }
    }

    /** Gerçek ayar dosyası; yalnızca Kafka adresi kapalı bir porta çevrilir, kuyruk küçültülür, konsol çıkışı kaldırılır. */
    private static String configuration() throws Exception {
        try (InputStream in = KafkaLoggingTest.class.getResourceAsStream("/log4j2-spring.xml")) {
            String xml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            String changed = xml.replace("${env:KAFKA_BOOTSTRAP_SERVERS:-kafka:9092}", "localhost:1")
                    .replace("bufferSize=\"8192\"", "bufferSize=\"4\"")
                    .replaceAll("<AppenderRef ref=\"JsonConsole\"/>\\s*<AppenderRef ref=\"KafkaAsync\"/>", "<AppenderRef ref=\"KafkaAsync\"/>");
            assertThat(changed).contains("localhost:1").contains("bufferSize=\"4\"");
            return changed;
        }
    }
}
