package com.sau.erp.inbox;

import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.inbox.domain.InboxDocument;
import com.sau.erp.inbox.domain.InboxSource;
import com.sau.erp.inbox.domain.InboxStatus;
import com.sau.erp.inbox.workflow.StateMachineApprovalWorkflow;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** BR-13: onay limiti üstü belge yönetici onayına gider. */
class StateMachineApprovalWorkflowTest {

    private final ParameterService parameters = mock(ParameterService.class);
    private final StateMachineApprovalWorkflow workflow = new StateMachineApprovalWorkflow(parameters);

    private static InboxDocument doc(InboxStatus status) {
        InboxDocument d = new InboxDocument(InboxSource.E_INVOICE);
        d.changeStatus(status);
        return d;
    }

    @Test
    void limit_icinde_muhasebe_kabulu_dogrudan_kabul_edilir() {
        when(parameters.getDecimal(eq("inbox.approvalLimitTry"), any())).thenReturn(new BigDecimal("50000"));
        assertThat(workflow.onAccept(doc(InboxStatus.IN_REVIEW), new BigDecimal("50000"), false))
                .isEqualTo(InboxStatus.ACCEPTED);
    }

    @Test
    void limit_ustu_muhasebe_kabulu_yonetici_onayina_gider_yonetici_onaylar() {
        when(parameters.getDecimal(eq("inbox.approvalLimitTry"), any())).thenReturn(new BigDecimal("50000"));
        assertThat(workflow.onAccept(doc(InboxStatus.IN_REVIEW), new BigDecimal("50000.01"), false))
                .isEqualTo(InboxStatus.PENDING_APPROVAL);
        assertThat(workflow.onAccept(doc(InboxStatus.IN_REVIEW), new BigDecimal("90000"), true))
                .isEqualTo(InboxStatus.ACCEPTED);
        assertThatThrownBy(() -> workflow.onAccept(doc(InboxStatus.PENDING_APPROVAL), new BigDecimal("90000"), false))
                .isInstanceOf(BusinessException.class);
        assertThat(workflow.onAccept(doc(InboxStatus.PENDING_APPROVAL), new BigDecimal("90000"), true))
                .isEqualTo(InboxStatus.ACCEPTED);
    }

    @Test
    void kapali_belge_kabul_veya_ret_edilemez() {
        assertThatThrownBy(() -> workflow.onAccept(doc(InboxStatus.REGISTERED), BigDecimal.ONE, true))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> workflow.checkReject(doc(InboxStatus.ACCEPTED), true))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> workflow.checkReject(doc(InboxStatus.PENDING_APPROVAL), false))
                .isInstanceOf(BusinessException.class);
    }
}
