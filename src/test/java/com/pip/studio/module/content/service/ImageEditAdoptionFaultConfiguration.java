package com.pip.studio.module.content.service;

import com.pip.studio.module.content.entity.TbContentBody;
import com.pip.studio.module.content.entity.TbContentItem;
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

/** 只在显式隔离IT中使用：在真实Mapper写入之后、采用事务提交之前注入故障。 */
@TestConfiguration(proxyBeanMethods = false)
@Profile("test & ownerflow & !prod")
public class ImageEditAdoptionFaultConfiguration {
    @Bean
    AdoptionFaults imageEditAdoptionFaults() {
        return new AdoptionFaults();
    }

    enum Point { BODY, HEAD, RECEIPT }

    @Aspect
    public static class AdoptionFaults {
        private final AtomicReference<Ticket> armed = new AtomicReference<>();

        Ticket arm(Point point, Long workspaceId, Long itemId, Long candidateId) {
            var ticket = new Ticket(point, workspaceId, itemId, candidateId);
            if (!armed.compareAndSet(null, ticket)) throw new IllegalStateException("Adoption fault already armed");
            return ticket;
        }

        void clear(Ticket ticket) {
            armed.compareAndSet(ticket, null);
        }

        @Around("execution(* com.pip.studio.module.content.mapper.TbContentBodyMapper.insertRevision(..))")
        public Object afterBody(ProceedingJoinPoint invocation) throws Throwable {
            Object result = invocation.proceed();
            var body = (TbContentBody) invocation.getArgs()[0];
            fail(Point.BODY, body.getWorkspaceId(), body.getContentItemId(), null);
            return result;
        }

        @Around("execution(* com.pip.studio.module.content.mapper.TbContentItemMapper.updateRevisionHead(..))")
        public Object afterHead(ProceedingJoinPoint invocation) throws Throwable {
            Object result = invocation.proceed();
            var item = (TbContentItem) invocation.getArgs()[0];
            fail(Point.HEAD, item.getWorkspaceId(), item.getId(), null);
            return result;
        }

        @Around("execution(* com.pip.studio.module.content.mapper.TbContentImageEditCandidateMapper.markAdopted(..))")
        public Object afterReceipt(ProceedingJoinPoint invocation) throws Throwable {
            Object result = invocation.proceed();
            fail(Point.RECEIPT, (Long) invocation.getArgs()[0], null, (Long) invocation.getArgs()[1]);
            return result;
        }

        private void fail(Point point, Long workspaceId, Long itemId, Long candidateId) {
            var ticket = armed.get();
            if (ticket == null || ticket.point() != point || !Objects.equals(ticket.workspaceId(), workspaceId)
                    || point == Point.RECEIPT && !Objects.equals(ticket.candidateId(), candidateId)
                    || point != Point.RECEIPT && !Objects.equals(ticket.itemId(), itemId)) return;
            if (!TransactionSynchronizationManager.isActualTransactionActive()
                    || !TransactionSynchronizationManager.isSynchronizationActive()) {
                throw new IllegalStateException("Adoption fault requires the real transaction");
            }
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCompletion(int status) { ticket.completion().set(status); }
            });
            throw new IllegalStateException("Isolated image adoption failure at " + point);
        }
    }

    record Ticket(Point point, Long workspaceId, Long itemId, Long candidateId, AtomicReference<Integer> completion) {
        Ticket(Point point, Long workspaceId, Long itemId, Long candidateId) {
            this(point, workspaceId, itemId, candidateId, new AtomicReference<>());
        }
    }
}
