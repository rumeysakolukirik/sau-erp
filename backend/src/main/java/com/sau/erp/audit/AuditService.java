package com.sau.erp.audit;

import com.sau.erp.common.logging.RequestContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/** Denetim kaydı yazar. Çağıran işlemin transaction'ına katılır: iş geri alınırsa kayıt da alınır. */
@Service
public class AuditService {

    private static final Logger log = LogManager.getLogger(AuditService.class);

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String entityType, Long entityId, String action,
                       Map<String, Object> oldValue, Map<String, Object> newValue, Long userId) {
        repository.save(new AuditLog(entityType, entityId, action, oldValue, newValue, userId, traceId()));
        log.info("DENETİM {} {}#{} kullanıcı={}", action, entityType, entityId, userId);
    }

    private static String traceId() {
        String id = RequestContext.requestId();
        if (id == null) {
            return null;
        }
        String compact = id.replace("-", "");
        return compact.length() > 32 ? compact.substring(0, 32) : compact;
    }
}
