package com.sau.erp.audit;

import com.sau.erp.common.logging.RequestContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/** Denetim kaydı yazar. Çağıran işlemin transaction'ına katılır: iş geri alınırsa kayıt da alınır. */
@Service
public class AuditService {

    private static final Logger log = LogManager.getLogger(AuditService.class);

    /** Denetlenen her işlemde yayımlanır; ör. radar, belge kesinleşince taramayı buradan öğrenir. */
    public record AuditedEvent(String entityType, Long entityId, String action) {
    }

    private final AuditLogRepository repository;
    private final ApplicationEventPublisher events;

    public AuditService(AuditLogRepository repository, ApplicationEventPublisher events) {
        this.repository = repository;
        this.events = events;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String entityType, Long entityId, String action,
                       Map<String, Object> oldValue, Map<String, Object> newValue, Long userId) {
        repository.save(new AuditLog(entityType, entityId, action, oldValue, newValue, userId, traceId()));
        events.publishEvent(new AuditedEvent(entityType, entityId, action));
        log.info("DENETİM {} {}#{} kullanıcı={}", action, entityType, entityId, userId);
    }

    private static String traceId() {
        return RequestContext.traceOrRequestId();
    }
}
