package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.JobCompletionStatusEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PublishJobTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryResultDTO;
import com.pip.studio.module.publish.service.PublishAttemptOwnerService;
import com.pip.studio.module.publish.service.PublishExecutionEligibilityService;
import com.pip.studio.module.publish.service.PublishHandoffService;
import com.pip.studio.module.publish.service.PublishPlanStatusService;
import com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutor;
import com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutorRegistry;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 发布计划目标 Job Owner。只处理新冻结包协议，不接管旧文章/贴图 Job。
 */
@Service
@Slf4j
public class PublishPlanTargetDeliveryJobService implements JobQueueTaskHandler {
    /** 发布 Worker 标识前缀；实例后缀用于区分多实例和并行执行者。 */
    private static final String WORKER_PREFIX = "publish-plan-target-delivery:";
    /** 当前目标执行租约超时，单位秒。 */
    private static final int LEASE_TIMEOUT_SECONDS = 300;
    /** 发布任务心跳间隔，单位秒；必须明显小于租约时长。 */
    private static final int HEARTBEAT_INTERVAL_SECONDS = 30;
    private final JobCenterService jobCenterService;
    private final JobService jobService;
    private final PublishAttemptOwnerService attemptOwnerService;
    private final PublishDeliveryExecutorRegistry executorRegistry;
    private final PublishAdapterRegistry adapterRegistry;
    private final ObjectMapper objectMapper;
    private final CommandService commandService;
    private final PublishPlanStatusService planStatusService;
    private final PublishExecutionEligibilityService eligibilityService;
    private final PublishHandoffService handoffService;
    private final PlatformTransactionManager transactionManager;
    private final TaskScheduler heartbeatScheduler;
    private final String workerId = WORKER_PREFIX + UUID.randomUUID();

    public PublishPlanTargetDeliveryJobService(JobCenterService jobCenterService, JobService jobService,
            PublishAttemptOwnerService attemptOwnerService, PublishDeliveryExecutorRegistry executorRegistry,
            PublishAdapterRegistry adapterRegistry,
            ObjectMapper objectMapper, CommandService commandService, PublishPlanStatusService planStatusService,
            PublishExecutionEligibilityService eligibilityService, PublishHandoffService handoffService,
            PlatformTransactionManager transactionManager,
            @Qualifier("jobLeaseHeartbeatScheduler") TaskScheduler heartbeatScheduler) {
        this.jobCenterService = jobCenterService;
        this.jobService = jobService;
        this.attemptOwnerService = attemptOwnerService;
        this.executorRegistry = executorRegistry;
        this.adapterRegistry = adapterRegistry;
        this.objectMapper = objectMapper;
        this.commandService = commandService;
        this.planStatusService = planStatusService;
        this.eligibilityService = eligibilityService;
        this.handoffService = handoffService;
        this.transactionManager = transactionManager;
        this.heartbeatScheduler = heartbeatScheduler;
    }

    @Override
    public List<String> supportedTaskTypes() {
        return List.of(PublishJobTypeEnum.PLAN_TARGET_DELIVER.getValue());
    }

    /**
     * 领取并执行单个冻结发布目标；外部调用前先持久化 Attempt。
     */
    @Override
    public boolean handleQueuedJob(Long taskId) {
        TbJob task = jobCenterService.claimQueuedJobById(taskId, supportedTaskTypes(), workerId,
                "正在执行平台发布", LEASE_TIMEOUT_SECONDS, true);
        if (task == null) return false;
        JobExecutionLeaseDTO lease = new JobExecutionLeaseDTO(task.getId(), task.getWorkspaceId(),
                task.getCommandId(), task.getUserId(), task.getAccountId(), task.getType(),
                task.getWorkerId(), task.getExecutionToken(), task.getTraceId());
        ScheduledFuture<?> heartbeat = null;
        try {
            Instant deadline = Instant.now().plusSeconds(LEASE_TIMEOUT_SECONDS);
            heartbeat = heartbeatScheduler.scheduleAtFixedRate(
                    () -> renew(lease, deadline),
                    Instant.now().plusSeconds(HEARTBEAT_INTERVAL_SECONDS),
                    Duration.ofSeconds(HEARTBEAT_INTERVAL_SECONDS));
            execute(task, lease);
        } catch (Exception exception) {
            log.warn("发布任务执行未收敛，jobId={}，等待租约恢复", task.getId());
        } finally {
            if (heartbeat != null) {
                heartbeat.cancel(false);
            }
        }
        return true;
    }

    private void renew(JobExecutionLeaseDTO lease, Instant deadline) {
        if (!Instant.now().isBefore(deadline)) {
            return;
        }
        try {
            if (!jobCenterService.renewRunningJobLease(lease.jobId(), lease.workerId(), lease.executionToken(),
                    LEASE_TIMEOUT_SECONDS)) {
                log.warn("发布任务续租被拒绝，jobId={}", lease.jobId());
            }
        } catch (Exception exception) {
            log.warn("发布任务续租失败，jobId={}", lease.jobId());
        }
    }

    private void execute(TbJob task, JobExecutionLeaseDTO lease) {
        PublishAttemptOwnerService.AttemptContext attempt = null;
        AtomicBoolean externalCallStarted = new AtomicBoolean(false);
        PublishDeliveryResultDTO result = null;
        try {
            JsonNode input = objectMapper.readTree(task.getInputJson());
            var prepared = new TransactionTemplate(transactionManager).execute(status ->
                    attemptOwnerService.preflight(jobService.requireExecutionLease(lease, false), input));
            PublishDeliveryExecutor executor = executorRegistry.find(prepared.adapterKey(), prepared);
            if (executor == null) {
                result = new PublishDeliveryResultDTO(false, false, "submit",
                        "当前平台执行能力不可用，尚未创建外部投递 Attempt", null,
                        "{\"unavailable\":true,\"preflight\":true}");
            } else {
                var descriptor = adapterRegistry.descriptor(executor.adapterKey());
                if (descriptor == null || executor.adapterVersion() <= 0
                        || descriptor.version() != executor.adapterVersion()) {
                    throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                            "发布 Worker 的执行器版本与已注册适配器声明不一致");
                }
                // 只有执行器、适配器版本和冻结协议均通过无副作用预检后才创建正式 Attempt。
                attempt = new TransactionTemplate(transactionManager).execute(status ->
                        attemptOwnerService.begin(jobService.requireExecutionLease(lease, false), input));
                PublishAttemptOwnerService.AttemptContext currentAttempt = attempt;
                int adapterVersion = executor.adapterVersion();
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    jobService.requireExecutionLease(lease, false);
                    attemptOwnerService.bindAdapterVersion(currentAttempt, adapterVersion);
                });
                Runnable eligibility = () -> requireExternalCallEligibility(lease, currentAttempt, false);
                result = executor.execute(attempt.request(), eligibility, () -> {
                    if (PlatformDeliveryActionEnum.HANDOFF.getValue().equals(currentAttempt.request().actionType())) {
                        throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "材料交接不能执行远端投递副作用");
                    }
                    requireExternalCallEligibility(lease, currentAttempt, true);
                    // 资格检查通过后才允许进入发布副作用；其后的网络异常按未知处理。
                    externalCallStarted.set(true);
                });
            }
            if (result == null) {
                result = observation(externalCallStarted.get());
            }
        } catch (Exception ex) {
            if (attempt == null) {
                finishJob(lease, null, false);
                return;
            }
            result = observation(externalCallStarted.get());
        }

        if (attempt == null) {
            finishJob(lease, result, false);
            return;
        }
        if (result.success() && PlatformDeliveryActionEnum.HANDOFF.getValue().equals(attempt.request().actionType())) {
            completeHandoff(lease, attempt, result);
            settlePlan(task, attempt.request().planId());
            return;
        }

        boolean claimApplied;
        try {
            claimApplied = attemptOwnerService.finish(attempt, result);
        } catch (Exception persistenceFailure) {
            // 仅补记本地结果，不重放外部执行。保留已收到的远端标识供后续核对。
            result = new PublishDeliveryResultDTO(false, externalCallStarted.get(), "submit",
                    externalCallStarted.get() ? "平台执行结果待核实" : "发布前校验失败",
                    result.externalRefId(), result.responseJson());
            try {
                claimApplied = attemptOwnerService.finish(attempt, result);
            } catch (Exception observationFailure) {
                log.warn("发布结果持久化未完成，jobId={}，attemptId={}，保留占用等待核对",
                        task.getId(), attempt.attempt().getId());
                finishJob(lease, result, false);
                return;
            }
        }
        if (!claimApplied) {
            log.warn("发布结果未改变当前占用，jobId={}，attemptId={}", task.getId(), attempt.attempt().getId());
            finishJob(lease, result, false);
            return;
        }

        ObjectNode output = output(attempt.attempt().getId(), result);
        settlePlan(task, attempt.request().planId());
        finishJob(lease, result, result.success(), output);
    }

    /** 本地产物、ready 回执与 Job 完成必须一起提交；失败保留原租约供恢复，不补发。 */
    private void completeHandoff(JobExecutionLeaseDTO lease, PublishAttemptOwnerService.AttemptContext attempt,
            PublishDeliveryResultDTO result) {
        if (result.externalEffectUnknown() || result.externalRefId() != null
                || !"handoffReady".equals(result.step())) {
            throw new BusinessException(Code.PUBLISH_DELIVERY_EVIDENCE_INVALID);
        }
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            var job = jobService.requireExecutionLease(lease, false);
            var manifest = handoffService.manifest(job, attempt);
            var artifact = jobService.storeHandoffArtifact(lease, manifest.packageVersionId(),
                    objectMapper.valueToTree(manifest).toString());
            var evidence = objectMapper.createObjectNode().put("artifactId", artifact.artifactId().toString())
                    .put("artifactHash", artifact.checksum()).put("providerVerified", false);
            var ready = new PublishDeliveryResultDTO(true, false, "handoffReady", result.message(),
                    null, evidence.toString());
            if (!attemptOwnerService.finish(attempt, ready)) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
            var output = output(attempt.attempt().getId(), ready);
            output.put("artifactId", artifact.artifactId().toString())
                    .put("artifactHash", artifact.checksum()).put("providerVerified", false);
            jobService.finishLeasedJob(lease, JobCompletionStatusEnum.COMPLETED, output, ready.message());
        });
    }

    private void settlePlan(TbJob task, Long planId) {
        try {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                var summary = planStatusService.refresh(task.getWorkspaceId(), planId, task.getUserId());
                if (summary.executionSettled()) {
                    commandService.settleConfirmedPublishPlan(workspaceContext(task), task.getCommandId(), summary);
                }
            });
        } catch (Exception ex) {
            // 聚合失败不改写已提交的 Attempt/Receipt，也不能重发成功目标。
            log.warn("发布计划或 Command 状态待收敛，jobId={}，planId={}",
                    task.getId(), planId);
        }
    }

    private PublishDeliveryResultDTO observation(boolean externalCallStarted) {
        return new PublishDeliveryResultDTO(false, externalCallStarted, "submit",
                externalCallStarted ? "平台执行结果待核实" : "发布前校验失败", null, "{}");
    }

    /** 每次外部调用前使用独立短事务复核，事务提交后才进入 HTTP。 */
    private void requireExternalCallEligibility(JobExecutionLeaseDTO lease,
            PublishAttemptOwnerService.AttemptContext attempt, boolean externalEffect) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            jobService.requireExecutionLease(lease, false);
            eligibilityService.requireEligible(attempt.request(), externalEffect);
            if (externalEffect && attempt.request().testGrantId() != null) {
                attemptOwnerService.markTestGrantEffectChecked(attempt);
            }
        });
    }

    private ObjectNode output(Long attemptId, PublishDeliveryResultDTO result) {
        ObjectNode output = objectMapper.createObjectNode();
        if (attemptId != null) output.put("publishAttemptId", attemptId);
        if (result != null) {
            output.put("step", result.step()).put("externalEffectUnknown", result.externalEffectUnknown())
                    .put("message", result.message());
            if (result.externalRefId() != null) output.put("externalRefId", result.externalRefId());
        }
        return output;
    }

    private void finishJob(JobExecutionLeaseDTO lease, PublishDeliveryResultDTO result, boolean success) {
        finishJob(lease, result, success, output(null, result));
    }

    /** 只终结当前目标 Job，不经 failLeasedAction 提前终结多目标 Command。 */
    private void finishJob(JobExecutionLeaseDTO lease, PublishDeliveryResultDTO result,
            boolean success, ObjectNode output) {
        try {
            new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                    jobService.finishLeasedJob(lease, success ? JobCompletionStatusEnum.COMPLETED
                                    : JobCompletionStatusEnum.FAILED, output,
                            result == null ? Code.PUBLISH_PLAN_INVALID.getMessage() : result.message()));
        } catch (Exception ex) {
            log.warn("发布 Job 收尾未完成或租约失效，jobId={}，保留已记录的平台事实", lease.jobId());
        }
    }

    private com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext workspaceContext(TbJob task) {
        return com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext.builder()
                .workspaceId(task.getWorkspaceId()).operatorUserId(task.getUserId())
                .requestSource("job").traceId(task.getTraceId()).build();
    }
}
