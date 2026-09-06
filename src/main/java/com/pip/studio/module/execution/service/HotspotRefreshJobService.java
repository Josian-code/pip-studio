package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.telemetry.HotspotCollectionTelemetry;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotCollectExecutionContext;
import com.pip.studio.module.inspiration.model.dto.HotspotSourceValidationResult;
import com.pip.studio.module.inspiration.model.vo.HotspotRefreshVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotRefreshOrchestrationService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminChannelManagementService;
import com.pip.studio.module.inspiration.service.ops.HotspotRateLimitService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;

/**
 * 热点刷新任务服务，负责认领并执行热点刷新队列任务。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class HotspotRefreshJobService implements JobQueueTaskHandler {

    /**
     * 热点采集 Job 默认租约，单位秒。
     */
    private static final int DEFAULT_LEASE_SECONDS = 900;
    /**
     * 热点采集 Job 最大心跳间隔，单位秒。
     */
    private static final int MAX_HEARTBEAT_INTERVAL_SECONDS = 30;
    /**
     * 热点采集 Job 最小心跳间隔，单位秒。
     */
    private static final int MIN_HEARTBEAT_INTERVAL_SECONDS = 5;

    private final TbJobMapper jobMapper;
    private final HotspotRefreshOrchestrationService hotspotRefreshOrchestrationService;
    private final JobCenterService jobCenterService;
    private final JobPlatformFactService jobPlatformFactService;
    private final JobQueueDispatchService jobQueueDispatchService;
    private final String workerId = buildWorkerId();
    private TaskScheduler jobLeaseHeartbeatScheduler;
    private HotspotCollectionTelemetry telemetry;
    private InspirationAdminChannelManagementService channelManagementService;

    @Autowired
    public void setChannelManagementService(InspirationAdminChannelManagementService channelManagementService) {
        this.channelManagementService = channelManagementService;
    }

    /**
     * 注入独立 Job 租约心跳调度器。单元测试直接构造服务时允许为空。
     *
     * @param scheduler Job 租约心跳调度器
     */
    @Autowired(required = false)
    public void setJobLeaseHeartbeatScheduler(
            @Qualifier("jobLeaseHeartbeatScheduler") TaskScheduler scheduler
    ) {
        this.jobLeaseHeartbeatScheduler = scheduler;
    }

    @Autowired(required = false)
    public void setTelemetry(HotspotCollectionTelemetry telemetry) {
        this.telemetry = telemetry;
    }

    /**
     * 返回当前服务支持的热点刷新任务类型。
     *
     * @return 任务类型集合
     */
    @Override
    public List<String> supportedTaskTypes() {
        return List.of(HotspotJobTypeEnum.GLOBAL_REFRESH.getValue());
    }

    /**
     * 按 Redis 队列传来的 Job ID 回查数据库、抢占租约并执行热点刷新。
     *
     * @param taskId Job ID
     * @return 成功抢占并执行时返回 true
     */
    @Override
    public boolean handleQueuedJob(Long taskId) {
        TbJob queuedTask = taskId == null ? null : jobMapper.selectById(taskId);
        if (queuedTask == null) {
            return false;
        }
        String queuedChannelKey = channelKey(queuedTask);
        HotspotRateLimitService.RefreshExecutionPermit executionPermit = queuedChannelKey.isBlank()
                ? HotspotRateLimitService.RefreshExecutionPermit.localOnly()
                : hotspotRefreshOrchestrationService.tryAcquireRefreshExecutionPermit(queuedChannelKey);
        if (!executionPermit.acquired()) {
            executionPermit.close();
            jobQueueDispatchService.enqueue(queuedTask);
            return false;
        }
        try (executionPermit) {
            String queuedTriggerType = triggerType(queuedTask);
            String queuedAction = action(queuedTask);
            TbJob task = telemetry == null
                    ? claimQueuedJob(taskId, claimMessage(queuedAction))
                    : telemetry.observe(
                            HotspotCollectionTelemetry.LEASE_ACQUIRE,
                            "unknown",
                            queuedTriggerType,
                    () -> claimQueuedJob(taskId, claimMessage(queuedAction))
            );
            if (task == null) {
                return false;
            }
            try (JobLeaseHeartbeat ignored = startLeaseHeartbeat(task)) {
                executeClaimedJob(task);
            }
            return true;
        }
    }

    private TbJob claimQueuedJob(Long taskId, String message) {
        return jobCenterService.claimQueuedJobById(
                taskId,
                supportedTaskTypes(),
                workerId,
                message,
                DEFAULT_LEASE_SECONDS,
                true
        );
    }

    private JobLeaseHeartbeat startLeaseHeartbeat(TbJob task) {
        if (task == null || task.getId() == null || jobLeaseHeartbeatScheduler == null) {
            return JobLeaseHeartbeat.none();
        }
        int leaseSeconds = task.getTimeoutSeconds() == null
                ? DEFAULT_LEASE_SECONDS
                : Math.max(1, task.getTimeoutSeconds());
        int intervalSeconds = Math.max(
                MIN_HEARTBEAT_INTERVAL_SECONDS,
                Math.min(MAX_HEARTBEAT_INTERVAL_SECONDS, leaseSeconds / 3)
        );
        ScheduledFuture<?> future = jobLeaseHeartbeatScheduler.scheduleAtFixedRate(
                () -> renewLease(task.getId(), task.getExecutionToken(), leaseSeconds),
                Instant.now().plusSeconds(intervalSeconds),
                Duration.ofSeconds(intervalSeconds)
        );
        return new JobLeaseHeartbeat(future);
    }

    private void renewLease(Long taskId, String executionToken, int leaseSeconds) {
        try {
            if (!jobCenterService.renewRunningJobLease(taskId, workerId, executionToken, leaseSeconds)) {
                log.warn("热点采集 Job 租约续期被拒绝，taskId={}，workerId={}，executionToken={}",
                        taskId, workerId, shortToken(executionToken));
            }
        } catch (Exception ex) {
            log.warn("热点采集 Job 租约续期失败，taskId={}，workerId={}，executionToken={}",
                    taskId, workerId, shortToken(executionToken), ex);
        }
    }

    /**
     * 执行已认领的热点刷新任务。
     *
     * @param task 已认领任务
     */
    public void executeClaimedJob(TbJob task) {
        // 权限始终绑定持久化操作者，不能让任务载荷里的 user_id 冒充管理员。
        try {
            if (isCancelRequested(task)) {
                finishJob(task, "canceled", currentOutput(task.getId()), "任务已取消");
                return;
            }
            if ("validateHotspotChannel".equals(action(task))) {
                runValidationJob(task);
            } else {
                runGlobalRefreshJob(task);
            }
        } catch (Exception ex) {
            ObjectNode output = JobPayloads.objectNode();
            output.put("error", JobPayloads.valueOrEmpty(ex.getMessage()));
            finishJob(task, "failed", output, "任务执行失败：" + JobPayloads.valueOrEmpty(ex.getMessage()));
        }
    }

    private void runValidationJob(TbJob task) {
        Long operatorUserId = task.getUserId();
        String channelKey = channelKey(task);
        if (channelKey.isBlank()) {
            throw new IllegalStateException("热点验证 Job 必须绑定单个渠道");
        }
        HotspotCollectExecutionContext executionContext = new HotspotCollectExecutionContext(
                task.getId(),
                task.getExecutionToken(),
                task.getWorkspaceId(),
                operatorUserId,
                triggerType(task),
                channelId(task)
        );
        HotspotSourceValidationResult validation = hotspotRefreshOrchestrationService.validateSource(
                executionContext,
                channelKey,
                () -> isCancelRequested(task)
        );
        ObjectNode output = JobPayloads.objectNode();
        output.put("taskAction", "validate");
        output.put("channelKey", validation.channelKey());
        output.put("channelName", validation.channelName());
        output.put("validationStatus", validation.ok() ? "passed" : "failed");
        output.put("statusCode", validation.statusCode());
        output.put("itemCount", validation.itemCount());
        output.put("partial", validation.partial());
        output.put("retryable", validation.retryable());
        output.put("blockedStage", validation.blockedStage());
        output.put("errorCode", validation.errorCode());
        output.put("errorMessage", validation.errorMessage());
        output.put("rawPayloadDigest", validation.rawPayloadDigest());
        output.put("diagnosticJson", validation.diagnosticJson());
        output.put("fieldCoverageJson", validation.fieldCoverageJson());
        output.put("payloadBytes", validation.payloadBytes());
        output.put("durationMillis", validation.durationMillis());
        output.put("validatedAt", validation.validatedAt());
        output.put("factsWritten", false);
        if ("canceled".equals(validation.errorCode())) {
            finishJob(task, "canceled", output, validation.message());
            return;
        }
        finishJob(task, validation.ok() ? "completed" : "failed", output, validation.message());
    }

    private void runGlobalRefreshJob(TbJob task) {
        Long operatorUserId = task.getUserId();
        String channelKey = channelKey(task);
        String triggerType = triggerType(task);
        if (channelKey.isBlank()) {
            throw new IllegalStateException("热点刷新 Job 必须绑定单个渠道");
        }
        HotspotCollectExecutionContext executionContext = new HotspotCollectExecutionContext(
                task.getId(),
                task.getExecutionToken(),
                task.getWorkspaceId(),
                operatorUserId,
                triggerType,
                channelId(task)
        );
        boolean recovery = "recoverHotspotChannel".equals(action(task));
        boolean enable = "validateAndEnableHotspotChannel".equals(action(task));
        boolean adminCollect = enable || "adminCollectHotspotChannel".equals(action(task));
        HotspotRefreshVO refresh = recovery
                ? hotspotRefreshOrchestrationService.recoverSource(executionContext, channelKey, () -> isCancelRequested(task))
                : adminCollect
                    ? hotspotRefreshOrchestrationService.collectAdminSource(executionContext, channelKey, () -> isCancelRequested(task))
                    : hotspotRefreshOrchestrationService.refreshSource(executionContext, channelKey, () -> isCancelRequested(task));
        ObjectNode output = JobPayloads.objectNode();
        output.put("taskAction", enable ? "validate_enable" : recovery ? "recover" : "collect");
        if (enable) output.put("enabled", false);
        output.put("refreshScope", "channel");
        output.put("channelKey", channelKey);
        output.put("count", intValue(refresh == null ? null : refresh.getCount()));
        output.put("refreshedCount", intValue(refresh == null ? null : refresh.getRefreshedCount()));
        output.put("channelCount", intValue(refresh == null ? null : refresh.getChannelCount()));
        output.put("failedCount", intValue(refresh == null ? null : refresh.getFailedCount()));
        output.put("skippedCount", intValue(refresh == null ? null : refresh.getSkippedCount()));
        output.put("cooldownCount", intValue(refresh == null ? null : refresh.getCooldownCount()));
        output.put("batchId", JobPayloads.valueOrEmpty(refresh == null ? "" : refresh.getBatchId()));
        output.put("triggerType", JobPayloads.valueOrEmpty(refresh == null ? "" : refresh.getTriggerType()));
        output.put("plannedChannelCount", intValue(refresh == null ? null : refresh.getPlannedChannelCount()));
        output.put("executedChannelCount", intValue(refresh == null ? null : refresh.getExecutedChannelCount()));
        output.put("partialChannelCount", intValue(refresh == null ? null : refresh.getPartialChannelCount()));
        output.put("degradedChannelCount", intValue(refresh == null ? null : refresh.getDegradedChannelCount()));
        output.set("globalBudget", objectValue(refresh == null ? null : refresh.getGlobalBudget()));
        output.set("batchEnvelope", objectValue(refresh == null ? null : refresh.getBatchEnvelope()));
        output.put("qualitySnapshotCount", intValue(refresh == null ? null : refresh.getQualitySnapshotCount()));
        output.put("cacheUpdatedCount", intValue(refresh == null ? null : refresh.getCacheUpdatedCount()));
        output.put("trendPointCount", intValue(refresh == null ? null : refresh.getTrendPointCount()));
        output.put("partial", boolValue(refresh == null ? null : refresh.getPartial()));
        output.put("canceled", boolValue(refresh == null ? null : refresh.getCanceled()));
        output.set("failedChannels", arrayValue(refresh == null ? null : refresh.getFailedChannels()));
        output.set("rateLimitedChannels", arrayValue(refresh == null ? null : refresh.getRateLimitedChannels()));
        if (refresh != null && Boolean.TRUE.equals(refresh.getCanceled())) {
            finishJob(task, "canceled", output, globalRefreshMessage(refresh));
            return;
        }
        boolean domainFailed = refresh == null
                || !Boolean.TRUE.equals(refresh.getOk())
                || intValue(refresh.getFailedCount()) > 0
                || (recovery || adminCollect) && (intValue(refresh.getSkippedCount()) > 0
                || intValue(refresh.getCooldownCount()) > 0
                || (recovery || enable) && intValue(refresh.getRefreshedCount()) == 0
                || Boolean.TRUE.equals(refresh.getPartial()));
        if (enable && !domainFailed) {
            channelManagementService.enableAfterValidation(executionContext);
            output.put("enabled", true);
        }
        finishJob(
                task,
                domainFailed ? "failed" : "completed",
                output,
                enable ? (domainFailed
                        ? "检测未通过，渠道未启用；请查看本次采集的有效内容和失败诊断。" + globalRefreshMessage(refresh)
                        : "检测通过，渠道已启用并进入恢复观察，原有归属和订阅设置保持不变。")
                        : globalRefreshMessage(refresh)
        );
    }

    private String globalRefreshMessage(HotspotRefreshVO refresh) {
        if (refresh != null && !JobPayloads.valueOrEmpty(refresh.getMessage()).isBlank()) {
            return refresh.getMessage();
        }
        return "热点刷新完成";
    }

    private String channelKey(TbJob task) {
        JsonNode input = JobPayloads.parseJsonNode(task == null ? "" : task.getInputJson());
        return JobPayloads.valueOrEmpty(input.path("channel_key").asText(""));
    }

    private Long channelId(TbJob task) {
        JsonNode input = JobPayloads.parseJsonNode(task == null ? "" : task.getInputJson());
        long id = input.path("channel_id").asLong(0);
        return id > 0 ? id : null;
    }

    private String action(TbJob task) {
        JsonNode input = JobPayloads.parseJsonNode(task == null ? "" : task.getInputJson());
        return JobPayloads.valueOrEmpty(input.path("action").asText(""));
    }

    private String claimMessage(String action) {
        return "validateHotspotChannel".equals(action) ? "正在验证热点渠道" : "正在刷新热点";
    }

    private String triggerType(TbJob task) {
        JsonNode input = JobPayloads.parseJsonNode(task == null ? "" : task.getInputJson());
        String source = JobPayloads.valueOrEmpty(input.path("source").asText(""));
        return source.isBlank() ? "manual" : source;
    }

    /**
     * 完成任务状态收敛。
     *
     * @param task    已领取任务
     * @param status  任务状态
     * @param output  任务输出
     * @param message 任务消息
     */
    private void finishJob(TbJob task, String status, JsonNode output, String message) {
        if (task == null || task.getId() == null
                || JobPayloads.text(task.getExecutionToken()).isBlank()
                || JobPayloads.text(task.getWorkerId()).isBlank()) {
            return;
        }
        JsonNode safeOutput = output == null ? JobPayloads.emptyObjectNode() : output;
        int updated = jobMapper.finishRunningHotspotJob(
                task.getId(),
                task.getWorkerId(),
                task.getExecutionToken(),
                status,
                JobPayloads.toJsonString(safeOutput),
                JobPayloads.valueOrEmpty(message),
                utcNowText()
        );
        if (updated != 1) {
            log.warn("热点采集 Job 终态提交被 fencing 拒绝，taskId={}，workerId={}，executionToken={}",
                    task.getId(), task.getWorkerId(), shortToken(task.getExecutionToken()));
            return;
        }
        TbJob persisted = jobMapper.selectById(task.getId());
        if (persisted != null) {
            jobPlatformFactService.recordFinalJobFacts(persisted, safeOutput, message);
        }
    }

    /**
     * 读取任务当前输出。
     *
     * @param taskId 任务 ID
     * @return 当前输出 JSON
     */
    private JsonNode currentOutput(Long taskId) {
        TbJob latest = taskId == null ? null : jobMapper.selectById(taskId);
        return latest == null ? JobPayloads.emptyObjectNode() : JobPayloads.parseJsonNode(latest.getOutputJson());
    }

    /**
     * 判断任务是否已被请求取消。
     *
     * @param task 已领取任务
     * @return 已请求取消时返回 true
     */
    private boolean isCancelRequested(TbJob task) {
        TbJob latest = task == null || task.getId() == null ? null : jobMapper.selectById(task.getId());
        return latest == null
                || !"running".equals(JobPayloads.text(latest.getStatus()))
                || !JobPayloads.text(task.getExecutionToken()).equals(JobPayloads.text(latest.getExecutionToken()))
                || Boolean.TRUE.equals(latest.getCancelRequested());
    }

    /**
     * 返回 UTC ISO 时间文本。
     *
     * @return 时间文本
     */
    private String utcNowText() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
    }

    private static String buildWorkerId() {
        String host = JobPayloads.valueOrEmpty(System.getenv("HOSTNAME")).trim();
        if (host.isBlank()) {
            host = "local";
        }
        if (host.length() > 48) {
            host = host.substring(0, 48);
        }
        return "hotspot-refresh:" + host + ":" + ProcessHandle.current().pid() + ":"
                + UUID.randomUUID().toString().substring(0, 8);
    }

    private String shortToken(String executionToken) {
        String value = JobPayloads.text(executionToken);
        return value.length() <= 8 ? value : value.substring(0, 8);
    }

    private int intValue(Integer value) {
        return value == null ? 0 : value;
    }

    private boolean boolValue(Boolean value) {
        return Boolean.TRUE.equals(value);
    }

    private JsonNode arrayValue(Object value) {
        if (value == null) {
            return JobPayloads.arrayNode();
        }
        JsonNode node = JobPayloads.toJsonNode(value);
        return node != null && node.isArray() ? node : JobPayloads.arrayNode();
    }

    private JsonNode objectValue(Object value) {
        if (value == null) {
            return JobPayloads.emptyObjectNode();
        }
        JsonNode node = JobPayloads.toJsonNode(value);
        return node != null && node.isObject() ? node : JobPayloads.emptyObjectNode();
    }

    private record JobLeaseHeartbeat(ScheduledFuture<?> future) implements AutoCloseable {

        private static JobLeaseHeartbeat none() {
            return new JobLeaseHeartbeat(null);
        }

        @Override
        public void close() {
            if (future != null) {
                future.cancel(false);
            }
        }
    }
}
