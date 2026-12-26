package com.sau.erp.invoice.integrator;

import com.sau.erp.common.integrator.IntegratorPermanentException;
import com.sau.erp.common.integrator.IntegratorUnavailableException;

import java.util.UUID;

/**
 * Özel entegratör adaptörü (GİB'e / alıcıya iletim). Uygulamanın geri kalanı yalnızca bu arayüzü bilir;
 * gerçek bir entegratöre geçmek için yeni bir uygulaması yazılır, fatura kodu değişmez.
 * Projede {@link MockIntegratorClient} kullanılır.
 *
 * <p>Hatalar ikiye ayrılır. Geçici hata (ağ, süre aşımı, HTTP 5xx): {@link IntegratorUnavailableException}, yeniden
 * denenir. Kalıcı hata (yanlış şifre, HTTP 401/403): {@link IntegratorPermanentException}, denenmez, kullanıcıya gösterilir.
 * Belgenin kendisi geri çevrilirse istisna fırlatılmaz, {@code success=false} döner.
 *
 * <p>Gerçek istemci adres, kimlik ve süre sınırlarını {@link com.sau.erp.common.integrator.IntegratorProperties}'ten
 * alır. Devre kesici gerekirse yalnızca o sınıfın HTTP çağrısına eklenir.
 */
public interface IntegratorClient {

    String name();

    /**
     * Bağlantıyı ve giriş bilgilerini dener, belge göndermez (sağlık göstergesi kullanır). Sorun varsa diğer çağrılarla
     * aynı geçici veya kalıcı hatayı fırlatır.
     */
    void checkConnection();

    /**
     * UBL-TR belgesini gönderir. success=false, entegratörün belgeyi geri çevirdiği anlamına gelir.
     * Aynı ETTN ikinci kez gelirse entegratör yeni belge açmamalıdır.
     */
    SendResult send(String documentKind, String receiverTaxId, String receiverAlias, UUID ettn, String ublXml);

    /** Belgenin durumunu faturanın değişmez kimliği olan ETTN ile sorgular; zarf numarası bilinmese de çalışır. */
    DocumentStatus queryStatus(UUID ettn);

    /**
     * Ticari faturaya uygulama yanıtı (KABUL / RED) gönderir. Yanıtı kaybolan istek yeniden gönderildiği için aynı
     * ETTN'ye aynı karar ikinci kez gelirse karşı tarafa yeniden iletilmemeli, başarılı dönülmelidir.
     */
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
