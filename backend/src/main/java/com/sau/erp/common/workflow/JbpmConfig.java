package com.sau.erp.common.workflow;

import org.kie.kogito.correlation.CorrelationService;
import org.kie.kogito.event.correlation.DefaultCorrelationService;
import org.kie.kogito.process.WorkItemHandlerConfig;
import org.kie.kogito.process.impl.CachedWorkItemHandlerConfig;
import org.kie.kogito.process.workitems.impl.DefaultKogitoWorkItemHandler;
import org.kie.kogito.services.uow.CollectingUnitOfWorkFactory;
import org.kie.kogito.services.uow.DefaultUnitOfWorkManager;
import org.kie.kogito.uow.UnitOfWorkManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.core.annotation.Order;

/**
 * jBPM 10 (Apache KIE) ayarı. BPMN şemaları derlemede {@code surec} ve
 * {@code org.kie.kogito.app} paketlerinde Java koduna çevrilir; burada bu kod Spring'e tanıtılır.
 *
 * <p>Üretilen REST uçları bilerek dışarıda bırakılır: süreci doğrudan ilerletmek rol, kontrol ve limit denetimini atlatırdı.
 * Kullanıcı görevlerinin bellekteki ayrı kopyası da kullanılmaz; bekleyen adım süreç kaydıyla veritabanında durur.
 */
@Configuration
@ComponentScan(basePackages = {"surec", "org.kie.kogito.app", "org.kie.kogito.handlers",
        "org.kie.kogito.persistence.springboot"},
        excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = {
                ".*Resource", ".*\\.UserTaskServiceProducer"}))
public class JbpmConfig {

    @Bean
    @Order(0)
    WorkItemHandlerConfig humanTaskHandler() {
        return new CachedWorkItemHandlerConfig().register("Human Task", new DefaultKogitoWorkItemHandler());
    }

    @Bean
    UnitOfWorkManager unitOfWorkManager() {
        return new DefaultUnitOfWorkManager(new CollectingUnitOfWorkFactory());
    }

    @Bean
    CorrelationService correlationService() {
        return new DefaultCorrelationService();
    }
}
