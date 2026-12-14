package com.sau.erp.invoice.integrator;

import java.util.UUID;

/**
 * Özel entegratör arayüzü (GİB'e / alıcıya iletim). Gerçek entegrasyon kapsam dışıdır;
 * geliştirmede {@link MockIntegratorClient} kullanılır.
 */
public interface IntegratorClient {

    String name();

    /** UBL-TR belgesini gönderir. */
    SendResult send(String documentKind, String receiverTaxId, String receiverAlias, UUID ettn, String ublXml);

    /** Gönderilmiş belgenin alıcıya ulaşıp ulaşmadığını sorgular. */
    boolean isDelivered(UUID envelopeId);

    record SendResult(boolean success, UUID envelopeId, String code, String message) {
    }
}
