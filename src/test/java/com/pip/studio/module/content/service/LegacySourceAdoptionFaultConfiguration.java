package com.pip.studio.module.content.service;

import com.pip.studio.module.execution.model.dto.SourceResolutionJobIntentDTO;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/** 隔离IT专用：真实来源Job插入后、外层采用事务提交前注入故障。 */
@TestConfiguration(proxyBeanMethods = false)
@Profile("test & ownerflow & !prod")
public class LegacySourceAdoptionFaultConfiguration {
    @Bean
    Faults legacySourceAdoptionFaults() { return new Faults(); }

    @Aspect
    static class Faults {
        private final AtomicReference<String> armed = new AtomicReference<>();

        void arm(String requestId) {
            if (!armed.compareAndSet(null, requestId)) throw new IllegalStateException("Fault already armed");
        }

        void clear(String requestId) { armed.compareAndSet(requestId, null); }

        @Around("execution(* com.pip.studio.module.execution.service.JobService.createSourceResolutionJobRef(..))")
        public Object failAfterJobInsert(ProceedingJoinPoint invocation) throws Throwable {
            Object result = invocation.proceed();
            var intent = (SourceResolutionJobIntentDTO) invocation.getArgs()[1];
            String requestId = armed.get();
            if (requestId != null && Objects.equals(intent.requestId(), "legacy-source-read:" + requestId)) {
                if (!TransactionSynchronizationManager.isActualTransactionActive()) {
                    throw new IllegalStateException("Fault must run inside the adoption transaction");
                }
                throw new IllegalStateException("Isolated failure after real source Job insert");
            }
            return result;
        }
    }
}
