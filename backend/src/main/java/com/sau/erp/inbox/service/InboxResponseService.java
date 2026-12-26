package com.sau.erp.inbox.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.integrator.IntegratorPermanentException;
import com.sau.erp.common.integrator.IntegratorProperties;
import com.sau.erp.common.integrator.IntegratorUnavailableException;
import com.sau.erp.inbox.dto.InboxDetailDto;
import com.sau.erp.inbox.dto.RejectRequest;
import com.sau.erp.inbox.repository.InboxResponseOutbox;
import com.sau.erp.inbox.repository.InboxResponseOutbox.Claimed;
import com.sau.erp.invoice.integrator.IntegratorClient;
import com.sau.erp.invoice.integrator.IntegratorClient.SendResult;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.Optional;

/**
 * Gelen ticari faturaya verilen kabul/ret yanıtının entegratöre iletilmesi (FKB-07, ENT-03).
 *
 * <p>Fatura gönderimindeki mantık: (1) karar ve "bu yanıt gönderilecek" kaydı {@link InboxDecisionService} içinde tek
 * işlemde yazılıp kalıcı olur, (2) entegratör veritabanı işleminin dışında çağrılır, (3) sonuç yazılır. Karar geri
 * alınırsa dışarı hiçbir şey gitmez; yanıt gitmezse karar kaybolmaz, zamanlanmış görev yeniden dener.
 */
@Service
public class InboxResponseService {

    private static final Logger log = LogManager.getLogger(InboxResponseService.class);
    private static final int BATCH = 50;
    /** Art arda denemeler arasındaki süre; sonuncusu, yanıt iletilene kadar tekrarlanır. */
    private static final Duration[] RETRY_AFTER = {Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15),
            Duration.ofMinutes(30), Duration.ofHours(1)};

    private enum Outcome { SENT, REFUSED, STOP }

    private final InboxDecisionService decisions;
    private final InboxService inbox;
    private final InboxResponseOutbox outbox;
    private final IntegratorClient integrator;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final Duration lease;

    public InboxResponseService(InboxDecisionService decisions, InboxService inbox, InboxResponseOutbox outbox,
                                IntegratorClient integrator, IntegratorProperties properties,
                                CurrentUserService currentUser, AuditService audit,
                                PlatformTransactionManager transactions) {
        this.decisions = decisions;
        this.inbox = inbox;
        this.outbox = outbox;
        this.integrator = integrator;
        this.currentUser = currentUser;
        this.audit = audit;
        this.tx = new TransactionTemplate(transactions);
        this.lease = properties.callTimeout().plusMinutes(1); // süren bir çağrı ikinci kez başlatılmasın
    }

    public InboxDetailDto accept(Long id) {
        decisions.accept(id);
        return deliverNow(id);
    }

    public InboxDetailDto reject(Long id, RejectRequest request) {
        decisions.reject(id, request);
        return deliverNow(id);
    }

    /** Entegratörün geri çevirdiği yanıtı kullanıcı yeniden gönderir. */
    public InboxDetailDto resend(Long id) {
        tx.executeWithoutResult(s -> {
            inbox.find(id);
            if (!outbox.requeue(id)) {
                throw new BusinessException("Yalnızca iletilemeyen yanıt yeniden gönderilir (ENT-03)");
            }
            audit.record("INBOX", id, "RESPONSE_RESEND", null, null, currentUser.currentUserId());
        });
        return deliverNow(id);
    }

    /** Sırası gelen yanıtları iletir; zamanlanmış görev çağırır. */
    public int deliverDue() {
        int sent = 0;
        for (int i = 0; i < BATCH; i++) {
            Optional<Claimed> next = outbox.claim(null, lease);
            if (next.isEmpty()) {
                break;
            }
            Outcome outcome = deliver(next.get());
            if (outcome == Outcome.STOP) {
                break; // entegratör kapalı veya ayarı yanlış: kalan yanıtlar sonraki turda
            }
            if (outcome == Outcome.SENT) {
                sent++;
            }
        }
        return sent;
    }

    /** Karar artık kalıcıdır; gönderimdeki beklenmedik bir hata kullanıcıya "karar kaydedilmedi" izlenimi vermemelidir. */
    private InboxDetailDto deliverNow(Long id) {
        try {
            outbox.claim(id, lease).ifPresent(this::deliver);
        } catch (RuntimeException e) {
            log.error("Yanıt şimdi iletilemedi, yeniden denenecek: gelen fatura id={}", id, e);
        }
        return inbox.get(id);
    }

    private Outcome deliver(Claimed c) {
        SendResult result;
        try {
            result = integrator.sendApplicationResponse(c.ettn(), c.accepted(), c.reason());
        } catch (IntegratorPermanentException e) {
            log.error("Yanıt iletilemedi: gelen fatura id={} {}", c.documentId(), e.getMessage());
            outbox.markFailed(c, IntegratorPermanentException.CODE, e.getMessage());
            return Outcome.STOP;
        } catch (IntegratorUnavailableException e) {
            Duration after = RETRY_AFTER[Math.min(c.attempt(), RETRY_AFTER.length) - 1];
            log.warn("Yanıt iletilemedi, {} sonra yeniden denenecek: gelen fatura id={} deneme={} {}", after,
                    c.documentId(), c.attempt(), e.getMessage());
            outbox.retryLater(c, e.getMessage(), after);
            return Outcome.STOP;
        }
        if (!result.success()) {
            log.warn("Entegratör yanıtı geri çevirdi: gelen fatura id={} {} {}", c.documentId(), result.code(), result.message());
            outbox.markFailed(c, result.code(), result.message());
            return Outcome.REFUSED;
        }
        tx.executeWithoutResult(s -> {
            var document = inbox.findForUpdate(c.documentId());
            if (outbox.markSent(c.id(), result.code(), result.message())) {
                document.markResponseSent();
            }
        });
        log.info("{} yanıtı iletildi: gelen fatura id={} deneme={}", c.accepted() ? "Kabul" : "Ret", c.documentId(), c.attempt());
        return Outcome.SENT;
    }
}
