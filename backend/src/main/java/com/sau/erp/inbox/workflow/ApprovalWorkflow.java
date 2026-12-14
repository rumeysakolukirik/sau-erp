package com.sau.erp.inbox.workflow;

import com.sau.erp.inbox.domain.InboxDocument;
import com.sau.erp.inbox.domain.InboxStatus;

import java.math.BigDecimal;

/**
 * Gelen fatura onay akışı (FKB-05). Uygulama içi durum makinesi ile çalışır
 * ({@link StateMachineApprovalWorkflow}); jBPM'e geçildiğinde bu arayüzün süreç motoruna
 * bağlanan bir uygulaması yazılır ve inbox_document.process_instance_id doldurulur.
 *
 * <pre>
 *  IN_REVIEW ──kabul──▶ tutar ≤ limit veya yönetici ──▶ ACCEPTED
 *      │                tutar > limit ve muhasebe   ──▶ PENDING_APPROVAL ──yönetici kabul──▶ ACCEPTED
 *      └──ret──▶ REJECTED                                  └──────────yönetici ret───────▶ REJECTED
 * </pre>
 */
public interface ApprovalWorkflow {

    /** Kabul isteğinden sonraki durum. Yetkisiz geçişte BusinessException fırlatır. */
    InboxStatus onAccept(InboxDocument document, BigDecimal amountTry, boolean manager);

    /** Ret yapılabilir mi (onay bekleyen belgeyi yalnızca yönetici reddeder). */
    void checkReject(InboxDocument document, boolean manager);

    /** Onay limiti (TL). */
    BigDecimal approvalLimit();
}
