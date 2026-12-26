package com.sau.erp.inbox.workflow;

import com.sau.erp.inbox.repository.InboxDocumentRepository;
import com.sau.erp.mail.NotificationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Şemadaki "Hatirlatma gonder" adımı. jBPM çağırır (bpmn/gelen-fatura-onayi.bpmn). */
@Component
public class InboxDeadlineReminder {

    private final InboxDocumentRepository repository;
    private final NotificationService notifications;

    /** jBPM'in ürettiği işleyici derlenebilmek için parametresiz kurucu ister; çalışırken Spring aşağıdakini kullanır. */
    public InboxDeadlineReminder() {
        this(null, null);
    }

    @Autowired
    public InboxDeadlineReminder(InboxDocumentRepository repository, NotificationService notifications) {
        this.repository = repository;
        this.notifications = notifications;
    }

    public void remind(Long documentId) {
        repository.findById(documentId).ifPresent(notifications::deadlineNear);
    }
}
