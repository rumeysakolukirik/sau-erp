package com.sau.erp.invoice.integrator;

import com.sau.erp.common.integrator.IntegratorProperties;
import com.sau.erp.common.integrator.MockIntegratorFault;
import com.sau.erp.party.einvoice.EInvoiceRegistryClient;
import com.sau.erp.party.einvoice.MockEInvoiceRegistryClient;
import org.junit.jupiter.api.Test;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** Sahte ve gerçek bağlantı arasındaki seçim ve açılıştaki ayar denetimi. */
class IntegratorSetupTest {

    private static final String[] REAL = {"erp.integrator.provider=nes", "erp.integrator.base-url=https://entegrator.test",
            "erp.integrator.username=deneme", "erp.integrator.password=gizli-deger"};

    private final ApplicationContextRunner app = new ApplicationContextRunner()
            .withInitializer(c -> c.getBeanFactory().setConversionService(ApplicationConversionService.getSharedInstance()))
            .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
            .withUserConfiguration(IntegratorSetup.class, MockIntegratorFault.class, MockIntegratorClient.class,
                    MockEInvoiceRegistryClient.class);

    @Test
    void ayar_verilmezse_iki_istemci_de_sahtedir() {
        app.run(c -> {
            assertThat(c).hasSingleBean(MockIntegratorClient.class).hasSingleBean(MockEInvoiceRegistryClient.class);
            assertThat(c.getBean(IntegratorProperties.class).callTimeout()).isEqualTo(Duration.ofSeconds(35));
        });
    }

    @Test
    void saglayici_secilince_iki_sahte_istemci_birlikte_devreden_cikar() {
        app.withPropertyValues(REAL)
                .withPropertyValues("erp.integrator.connect-timeout=2s", "erp.integrator.read-timeout=8s")
                .withBean(IntegratorClient.class, () -> mock(IntegratorClient.class))
                .withBean(EInvoiceRegistryClient.class, () -> mock(EInvoiceRegistryClient.class))
                .run(c -> {
                    assertThat(c).hasNotFailed().doesNotHaveBean(MockIntegratorClient.class)
                            .doesNotHaveBean(MockEInvoiceRegistryClient.class);
                    IntegratorProperties p = c.getBean(IntegratorProperties.class);
                    assertThat(p.baseUrl()).isEqualTo("https://entegrator.test");
                    assertThat(p.callTimeout()).isEqualTo(Duration.ofSeconds(10));
                    assertThat(p.toString()).doesNotContain("gizli-deger");
                });
    }

    @Test
    void eksik_ayarla_uygulama_acilmaz_eksikler_yazilir() {
        app.withPropertyValues("erp.integrator.provider=nes", "erp.integrator.username=deneme", "erp.integrator.password=")
                .run(c -> assertThat(c).getFailure().hasMessageContaining("INTEGRATOR_BASE_URL, INTEGRATOR_PASSWORD")
                        .hasMessageNotContaining("INTEGRATOR_USERNAME"));
    }

    @Test
    void baglanti_kodu_olmayan_saglayiciyla_uygulama_acilmaz() {
        app.withPropertyValues(REAL).run(c -> assertThat(c).getFailure()
                .hasMessageContaining("'nes' entegratörünün bağlantısı henüz yazılmadı"));
    }
}
