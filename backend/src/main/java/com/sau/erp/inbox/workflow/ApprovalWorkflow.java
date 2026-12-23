package com.sau.erp.inbox.workflow;

import com.sau.erp.common.workflow.ProcessStepDto;
import com.sau.erp.inbox.domain.InboxDocument;
import com.sau.erp.inbox.domain.InboxStatus;

import java.math.BigDecimal;
import java.util.List;

/**
 * Gelen fatura onay akışı (FKB-05, AKS-01). Akışın kendisi {@code bpmn/gelen-fatura-onayi.bpmn} şemasındadır ve
 * jBPM yürütür ({@link JbpmApprovalWorkflow}); servisler süreç motorunu değil bu arayüzü bilir.
 *
 * <pre>
 *  inceleme ──kabul──▶ tutar ≤ limit veya yönetici ──▶ alış faturasına aktarım ──▶ bitti
 *      │               tutar > limit ve muhasebe   ──▶ yönetici onayı ──kabul──▶ alış faturasına aktarım
 *      └──ret──▶ bitti                                      └──ret──▶ bitti
 * </pre>
 */
public interface ApprovalWorkflow {

    /** Belge alındı ve kontrolleri yapıldı: süreç başlar, muhasebe incelemesinde bekler. */
    void start(InboxDocument document);

    /** Kabul isteğinden sonraki durum. Yetkisiz geçişte BusinessException fırlatır. */
    InboxStatus onAccept(InboxDocument document, BigDecimal amountTry, boolean manager);

    /** Ret yapılabilir mi (onay bekleyen belgeyi yalnızca yönetici reddeder). */
    void checkReject(InboxDocument document, boolean manager);

    /** Ret kararı verildi; süreç biter. */
    void onReject(InboxDocument document);

    /** Yanıt süresi doldu, belge kabul edilmiş sayılır (BR-11). */
    void onExpired(InboxDocument document);

    /** Alış faturası oluştu; süreç biter. */
    void onRegistered(InboxDocument document);

    /** Yanıt süresi yaklaştı: belge hangi adımdaysa o adımın hatırlatması çalışır. */
    void onDeadlineNear(InboxDocument document);

    /** Belgenin geçtiği ve şu an beklediği adımlar (AKS-03). */
    List<ProcessStepDto> steps(InboxDocument document);

    /** Onay limiti (TL). */
    BigDecimal approvalLimit();
}
