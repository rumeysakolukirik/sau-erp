package com.sau.erp.party.einvoice;

import com.sau.erp.common.integrator.ConditionalOnMockIntegrator;
import com.sau.erp.common.integrator.MockIntegratorFault;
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
@ConditionalOnMockIntegrator
public class MockEInvoiceRegistryClient implements EInvoiceRegistryClient {

    private final Set<String> registered;
    private final MockIntegratorFault fault;

    public MockEInvoiceRegistryClient(@Value("${erp.einvoice.mock.registered-tax-ids:}") List<String> registered,
                                      MockIntegratorFault fault) {
        this.registered = Set.copyOf(registered);
        this.fault = fault;
    }

    @Override
    public Optional<String> findAlias(String taxId) {
        fault.beforeRequest();
        fault.beforeResponse();
        return registered.contains(taxId)
                ? Optional.of("urn:mail:defaultpk@vkn" + taxId + ".mock")
                : Optional.empty();
    }
}
