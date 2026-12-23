package com.sau.erp.inbox.workflow;

import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.common.workflow.ProcessStepDto;
import com.sau.erp.common.workflow.ProcessStepRecorder;
import com.sau.erp.inbox.domain.InboxDocument;
import com.sau.erp.inbox.domain.InboxStatus;
import org.kie.kogito.Model;
import org.kie.kogito.process.Process;
import org.kie.kogito.process.ProcessInstance;
import org.kie.kogito.process.Processes;
import org.kie.kogito.process.SignalFactory;
import org.kie.kogito.process.WorkItem;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Onay akışını jBPM ile yürütür. Bu sınıf yetkiyi denetler ve bekleyen adımı tamamlar; sıradaki adımı şema seçer.
 * Süreç kaydı belgeyle aynı transaction'da yazılır: biri geri alınırsa diğeri de geri alınır.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class JbpmApprovalWorkflow implements ApprovalWorkflow {

    static final String PROCESS_ID = "gelenFaturaOnayi";
    static final String REVIEW = "inceleme";
    static final String MANAGER_APPROVAL = "yoneticiOnayi";
    static final String REGISTRATION = "aktarim";

    private static final String ACCEPTED = "KABUL";
    private static final String REJECTED = "RED";
    private static final String EXPIRED = "SURE_DOLDU";
    private static final String REGISTERED = "AKTARILDI";

    private final Processes processes;
    private final ParameterService parameters;
    private final ProcessStepRecorder recorder;

    public JbpmApprovalWorkflow(Processes processes, ParameterService parameters, ProcessStepRecorder recorder) {
        this.processes = processes;
        this.parameters = parameters;
        this.recorder = recorder;
    }

    @Override
    public void start(InboxDocument document) {
        startInstance(document);
    }

    @Override
    public InboxStatus onAccept(InboxDocument document, BigDecimal amountTry, boolean manager) {
        if (!document.getStatus().isOpen()) {
            throw new BusinessException("Bu durumdaki belge kabul edilemez: " + document.getStatus());
        }
        if (document.getStatus() == InboxStatus.PENDING_APPROVAL && !manager) {
            throw new BusinessException(ErrorCode.FORBIDDEN,
                    "Onay limitini (" + approvalLimit().toPlainString() + " TL) aşan faturayı yönetici onaylar (BR-13)");
        }
        boolean needsManager = !manager && amountTry.compareTo(approvalLimit()) > 0;
        ProcessInstance<?> instance = instance(document);
        complete(instance, ACCEPTED, needsManager);
        return MANAGER_APPROVAL.equals(currentStep(instance)) ? InboxStatus.PENDING_APPROVAL : InboxStatus.ACCEPTED;
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    public void checkReject(InboxDocument document, boolean manager) {
        if (!document.getStatus().isOpen()) {
            throw new BusinessException("Bu durumdaki belge reddedilemez: " + document.getStatus());
        }
        if (document.getStatus() == InboxStatus.PENDING_APPROVAL && !manager) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Yönetici onayı bekleyen belgeyi yönetici reddeder");
        }
    }

    @Override
    public void onReject(InboxDocument document) {
        complete(instance(document), REJECTED, false);
    }

    @Override
    public void onExpired(InboxDocument document) {
        complete(instance(document), EXPIRED, false);
    }

    @Override
    public void onRegistered(InboxDocument document) {
        complete(instance(document), REGISTERED, false);
    }

    @Override
    public void onDeadlineNear(InboxDocument document) {
        ProcessInstance<?> instance = instance(document);
        instance.send(SignalFactory.of("sureYaklasti", null));
        instance.checkError();
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    public List<ProcessStepDto> steps(InboxDocument document) {
        return document.getProcessInstanceId() == null ? List.of() : recorder.steps(document.getProcessInstanceId());
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    public BigDecimal approvalLimit() {
        return parameters.getDecimal("inbox.approvalLimitTry", new BigDecimal("50000"));
    }

    private ProcessInstance<?> instance(InboxDocument document) {
        String id = document.getProcessInstanceId();
        if (id == null) {
            return resume(document);
        }
        return process().instances().findById(id)
                .orElseThrow(() -> new IllegalStateException("Onay süreci bulunamadı: belge=" + document.getId() + " süreç=" + id));
    }

    /** jBPM'den önce alınmış belge için süreci, belgenin bulunduğu adımdan başlatır. */
    private ProcessInstance<?> resume(InboxDocument document) {
        ProcessInstance<?> instance = startInstance(document);
        InboxStatus status = document.getStatus();
        Instant received = document.getReceivedAt();
        if (status == InboxStatus.PENDING_APPROVAL || status == InboxStatus.ACCEPTED) {
            boolean waitsForManager = status == InboxStatus.PENDING_APPROVAL;
            complete(instance, ACCEPTED, waitsForManager);
            recorder.correctHistory(instance.id(), REVIEW, received,
                    waitsForManager ? document.getApprovalRequestedAt() : document.getDecidedAt(),
                    waitsForManager ? document.getApprovalRequestedBy() : document.getDecidedBy());
            recorder.correctHistory(instance.id(), currentStep(instance),
                    waitsForManager ? document.getApprovalRequestedAt() : document.getDecidedAt(), null, null);
        } else {
            recorder.correctHistory(instance.id(), REVIEW, received, null, null);
        }
        return instance;
    }

    private ProcessInstance<?> startInstance(InboxDocument document) {
        Process<? extends Model> process = process();
        Model variables = process.createModel();
        variables.fromMap(Map.of("belgeId", document.getId()));
        ProcessInstance<?> instance = process.createInstance("gelen-fatura-" + document.getId(), variables);
        instance.start();
        instance.checkError();
        document.setProcessInstanceId(instance.id());
        return instance;
    }

    private static void complete(ProcessInstance<?> instance, String decision, boolean needsManager) {
        WorkItem step = instance.workItems().stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("Süreçte bekleyen adım yok: " + instance.id()));
        instance.completeWorkItem(step.getId(), Map.of(ProcessStepRecorder.DECISION, decision, "onayGerekli", needsManager));
        instance.checkError();
    }

    private static String currentStep(ProcessInstance<?> instance) {
        return instance.workItems().stream().findFirst().map(w -> (String) w.getParameters().get("TaskName")).orElse(null);
    }

    private Process<? extends Model> process() {
        return processes.processById(PROCESS_ID);
    }
}
