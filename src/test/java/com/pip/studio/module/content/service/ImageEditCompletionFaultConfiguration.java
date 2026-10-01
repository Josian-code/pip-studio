package com.pip.studio.module.content.service;

import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/** 仅显式隔离IT使用；真实候选和Artifact已写入但外层收尾事务尚未提交时制造一次故障。 */
@TestConfiguration(proxyBeanMethods = false)
@Profile("test & ownerflow & !prod")
public class ImageEditCompletionFaultConfiguration {
    @Bean
    CompletionFaults imageEditCompletionFaults() { return new CompletionFaults(); }

    @Aspect
    public static class CompletionFaults {
        private final AtomicReference<Ticket> armed = new AtomicReference<>();

        Ticket arm(Long workspaceId, Long jobId) {
            var ticket = new Ticket(workspaceId, jobId);
            if (!armed.compareAndSet(null, ticket)) throw new IllegalStateException("Image completion fault already armed");
            return ticket;
        }

        void clear(Ticket ticket) { armed.compareAndSet(ticket, null); }

        @Around("execution(* com.pip.studio.module.execution.service.JobService.storeImageEditArtifact(..))")
        public Object afterArtifact(ProceedingJoinPoint invocation) throws Throwable {
            Object result = invocation.proceed();
            var lease = (JobExecutionLeaseDTO) invocation.getArgs()[0];
            var ticket = armed.get();
            if (ticket != null && Objects.equals(ticket.workspaceId(), lease.workspaceId())
                    && Objects.equals(ticket.jobId(), lease.jobId())) {
                if (!TransactionSynchronizationManager.isActualTransactionActive()
                        || !TransactionSynchronizationManager.isSynchronizationActive()) {
                    throw new IllegalStateException("Completion fault requires the real transaction");
                }
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override public void afterCompletion(int status) { ticket.completion().set(status); }
                });
                throw new IllegalStateException("Isolated image completion failure after artifact");
            }
            return result;
        }
    }

    record Ticket(Long workspaceId, Long jobId, AtomicReference<Integer> completion) {
        Ticket(Long workspaceId, Long jobId) { this(workspaceId, jobId, new AtomicReference<>()); }
    }
}
