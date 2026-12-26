package com.sau.erp.common.integrator;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Sahte istemciler yalnızca {@code erp.integrator.provider=mock} iken (varsayılan) devreye girer. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ConditionalOnProperty(name = "erp.integrator.provider", havingValue = IntegratorProperties.MOCK, matchIfMissing = true)
public @interface ConditionalOnMockIntegrator {
}
