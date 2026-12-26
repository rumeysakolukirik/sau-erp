package com.sau.erp.invoice.integrator;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Entegratör simülatörü. Gerçek entegratörde yaşanabilecek durumları alıcının VKN'sine göre canlandırır
 * (application.yml, erp.integrator.mock). Listede olmayan alıcıya belge sorunsuz ve hemen ulaşır.
 *
 * <p>Ayrı bir sistemi taklit ettiği için gördüğü belgeleri kendi tablosunda tutar: ERP'de geri alınan bir işlem,
 * entegratöre çoktan ulaşmış belgeyi geri alamaz.
 */
@Component
@EnableConfigurationProperties(MockIntegratorClient.Scenarios.class)
public class MockIntegratorClient implements IntegratorClient {

    /**
     * @param failTaxIds         belge geri çevrilir
     * @param slowTaxIds         belge alınır, alıcıya slowDelivery kadar sonra ulaşır
     * @param lostResponseTaxIds belge alınır ama ilk gönderimin yanıtı ERP'ye ulaşmaz
     * @param lostRequestTaxIds  ilk gönderim entegratöre hiç ulaşmaz
     */
    @ConfigurationProperties("erp.integrator.mock")
    public record Scenarios(@DefaultValue Set<String> failTaxIds, @DefaultValue Set<String> slowTaxIds,
                            @DefaultValue("5m") Duration slowDelivery, @DefaultValue Set<String> lostResponseTaxIds,
                            @DefaultValue Set<String> lostRequestTaxIds) {
    }

    private static final Logger log = LogManager.getLogger(MockIntegratorClient.class);

    private final Scenarios scenarios;
    private final JdbcTemplate jdbc;
    private volatile boolean offline;

    public MockIntegratorClient(Scenarios scenarios, JdbcTemplate jdbc) {
        this.scenarios = scenarios;
        this.jdbc = jdbc;
    }

    /** Entegratörün tamamen kapalı olduğu durumu dener. */
    public void setOffline(boolean offline) {
        this.offline = offline;
    }

    @Override
    public String name() {
        return "MOCK";
    }

    @Override
    public SendResult send(String documentKind, String receiverTaxId, String receiverAlias, UUID ettn, String ublXml) {
        requireOnline();
        if (scenarios.failTaxIds().contains(receiverTaxId)) {
            log.warn("MOCK entegratör: gönderim reddedildi ettn={} alıcı={}", ettn, receiverTaxId);
            return new SendResult(false, null, "1163", "Alıcı posta kutusu bulunamadı (mock hata)");
        }
        if (ublXml == null || !ublXml.contains(ettn.toString())) {
            return new SendResult(false, null, "1150", "UBL belgesi ETTN içermiyor");
        }
        boolean firstRequest = jdbc.queryForObject("select count(*) from mock_integrator_document where ettn = ?",
                Integer.class, ettn) == 0;
        boolean lost = firstRequest && scenarios.lostRequestTaxIds().contains(receiverTaxId);
        Instant deliverAt = scenarios.slowTaxIds().contains(receiverTaxId)
                ? Instant.now().plus(scenarios.slowDelivery()) : Instant.now();
        // Daha önce alınmış ETTN için hiçbir satır değişmez: belge alıcıya ikinci kez iletilmez
        jdbc.update("""
                insert into mock_integrator_document (ettn, envelope_id, receiver_tax_id, received, deliveries, deliver_at)
                values (?, ?, ?, ?, ?, ?)
                on conflict (ettn) do update set received = true, deliveries = mock_integrator_document.deliveries + 1,
                    deliver_at = excluded.deliver_at where not mock_integrator_document.received
                """, ettn, UUID.randomUUID(), receiverTaxId, !lost, lost ? 0 : 1, Timestamp.from(deliverAt));
        if (lost || (firstRequest && scenarios.lostResponseTaxIds().contains(receiverTaxId))) {
            throw new IntegratorUnavailableException("Entegratör süresinde yanıt vermedi (mock)");
        }
        UUID envelope = jdbc.queryForObject("select envelope_id from mock_integrator_document where ettn = ?",
                UUID.class, ettn);
        log.info("MOCK entegratör: {} gönderildi ettn={} zarf={}", documentKind, ettn, envelope);
        return new SendResult(true, envelope, "1000", "Belge başarıyla alındı");
    }

    @Override
    public DocumentStatus queryStatus(UUID ettn) {
        requireOnline();
        List<DocumentStatus> found = jdbc.query(
                "select envelope_id, deliver_at from mock_integrator_document where ettn = ? and received",
                (rs, n) -> new DocumentStatus(rs.getTimestamp("deliver_at").toInstant().isAfter(Instant.now())
                        ? State.PROCESSING : State.DELIVERED, rs.getObject("envelope_id", UUID.class)), ettn);
        return found.isEmpty() ? new DocumentStatus(State.NOT_FOUND, null) : found.get(0);
    }

    @Override
    public SendResult sendApplicationResponse(UUID invoiceEttn, boolean accepted, String reason) {
        requireOnline();
        log.info("MOCK entegratör: uygulama yanıtı {} ettn={} gerekçe={}", accepted ? "KABUL" : "RED", invoiceEttn, reason);
        return new SendResult(true, UUID.randomUUID(), "1000", "Uygulama yanıtı iletildi");
    }

    private void requireOnline() {
        if (offline) {
            throw new IntegratorUnavailableException("Entegratöre bağlanılamadı (mock)");
        }
    }
}
