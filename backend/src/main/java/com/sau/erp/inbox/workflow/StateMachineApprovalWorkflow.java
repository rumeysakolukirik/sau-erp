package com.sau.erp.inbox.workflow;

import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.inbox.domain.InboxDocument;
import com.sau.erp.inbox.domain.InboxStatus;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Onay akışının durum makinesi uygulaması. Limit: app_parameter inbox.approvalLimitTry (BR-13). */
@Component
public class StateMachineApprovalWorkflow implements ApprovalWorkflow {

    private final ParameterService parameters;

    public StateMachineApprovalWorkflow(ParameterService parameters) {
        this.parameters = parameters;
    }

    @Override
    public InboxStatus onAccept(InboxDocument document, BigDecimal amountTry, boolean manager) {
        return switch (document.getStatus()) {
            case NEW, IN_REVIEW -> manager || amountTry.compareTo(approvalLimit()) <= 0
                    ? InboxStatus.ACCEPTED : InboxStatus.PENDING_APPROVAL;
            case PENDING_APPROVAL -> {
                if (!manager) {
                    throw new BusinessException(ErrorCode.FORBIDDEN,
                            "Onay limitini (" + approvalLimit().toPlainString() + " TL) aşan faturayı yönetici onaylar (BR-13)");
                }
                yield InboxStatus.ACCEPTED;
            }
            default -> throw new BusinessException("Bu durumdaki belge kabul edilemez: " + document.getStatus());
        };
    }

    @Override
    public void checkReject(InboxDocument document, boolean manager) {
        if (!document.getStatus().isOpen()) {
            throw new BusinessException("Bu durumdaki belge reddedilemez: " + document.getStatus());
        }
        if (document.getStatus() == InboxStatus.PENDING_APPROVAL && !manager) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Yönetici onayı bekleyen belgeyi yönetici reddeder");
        }
    }

    @Override
    public BigDecimal approvalLimit() {
        return parameters.getDecimal("inbox.approvalLimitTry", new BigDecimal("50000"));
    }
}
