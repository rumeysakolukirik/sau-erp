package com.sau.erp.inbox.domain;

/** Kabul/ret yanıtının gönderim durumu (ENT-03). */
public enum InboxResponseStatus {
    /** Gönderilecek veya yeniden denenecek. */
    PENDING,
    SENT,
    /** Entegratör geri çevirdi; kullanıcı nedeni giderip yeniden göndermeli. */
    FAILED
}
