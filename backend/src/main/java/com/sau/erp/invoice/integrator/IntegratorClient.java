package com.sau.erp.invoice.integrator;

import java.util.UUID;

/**
 * Özel entegratör adaptörü (GİB'e / alıcıya iletim). Uygulamanın geri kalanı yalnızca bu arayüzü bilir;
 * gerçek bir entegratöre geçmek için yeni bir uygulaması yazılır, fatura kodu değişmez.
 * Projede {@link MockIntegratorClient} kullanılır.
 *
 * <p>Bütün metotlar yanıt gelmezse {@link IntegratorUnavailableException} fırlatır.
 */
public interface IntegratorClient {

    String name();

    /**
     * UBL-TR belgesini gönderir. success=false, entegratörün belgeyi geri çevirdiği anlamına gelir.
     * Aynı ETTN ikinci kez gelirse entegratör yeni belge açmamalıdır.
     */
    SendResult send(String documentKind, String receiverTaxId, String receiverAlias, UUID ettn, String ublXml);

    /** Belgenin durumunu faturanın değişmez kimliği olan ETTN ile sorgular; zarf numarası bilinmese de çalışır. */
    DocumentStatus queryStatus(UUID ettn);

    /** Ticari faturaya uygulama yanıtı (KABUL / RED) gönderir. */
    SendResult sendApplicationResponse(UUID invoiceEttn, boolean accepted, String reason);

    record SendResult(boolean success, UUID envelopeId, String code, String message) {
    }

    /** envelopeId, belge entegratörde yoksa null olur. */
    record DocumentStatus(State state, UUID envelopeId) {
    }

    enum State {
        /** Entegratör bu belgeyi hiç almamış. */
        NOT_FOUND,
        /** Entegratörde, alıcıya henüz ulaşmadı. */
        PROCESSING,
        /** Alıcıya ulaştı. */
        DELIVERED
    }
}
