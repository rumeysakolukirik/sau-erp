package com.sau.erp.party.einvoice;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Sahte kayıtlı kullanıcı listesi: erp.einvoice.mock.registered-tax-ids içindeki VKN'ler e-Fatura mükellefidir.
 * Etiket biçimi GİB'deki gibi "urn:mail:defaultpk@..." şeklindedir.
 */
@Component
public class MockEInvoiceRegistryClient implements EInvoiceRegistryClient {

    private final Set<String> registered;

    public MockEInvoiceRegistryClient(@Value("${erp.einvoice.mock.registered-tax-ids:}") List<String> registered) {
        this.registered = Set.copyOf(registered);
    }

    @Override
    public Optional<String> findAlias(String taxId) {
        return registered.contains(taxId)
                ? Optional.of("urn:mail:defaultpk@vkn" + taxId + ".mock")
                : Optional.empty();
    }
}
