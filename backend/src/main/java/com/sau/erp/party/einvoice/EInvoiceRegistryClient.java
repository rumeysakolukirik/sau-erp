package com.sau.erp.party.einvoice;

import java.util.Optional;

/**
 * GİB e-Fatura kayıtlı kullanıcı listesi sorgusu (CAR-04).
 * Gerçek entegrasyon kapsam dışı; geliştirmede {@link MockEInvoiceRegistryClient} kullanılır.
 */
public interface EInvoiceRegistryClient {

    /**
     * Mükellefse posta kutusu etiketini (alias) döner. Boş sonuç yalnızca "servis yanıt verdi, mükellef değil" demektir.
     *
     * @throws com.sau.erp.common.integrator.IntegratorUnavailableException servise ulaşılamadı, sonuç bilinmiyor
     * @throws com.sau.erp.common.integrator.IntegratorPermanentException   bağlantı ayarları kabul edilmedi
     */
    Optional<String> findAlias(String taxId);
}
