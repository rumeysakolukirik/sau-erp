package com.sau.erp.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetupTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.PostgreSQLContainer;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

/**
 * Entegrasyon testlerinin ortak tabanı: tek bir PostgreSQL container'ı ve tek Spring context'i
 * tüm test sınıflarınca paylaşılır (hız için). Veritabanı sınıflar arasında temizlenmez;
 * testler birbirinden bağımsız veri (farklı kod / VKN) kullanmalıdır.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegrationTestBase {

    @ServiceConnection
    protected static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    /** Bellek içi gerçek SMTP sunucusu: e-postalar ağ üzerinden, SMTP ile gönderilir. */
    protected static final GreenMail SMTP = new GreenMail(ServerSetupTest.SMTP.dynamicPort());

    /** Fatura posta kutusu; giden e-postaları sayan testleri etkilemesin diye ayrı sunucu. */
    protected static final GreenMail MAILBOX = new GreenMail(ServerSetupTest.IMAP.dynamicPort());

    static {
        MAILBOX.start();
        POSTGRES.start();
        SMTP.start();
    }

    @DynamicPropertySource
    static void mailProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.mail.host", () -> "127.0.0.1");
        registry.add("spring.mail.port", () -> SMTP.getSmtp().getPort());
        registry.add("erp.mail.inbox.host", () -> "127.0.0.1");
        registry.add("erp.mail.inbox.port", () -> MAILBOX.getImap().getPort());
        registry.add("erp.mail.inbox.ssl", () -> "false");
        registry.add("erp.mail.inbox.username", () -> "faturalar");
        registry.add("erp.mail.inbox.password", () -> "kutu-sifresi");
        // GreenMail'in sertifikası kendinden imzalıdır; sertifika denetimi üretim ayarında açık kalır
        registry.add("spring.mail.properties.mail.smtp.starttls.enable", () -> "false");
    }

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper json;

    /** Keycloak token'ını taklit eder: kullanıcı adı ve uygulama rolleri. */
    protected static RequestPostProcessor user(String username, String... roles) {
        UUID subject = UUID.nameUUIDFromBytes(username.getBytes(StandardCharsets.UTF_8));
        return jwt()
                .jwt(j -> j.subject(subject.toString())
                        .claim("preferred_username", username)
                        .claim("name", username))
                .authorities(Arrays.stream(roles)
                        .map(r -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + r))
                        .toList());
    }

    protected String toJson(Object value) throws Exception {
        return json.writeValueAsString(value);
    }
}
