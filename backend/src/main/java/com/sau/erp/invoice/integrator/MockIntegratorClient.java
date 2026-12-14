package com.sau.erp.invoice.integrator;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Sahte entegratör. Belgeyi her zaman kabul eder; yalnızca erp.integrator.mock.fail-tax-ids
 * listesindeki alıcılara gönderim hata verir (hata/yeniden gönderim senaryosunu denemek için).
 * Gönderilen belge hemen "alıcıya ulaştı" kabul edilir.
 */
@Component
public class MockIntegratorClient implements IntegratorClient {

    private static final Logger log = LogManager.getLogger(MockIntegratorClient.class);

    private final Set<String> failTaxIds;

    public MockIntegratorClient(@Value("${erp.integrator.mock.fail-tax-ids:}") List<String> failTaxIds) {
        this.failTaxIds = Set.copyOf(failTaxIds);
    }

    @Override
    public String name() {
        return "MOCK";
    }

    @Override
    public SendResult send(String documentKind, String receiverTaxId, String receiverAlias, UUID ettn, String ublXml) {
        if (failTaxIds.contains(receiverTaxId)) {
            log.warn("MOCK entegratör: gönderim reddedildi ettn={} alıcı={}", ettn, receiverTaxId);
            return new SendResult(false, null, "1163", "Alıcı posta kutusu bulunamadı (mock hata)");
        }
        if (ublXml == null || !ublXml.contains(ettn.toString())) {
            return new SendResult(false, null, "1150", "UBL belgesi ETTN içermiyor");
        }
        UUID envelope = UUID.randomUUID();
        log.info("MOCK entegratör: {} gönderildi ettn={} zarf={}", documentKind, ettn, envelope);
        return new SendResult(true, envelope, "1000", "Belge başarıyla alındı");
    }

    @Override
    public SendResult sendApplicationResponse(UUID invoiceEttn, boolean accepted, String reason) {
        log.info("MOCK entegratör: uygulama yanıtı {} ettn={} gerekçe={}", accepted ? "KABUL" : "RED", invoiceEttn, reason);
        return new SendResult(true, UUID.randomUUID(), "1000", "Uygulama yanıtı iletildi");
    }

    @Override
    public boolean isDelivered(UUID envelopeId) {
        return envelopeId != null;
    }
}
