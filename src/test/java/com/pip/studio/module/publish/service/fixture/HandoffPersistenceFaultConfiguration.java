package com.pip.studio.module.publish.service.fixture;

import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.model.dto.JobHandoffArtifactRefDTO;
import com.pip.studio.module.execution.entity.TbJobArtifact;
import com.pip.studio.module.execution.mapper.TbJobArtifactMapper;
import com.pip.studio.module.publish.service.PublishAttemptOwnerService;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;

/** 仅显式导入的隔离资产：真实方法执行后制造本地故障，不替换 Owner 或事务管理器。 */
@TestConfiguration(proxyBeanMethods = false)
@Profile("test & ownerflow & !prod")
public class HandoffPersistenceFaultConfiguration {
    @Bean
    PersistenceFaults handoffPersistenceFaults(TbJobArtifactMapper artifacts, PlatformTransactionManager transactions) {
        return new PersistenceFaults(artifacts, transactions);
    }

    enum Point { ARTIFACT, ATTEMPT, JOB, AGGREGATION, REMOTE_OBSERVATION }

    /** 以单次账号/计划身份限定故障，不干扰同一环境其他 Worker。 */
    @Aspect
    public static class PersistenceFaults {
        private final AtomicReference<Ticket> armed = new AtomicReference<>();
        private final TbJobArtifactMapper artifacts;
        private final TransactionTemplate transactions;

        PersistenceFaults(TbJobArtifactMapper artifacts, PlatformTransactionManager transactions) {
            this.artifacts = artifacts;
            this.transactions = new TransactionTemplate(transactions);
        }

        Ticket arm(Point point, Long accountId, Long planId) {
            var ticket = new Ticket(point, accountId, planId);
            if (!armed.compareAndSet(null, ticket)) throw new IllegalStateException("A fault is already armed");
            return ticket;
        }

        void clear(Ticket ticket) {
            armed.compareAndSet(ticket, null);
        }

        @Around("execution(* com.pip.studio.module.execution.service.JobService.storeHandoffArtifact(..))")
        public Object afterArtifact(ProceedingJoinPoint invocation) throws Throwable {
            Object result = invocation.proceed();
            var lease = (JobExecutionLeaseDTO) invocation.getArgs()[0];
            var ticket = armed.get();
            if (ticket != null && ticket.point == Point.ARTIFACT && Objects.equals(ticket.accountId, lease.accountId())) {
                ticket.artifactRow = artifacts.selectById(((JobHandoffArtifactRefDTO) result).artifactId());
            }
            fail(Point.ARTIFACT, lease.accountId(), null);
            return result;
        }

        @Around("execution(* com.pip.studio.module.publish.service.PublishAttemptOwnerService.finish(..))")
        public Object afterAttempt(ProceedingJoinPoint invocation) throws Throwable {
            var context = (PublishAttemptOwnerService.AttemptContext) invocation.getArgs()[0];
            Long accountId = context.attempt().getPlatformAccountId();
            var ticket = armed.get();
            if (!"handoff".equals(context.request().actionType()) && matches(ticket, Point.REMOTE_OBSERVATION, accountId, null)) {
                String position = "attempt:" + ticket.observations.incrementAndGet();
                // 真实finish加入外层事务；故障必须发生在提交前，不能依赖AOP拦截器排序。
                return transactions.execute(status -> {
                    try {
                        Object result = invocation.proceed();
                        fail(Point.REMOTE_OBSERVATION, accountId, null, position);
                        return result;
                    } catch (RuntimeException | Error failure) {
                        throw failure;
                    } catch (Throwable failure) {
                        throw new IllegalStateException("Isolated observation transaction failed", failure);
                    }
                });
            }
            Object result = invocation.proceed();
            if ("handoff".equals(context.request().actionType())) {
                fail(Point.ATTEMPT, accountId, null);
            }
            return result;
        }

        @Around("execution(* com.pip.studio.module.execution.service.JobService.finishLeasedJob(..))")
        public Object afterJob(ProceedingJoinPoint invocation) throws Throwable {
            Object result = invocation.proceed();
            var lease = (JobExecutionLeaseDTO) invocation.getArgs()[0];
            fail(Point.JOB, lease.accountId(), null);
            fail(Point.REMOTE_OBSERVATION, lease.accountId(), null, "job");
            return result;
        }

        @Around("execution(* com.pip.studio.module.publish.service.PublishPlanStatusService.refresh(..))")
        public Object afterAggregation(ProceedingJoinPoint invocation) throws Throwable {
            Object result = invocation.proceed();
            fail(Point.AGGREGATION, null, (Long) invocation.getArgs()[1]);
            return result;
        }

        private void fail(Point point, Long accountId, Long planId) {
            fail(point, accountId, planId, point.name());
        }

        private boolean matches(Ticket ticket, Point point, Long accountId, Long planId) {
            return ticket != null && ticket.point == point
                    && (point == Point.AGGREGATION ? Objects.equals(ticket.planId, planId)
                        : Objects.equals(ticket.accountId, accountId));
        }

        private void fail(Point point, Long accountId, Long planId, String position) {
            var ticket = armed.get();
            if (!matches(ticket, point, accountId, planId)
                    || point != Point.REMOTE_OBSERVATION && !ticket.triggered.compareAndSet(false, true)) return;
            if (!TransactionSynchronizationManager.isActualTransactionActive()
                    || !TransactionSynchronizationManager.isSynchronizationActive()) {
                throw new IllegalStateException("Fault requires the real persistence transaction");
            }
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCompletion(int status) {
                    if (!ticket.expectedPositions.contains(position)
                            || ticket.completions.putIfAbsent(position, status) != null) {
                        ticket.invalidCompletion.set(true);
                    }
                    ticket.completed.countDown();
                }
            });
            throw new IllegalStateException("Isolated handoff persistence failure at " + point);
        }
    }

    static final class Ticket {
        private final Point point;
        private final Long accountId;
        private final Long planId;
        private final AtomicBoolean triggered = new AtomicBoolean();
        private final AtomicInteger observations = new AtomicInteger();
        private final AtomicBoolean invalidCompletion = new AtomicBoolean();
        private final CountDownLatch completed;
        private final Set<String> expectedPositions;
        private final ConcurrentHashMap<String, Integer> completions = new ConcurrentHashMap<>();
        private volatile TbJobArtifact artifactRow;

        private Ticket(Point point, Long accountId, Long planId) {
            this.point = point;
            this.accountId = accountId;
            this.planId = planId;
            // 远端成功后的两次本地 Attempt 写入及最后 Job 收尾均失败，才允许移动租约。
            this.expectedPositions = point == Point.REMOTE_OBSERVATION ? Set.of("attempt:1", "attempt:2", "job") : Set.of(point.name());
            this.completed = new CountDownLatch(expectedPositions.size());
        }

        int awaitCompletion(Duration timeout) throws InterruptedException {
            if (!completed.await(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new IllegalStateException("The armed persistence transaction did not finish");
            }
            if (invalidCompletion.get() || !completions.keySet().equals(expectedPositions)
                    || completions.values().stream().anyMatch(value -> value != TransactionSynchronization.STATUS_ROLLED_BACK)) {
                throw new IllegalStateException("Every armed persistence position must roll back: " + completions);
            }
            return TransactionSynchronization.STATUS_ROLLED_BACK;
        }

        TbJobArtifact originalArtifactRow() {
            if (artifactRow == null) throw new IllegalStateException("The original artifact was not observed");
            return artifactRow;
        }
    }
}
