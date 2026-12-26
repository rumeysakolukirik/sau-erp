package com.sau.erp.invoice.integrator;

import com.sau.erp.common.integrator.IntegratorProperties;
import com.sau.erp.party.einvoice.EInvoiceRegistryClient;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.util.ArrayList;
import java.util.List;

/**
 * Entegratör ayarını uygulama açılırken denetler. Eksik ayarla açılıp ilk faturada hata vermek yerine,
 * neyin eksik olduğunu söyleyerek hiç açılmaz.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(IntegratorProperties.class)
class IntegratorSetup {

    /** Bean'ler oluşturulmadan çalışır; yoksa Spring'in "bean bulunamadı" hatası asıl nedeni gizler. */
    @Bean
    static BeanFactoryPostProcessor integratorSettingsCheck(Environment environment) {
        return beans -> check(Binder.get(environment).bindOrCreate("erp.integrator", IntegratorProperties.class),
                beans.getBeanNamesForType(IntegratorClient.class, true, false).length > 0
                        && beans.getBeanNamesForType(EInvoiceRegistryClient.class, true, false).length > 0);
    }

    static void check(IntegratorProperties p, boolean clientsPresent) {
        if (IntegratorProperties.MOCK.equals(p.provider())) {
            return;
        }
        List<String> missing = new ArrayList<>();
        require(missing, p.provider(), "INTEGRATOR_PROVIDER");
        require(missing, p.baseUrl(), "INTEGRATOR_BASE_URL");
        require(missing, p.username(), "INTEGRATOR_USERNAME");
        require(missing, p.password(), "INTEGRATOR_PASSWORD");
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Entegratör ayarı eksik: " + String.join(", ", missing)
                    + ". Deneme entegratörü için INTEGRATOR_PROVIDER=mock yazın");
        }
        if (!clientsPresent) {
            throw new IllegalStateException("'" + p.provider() + "' entegratörünün bağlantısı henüz yazılmadı. "
                    + "IntegratorClient ve EInvoiceRegistryClient uygulamaları gerekir; şimdilik INTEGRATOR_PROVIDER=mock yazın");
        }
    }

    private static void require(List<String> missing, String value, String name) {
        if (value == null || value.isBlank()) {
            missing.add(name);
        }
    }
}
