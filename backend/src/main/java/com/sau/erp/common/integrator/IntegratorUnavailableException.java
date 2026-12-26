package com.sau.erp.common.integrator;

/**
 * Geçici hata: entegratöre bağlanılamadı, süresinde yanıt gelmedi veya sunucusu hata verdi (HTTP 5xx). İsteğin ulaşıp
 * ulaşmadığı bilinmez; bu yüzden "başarısız" sayılmaz. Fatura önce sorgulanır (ENT-02), diğer istekler yeniden denenir.
 */
public class IntegratorUnavailableException extends RuntimeException {

    public IntegratorUnavailableException(String message) {
        super(message);
    }

    public IntegratorUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
