package com.sau.erp.invoice.integrator;

/**
 * Entegratöre bağlanılamadı veya süresinde yanıt gelmedi. Belgenin ulaşıp ulaşmadığı bilinmez;
 * bu yüzden "başarısız" sayılmaz, önce {@link IntegratorClient#queryStatus} ile sorgulanır (ENT-02).
 */
public class IntegratorUnavailableException extends RuntimeException {

    public IntegratorUnavailableException(String message) {
        super(message);
    }

    public IntegratorUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
