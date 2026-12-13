package com.sau.erp.party.einvoice;

import java.util.Optional;

/**
 * GİB e-Fatura kayıtlı kullanıcı listesi sorgusu (CAR-04).
 * Gerçek entegrasyon kapsam dışı; geliştirmede {@link MockEInvoiceRegistryClient} kullanılır.
 */
public interface EInvoiceRegistryClient {

    /** Mükellefse posta kutusu etiketini (alias) döner, değilse boş. */
    Optional<String> findAlias(String taxId);
}
