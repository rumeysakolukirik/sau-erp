package com.sau.erp.transfer.workflow;

import com.sau.erp.common.workflow.ProcessStepDto;
import com.sau.erp.common.workflow.ProcessStepRecorder;
import com.sau.erp.transfer.domain.BranchTransfer;
import org.kie.kogito.Model;
import org.kie.kogito.process.Process;
import org.kie.kogito.process.ProcessInstance;
import org.kie.kogito.process.Processes;
import org.kie.kogito.process.WorkItem;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Transferin jBPM süreci (bpmn/subeler-arasi-transfer.bpmn, AKS-02). Hangi adımın sırada olduğunu şema bilir;
 * bu sınıf bekleyen adımın beklenen adım olduğunu denetleyip tamamlar.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class TransferWorkflow {

    static final String PROCESS_ID = "subelerArasiTransfer";

    public static final String REGION_APPROVAL = "bolgeOnayi";
    public static final String MANAGER_APPROVAL = "yoneticiOnayi";
    public static final String SHIPMENT = "sevk";
    public static final String RECEIPT = "teslim";
    public static final String DIFFERENCE = "farkAciklama";

    /** Şemadaki koşullarda geçen karar değerleri. */
    public enum Decision { ONAY, RED, SURE_DOLDU, SEVK, IPTAL, TESLIM, ACIKLANDI }

    private final Processes processes;
    private final ProcessStepRecorder recorder;

    public TransferWorkflow(Processes processes, ProcessStepRecorder recorder) {
        this.processes = processes;
        this.recorder = recorder;
    }

    public void start(BranchTransfer transfer, boolean needsApproval) {
        Process<? extends Model> process = process();
        Model variables = process.createModel();
        variables.fromMap(Map.of("belgeId", transfer.getId(), "onayGerekli", needsApproval));
        ProcessInstance<?> instance = process.createInstance("transfer-" + transfer.getId(), variables);
        instance.start();
        instance.checkError();
        transfer.setProcessInstanceId(instance.id());
    }

    /** @param difference teslimde eksik çıktı mı; yalnızca TESLIM kararında anlamlıdır */
    public void complete(BranchTransfer transfer, String expectedStep, Decision decision, boolean difference) {
        ProcessInstance<?> instance = process().instances().findById(transfer.getProcessInstanceId())
                .orElseThrow(() -> new IllegalStateException("Transfer süreci bulunamadı: " + transfer.getId()));
        WorkItem step = instance.workItems().stream()
                .filter(w -> expectedStep.equals(w.getParameters().get("TaskName"))).findFirst()
                .orElseThrow(() -> new IllegalStateException("Süreç '" + expectedStep + "' adımında değil: transfer="
                        + transfer.getId()));
        instance.completeWorkItem(step.getId(), Map.of(ProcessStepRecorder.DECISION, decision.name(), "farkVar", difference));
        instance.checkError();
    }

    @Transactional(propagation = Propagation.SUPPORTS)
    public List<ProcessStepDto> steps(BranchTransfer transfer) {
        return recorder.steps(transfer.getProcessInstanceId());
    }

    private Process<? extends Model> process() {
        return processes.processById(PROCESS_ID);
    }
}
