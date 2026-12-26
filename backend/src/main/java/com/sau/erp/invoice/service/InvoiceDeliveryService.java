package com.sau.erp.invoice.service;

import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.integrator.IntegratorPermanentException;
import com.sau.erp.common.integrator.IntegratorUnavailableException;
import com.sau.erp.common.logging.RequestContext;
import com.sau.erp.common.metrics.BusinessMetrics;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.invoice.domain.EInvoiceSubmission;
import com.sau.erp.invoice.domain.Invoice;
import com.sau.erp.invoice.domain.InvoiceProfile;
import com.sau.erp.invoice.domain.InvoiceStatus;
import com.sau.erp.invoice.domain.InvoiceStatusHistory;
import com.sau.erp.invoice.dto.InvoiceDetailDto;
import com.sau.erp.invoice.integrator.IntegratorClient;
import com.sau.erp.invoice.integrator.IntegratorClient.DocumentStatus;
import com.sau.erp.invoice.integrator.IntegratorClient.SendResult;
import com.sau.erp.invoice.integrator.IntegratorClient.State;
import com.sau.erp.invoice.repository.EInvoiceSubmissionRepository;
import com.sau.erp.invoice.repository.InvoiceStatusHistoryRepository;
import com.sau.erp.party.domain.Party;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Faturanın entegratöre gönderimi ve durumunun izlenmesi (FKS-05/06/07, ENT-01, ENT-02).
 *
 * <p>Entegratör çağrısı bilerek veritabanı işleminin dışındadır ve gönderim üç adımdır: (1) "gönderiyorum" kaydı
 * yazılıp kalıcı olur, (2) entegratör çağrılır, (3) sonuç yazılır. Yanıt gelmezse veya program 2. adımda kapanırsa
 * kayıt PENDING kalır. PENDING gönderim yeniden denenmez; önce entegratöre "bu belge sende mi?" diye sorulur.
 */
@Service
public class InvoiceDeliveryService {

    static final String NO_RESPONSE = "YANIT_YOK";
    /** Belge üst üste bu kadar kez kaybolursa kendiliğinden denemek bırakılır, fatura HATA durumuna geçer. */
    private static final int MAX_LOST = 3;
    private static final int BATCH = 100;

    private static final Logger log = LogManager.getLogger(InvoiceDeliveryService.class);

    private final InvoiceService invoices;
    private final InvoiceLifecycleService lifecycle;
    private final EInvoiceSubmissionRepository submissions;
    private final InvoiceStatusHistoryRepository historyRepository;
    private final PartyService parties;
    private final IntegratorClient integrator;
    private final ParameterService parameters;
    private final CurrentUserService currentUser;
    private final BusinessMetrics metrics;
    private final TransactionTemplate tx;
    private final Duration responseWait;

    public InvoiceDeliveryService(InvoiceService invoices, InvoiceLifecycleService lifecycle,
                                  EInvoiceSubmissionRepository submissions,
                                  InvoiceStatusHistoryRepository historyRepository, PartyService parties,
                                  IntegratorClient integrator, ParameterService parameters,
                                  CurrentUserService currentUser, BusinessMetrics metrics,
                                  PlatformTransactionManager transactions,
                                  @Value("${erp.integrator.response-wait:60s}") Duration responseWait) {
        this.invoices = invoices;
        this.lifecycle = lifecycle;
        this.submissions = submissions;
        this.historyRepository = historyRepository;
        this.parties = parties;
        this.integrator = integrator;
        this.parameters = parameters;
        this.currentUser = currentUser;
        this.metrics = metrics;
        this.tx = new TransactionTemplate(transactions);
        this.responseWait = responseWait;
    }

    private record Outgoing(Long invoiceId, Long submissionId, String documentKind, String taxId, String alias,
                            UUID ettn, String xml) {
    }

    public InvoiceDetailDto send(Long id) {
        Outgoing outgoing = tx.execute(s -> {
            Invoice inv = invoices.findForUpdate(id);
            if (inv.getStatus() != InvoiceStatus.APPROVED && inv.getStatus() != InvoiceStatus.ERROR) {
                throw new BusinessException("Yalnızca onaylanmış veya hata almış fatura gönderilebilir (durum: "
                        + inv.getStatus() + ")");
            }
            if (submissions.existsByInvoiceIdAndStatus(id, EInvoiceSubmission.Status.PENDING)) {
                throw new BusinessException("Önceki gönderimin sonucu henüz belli değil; program durumu kendiliğinden "
                        + "sorguluyor. Yeniden göndermek alıcıya ikinci bir fatura gitmesine yol açabilir (ENT-02)");
            }
            return prepare(inv);
        });
        transmit(outgoing);
        return invoices.get(id);
    }

    /** Kullanıcının "Durumu sorgula" düğmesi. */
    public InvoiceDetailDto refreshStatus(Long id) {
        try {
            check(id);
        } catch (IntegratorUnavailableException e) {
            throw new BusinessException("Entegratöre şu an ulaşılamıyor. Durum kendiliğinden yeniden sorgulanacak");
        } catch (IntegratorPermanentException e) {
            throw new BusinessException("Durum sorgulanamadı: " + e.getMessage());
        }
        return invoices.get(id);
    }

    /** Sonucu belirsiz ve yoldaki bütün faturaları sorgular; zamanlanmış görev çağırır (ENT-01). */
    public int checkOpen() {
        List<Long> open = submissions.findOpenInvoiceIds(BATCH);
        int checked = 0;
        for (Long id : open) {
            try {
                check(id);
                checked++;
            } catch (IntegratorUnavailableException e) {
                log.warn("Entegratöre ulaşılamıyor, kalan {} fatura sonraki turda sorgulanacak: {}",
                        open.size() - checked, e.getMessage());
                break;
            } catch (IntegratorPermanentException e) {
                log.error("Entegratör bağlantı ayarları kabul edilmiyor, durum sorgulama durdu: {}", e.getMessage());
                break;
            } catch (RuntimeException e) {
                log.error("Fatura durumu sorgulanamadı: id={}", id, e);
            }
        }
        return checked;
    }

    private void check(Long id) {
        EInvoiceSubmission last = submissions.findFirstByInvoiceIdOrderByAttemptNoDesc(id).orElse(null);
        Invoice inv = invoices.find(id);
        if (last == null) {
            return;
        }
        if (last.getStatus() == EInvoiceSubmission.Status.PENDING) {
            // İlk çağrı hâlâ yanıt bekliyor olabilir; süre dolmadan "ulaşmadı" sonucuna varılmaz
            if (last.getSentAt().isBefore(Instant.now().minus(responseWait))) {
                resolve(id, last.getId(), integrator.queryStatus(inv.getEttn()));
            }
        } else if (inv.getStatus() == InvoiceStatus.SENT) {
            DocumentStatus status = integrator.queryStatus(inv.getEttn());
            tx.executeWithoutResult(s -> {
                Invoice locked = invoices.findForUpdate(id);
                submissions.findById(last.getId()).orElseThrow().checked();
                if (status.state() == State.DELIVERED && locked.getStatus() == InvoiceStatus.SENT) {
                    delivered(locked);
                }
            });
        }
    }

    /** Yanıtı gelmemiş gönderimin sonucu sorguyla öğrenildi. */
    private void resolve(Long id, Long submissionId, DocumentStatus status) {
        Outgoing retry = tx.execute(s -> {
            Invoice inv = invoices.findForUpdate(id);
            EInvoiceSubmission submission = submissions.findById(submissionId).orElseThrow();
            if (submission.getStatus() != EInvoiceSubmission.Status.PENDING) {
                return null; // geciken yanıt veya diğer uygulama kopyası bu arada sonuçlandırdı
            }
            submission.checked();
            if (status.state() != State.NOT_FOUND) {
                finish(inv, submission, new SendResult(true, status.envelopeId(), "1000",
                        "Yanıt gelmemişti; sorgulandı, belge entegratöre ulaşmış"));
                if (status.state() == State.DELIVERED) {
                    delivered(inv);
                }
                return null;
            }
            boolean giveUp = lostInARow(id) + 1 >= MAX_LOST;
            submission.complete(false, null, NO_RESPONSE, "Yanıt gelmedi; sorgulandı, belge entegratöre ulaşmamış");
            metrics.invoiceSent(false);
            if (giveUp) {
                move(inv, InvoiceStatus.ERROR, "Belge " + MAX_LOST
                        + " denemede entegratöre ulaşmadı; bağlantıyı kontrol edip yeniden gönderin");
                return null;
            }
            submissions.flush();
            return prepare(inv);
        });
        if (retry != null) {
            transmit(retry);
        }
    }

    /** 1. adım: gönderim kaydı. Çağıran işlem tamamlanınca kalıcı olur. */
    private Outgoing prepare(Invoice inv) {
        Party party = parties.findByIds(List.of(inv.getPartyId())).get(inv.getPartyId());
        String xml = lifecycle.ublXml(inv.getId());
        int attempt = (int) submissions.countByInvoiceId(inv.getId()) + 1;
        EInvoiceSubmission submission = submissions.save(new EInvoiceSubmission(inv.getId(), attempt, integrator.name(),
                xml, RequestContext.traceOrRequestId()));
        return new Outgoing(inv.getId(), submission.getId(), inv.getDocumentKind().name(), party.getTaxId(),
                party.getEInvoiceAlias(), inv.getEttn(), xml);
    }

    /** 2. ve 3. adım: entegratör çağrısı ve sonucun yazılması. */
    private void transmit(Outgoing o) {
        SendResult result;
        try {
            result = integrator.send(o.documentKind(), o.taxId(), o.alias(), o.ettn(), o.xml());
        } catch (IntegratorUnavailableException e) {
            log.warn("Entegratörden yanıt gelmedi, sonuç sorgulanacak: fatura id={} ettn={} {}", o.invoiceId(), o.ettn(),
                    e.getMessage());
            return;
        } catch (IntegratorPermanentException e) {
            log.error("Fatura gönderilemedi: id={} {}", o.invoiceId(), e.getMessage());
            result = new SendResult(false, null, IntegratorPermanentException.CODE, e.getMessage());
        }
        SendResult outcome = result;
        tx.executeWithoutResult(s -> {
            Invoice inv = invoices.findForUpdate(o.invoiceId());
            EInvoiceSubmission submission = submissions.findById(o.submissionId()).orElseThrow();
            if (submission.getStatus() == EInvoiceSubmission.Status.PENDING) {
                finish(inv, submission, outcome);
            }
        });
    }

    private void finish(Invoice inv, EInvoiceSubmission submission, SendResult result) {
        submission.complete(result.success(), result.envelopeId(), result.code(), result.message());
        metrics.invoiceSent(result.success());
        move(inv, result.success() ? InvoiceStatus.SENT : InvoiceStatus.ERROR,
                "Deneme " + submission.getAttemptNo() + ": " + result.code() + " " + result.message());
    }

    private void delivered(Invoice inv) {
        move(inv, InvoiceStatus.DELIVERED, inv.getProfile() == InvoiceProfile.TICARIFATURA
                ? "Alıcıya ulaştı; kabul/ret yanıtı bekleniyor ("
                + parameters.getInt(ParameterService.COMMERCIAL_RESPONSE_DAYS, 8) + " gün)"
                : "Alıcıya ulaştı");
    }

    private void move(Invoice inv, InvoiceStatus to, String note) {
        Long userId = currentUser.currentUserId();
        InvoiceStatus from = inv.getStatus();
        inv.changeStatus(to, userId);
        historyRepository.save(new InvoiceStatusHistory(inv.getId(), from, to, note, userId));
        log.info("Fatura durumu: {} {} → {} ({})", inv.getInvoiceNo(), from, to, note);
    }

    /** Son gönderimden geriye doğru, art arda kaybolanların sayısı. */
    private int lostInARow(Long id) {
        int lost = 0;
        for (EInvoiceSubmission s : submissions.findByInvoiceIdOrderByAttemptNoAsc(id).reversed()) {
            if (s.getStatus() == EInvoiceSubmission.Status.PENDING) {
                continue;
            }
            if (!NO_RESPONSE.equals(s.getResponseCode())) {
                break;
            }
            lost++;
        }
        return lost;
    }
}
