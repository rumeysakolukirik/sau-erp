package com.sau.erp.common.integrator;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Sahte entegratörün bütününü etkileyen arıza. Demo için {@code INTEGRATOR_MOCK_FAULT} ile açılır;
 * alıcıya göre değişen senaryolar MockIntegratorClient içindedir.
 */
@Component
@ConditionalOnMockIntegrator
public class MockIntegratorFault {

    public enum Kind {
        NONE,
        /** Entegratör kapalı: istek hiç ulaşmaz. */
        OFFLINE,
        /** İstek ulaşır ve işlenir, yanıtı ERP'ye gelmez. */
        LOST_RESPONSE,
        /** Kullanıcı adı veya şifre kabul edilmez. */
        WRONG_CREDENTIALS
    }

    private volatile Kind kind;

    public MockIntegratorFault(@Value("${erp.integrator.mock.fault:NONE}") Kind kind) {
        this.kind = kind;
    }

    public void set(Kind kind) {
        this.kind = kind;
    }

    /** Her isteğin başında çağrılır. */
    public void beforeRequest() {
        if (kind == Kind.OFFLINE) {
            throw new IntegratorUnavailableException("Entegratöre bağlanılamadı (mock)");
        }
        if (kind == Kind.WRONG_CREDENTIALS) {
            throw new IntegratorPermanentException("Entegratör kullanıcı adını veya şifreyi kabul etmedi "
                    + "(INTEGRATOR_USERNAME / INTEGRATOR_PASSWORD)");
        }
    }

    /** İstek işlendikten sonra, yanıt dönmeden çağrılır. */
    public void beforeResponse() {
        if (kind == Kind.LOST_RESPONSE) {
            throw new IntegratorUnavailableException("Entegratör süresinde yanıt vermedi (mock)");
        }
    }
}
