package com.pip.studio.module.execution.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.LegacyPublishJobTypeEnum;
import com.pip.studio.module.inspiration.service.subscription.SubscriptionExpansionService;
import com.pip.studio.common.enums.AccountJobTypeEnum;
import com.pip.studio.common.enums.PublishJobTypeEnum;
import com.pip.studio.common.enums.ContentJobTypeEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.content.model.dto.JobTaskArticleSnapshotDTO;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.content.service.CreativeGenerationService;
import com.pip.studio.module.content.service.CreativeReplicaAnalysisService;
import com.pip.studio.module.content.service.ContentEditService;
import com.pip.studio.module.content.service.ContentImageEditService;
import com.pip.studio.module.execution.entity.TbJobEvent;
import com.pip.studio.module.execution.entity.TbJobArtifact;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.execution.model.dto.JobDetail;
import com.pip.studio.module.execution.model.dto.JobEventSummary;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.dto.ArticleEditorTaskDTO;
import com.pip.studio.module.execution.model.dto.JobTaskRowDTO;
import com.pip.studio.module.execution.model.dto.JobTaskRowEventDTO;
import com.pip.studio.module.execution.model.dto.JobTaskRowJobDTO;
import com.pip.studio.module.execution.model.dto.QueueSettingsSnapshot;
import com.pip.studio.module.execution.model.dto.QueueSettingsUpdate;
import com.pip.studio.module.execution.model.dto.QueueStatsSnapshot;
import com.pip.studio.module.execution.model.form.JobEventAppendForm;
import com.pip.studio.module.execution.model.vo.JobTaskAccountVO;
import com.pip.studio.module.execution.model.vo.JobTaskActionVO;
import com.pip.studio.module.execution.model.vo.JobTaskArticleVO;
import com.pip.studio.module.execution.model.vo.JobTaskArtifactVO;
import com.pip.studio.module.execution.model.vo.JobTaskDataVO;
import com.pip.studio.module.execution.model.vo.JobTaskDetailVO;
import com.pip.studio.module.execution.model.vo.JobTaskEventVO;
import com.pip.studio.module.execution.model.vo.JobTaskFactsVO;
import com.pip.studio.module.execution.model.vo.JobTaskListVO;
import com.pip.studio.module.execution.model.vo.JobTaskSummaryVO;
import com.pip.studio.module.execution.model.vo.JobTaskVO;
import com.pip.studio.module.execution.model.vo.JobArtifactVO;
import com.pip.studio.module.execution.model.vo.JobEventVO;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceShellDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.admin.service.SystemSettingService;
import com.pip.studio.module.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/**
 * 任务中心服务，负责任务列表、任务详情、取消和重试动作。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class JobCenterService {

    /**
     * 任务动作 payload 转换器。
     */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * 任务时间展示格式。
     */
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /**
     * 队列设置本地缓存时间。只缓存运行参数，不保存任务事实。
     */
    private static final long QUEUE_SETTINGS_CACHE_TTL_MS = 60_000L;
    /**
     * 单次租约恢复最多扫描的任务数，避免大量脏 running 任务拖高 DB 和 CPU。
     */
    private static final int STALE_RECOVERY_BATCH_LIMIT = 500;
    /**
     * 单次取消收敛最多扫描的排队任务数，避免大量脏 canceled 任务拖高 DB 和 CPU。
     */
    private static final int CANCELED_QUEUE_BATCH_LIMIT = 500;
    /**
     * Redis typed 队列丢失后，单次最多从数据库恢复的 queued Job 数量。
     */
    private static final int QUEUED_RECOVERY_BATCH_LIMIT = 1000;
    /**
     * 队列调度可执行的任务类型集合。
     */
    private static final List<String> QUEUE_TASK_TYPES = Stream.concat(
            Stream.of(OperationImportJobService.TYPE, "article_generate", "article_publish", "sticker_publish", "cover_generate", "article_inline_images",
                    AccountJobTypeEnum.CONNECTION.getValue(), ContentJobTypeEnum.SOURCE_RESOLVE.getValue(),
                    ContentJobTypeEnum.ARTICLE_GENERATE.getValue(), ContentJobTypeEnum.IMAGE_GENERATE.getValue(),
                    BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue(),
                    BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue(), BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue(),
                    BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue(),
                    PublishJobTypeEnum.PLAN_TARGET_DELIVER.getValue()),
            HotspotJobTypeEnum.queueValues().stream()
    ).toList();
    /**
     * 允许返回给客户端的任务输出字段集合。
     */
    private static final Set<String> PUBLIC_OUTPUT_KEYS = Set.of(
            "sourceSnapshotId",
            "sourceSnapshotHash",
            "briefId",
            "briefVersion",
            "sourceCount",
            "readableSourceCount",
            "accountId",
            "jobId",
            "operation",
            "identityVersion",
            "authVersion",
            "authStatus",
            "providerRevoked",
            "agent_runtime",
            "agent_trace",
            "article_id",
            "composite_score",
            "channelItemId",
            "content_format",
            "content_plan",
            "contentQuality",
            "contentSource",
            "contentStatus",
            "contentItemId",
            "candidateBodyId",
            "bodyHash",
            "meteringStatus",
            "cooldownCount",
            "count",
            "draft_refined",
            "draft_review",
            "errorCode",
            "errorMessage",
            "failedCount",
            "channelCount",
            "channelKey",
            "degradedChannelCount",
            "executedChannelCount",
            "expansionId",
            "expansionItemCount",
            "inline_images",
            "image_count",
            "media_id",
            "partial_char_count",
            "partial_content",
            "partialChannelCount",
            "partial_preview",
            "plannedChannelCount",
            "publishAttemptId",
            "planId",
            "recoveryDisposition",
            "externalEffectUnknown",
            "publishPackageId",
            "publish_message",
            "quality_distribution",
            "quality_humanizer",
            "quality_label",
            "quality_loop",
            "quality_paragraphs",
            "quality_sections",
            "quality_skipped",
            "refreshedCount",
            "failedChannels",
            "rateLimitedChannels",
            "skippedCount",
            "stage",
            "workerId",
            "ingestedCount"
    );

    private final Object queueSlotMonitor = new Object();
    private final AtomicInteger runningQueueWorkers = new AtomicInteger(0);
    private final AtomicInteger runningHotspotRefreshWorkers = new AtomicInteger(0);
    private final AtomicInteger runningGeneralWorkers = new AtomicInteger(0);
    private final AtomicBoolean staleRecoveryRunning = new AtomicBoolean(false);
    private final AtomicBoolean queuedRecoveryRunning = new AtomicBoolean(false);
    private volatile QueueSettingsSnapshot cachedQueueSettings;
    private volatile long cachedQueueSettingsAtMillis = 0L;
    private final TbJobMapper jobMapper;
    private final ContentService contentService;
    private final UserService userService;
    private final PlatformAccountService platformAccountService;
    private final SystemSettingService systemSettingService;
    private final JobQueueDispatchService jobQueueDispatchService;
    private final WorkspaceContextService workspaceContextResolver;
    private final CommandService commandApplicationService;
    private final JobService jobApplicationService;
    private final org.springframework.beans.factory.ObjectProvider<com.pip.studio.module.agent.service.AssistantDispatchService> assistantDispatch;
    private final CreativeGenerationService creativeGenerationService;
    private final CreativeReplicaAnalysisService replicaAnalysisService;
    private final ContentEditService contentEditService;
    private final org.springframework.beans.factory.ObjectProvider<com.pip.studio.module.content.service.ContentWorkbenchReviewService> workbenchReviews;
    private final ContentImageEditService contentImageEditService;
    private final SubscriptionExpansionService subscriptionExpansionService;
    private final WorkspaceService workspaceService;

    /**
     * 查询当前用户 typed 任务列表。
     *
     * @param userId   当前用户 ID
     * @param userRole 当前用户角色
     * @return typed 任务列表响应
     */
    public JobTaskListVO tasks(Long userId, String userRole) {
        return tasks(userIdentity(userId, userRole));
    }

    /**
     * 查询当前用户 typed 任务列表。
     *
     * @param user 当前用户
     * @return typed 任务列表响应
     */
    JobTaskListVO tasks(UserRefDTO user) {
        return toList(tasksPayload(user));
    }

    /**
     * 构造任务列表响应数据。
     *
     * @param user 当前用户
     * @return 任务列表响应
     */
    ObjectNode tasksPayload(UserRefDTO user) {
        PlatformAccountShellDTO account = platformAccountService.activeShell(user.userId());
        ObjectNode result = JobPayloads.objectNode();
        result.put("ok", true);
        result.set("session", OBJECT_MAPPER.valueToTree(userService.buildSession(user.userId())));
        result.set("account", OBJECT_MAPPER.valueToTree(account));
        result.putNull("limit");
        result.put("unlimited", true);
        List<TbJob> tasks = listRootJobs(user.userId(), null, null);
        result.set("tasks", taskRowsPayload(taskRows(user, tasks)));
        return result;
    }

    /**
     * 查询 typed 任务详情。
     *
     * @param userId   当前用户 ID
     * @param userRole 当前用户角色
     * @param taskId   任务 ID
     * @return typed 动作结果
     */
    public JobResult<JobTaskDetailVO> jobDetailTyped(Long userId, String userRole, Long taskId) {
        return jobDetailTyped(userIdentity(userId, userRole), taskId);
    }

    /** 限定当前工作空间读取本人任务；旧调用未提供空间时沿用原归属校验。 */
    public JobResult<JobTaskDetailVO> jobDetailTyped(Long userId, String userRole, Long taskId, Long workspaceId) {
        UserRefDTO user = userIdentity(userId, userRole);
        if (workspaceId == null) return jobDetailTyped(user, taskId);
        var task = resolveWorkspaceJob(user, taskId, workspaceId).task();
        if (task == null)
            return detailResult(failure(Code.TASK_NOT_FOUND));
        return detailResult(operationResult(Code.SUCCESS, buildJobDetailPayload(user, task)));
    }

    /**
     * 查询 typed 任务详情。
     *
     * @param user   当前用户
     * @param taskId 任务 ID
     * @return typed 动作结果
     */
    JobResult<JobTaskDetailVO> jobDetailTyped(UserRefDTO user, Long taskId) {
        return detailResult(jobDetail(user, taskId));
    }

    /**
     * 构造任务详情响应数据。
     *
     * @param user   当前用户
     * @param taskId 任务 ID
     * @return 动作响应结果
     */
    OperationResult jobDetail(UserRefDTO user, Long taskId) {
        JobResolveResult resolved = resolveWorkspaceJob(user, taskId);
        if (resolved.task() == null) {
            return failure(resolved.code());
        }
        ObjectNode payload = buildJobDetailPayload(user, resolved.task());
        return operationResult(Code.SUCCESS, payload);
    }

    /**
     * 构造任务列表 typed 事件数据。
     *
     * @param userId   当前用户 ID
     * @param userRole 当前用户角色
     * @return typed 任务列表事件数据
     */
    public JobTaskListVO jobListEvent(Long userId, String userRole) {
        return jobListEvent(userIdentity(userId, userRole));
    }

    /**
     * 构造任务列表 typed 事件数据。
     *
     * @param user 当前用户
     * @return typed 任务列表事件数据
     */
    JobTaskListVO jobListEvent(UserRefDTO user) {
        return toList(jobListEventPayload(user));
    }

    /**
     * 构造任务列表事件数据。
     *
     * @param user 当前用户
     * @return 任务列表事件数据
     */
    ObjectNode jobListEventPayload(UserRefDTO user) {
        ObjectNode result = JobPayloads.objectNode();
        List<TbJob> tasks = listRootJobs(user.userId(), null, null);
        result.set("tasks", taskRowsPayload(taskRows(user, tasks)));
        return result;
    }

    /**
     * 定时恢复租约过期的执行中任务。
     */
    @Scheduled(fixedDelayString = "${pip-studio.queue.stale-scan-interval-ms:300000}")
    public void recoverStaleRunningTasks() {
        if (!staleRecoveryRunning.compareAndSet(false, true)) {
            return;
        }
        try {
            requeueStaleTasks();
        } finally {
            staleRecoveryRunning.set(false);
        }
    }

    /**
     * Redis 队列消息丢失时，从数据库 queued Job 事实恢复 typed 队列。
     */
    @Scheduled(
            fixedDelayString = "${pip-studio.queue.queued-recovery-interval-ms:15000}",
            initialDelayString = "${pip-studio.queue.queued-recovery-initial-delay-ms:15000}"
    )
    public void recoverQueuedTasksLostFromRedis() {
        if (!queuedRecoveryRunning.compareAndSet(false, true)) {
            return;
        }
        try {
            List<TbJob> queuedTasks = jobMapper.selectList(new LambdaQueryWrapper<TbJob>()
                    .eq(TbJob::getStatus, "queued")
                    .eq(TbJob::getCancelRequested, false)
                    .in(TbJob::getType, QUEUE_TASK_TYPES)
                    .orderByAsc(TbJob::getCreateTime)
                    .orderByAsc(TbJob::getId)
                    .last("limit " + QUEUED_RECOVERY_BATCH_LIMIT));
            for (TbJob task : queuedTasks) {
                if (LegacyPublishJobTypeEnum.contains(task.getType()) && legacyPublishHasExecutionEvidence(task)) {
                    markLegacyPublishUnknown(task, "queued", utcNowText());
                    continue;
                }
                jobQueueDispatchService.enqueue(task);
            }
        } finally {
            queuedRecoveryRunning.set(false);
        }
    }

    /**
     * 构造任务详情事件数据。
     *
     * @param user   当前用户
     * @param taskId 任务 ID
     * @return 任务详情事件数据；任务不可访问时返回 null
     */
    ObjectNode jobDetailEventPayload(UserRefDTO user, Long taskId) {
        return jobDetailEventPayload(user, taskId, null);
    }

    /**
     * 构造任务详情事件数据，支持按事件序号续传。
     *
     * @param user          当前用户
     * @param taskId        任务 ID
     * @param lastEventSeq  最近已接收事件序号；为空时返回完整快照
     * @return 任务详情事件数据；任务不可访问或没有新事件时返回 null
     */
    ObjectNode jobDetailEventPayload(UserRefDTO user, Long taskId, Long lastEventSeq) {
        return jobDetailEventPayload(user, taskId, lastEventSeq, null);
    }

    private ObjectNode jobDetailEventPayload(UserRefDTO user, Long taskId, Long lastEventSeq, Long workspaceId) {
        JobResolveResult resolved = resolveWorkspaceJob(user, taskId, workspaceId);
        if (resolved.task() == null) {
            return null;
        }
        ObjectNode payload = buildJobDetailPayload(user, resolved.task(), lastEventSeq);
        JsonNode job = payload.path("job");
        // 显式空间订阅还要感知没有新事件的状态收敛。只让旧调用保持空增量返回 null 的语义。
        if (workspaceId == null && lastEventSeq != null && lastEventSeq > 0 && !job.path("hasNewEvents").asBoolean(false)) {
            return null;
        }
        ObjectNode result = JobPayloads.objectNode();
        result.set("task", payload.path("task"));
        result.set("article", payload.path("article"));
        result.set("job", job);
        return result;
    }

    /**
     * 构造任务详情 typed 事件数据。
     *
     * @param userId       当前用户 ID
     * @param userRole     当前用户角色
     * @param taskId       任务 ID
     * @param lastEventSeq 最近已接收事件序号
     * @return typed 任务详情事件；无新事件时返回 null
     */
    public JobTaskDetailVO jobDetailEvent(Long userId, String userRole, Long taskId, Long lastEventSeq) {
        return jobDetailEvent(userIdentity(userId, userRole), taskId, lastEventSeq);
    }

    /** 订阅前仅验证访问范围，避免为了建立连接多读取一次完整的历史事件。 */
    boolean canSubscribe(Long userId, String userRole, Long taskId, Long workspaceId) {
        return resolveWorkspaceJob(userIdentity(userId, userRole), taskId, workspaceId).task() != null;
    }

    /** 每次续读均在装配详情之前复核权限和空间。 */
    JobTaskDetailVO jobDetailEvent(Long userId, String userRole, Long taskId, Long lastEventSeq, Long workspaceId) {
        ObjectNode payload = jobDetailEventPayload(userIdentity(userId, userRole), taskId, lastEventSeq, workspaceId);
        return payload == null ? null : toDetail(toCamelNode(payload));
    }

    /**
     * 构造任务详情 typed 事件数据。
     *
     * @param user         当前用户
     * @param taskId       任务 ID
     * @param lastEventSeq 最近已接收事件序号
     * @return typed 任务详情事件；无新事件时返回 null
     */
    JobTaskDetailVO jobDetailEvent(UserRefDTO user, Long taskId, Long lastEventSeq) {
        ObjectNode payload = jobDetailEventPayload(user, taskId, lastEventSeq);
        return payload == null ? null : toDetail(toCamelNode(payload));
    }

    /**
     * 请求取消任务，排队任务立即变为已取消，执行中任务保留协作式取消标记。
     *
     * @param user   当前用户
     * @param taskId 任务 ID
     * @return 取消动作响应
     */
    private OperationResult cancelJob(UserRefDTO user, Long taskId, Long workspaceId) {
        JobResolveResult resolved = resolveWorkspaceJob(user, taskId, workspaceId);
        if (resolved.task() == null) {
            return failure(resolved.code());
        }
        TbJob task = resolved.task();
        boolean adminTask = workspaceId == null && isAdminHotspotTask(user, task);
        if (!adminTask) {
            workspaceService.requirePermission(task.getWorkspaceId(), user.userId(), TaskAccess.write(task.getType()));
        }
        if (OperationImportJobService.TYPE.equals(task.getType())) {
            var ctx = workspaceContextResolver.resolveExecution(task.getWorkspaceId(), user.userId(), "web",
                    task.getTraceId(), WorkspacePermissionEnum.OPERATION_WRITE);
            jobApplicationService.cancelOperationImport(ctx, taskId);
            var response = OBJECT_MAPPER.createObjectNode().put("ok", true).put("message", "已处理取消请求。");
            response.set("task", jobDetail(user, taskId).payload().path("task"));
            return operationResult(Code.SUCCESS, response);
        }
        if (JobService.isAssistantJob(task.getType())) {
            var ctx = workspaceContextResolver.resolveExecution(task.getWorkspaceId(), user.userId(), "web",
                    task.getTraceId(), WorkspacePermissionEnum.CONTENT_WRITE);
            assistantDispatch.getObject().stopJob(ctx, taskId);
            var response = OBJECT_MAPPER.createObjectNode().put("ok", true).put("message", "已处理停止请求。");
            response.set("task", jobDetail(user, taskId).payload().path("task"));
            return operationResult(Code.SUCCESS, response);
        }
        if (PublishJobTypeEnum.isPublishJob(task.getType())) {
            return failure(Code.COMMAND_STATUS_INVALID);
        }
        if (LegacyPublishJobTypeEnum.contains(task.getType())) {
            workspaceService.requirePermission(task.getWorkspaceId(), user.userId(), WorkspacePermissionEnum.PUBLISH_WRITE);
            if (List.of("unknown", "completed", "failed", "canceled").contains(JobPayloads.text(task.getStatus()))) {
                return failure(Code.COMMAND_STATUS_INVALID);
            }
            if ("queued".equals(task.getStatus()) && legacyPublishHasExecutionEvidence(task)) {
                markLegacyPublishUnknown(task, "queued", utcNowText());
                return failure(Code.COMMAND_STATUS_INVALID);
            }
        }
        if (AccountJobTypeEnum.isAccountJob(task.getType()) || ContentJobTypeEnum.isContentJob(task.getType())
                || BudgetedGenerationTypeEnum.isInspirationExpansionJob(task.getType())
                || BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue().equals(task.getType())
                || BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue().equals(task.getType())
                || BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue().equals(task.getType())
                || BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(task.getType())) {
            var context = WorkspaceRequestContext.builder().workspaceId(task.getWorkspaceId())
                    .operatorUserId(user.userId()).requestSource("web").build();
            if (BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue().equals(task.getType())) {
                replicaAnalysisService.cancelJob(context, taskId);
            } else if (BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue().equals(task.getType())) {
                contentEditService.cancelJob(context, taskId);
            } else if (BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue().equals(task.getType())) {
                workbenchReviews.getObject().cancelJob(context, taskId);
            } else if (BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(task.getType())) {
                contentImageEditService.cancelJob(context, taskId);
            } else if (BudgetedGenerationTypeEnum.isInspirationExpansionJob(task.getType())) {
                subscriptionExpansionService.cancelJob(context, taskId);
            } else if (ContentJobTypeEnum.isSourceResolution(task.getType())) {
                jobApplicationService.cancelSourceResolutionJob(context, taskId);
            } else if (ContentJobTypeEnum.isGeneration(task.getType())) {
                creativeGenerationService.cancelJob(context, taskId);
            } else {
                jobApplicationService.cancelConfirmedJob(context, taskId);
            }
            var payload = OBJECT_MAPPER.createObjectNode().put("ok", true).put("message", "已处理取消请求。");
            payload.set("task", jobDetail(user, taskId).payload().path("task"));
            return operationResult(Code.SUCCESS, payload);
        }
        if (!List.of("queued", "running").contains(JobPayloads.text(task.getStatus()))) {
            return failure(Code.COMMAND_STATUS_INVALID);
        }
        TbCommandRequest command = createTaskActionCommand(user, task, adminTask, "task.cancel", "task.cancel:" + task.getId(), "normal", "/execution/job/cancel");
        String now = utcNowText();
        String beforeStatus = JobPayloads.valueOrEmpty(task.getStatus());
        task.setCancelRequested(true);
        task.setCancelRequestedAt(now);
        if ("queued".equals(JobPayloads.text(task.getStatus()))) {
            task.setStatus("canceled");
            task.setFinishedAt(now);
            task.setMessage("任务已取消");
        } else {
            task.setMessage("已请求取消，等待 worker 收敛");
        }
        jobMapper.updateById(task);
        recordTaskActionEvent(command, task, "task.cancel.requested", "任务取消请求", task.getMessage(), beforeStatus, task.getStatus());

        ObjectNode payload = OBJECT_MAPPER.createObjectNode();
        payload.put("ok", true);
        payload.put("message", "已请求取消任务。");
        OperationResult detail = jobDetail(user, taskId);
        JsonNode taskNode = detail == null ? null : detail.payload().path("task");
        if (taskNode != null && !taskNode.isMissingNode() && !taskNode.isNull()) {
            payload.set("task", taskNode);
        }
        return operationResult(Code.SUCCESS, payload);
    }

    /**
     * 请求取消 Job 任务并返回 typed 动作结果。
     *
     * @param userId   当前用户 ID
     * @param userRole 当前用户角色
     * @param taskId   任务 ID
     * @return typed 动作结果
     */
    public JobResult<JobTaskActionVO> cancelJobTyped(Long userId, String userRole, Long taskId) {
        return cancelJobTyped(userId, userRole, taskId, null);
    }

    /**
     * 请求取消 Job 任务并返回 typed 动作结果。
     *
     * @param userId 当前用户 ID
     * @param userRole 当前用户角色
     * @param workspaceId 个人任务的显式空间，旧调用可省略
     * @param taskId 任务 ID
     * @return typed 动作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public JobResult<JobTaskActionVO> cancelJobTyped(Long userId, String userRole, Long taskId, Long workspaceId) {
        return taskCommandResult(cancelJob(userIdentity(userId, userRole), taskId, workspaceId));
    }

    /**
     * 基于当前任务创建新的排队任务。
     *
     * @param user   当前用户
     * @param taskId 任务 ID
     * @return 重试动作响应
     */
    private OperationResult retryJob(UserRefDTO user, Long taskId, Long workspaceId) {
        JobResolveResult resolved = resolveWorkspaceJob(user, taskId, workspaceId);
        if (resolved.task() == null) {
            return failure(resolved.code());
        }
        TbJob source = resolved.task();
        if (JobService.isAssistantJob(source.getType()) || OperationImportJobService.TYPE.equals(source.getType())) {
            return failure(Code.TASK_RETRY_FAILED);
        }
        // 旧微信投递只支持历史核对和受控停用，不能通过通用“重试任务”重新进入旧 Worker。
        if (LegacyPublishJobTypeEnum.contains(source.getType())) {
            return failure(Code.PUBLISH_LEGACY_ENTRY_RETIRED);
        }
        boolean adminTask = workspaceId == null && isAdminHotspotTask(user, source);
        if (!adminTask) {
            workspaceService.requirePermission(source.getWorkspaceId(), user.userId(), TaskAccess.write(source.getType()));
            if (!"failed".equals(source.getStatus())) return failure(Code.COMMAND_STATUS_INVALID);
        }
        if (workspaceId != null && !HotspotJobTypeEnum.GLOBAL_REFRESH.getValue().equals(source.getType())) {
            return failure(Code.TASK_RETRY_FAILED);
        }
        ObjectNode retryPayload = retryJobPayload(source);
        if (retryPayload.isEmpty()) {
            return failure(Code.TASK_RETRY_FAILED);
        }
        if (workspaceId != null) {
            // 同一失败记录的跨标签页请求在数据库内串行。原任务不被重置，失败的后继仍能独立回看。
            jobApplicationService.lockJobCreation("task-retry", workspaceId + ":" + taskId);
            if (jobMapper.exists(new LambdaQueryWrapper<TbJob>()
                    .eq(TbJob::getWorkspaceId, workspaceId).eq(TbJob::getUserId, user.userId())
                    .eq(TbJob::getParentJobId, source.getId()).eq(TbJob::getType, source.getType())
                    .likeRight(TbJob::getJobKey, "task.retry:").in(TbJob::getStatus, "queued", "running", "completed"))) {
                return failure(Code.COMMAND_STATUS_INVALID);
            }
        }
        TbCommandRequest command = createTaskActionCommand(user, source, adminTask, "task.retry", "", "normal", "/execution/job/retry");

        ObjectNode policy = jobPolicy(source.getType());
        TbJob created = new TbJob();
        created.setWorkspaceId(command == null ? source.getWorkspaceId() : command.getWorkspaceId());
        created.setCommandId(command == null ? null : command.getId());
        created.setParentJobId(source.getId());
        created.setJobKey(command == null ? "" : "task.retry:" + source.getId() + ":" + command.getId());
        created.setTraceId(command == null ? source.getTraceId() : command.getTraceId());
        created.setUserId(user.userId());
        created.setAccountId(longValue(retryPayload.path("account_id")));
        created.setArticleId(longValue(retryPayload.path("article_id")));
        created.setType(JobPayloads.valueOrEmpty(source.getType()));
        created.setStatus("queued");
        ObjectNode input = HotspotJobTypeEnum.ADMIN_BATCH_GOVERNANCE.getValue().equals(source.getType())
                ? retryPayload : JobPayloads.parseObject(source.getInputJson());
        if (adminTask && HotspotJobTypeEnum.GLOBAL_REFRESH.getValue().equals(source.getType())) {
            if ("refreshHotspotChannel".equals(input.path("action").asText())) {
                input.put("action", "adminCollectHotspotChannel");
            }
            input.put("user_id", user.userId());
            input.put("workspace_id", created.getWorkspaceId());
        }
        created.setInputJson(JobPayloads.toJsonString(input));
        created.setOutputJson("{}");
        created.setMessage("重试任务已提交");
        created.setTimeoutSeconds(intValue(policy.path("timeout_seconds"), 300));
        created.setMaxAttempts(intValue(policy.path("max_attempts"), 2));
        created.setAttempts(0);
        created.setCancelRequested(false);
        jobMapper.insert(created);
        jobApplicationService.enqueueAfterCommit(created);
        recordTaskActionEvent(command, created, "task.retry.created", "任务重试已提交", created.getMessage(), source.getStatus(), created.getStatus());

        OperationResult detail = jobDetail(user, created.getId());
        ObjectNode payload = OBJECT_MAPPER.createObjectNode();
        payload.put("ok", true);
        payload.put("message", "重试任务已提交。");
        JsonNode taskNode = detail == null ? null : detail.payload().path("task");
        if (taskNode != null && !taskNode.isMissingNode() && !taskNode.isNull()) {
            payload.set("task", taskNode);
        }
        return operationResult(Code.SUCCESS, payload);
    }

    /**
     * 提交 Job 任务重试并返回 typed 动作结果。
     *
     * @param userId   当前用户 ID
     * @param userRole 当前用户角色
     * @param taskId   任务 ID
     * @return typed 动作结果
     */
    public JobResult<JobTaskActionVO> retryJobTyped(Long userId, String userRole, Long taskId) {
        return retryJobTyped(userId, userRole, taskId, null);
    }

    /**
     * 提交 Job 任务重试并返回 typed 动作结果。
     *
     * @param userId 当前用户 ID
     * @param userRole 当前用户角色
     * @param workspaceId 个人任务的显式空间，旧调用可省略
     * @param taskId 任务 ID
     * @return typed 动作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public JobResult<JobTaskActionVO> retryJobTyped(Long userId, String userRole, Long taskId, Long workspaceId) {
        return taskCommandResult(retryJob(userIdentity(userId, userRole), taskId, workspaceId));
    }

    private UserRefDTO userIdentity(Long userId, String userRole) {
        if (userId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return new UserRefDTO(userId, "", JobPayloads.text(userRole));
    }

    /**
     * 转换任务列表响应。
     *
     * @param payload Job列表 payload
     * @return Job 任务列表响应
     */
    JobTaskListVO toList(JsonNode payload) {
        JsonNode tasks = payload == null ? null : payload.path("tasks");
        List<JobTaskSummaryVO> rows = new ArrayList<>();
        if (tasks != null && tasks.isArray()) {
            for (JsonNode task : tasks) {
                rows.add(toSummary(task));
            }
        }
        return JobTaskListVO.builder()
                .tasks(rows)
                .build();
    }

    /**
     * 转换任务详情动作结果。
     *
     * @param result 原始动作结果
     * @return typed 动作结果
     */
    JobResult<JobTaskDetailVO> detailResult(OperationResult result) {
        if (success(result)) {
            return new JobResult<>(toDetail(result.payload()), Code.SUCCESS);
        }
        return new JobResult<>(null, code(result));
    }

    /**
     * 转换任务动作结果。
     *
     * @param result 原始动作结果
     * @return typed 动作结果
     */
    JobResult<JobTaskActionVO> taskCommandResult(OperationResult result) {
        if (success(result)) {
            return new JobResult<>(toAction(result.payload()), Code.SUCCESS);
        }
        return new JobResult<>(null, code(result));
    }

    /**
     * 将内部 JSON payload 收敛为 typed 动作结果。
     *
     * @param code    业务错误码
     * @param payload 内部动作 payload
     * @return typed 动作结果
     */
    OperationResult operationResult(Code code, ObjectNode payload) {
        return new OperationResult(code, toCamelNode(payload));
    }

    /**
     * 将 Jackson payload 收敛为 typed 动作结果。
     *
     * @param code    业务错误码
     * @param payload lowerCamel 动作 payload
     * @return typed 动作结果
     */
    OperationResult operationResult(Code code, JsonNode payload) {
        return new OperationResult(code, payload);
    }

    /**
     * 转换任务详情响应。
     *
     * @param payload Job详情 payload
     * @return Job 任务详情响应
     */
    private JobTaskDetailVO toDetail(JsonNode payload) {
        if (payload == null || payload.isNull()) {
            return null;
        }
        return JobTaskDetailVO.builder()
                .task(toTask(payload.path("task")))
                .article(toArticle(payload.path("article")))
                .job(toFacts(payload.path("job")))
                .taskAccount(toAccount(payload.path("taskAccount")))
                .canViewTaskData(voBooleanValue(payload.path("canViewTaskData")))
                .taskData(toData(payload.path("taskData")))
                .build();
    }

    /**
     * 转换任务动作响应。
     *
     * @param payload 任务动作 payload
     * @return Job 任务动作响应
     */
    private JobTaskActionVO toAction(JsonNode payload) {
        if (payload == null || payload.isNull()) {
            return null;
        }
        return JobTaskActionVO.builder()
                .ok(voBooleanValue(payload.path("ok")))
                .message(voText(payload.path("message")))
                .task(toTask(payload.path("task")))
                .build();
    }

    private JobTaskSummaryVO toSummary(JsonNode row) {
        if (row == null || row.isMissingNode() || row.isNull()) {
            return null;
        }
        return JobTaskSummaryVO.builder()
                .id(voLongValue(row.path("id")))
                .jobId(voLongValue(row.path("jobId")))
                .workspaceId(voLongValue(row.path("workspaceId")))
                .type(voText(row.path("type")))
                .displayType(voText(voFirstValue(row, "displayType", "display_type")))
                .status(voText(row.path("status")))
                .statusLabel(voText(voFirstValue(row, "statusLabel", "status_label")))
                .message(voText(row.path("message")))
                .accountName(voText(voFirstValue(row, "accountName", "account_name")))
                .updatedAt(voText(voFirstValue(row, "updatedAt", "updated_at")))
                .articleId(voLongValue(voFirstValue(row, "articleId", "article_id")))
                .articleTitle(voText(voFirstValue(row, "articleTitle", "article_title")))
                .qualityLabel(voText(voFirstValue(row, "qualityLabel", "quality_label")))
                .compositeScore(voText(voFirstValue(row, "compositeScore", "composite_score")))
                .qualityHumanizerSummary(voText(voFirstValue(row, "qualityHumanizerSummary", "quality_humanizer_summary")))
                .qualityHumanizerLabels(voStringList(voFirstValue(row, "qualityHumanizerLabels", "quality_humanizer_labels")))
                .job(toFacts(row.path("job")))
                .build();
    }

    private JobTaskVO toTask(JsonNode task) {
        if (task == null || task.isMissingNode() || task.isNull()) {
            return null;
        }
        return JobTaskVO.builder()
                .id(voLongValue(task.path("id")))
                .jobId(voLongValue(task.path("jobId")))
                .workspaceId(voLongValue(task.path("workspaceId")))
                .commandId(voLongValue(task.path("commandId")))
                .userId(voLongValue(voFirstValue(task, "userId", "user_id")))
                .accountId(voLongValue(voFirstValue(task, "accountId", "account_id")))
                .articleId(voLongValue(voFirstValue(task, "articleId", "article_id")))
                .type(voText(task.path("type")))
                .displayType(voText(voFirstValue(task, "displayType", "display_type")))
                .status(voText(task.path("status")))
                .statusLabel(voText(voFirstValue(task, "statusLabel", "status_label")))
                .inputJson(voJsonString(task.path("input")))
                .outputJson(voJsonString(task.path("output")))
                .message(voText(task.path("message")))
                .attempts(voIntegerValue(task.path("attempts")))
                .maxAttempts(voIntegerValue(voFirstValue(task, "maxAttempts", "max_attempts")))
                .timeoutSeconds(voIntegerValue(voFirstValue(task, "timeoutSeconds", "timeout_seconds")))
                .cancelRequested(voBooleanValue(voFirstValue(task, "cancelRequested", "cancel_requested")))
                .cancelRequestedAt(voText(voFirstValue(task, "cancelRequestedAt", "cancel_requested_at")))
                .startedAt(voText(voFirstValue(task, "startedAt", "started_at")))
                .finishedAt(voText(voFirstValue(task, "finishedAt", "finished_at")))
                .workerId(voText(voFirstValue(task, "workerId", "worker_id")))
                .leaseExpiresAt(voText(voFirstValue(task, "leaseExpiresAt", "lease_expires_at")))
                .leaseOwner(voText(task.path("leaseOwner")))
                .leaseExpireTime(voText(task.path("leaseExpireTime")))
                .lastHeartbeatTime(voText(task.path("lastHeartbeatTime")))
                .createdAt(voText(voFirstValue(task, "createdAt", "created_at")))
                .updatedAt(voText(voFirstValue(task, "updatedAt", "updated_at")))
                .accountName(voText(voFirstValue(task, "accountName", "account_name")))
                .build();
    }

    private JobTaskArticleVO toArticle(JsonNode article) {
        if (article == null || article.isMissingNode() || article.isNull() || article.isEmpty()) {
            return null;
        }
        JsonNode quality = article.path("quality");
        JsonNode humanizer = quality.path("humanizer");
        return JobTaskArticleVO.builder()
                .id(voLongValue(article.path("id")))
                .title(voText(article.path("title")))
                .summary(voText(article.path("summary")))
                .status(voText(article.path("status")))
                .statusLabel(voText(voFirstValue(article, "statusLabel", "status_label")))
                .qualityLabel(voText(voFirstPresent(voFirstValue(article, "qualityLabel", "quality_label"), quality.path("label"))))
                .compositeScore(voText(voFirstPresent(voFirstValue(article, "compositeScore", "composite_score"), quality.path("composite_score"))))
                .qualityHumanizerSummary(voText(humanizer.path("summary")))
                .qualityHumanizerLabels(voStringList(humanizer.path("labels")))
                .build();
    }

    private JobTaskFactsVO toFacts(JsonNode job) {
        if (job == null || job.isMissingNode() || job.isNull()) {
            return null;
        }
        List<JobTaskEventVO> events = new ArrayList<>();
        JsonNode eventRows = job.path("events");
        if (eventRows.isArray()) {
            for (JsonNode event : eventRows) {
                events.add(toEvent(event));
            }
        }
        List<JobTaskArtifactVO> artifacts = new ArrayList<>();
        JsonNode artifactRows = job.path("artifacts");
        if (artifactRows.isArray()) {
            for (JsonNode artifact : artifactRows) {
                artifacts.add(toArtifact(artifact));
            }
        }
        return JobTaskFactsVO.builder()
                .jobId(voLongValue(job.path("jobId")))
                .workspaceId(voLongValue(job.path("workspaceId")))
                .events(events)
                .artifacts(artifacts)
                .eventCount(voIntegerValue(job.path("eventCount")))
                .artifactCount(voIntegerValue(job.path("artifactCount")))
                .lastEventSeq(voLongValue(job.path("lastEventSeq")))
                .latestEvent(toEvent(job.path("latestEvent")))
                .hasNewEvents(voBooleanValue(job.path("hasNewEvents")))
                .build();
    }

    private JobTaskEventVO toEvent(JsonNode event) {
        if (event == null || event.isMissingNode() || event.isNull()) {
            return null;
        }
        return JobTaskEventVO.builder()
                .eventId(voLongValue(event.path("eventId")))
                .jobId(voLongValue(event.path("jobId")))
                .commandId(voLongValue(event.path("commandId")))
                .eventSeq(voLongValue(event.path("eventSeq")))
                .type(voText(event.path("type")))
                .stage(voText(event.path("stage")))
                .status(voText(event.path("status")))
                .message(voText(event.path("message")))
                .payload(event.path("payload"))
                .createdAt(voText(event.path("createdAt")))
                .visibility(voText(event.path("visibility")))
                .traceId(voText(event.path("traceId")))
                .build();
    }

    private JobTaskArtifactVO toArtifact(JsonNode artifact) {
        if (artifact == null || artifact.isMissingNode() || artifact.isNull()) {
            return null;
        }
        return JobTaskArtifactVO.builder()
                .artifactId(voLongValue(artifact.path("artifactId")))
                .jobId(voLongValue(artifact.path("jobId")))
                .commandId(voLongValue(artifact.path("commandId")))
                .artifactType(voText(artifact.path("artifactType")))
                .artifactName(voText(artifact.path("artifactName")))
                .storageKind(voText(artifact.path("storageKind")))
                .storageKey(voText(artifact.path("storageKey")))
                .contentType(voText(artifact.path("contentType")))
                .checksum(voText(artifact.path("checksum")))
                .sizeBytes(voLongValue(artifact.path("sizeBytes")))
                .payloadJson(voText(artifact.path("payloadJson")))
                .summaryJson(voText(artifact.path("summaryJson")))
                .status(voText(artifact.path("status")))
                .build();
    }

    private JobTaskAccountVO toAccount(JsonNode account) {
        if (account == null || account.isMissingNode() || account.isNull() || account.isEmpty()) {
            return null;
        }
        return JobTaskAccountVO.builder()
                .id(voLongValue(account.path("id")))
                .name(voText(account.path("name")))
                .build();
    }

    private JobTaskDataVO toData(JsonNode taskData) {
        if (taskData == null || taskData.isMissingNode() || taskData.isNull()) {
            return null;
        }
        return JobTaskDataVO.builder()
                .inputJson(voJsonString(taskData.path("input")))
                .outputJson(voJsonString(taskData.path("output")))
                .build();
    }

    private JsonNode voFirstValue(JsonNode object, String... keys) {
        if (object == null || keys == null) {
            return nullNode();
        }
        for (String key : keys) {
            if (key != null && object.has(key)) {
                JsonNode value = object.get(key);
                if (value != null && !value.isNull() && !value.isMissingNode()) {
                    return value;
                }
            }
        }
        return nullNode();
    }

    private JsonNode voFirstPresent(JsonNode... values) {
        if (values == null) {
            return nullNode();
        }
        for (JsonNode value : values) {
            if (value != null && !value.isNull() && !value.isMissingNode()) {
                return value;
            }
        }
        return nullNode();
    }

    private String voJsonString(JsonNode object) {
        return object == null || object.isMissingNode() || object.isNull() ? "{}" : JobPayloads.toJsonString(object);
    }

    private List<String> voStringList(JsonNode value) {
        List<String> result = new ArrayList<>();
        if (value != null && value.isArray()) {
            for (JsonNode item : value) {
                String text = voText(item);
                if (!text.isBlank()) {
                    result.add(text);
                }
            }
        }
        return result;
    }

    private Long voLongValue(JsonNode value) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            return null;
        }
        if (value.isNumber()) {
            return value.longValue();
        }
        String text = voText(value);
        if (text.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private Integer voIntegerValue(JsonNode value) {
        Long number = voLongValue(value);
        return number == null ? null : number.intValue();
    }

    private Boolean voBooleanValue(JsonNode value) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            return null;
        }
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        String text = voText(value);
        if (text.isBlank()) {
            return null;
        }
        return "true".equalsIgnoreCase(text) || "1".equals(text);
    }

    private String voText(JsonNode value) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            return "";
        }
        if (value.isTextual() || value.isNumber() || value.isBoolean()) {
            return value.asText("");
        }
        return value.toString();
    }

    private JsonNode nullNode() {
        return OBJECT_MAPPER.nullNode();
    }

    private void putNullable(ObjectNode payload, String key, Object value) {
        if (payload == null || key == null || key.isBlank()) {
            return;
        }
        if (value == null) {
            payload.putNull(key);
            return;
        }
        payload.set(key, OBJECT_MAPPER.valueToTree(value));
    }

    private String textValue(JsonNode value) {
        return voText(value);
    }

    private String blankDefault(JsonNode value, String defaultValue) {
        String text = textValue(value).trim();
        return text.isBlank() ? defaultValue : text;
    }

    private JsonNode toCamelNode(JsonNode payload) {
        try {
            return camelize(payload == null ? JobPayloads.objectNode() : payload);
        } catch (Exception ignored) {
            return OBJECT_MAPPER.createObjectNode();
        }
    }

    private JsonNode camelize(JsonNode node) {
        if (node == null || node.isNull()) {
            return node;
        }
        if (node.isArray()) {
            var result = OBJECT_MAPPER.createArrayNode();
            node.forEach(item -> result.add(camelize(item)));
            return result;
        }
        if (node.isObject()) {
            ObjectNode result = OBJECT_MAPPER.createObjectNode();
            var fields = node.fields();
            while (fields.hasNext()) {
                var entry = fields.next();
                result.set(camelKey(entry.getKey()), camelize(entry.getValue()));
            }
            return result;
        }
        return node;
    }

    private String camelKey(String key) {
        if (key == null || !key.contains("_")) {
            return key;
        }
        StringBuilder result = new StringBuilder();
        boolean upperNext = false;
        for (int index = 0; index < key.length(); index++) {
            char current = key.charAt(index);
            if (current == '_') {
                upperNext = true;
                continue;
            }
            if (upperNext) {
                result.append(Character.toUpperCase(current));
                upperNext = false;
            } else {
                result.append(current);
            }
        }
        return result.toString();
    }

    private boolean success(OperationResult result) {
        return result != null && Code.SUCCESS.equals(result.code());
    }

    private Code code(OperationResult result) {
        return result == null || result.code() == null ? Code.STATUS_ERROR : result.code();
    }

    /**
     * 查询用户可见的根任务列表。
     *
     * @param userId    用户 ID
     * @param accountId 账号 ID，为空时不过滤账号
     * @param limit     数量限制，为空时不限制
     * @return 任务实体列表
     */
    public List<TbJob> listRootJobs(Long userId, Long accountId, Integer limit) {
        WorkspaceShellDTO workspace = workspaceService.findDefaultWorkspaceShell(userId);
        if (workspace == null) return List.of();
        var context = workspaceContextResolver.resolveExecution(workspace.id(), userId, "web", null,
                WorkspacePermissionEnum.EXECUTION_READ);
        var types = TaskAccess.visibleTypes(context, null);
        if (types.isEmpty()) return List.of();
        LambdaQueryWrapper<TbJob> query = new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getUserId, userId)
                .eq(TbJob::getWorkspaceId, workspace.id())
                .in(TbJob::getType, types)
                .and(root -> root.isNull(TbJob::getParentJobId).or().likeRight(TbJob::getJobKey, "task.retry:"))
                .orderByDesc(TbJob::getCreateTime)
                .orderByDesc(TbJob::getId);
        if (accountId != null) {
            query.eq(TbJob::getAccountId, accountId);
        }
        if (limit != null) {
            query.last("limit " + Math.max(1, limit));
        }
        return jobMapper.selectList(query);
    }

    /**
     * 查询后台队列任务列表。
     *
     * @param limit 数量限制，为空时不限制
     * @return 队列任务列表
     */
    public List<TbJob> listQueueJobs(Integer limit) {
        LambdaQueryWrapper<TbJob> query = new LambdaQueryWrapper<TbJob>()
                .in(TbJob::getType, QUEUE_TASK_TYPES)
                .orderByDesc(TbJob::getCreateTime)
                .orderByDesc(TbJob::getId);
        if (limit != null) {
            query.last("limit " + Math.max(1, limit));
        }
        return jobMapper.selectList(query);
    }

    /**
     * 查询文章编辑器可展示的关联任务快照。
     *
     * @param articleId 文章 ID
     * @return 文章关联任务快照列表
     */
    public List<ArticleEditorTaskDTO> listArticleEditorTasks(Long articleId) {
        if (articleId == null) {
            return List.of();
        }
        List<TbJob> tasks = jobMapper.selectList(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getArticleId, articleId)
                .orderByAsc(TbJob::getCreateTime)
                .orderByAsc(TbJob::getId));
        List<JobTaskRowDTO> rows = taskRows(tasks);
        List<ArticleEditorTaskDTO> result = new ArrayList<>();
        for (int i = 0; i < tasks.size(); i++) {
            TbJob task = tasks.get(i);
            if (task == null) {
                continue;
            }
            result.add(ArticleEditorTaskDTO.builder()
                    .userId(task.getUserId())
                    .accountId(task.getAccountId())
                    .inputJson(JobPayloads.valueOrEmpty(task.getInputJson()))
                    .outputJson(JobPayloads.valueOrEmpty(task.getOutputJson()))
                    .createdAt(formatDateTime(task.getCreateTime()))
                    .startedAt(JobPayloads.valueOrEmpty(task.getStartedAt()))
                    .finishedAt(JobPayloads.valueOrEmpty(task.getFinishedAt()))
                    .row(i < rows.size() ? rows.get(i) : null)
                    .build());
        }
        return result;
    }

    /**
     * 将指定用户的任务关联到文章。
     *
     * @param userId    操作者用户 ID
     * @param taskId    任务 ID
     * @param articleId 文章 ID
     */
    public void linkTaskToArticle(Long userId, Long taskId, Long articleId) {
        if (userId == null || taskId == null || articleId == null) {
            return;
        }
        jobMapper.update(null, new LambdaUpdateWrapper<TbJob>()
                .eq(TbJob::getId, taskId)
                .eq(TbJob::getUserId, userId)
                .set(TbJob::getArticleId, articleId)
                .set(TbJob::getUpdateTime, LocalDateTime.now()));
    }

    /**
     * 统计后台队列各状态数量。
     *
     * @return 队列状态统计
     */
    public QueueStatsSnapshot queueStats() {
        return QueueStatsSnapshot.builder()
                .queued(countQueueTasksByStatus("queued"))
                .running(countQueueTasksByStatus("running"))
                .failed(countQueueTasksByStatus("failed"))
                .canceled(countQueueTasksByStatus("canceled"))
                .completed(countQueueTasksByStatus("completed"))
                .build();
    }

    private long countQueueTasksByStatus(String status) {
        Long count = jobMapper.selectCount(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getStatus, status)
                .in(TbJob::getType, QUEUE_TASK_TYPES));
        return count == null ? 0L : count;
    }

    /**
     * 读取队列运行配置。
     *
     * @return 队列配置
     */
    public QueueSettingsSnapshot queueSettings() {
        QueueSettingsSnapshot cached = cachedQueueSettings;
        long now = System.currentTimeMillis();
        if (cached != null && now - cachedQueueSettingsAtMillis < QUEUE_SETTINGS_CACHE_TTL_MS) {
            return cached;
        }
        synchronized (this) {
            cached = cachedQueueSettings;
            now = System.currentTimeMillis();
            if (cached != null && now - cachedQueueSettingsAtMillis < QUEUE_SETTINGS_CACHE_TTL_MS) {
                return cached;
            }
            cached = loadQueueSettings();
            cachedQueueSettings = cached;
            cachedQueueSettingsAtMillis = now;
            return cached;
        }
    }

    private QueueSettingsSnapshot loadQueueSettings() {
        ObjectNode settings = queueSettingsPayload();
        return QueueSettingsSnapshot.builder()
                .dispatchEnabled(booleanValue(settings.path("dispatch_enabled"), true))
                .maxConcurrency(intValue(settings.path("max_concurrency"), QueueSettingsSnapshot.DEFAULT_MAX_CONCURRENCY))
                .hotspotReservedPercent(intValue(
                        settings.path("hotspot_reserved_percent"),
                        QueueSettingsSnapshot.DEFAULT_HOTSPOT_RESERVED_PERCENT
                ))
                .generalReservedPercent(intValue(
                        settings.path("general_reserved_percent"),
                        QueueSettingsSnapshot.DEFAULT_GENERAL_RESERVED_PERCENT
                ))
                .pollIntervalSeconds(intValue(settings.path("poll_interval_seconds"), 1))
                .defaultTimeoutSeconds(intValue(settings.path("default_timeout_seconds"), 300))
                .graceTimeoutSeconds(intValue(settings.path("grace_timeout_seconds"), 10))
                .build();
    }

    private ObjectNode queueSettingsPayload() {
        ObjectNode defaults = JobPayloads.objectNode();
        defaults.put("dispatch_enabled", true);
        defaults.put("max_concurrency", QueueSettingsSnapshot.DEFAULT_MAX_CONCURRENCY);
        defaults.put("hotspot_reserved_percent", QueueSettingsSnapshot.DEFAULT_HOTSPOT_RESERVED_PERCENT);
        defaults.put("general_reserved_percent", QueueSettingsSnapshot.DEFAULT_GENERAL_RESERVED_PERCENT);
        defaults.put("poll_interval_seconds", 1);
        defaults.put("default_timeout_seconds", 300);
        defaults.put("grace_timeout_seconds", 10);
        ObjectNode storedSettings = JobPayloads.parseObject(systemSettingService.getValueJson("queue_settings"));
        ObjectNode settings = storedSettings.isEmpty() ? defaults : storedSettings;
        ObjectNode result = JobPayloads.objectNode();
        result.put("dispatch_enabled", booleanValue(settings.path("dispatch_enabled"), true));
        result.put("max_concurrency", intValue(settings.path("max_concurrency"), QueueSettingsSnapshot.DEFAULT_MAX_CONCURRENCY));
        result.put(
                "hotspot_reserved_percent",
                intValue(settings.path("hotspot_reserved_percent"), QueueSettingsSnapshot.DEFAULT_HOTSPOT_RESERVED_PERCENT)
        );
        result.put(
                "general_reserved_percent",
                intValue(settings.path("general_reserved_percent"), QueueSettingsSnapshot.DEFAULT_GENERAL_RESERVED_PERCENT)
        );
        result.put("poll_interval_seconds", intValue(settings.path("poll_interval_seconds"), 1));
        result.put("default_timeout_seconds", intValue(settings.path("default_timeout_seconds"), 300));
        result.put("grace_timeout_seconds", intValue(settings.path("grace_timeout_seconds"), 10));
        return result;
    }

    /**
     * 按队列配置尝试占用一个全局执行槽位。
     *
     * @param settings 队列配置
     * @param taskType 任务类型
     * @return 成功占用时返回 true
     */
    public boolean tryAcquireQueueSlot(QueueSettingsSnapshot settings, String taskType) {
        QueueSettingsSnapshot effectiveSettings = settings == null
                ? QueueSettingsSnapshot.builder().build()
                : settings;
        boolean hotspotRefresh = HotspotJobTypeEnum.isRefreshTask(taskType);
        int groupLimit = hotspotRefresh
                ? effectiveSettings.hotspotMaxConcurrencyValue()
                : effectiveSettings.generalMaxConcurrencyValue();
        AtomicInteger groupCounter = hotspotRefresh
                ? runningHotspotRefreshWorkers
                : runningGeneralWorkers;
        synchronized (queueSlotMonitor) {
            if (runningQueueWorkers.get() >= effectiveSettings.maxConcurrencyValue()
                    || groupCounter.get() >= groupLimit) {
                return false;
            }
            runningQueueWorkers.incrementAndGet();
            groupCounter.incrementAndGet();
            return true;
        }
    }

    /**
     * 释放一个全局和任务组队列执行槽位。
     *
     * @param taskType 任务类型
     */
    public void releaseQueueSlot(String taskType) {
        AtomicInteger groupCounter = HotspotJobTypeEnum.isRefreshTask(taskType)
                ? runningHotspotRefreshWorkers
                : runningGeneralWorkers;
        synchronized (queueSlotMonitor) {
            runningQueueWorkers.updateAndGet(current -> Math.max(0, current - 1));
            groupCounter.updateAndGet(current -> Math.max(0, current - 1));
        }
    }

    /**
     * 返回当前进程内运行中的队列任务数量。
     *
     * @return 运行中的队列任务数量
     */
    int runningQueueWorkerCount() {
        return runningQueueWorkers.get();
    }

    /**
     * 按 Redis 队列传来的 taskId 回查数据库并抢占任务。
     *
     * @param taskId                任务 ID
     * @param taskTypes             允许任务类型
     * @param workerId              Worker 标识
     * @param message               抢占后消息
     * @param defaultTimeoutSeconds 默认租约秒数
     * @param rejectCanceled        是否拒绝已请求取消任务
     * @return 已抢占任务；无法抢占时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public TbJob claimQueuedJobById(
            Long taskId,
            List<String> taskTypes,
            String workerId,
            String message,
            int defaultTimeoutSeconds,
            boolean rejectCanceled
    ) {
        if (taskId == null || taskTypes == null || taskTypes.isEmpty()) {
            return null;
        }
        TbJob task = jobMapper.selectById(taskId);
        if (task == null || task.getId() == null
                || !taskTypes.contains(JobPayloads.text(task.getType()))
                || !"queued".equals(JobPayloads.text(task.getStatus()))
                || (rejectCanceled && Boolean.TRUE.equals(task.getCancelRequested()))) {
            return null;
        }
        int attempts = task.getAttempts() == null ? 0 : task.getAttempts();
        int timeoutSeconds = task.getTimeoutSeconds() == null ? defaultTimeoutSeconds : Math.max(1, task.getTimeoutSeconds());
        String now = utcNowText();
        String leaseExpireTime = Instant.now().plus(timeoutSeconds, ChronoUnit.SECONDS).truncatedTo(ChronoUnit.SECONDS).toString();
        String executionToken = UUID.randomUUID().toString();
        LambdaUpdateWrapper<TbJob> update = new LambdaUpdateWrapper<TbJob>()
                .eq(TbJob::getId, task.getId())
                .in(TbJob::getType, taskTypes)
                .eq(TbJob::getStatus, "queued")
                .set(TbJob::getStatus, "running")
                .set(TbJob::getAttempts, attempts + 1)
                .set(TbJob::getStartedAt, now)
                .set(TbJob::getFinishedAt, null)
                .set(TbJob::getWorkerId, workerId)
                .set(TbJob::getExecutionToken, executionToken)
                .set(TbJob::getLeaseExpiresAt, leaseExpireTime)
                .set(TbJob::getLeaseOwner, workerId)
                .set(TbJob::getLeaseExpireTime, leaseExpireTime)
                .set(TbJob::getLastHeartbeatTime, now)
                .set(TbJob::getMessage, message)
                .set(TbJob::getUpdateTime, LocalDateTime.now());
        if (rejectCanceled) {
            update.eq(TbJob::getCancelRequested, false);
        }
        boolean updated = jobMapper.update(null, update) == 1;
        return updated ? jobMapper.selectById(task.getId()) : null;
    }

    /**
     * 续期当前 Worker 持有的运行中 Job 租约。
     *
     * @param taskId       Job ID
     * @param workerId     当前 Worker 标识
     * @param executionToken 本次执行令牌
     * @param leaseSeconds   新租约时长，单位秒
     * @return 仍持有任务且续期成功时返回 true
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean renewRunningJobLease(
            Long taskId,
            String workerId,
            String executionToken,
            int leaseSeconds
    ) {
        String cleanWorkerId = JobPayloads.text(workerId);
        String cleanExecutionToken = JobPayloads.text(executionToken);
        if (taskId == null || cleanWorkerId.isBlank() || cleanExecutionToken.isBlank()) {
            return false;
        }
        String now = utcNowText();
        String leaseExpireTime = Instant.now()
                .plus(Math.max(1, leaseSeconds), ChronoUnit.SECONDS)
                .truncatedTo(ChronoUnit.SECONDS)
                .toString();
        return jobMapper.update(null, new LambdaUpdateWrapper<TbJob>()
                .eq(TbJob::getId, taskId)
                .eq(TbJob::getStatus, "running")
                .eq(TbJob::getLeaseOwner, cleanWorkerId)
                .eq(TbJob::getWorkerId, cleanWorkerId)
                .eq(TbJob::getExecutionToken, cleanExecutionToken)
                .and(valid -> valid.notIn(TbJob::getType, AccountJobTypeEnum.CONNECTION.getValue(),
                                ContentJobTypeEnum.SOURCE_RESOLVE.getValue(), ContentJobTypeEnum.ARTICLE_GENERATE.getValue(),
                                ContentJobTypeEnum.IMAGE_GENERATE.getValue(),
                                BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue(),
                                BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue(), BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue(),
                                BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue(),
                                BudgetedGenerationTypeEnum.SUBSCRIPTION_EXPANSION.getValue(),
                                BudgetedGenerationTypeEnum.HOTSPOT_EXPANSION.getValue(),
                                PublishJobTypeEnum.PLAN_TARGET_DELIVER.getValue())
                        .or(accountJob -> accountJob.gt(TbJob::getLeaseExpireTime, now)
                                .eq(TbJob::getCancelRequested, false)))
                .set(TbJob::getLeaseExpiresAt, leaseExpireTime)
                .set(TbJob::getLeaseExpireTime, leaseExpireTime)
                .set(TbJob::getLastHeartbeatTime, now)
                .set(TbJob::getUpdateTime, LocalDateTime.now())) == 1;
    }

    /**
     * 查询指定类型的排队 Job 引用快照。业务模块只能通过该公开 DTO 扫描可领取任务，不直接依赖 execution 持久化对象。
     *
     * @param taskType 任务类型
     * @param limit    最大返回数量
     * @return 排队 Job 引用快照列表
     */
    public List<JobRefDTO> listQueuedJobRefsByType(String taskType, int limit) {
        String cleanTaskType = JobPayloads.text(taskType);
        if (cleanTaskType.isBlank()) {
            return List.of();
        }
        int normalizedLimit = Math.max(1, limit);
        List<TbJob> jobs = jobMapper.selectList(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getType, cleanTaskType)
                .eq(TbJob::getStatus, "queued")
                .orderByAsc(TbJob::getCreateTime)
                .orderByAsc(TbJob::getId)
                .last("limit " + normalizedLimit));
        if (jobs == null || jobs.isEmpty()) {
            return List.of();
        }
        return jobs.stream()
                .map(ExecutionRefs::toJobRef)
                .toList();
    }

    /**
     * 抢占排队 Job 并返回公开引用快照。跨模块调用方不能拿到 execution Entity。
     *
     * @param taskId                任务 ID
     * @param taskTypes             允许任务类型
     * @param workerId              Worker 标识
     * @param message               抢占后消息
     * @param defaultTimeoutSeconds 默认租约秒数
     * @param rejectCanceled        是否拒绝已请求取消任务
     * @return 已抢占任务引用；无法抢占时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public JobRefDTO claimQueuedJobRefById(
            Long taskId,
            List<String> taskTypes,
            String workerId,
            String message,
            int defaultTimeoutSeconds,
            boolean rejectCanceled
    ) {
        return ExecutionRefs.toJobRef(claimQueuedJobById(
                taskId,
                taskTypes,
                workerId,
                message,
                defaultTimeoutSeconds,
                rejectCanceled
        ));
    }

    /**
     * 保存队列运行配置。
     *
     * @param request 配置请求
     */
    @Transactional(rollbackFor = Exception.class)
    public void saveQueueSettings(QueueSettingsUpdate request) {
        ObjectNode settings = JobPayloads.objectNode();
        settings.put("dispatch_enabled", request != null && Boolean.TRUE.equals(request.getDispatchEnabled()));
        settings.put("max_concurrency", clamp(
                request == null || request.getMaxConcurrency() == null
                        ? QueueSettingsSnapshot.DEFAULT_MAX_CONCURRENCY
                        : request.getMaxConcurrency(),
                1,
                QueueSettingsSnapshot.MAX_CONCURRENCY
        ));
        settings.put("hotspot_reserved_percent", clamp(
                request == null || request.getHotspotReservedPercent() == null
                        ? QueueSettingsSnapshot.DEFAULT_HOTSPOT_RESERVED_PERCENT
                        : request.getHotspotReservedPercent(),
                0,
                QueueSettingsSnapshot.MAX_RESERVED_PERCENT
        ));
        settings.put("general_reserved_percent", clamp(
                request == null || request.getGeneralReservedPercent() == null
                        ? QueueSettingsSnapshot.DEFAULT_GENERAL_RESERVED_PERCENT
                        : request.getGeneralReservedPercent(),
                0,
                QueueSettingsSnapshot.MAX_RESERVED_PERCENT
        ));
        settings.put("poll_interval_seconds", clamp(request == null || request.getPollIntervalSeconds() == null ? 1 : request.getPollIntervalSeconds(), 1, 30));
        settings.put("default_timeout_seconds", clamp(request == null || request.getDefaultTimeoutSeconds() == null ? 300 : request.getDefaultTimeoutSeconds(), 30, 3600));
        settings.put("grace_timeout_seconds", clamp(request == null || request.getGraceTimeoutSeconds() == null ? 10 : request.getGraceTimeoutSeconds(), 3, 60));
        systemSettingService.saveValueJson("queue_settings", JobPayloads.toJsonString(settings));
        cachedQueueSettings = null;
        cachedQueueSettingsAtMillis = 0L;
    }

    /**
     * 执行后台任务重入队动作。
     *
     * @param mode 操作模式
     * @return 操作提示文案
     */
    @Transactional(rollbackFor = Exception.class)
    public String requeueAdminTasks(String mode) {
        String cleanMode = JobPayloads.text(mode);
        if ("failed".equals(cleanMode)) {
            int count = bulkRequeueTasks(List.of("failed"), 50);
            return "已将 " + count + " 个失败任务重新入队。";
        }
        if ("stale".equals(cleanMode)) {
            requeueStaleTasks();
            return "已执行僵尸任务恢复扫描。";
        }
        if (cleanMode.startsWith("task:")) {
            Long taskId = longValue(cleanMode.substring("task:".length()));
            boolean updated = taskId != null && requeueJob(taskId, "管理员已单独重新入队");
            return updated ? "任务已重新入队。" : "任务重新入队失败。";
        }
        return "未知的任务操作。";
    }

    /**
     * 构造任务列表行快照。
     *
     * @param tasks 任务实体列表
     * @return 任务行快照列表
     */
    public List<JobTaskRowDTO> taskRows(List<TbJob> tasks) {
        return taskRows(tasks, Map.of());
    }

    /**
     * 构造当前用户任务列表行快照，并附加目标 Job 事件摘要。
     *
     * @param user  当前用户
     * @param tasks 任务实体列表
     * @return 任务行快照列表
     */
    public List<JobTaskRowDTO> taskRows(UserRefDTO user, List<TbJob> tasks) {
        return taskRows(tasks, jobEventSummaries(user, tasks));
    }

    private List<JobTaskRowDTO> taskRows(List<TbJob> tasks, Map<Long, JobEventSummary> jobEventSummaries) {
        List<JobTaskRowDTO> result = new ArrayList<>();
        if (tasks == null || tasks.isEmpty()) {
            return result;
        }
        for (TbJob task : tasks) {
            if (task != null) {
                result.add(taskRow(task, jobEventSummaries.get(task.getId())));
            }
        }
        return result;
    }

    private ArrayNode taskRowsPayload(List<JobTaskRowDTO> rows) {
        if (rows == null || rows.isEmpty()) {
            return JobPayloads.arrayNode();
        }
        JsonNode payload = OBJECT_MAPPER.valueToTree(rows);
        return payload != null && payload.isArray() ? payload.deepCopy() : JobPayloads.arrayNode();
    }

    /**
     * 按当前用户归属校验任务。
     *
     * @param userId 用户 ID
     * @param taskId 任务 ID
     * @return 任务校验结果
     */
    private JobResolveResult resolveWorkspaceJob(UserRefDTO user, Long taskId) {
        return resolveWorkspaceJob(user, taskId, null);
    }

    private JobResolveResult resolveWorkspaceJob(UserRefDTO user, Long taskId, Long workspaceId) {
        TbJob task = taskId == null ? null : jobMapper.selectById(taskId);
        // 仅未指定空间的旧管理端入口允许读取系统任务。个人任务即使是管理员也按成员权限读取。
        boolean adminTask = workspaceId == null && isAdminHotspotTask(user, task);
        if (task == null || user == null || !adminTask && !Objects.equals(task.getUserId(), user.userId())
                || workspaceId != null && (!workspaceId.equals(task.getWorkspaceId()) || !TaskAccess.visibleRoot(task))) {
            return new JobResolveResult(null, Code.TASK_NOT_FOUND);
        }
        if (!adminTask) {
            try {
                var context = workspaceContextResolver.resolveExecution(task.getWorkspaceId(), user.userId(), "web",
                        task.getTraceId(), TaskAccess.read(task.getType()));
                if (!context.hasPermission(WorkspacePermissionEnum.EXECUTION_READ.getValue()))
                    return new JobResolveResult(null, Code.TASK_NOT_FOUND);
            } catch (BusinessException exception) {
                return new JobResolveResult(null, Code.TASK_NOT_FOUND);
            }
        }
        return new JobResolveResult(task, Code.SUCCESS);
    }

    private boolean isAdminHotspotTask(UserRefDTO user, TbJob task) {
        return task != null
                && user != null
                && "admin".equalsIgnoreCase(JobPayloads.text(user.role()))
                && (HotspotJobTypeEnum.GLOBAL_REFRESH.getValue().equals(task.getType())
                || Objects.equals(task.getWorkspaceId(), BasicConstant.SYSTEM_WORKSPACE_ID) && Set.of(
                HotspotJobTypeEnum.ADMIN_OPML_IMPORT.getValue(),
                HotspotJobTypeEnum.ADMIN_BATCH_GOVERNANCE.getValue()
        ).contains(JobPayloads.text(task.getType())));
    }

    /**
     * 构造任务详情业务响应。
     *
     * @param user 当前用户
     * @param task 任务实体
     * @return 任务详情响应
     */
    private ObjectNode buildJobDetailPayload(UserRefDTO user, TbJob task) {
        return buildJobDetailPayload(user, task, null);
    }

    /**
     * 构造任务详情业务响应。
     *
     * @param user          当前用户
     * @param task          任务实体
     * @param lastEventSeq   最近已接收事件序号；为空时返回完整快照
     * @return 任务详情响应
     */
    private ObjectNode buildJobDetailPayload(UserRefDTO user, TbJob task, Long lastEventSeq) {
        ObjectNode inputPayload = JobPayloads.parseObject(task.getInputJson());
        ObjectNode outputPayload = JobPayloads.parseObject(task.getOutputJson());
        Long linkedArticleId = resolveTaskArticleId(task, inputPayload, outputPayload);
        boolean canViewTaskData = "admin".equals(JobPayloads.text(user.role()));
        ObjectNode publicTask = serializeTaskForDetail(task, inputPayload, outputPayload, canViewTaskData);
        JobTaskArticleSnapshotDTO article = linkedArticleId == null ? null
                : contentService.findJobTaskArticleSnapshot(task.getWorkspaceId(), user.userId(), linkedArticleId);
        JobTaskAccountVO taskAccount = taskAccount(task, user.userId());
        publicTask.put("account_name", taskAccount == null ? "" : taskAccount.getName());

        ObjectNode result = JobPayloads.objectNode();
        result.put("ok", true);
        result.set("task_account", OBJECT_MAPPER.valueToTree(taskAccount));
        result.set("task", publicTask);
        result.put("can_view_task_data", canViewTaskData);
        if (canViewTaskData) {
            result.set("task_data", taskDataPayload(inputPayload, outputPayload));
        } else {
            result.putNull("task_data");
        }
        JsonNode articleNode = serializeTaskArticle(article, outputPayload);
        if (articleNode == null) {
            result.putNull("article");
        } else {
            result.set("article", articleNode);
        }
        result.set("job", jobFactsPayload(user, task, lastEventSeq));
        result.setAll(publicTask);
        return result;
    }

    /**
     * 序列化详情页任务对象。
     *
     * @param task            任务实体
     * @param inputPayload    输入数据
     * @param outputPayload   输出数据
     * @param canViewTaskData 是否允许查看完整任务数据
     * @return 任务详情对象
     */
    private ObjectNode serializeTaskForDetail(TbJob task, ObjectNode inputPayload, ObjectNode outputPayload, boolean canViewTaskData) {
        ObjectNode result = rawTaskPayload(task, inputPayload, outputPayload);
        if (!canViewTaskData) {
            result.set("input", JobPayloads.objectNode());
            result.set("output", publicOutput(outputPayload));
        }
        return result;
    }

    /**
     * 构造任务持久化字段响应。
     *
     * @param task          任务实体
     * @param inputPayload  输入数据
     * @param outputPayload 输出数据
     * @return 任务字段响应
     */
    private ObjectNode rawTaskPayload(TbJob task, ObjectNode inputPayload, ObjectNode outputPayload) {
        ObjectNode result = JobPayloads.objectNode();
        result.put("id", task.getId());
        result.put("jobId", task.getId());
        result.put("workspaceId", task.getWorkspaceId());
        result.put("commandId", task.getCommandId());
        result.put("user_id", task.getUserId());
        result.put("account_id", task.getAccountId());
        result.put("article_id", resolveTaskArticleId(task, inputPayload, outputPayload));
        result.put("type", JobPayloads.valueOrEmpty(task.getType()));
        result.put("display_type", localizeTaskType(task.getType()));
        result.put("status", JobPayloads.valueOrEmpty(task.getStatus()));
        result.put("status_label", localizeTaskStatus(task.getStatus()));
        result.set("input", inputPayload);
        result.set("output", outputPayload);
        result.put("message", JobPayloads.valueOrEmpty(task.getMessage()));
        result.put("attempts", task.getAttempts() == null ? 0 : task.getAttempts());
        result.put("max_attempts", task.getMaxAttempts() == null ? 0 : task.getMaxAttempts());
        result.put("timeout_seconds", task.getTimeoutSeconds() == null ? 0 : task.getTimeoutSeconds());
        result.put("cancel_requested", Boolean.TRUE.equals(task.getCancelRequested()));
        result.put("cancel_requested_at", JobPayloads.valueOrEmpty(task.getCancelRequestedAt()));
        result.put("started_at", JobPayloads.valueOrEmpty(task.getStartedAt()));
        result.put("finished_at", JobPayloads.valueOrEmpty(task.getFinishedAt()));
        result.put("worker_id", JobPayloads.valueOrEmpty(task.getWorkerId()));
        result.put("lease_expires_at", JobPayloads.valueOrEmpty(task.getLeaseExpiresAt()));
        result.put("leaseOwner", JobPayloads.valueOrEmpty(task.getLeaseOwner()));
        result.put("leaseExpireTime", JobPayloads.valueOrEmpty(task.getLeaseExpireTime()));
        result.put("lastHeartbeatTime", JobPayloads.valueOrEmpty(task.getLastHeartbeatTime()));
        result.put("created_at", formatDateTime(task.getCreateTime()));
        result.put("updated_at", formatDateTime(task.getUpdateTime()));
        return result;
    }

    /**
     * 返回可公开给普通用户查看的任务输出。
     *
     * @param outputPayload 完整输出数据
     * @return 公开输出数据
     */
    private ObjectNode publicOutput(ObjectNode outputPayload) {
        ObjectNode result = JobPayloads.objectNode();
        for (String key : PUBLIC_OUTPUT_KEYS) {
            if (outputPayload.has(key)) {
                result.set(key, outputPayload.path(key));
            }
        }
        return result;
    }

    /**
     * 构造管理员任务数据响应。
     *
     * @param inputPayload  输入数据
     * @param outputPayload 输出数据
     * @return 任务数据响应
     */
    private ObjectNode taskDataPayload(ObjectNode inputPayload, ObjectNode outputPayload) {
        ObjectNode result = JobPayloads.objectNode();
        result.set("input", inputPayload);
        result.set("output", outputPayload);
        return result;
    }

    /**
     * 构造目标 Job 事实响应，兼容历史任务缺少事件和产物的情况。
     *
     * @param user 当前用户
     * @param task 任务实体
     * @return Job 事件和产物事实
     */
    private ObjectNode jobFactsPayload(UserRefDTO user, TbJob task) {
        return jobFactsPayload(user, task, null);
    }

    /**
     * 构造目标 Job 事实响应，兼容历史任务缺少事件和产物的情况。
     *
     * @param user         当前用户
     * @param task         任务实体
     * @param lastEventSeq  最近已接收事件序号；为空时返回完整快照
     * @return Job 事件和产物事实
     */
    private ObjectNode jobFactsPayload(UserRefDTO user, TbJob task, Long lastEventSeq) {
        ObjectNode result = JobPayloads.objectNode();
        putNullable(result, "jobId", task == null ? null : task.getId());
        putNullable(result, "workspaceId", task == null ? null : task.getWorkspaceId());
        result.set("events", JobPayloads.arrayNode());
        result.set("artifacts", JobPayloads.arrayNode());
        result.put("eventCount", 0);
        result.put("artifactCount", 0);
        result.putNull("lastEventSeq");
        result.putNull("latestEvent");
        result.put("hasNewEvents", false);
        if (user == null || user.userId() == null || task == null || task.getId() == null || task.getWorkspaceId() == null) {
            return result;
        }
        try {
            JobDetail detail = jobApplicationService.getJobDetail(task.getWorkspaceId(), task.getId(), user.userId());
            if (detail == null) {
                return result;
            }
            Long latestEventSeq = null;
            ObjectNode latestEvent = null;
            ArrayNode events = serializeJobEvents(detail.getEvents());
            if (detail.getEvents() != null) {
                for (JobEventVO event : detail.getEvents()) {
                    if (event == null) {
                        continue;
                    }
                    Long eventSeq = event.getEventSeq();
                    if (eventSeq != null && (latestEventSeq == null || eventSeq >= latestEventSeq)) {
                        latestEventSeq = eventSeq;
                        latestEvent = serializeJobEvent(event);
                    }
                }
            }
            ArrayNode artifacts = serializeJobArtifacts(detail.getArtifacts());
            ArrayNode filteredEvents = events;
            if (lastEventSeq != null && lastEventSeq > 0) {
                filteredEvents = JobPayloads.arrayNode();
                for (JsonNode event : events) {
                    if (event == null) {
                        continue;
                    }
                    Long eventSeq = longValue(event.path("eventSeq"));
                    if (eventSeq != null && eventSeq > lastEventSeq) {
                        filteredEvents.add(event);
                    }
                }
            }
            result.set("events", filteredEvents);
            result.set("artifacts", artifacts);
            result.put("eventCount", events.size());
            result.put("artifactCount", artifacts.size());
            putNullable(result, "lastEventSeq", latestEventSeq);
            if (latestEvent == null) {
                result.putNull("latestEvent");
            } else {
                result.set("latestEvent", latestEvent);
            }
            result.put("hasNewEvents", !filteredEvents.isEmpty());
            return result;
        } catch (Exception ignored) {
            return result;
        }
    }

    private ArrayNode serializeJobEvents(List<JobEventVO> events) {
        ArrayNode result = JobPayloads.arrayNode();
        if (events == null || events.isEmpty()) {
            return result;
        }
        for (JobEventVO event : events) {
            if (event != null) {
                result.add(serializeJobEvent(event));
            }
        }
        return result;
    }

    private ObjectNode serializeJobEvent(JobEventVO event) {
        ObjectNode result = JobPayloads.objectNode();
        putNullable(result, "eventId", event.getEventId());
        putNullable(result, "jobId", event.getJobId());
        putNullable(result, "commandId", event.getCommandId());
        putNullable(result, "eventSeq", event.getEventSeq());
        result.put("type", JobPayloads.valueOrEmpty(event.getType()));
        result.put("stage", JobPayloads.valueOrEmpty(event.getStage()));
        result.put("status", JobPayloads.valueOrEmpty(event.getStatus()));
        result.put("message", JobPayloads.valueOrEmpty(event.getMessage()));
        result.set("payload", event.getPayload() == null ? JobPayloads.objectNode() : event.getPayload());
        result.put("createdAt", formatDateTime(event.getCreatedAt()));
        result.put("visibility", JobPayloads.valueOrEmpty(event.getVisibility()));
        result.put("traceId", JobPayloads.valueOrEmpty(event.getTraceId()));
        return result;
    }

    private ArrayNode serializeJobArtifacts(List<JobArtifactVO> artifacts) {
        ArrayNode result = JobPayloads.arrayNode();
        if (artifacts == null || artifacts.isEmpty()) {
            return result;
        }
        for (JobArtifactVO artifact : artifacts) {
            if (artifact != null) {
                result.add(serializeJobArtifact(artifact));
            }
        }
        return result;
    }

    private ObjectNode serializeJobArtifact(JobArtifactVO artifact) {
        ObjectNode result = JobPayloads.objectNode();
        putNullable(result, "artifactId", artifact.getArtifactId());
        putNullable(result, "jobId", artifact.getJobId());
        putNullable(result, "commandId", artifact.getCommandId());
        result.put("artifactType", JobPayloads.valueOrEmpty(artifact.getArtifactType()));
        result.put("artifactName", JobPayloads.valueOrEmpty(artifact.getArtifactName()));
        result.put("storageKind", JobPayloads.valueOrEmpty(artifact.getStorageKind()));
        result.put("storageKey", JobPayloads.valueOrEmpty(artifact.getStorageKey()));
        result.put("contentType", JobPayloads.valueOrEmpty(artifact.getContentType()));
        result.put("checksum", JobPayloads.valueOrEmpty(artifact.getChecksum()));
        result.put("sizeBytes", artifact.getSizeBytes() == null ? 0L : artifact.getSizeBytes());
        result.put("payloadJson", JobPayloads.valueOrEmpty(artifact.getPayloadJson()));
        result.set("payload", JobPayloads.parseObject(artifact.getPayloadJson()));
        result.put("summaryJson", JobPayloads.valueOrEmpty(artifact.getSummaryJson()));
        result.set("summary", JobPayloads.parseObject(artifact.getSummaryJson()));
        result.put("status", JobPayloads.valueOrEmpty(artifact.getStatus()));
        return result;
    }

    /**
     * 构造任务列表行快照。
     *
     * @param task 任务实体
     * @return 任务列表行快照
     */
    private JobTaskRowDTO taskRow(TbJob task, JobEventSummary jobEventSummary) {
        Long articleId = resolveTaskArticleId(task);
        JobTaskArticleSnapshotDTO article = articleId == null ? null
                : contentService.findJobTaskArticleSnapshot(task.getWorkspaceId(), task.getUserId(), articleId);
        JobTaskAccountVO account = taskAccount(task, task.getUserId());
        ObjectNode quality = article == null ? JobPayloads.objectNode() : JobPayloads.parseObject(article.qualityJson());
        JsonNode humanizer = quality.path("humanizer");
        return JobTaskRowDTO.builder()
                .id(task.getId())
                .jobId(task.getId())
                .workspaceId(task.getWorkspaceId())
                .type(JobPayloads.valueOrEmpty(task.getType()))
                .displayType(localizeTaskType(task.getType()))
                .status(JobPayloads.valueOrEmpty(task.getStatus()))
                .statusLabel(localizeTaskStatus(task.getStatus()))
                .message(JobPayloads.valueOrEmpty(task.getMessage()))
                .accountName(account == null ? "" : account.getName())
                .updatedAt(formatDateTime(task.getUpdateTime()))
                .articleId(articleId)
                .articleTitle(article == null ? "" : JobPayloads.valueOrEmpty(article.title()))
                .qualityLabel(textValue(quality.path("label")))
                .compositeScore(textValue(quality.path("composite_score")))
                .qualityHumanizerSummary(textValue(humanizer.path("summary")))
                .qualityHumanizerLabels(article == null ? List.of() : article.qualityHumanizerLabels())
                .job(taskRowJob(task, jobEventSummary))
                .build();
    }

    private Map<Long, JobEventSummary> jobEventSummaries(UserRefDTO user, List<TbJob> tasks) {
        if (user == null || user.userId() == null || tasks == null || tasks.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<Long>> jobIdsByWorkspace = new HashMap<>();
        for (TbJob task : tasks) {
            if (task != null && task.getId() != null && task.getWorkspaceId() != null) {
                jobIdsByWorkspace.computeIfAbsent(task.getWorkspaceId(), ignored -> new ArrayList<>()).add(task.getId());
            }
        }
        if (jobIdsByWorkspace.isEmpty()) {
            return Map.of();
        }
        Map<Long, JobEventSummary> summaries = new HashMap<>();
        for (Map.Entry<Long, List<Long>> entry : jobIdsByWorkspace.entrySet()) {
            try {
                for (JobEventSummary summary : jobApplicationService.summarizeJobEvents(entry.getKey(), entry.getValue(), user.userId())) {
                    if (summary != null && summary.getJobId() != null) {
                        summaries.put(summary.getJobId(), summary);
                    }
                }
            } catch (Exception ignored) {
                // 历史任务可能缺少 workspace 成员关系；列表仍保持Job展示。
            }
        }
        return summaries;
    }

    private JobTaskRowJobDTO taskRowJob(TbJob task, JobEventSummary summary) {
        return JobTaskRowJobDTO.builder()
                .jobId(task == null ? null : task.getId())
                .workspaceId(task == null ? null : task.getWorkspaceId())
                .eventCount(summary == null ? 0L : summary.getEventCount())
                .lastEventSeq(summary == null ? null : summary.getLastEventSeq())
                .latestEvent(summary == null ? null : taskRowEvent(summary.getLatestEvent()))
                .build();
    }

    private JobTaskRowEventDTO taskRowEvent(JobEventVO event) {
        if (event == null) {
            return null;
        }
        return JobTaskRowEventDTO.builder()
                .eventId(event.getEventId())
                .jobId(event.getJobId())
                .commandId(event.getCommandId())
                .eventSeq(event.getEventSeq())
                .type(JobPayloads.valueOrEmpty(event.getType()))
                .stage(JobPayloads.valueOrEmpty(event.getStage()))
                .status(JobPayloads.valueOrEmpty(event.getStatus()))
                .message(JobPayloads.valueOrEmpty(event.getMessage()))
                .payload(event.getPayload() == null ? JobPayloads.objectNode() : event.getPayload())
                .createdAt(formatDateTime(event.getCreatedAt()))
                .visibility(JobPayloads.valueOrEmpty(event.getVisibility()))
                .traceId(JobPayloads.valueOrEmpty(event.getTraceId()))
                .build();
    }

    /**
     * 序列化任务关联文章。
     *
     * @param article       文章快照
     * @param outputPayload 任务输出数据
     * @return 文章响应对象
     */
    private ObjectNode serializeTaskArticle(JobTaskArticleSnapshotDTO article, ObjectNode outputPayload) {
        if (article == null) {
            return null;
        }
        JsonNode row = OBJECT_MAPPER.valueToTree(article.workspaceRow());
        ObjectNode result = row != null && row.isObject() ? row.deepCopy() : JobPayloads.objectNode();
        ObjectNode quality = JobPayloads.parseObject(article.qualityJson());
        ObjectNode sourcePayload = JobPayloads.parseObject(article.sourcePayloadJson());
        result.put("markdown_content", JobPayloads.valueOrEmpty(article.markdownContent()));
        result.put("html_content", JobPayloads.valueOrEmpty(article.htmlContent()));
        result.set("quality", quality);
        result.set("source_payload", sourcePayload);
        result.set("content_plan", sourcePayload.has("content_plan") ? sourcePayload.path("content_plan") : outputPayload.path("content_plan"));
        return result;
    }

    /**
     * 解析任务关联文章 ID。
     *
     * @param task 任务实体
     * @return 文章 ID
     */
    private Long resolveTaskArticleId(TbJob task) {
        if (task == null) {
            return null;
        }
        return resolveTaskArticleId(task, JobPayloads.parseObject(task.getInputJson()), JobPayloads.parseObject(task.getOutputJson()));
    }

    /**
     * 从任务字段、输入和输出中解析关联文章 ID。
     *
     * @param task          任务实体
     * @param inputPayload  输入数据
     * @param outputPayload 输出数据
     * @return 文章 ID
     */
    private Long resolveTaskArticleId(TbJob task, JsonNode inputPayload, JsonNode outputPayload) {
        if (task != null && task.getArticleId() != null) {
            return task.getArticleId();
        }
        Long inputArticleId = jsonLong(inputPayload, "article_id");
        if (inputArticleId != null) {
            return inputArticleId;
        }
        return jsonLong(outputPayload, "article_id");
    }

    /** 任务只读取原工作空间的指定账号，失效账号不回落到当前激活账号。 */
    private JobTaskAccountVO taskAccount(TbJob task, Long userId) {
        if (task.getAccountId() == null || !Objects.equals(task.getUserId(), userId)) return null;
        var context = WorkspaceRequestContext.builder().workspaceId(task.getWorkspaceId())
                .operatorUserId(userId).requestSource("web").build();
        var account = platformAccountService.shellForContext(context, task.getAccountId());
        if (account == null || !Objects.equals(task.getWorkspaceId(), account.getWorkspaceId())
                || !Objects.equals(task.getAccountId(), account.getId())) return null;
        return JobTaskAccountVO.builder().id(account.getId()).name(JobPayloads.valueOrEmpty(account.getName())).build();
    }

    /**
     * 构造任务重试所需的业务数据。
     *
     * @param task 任务实体
     * @return 重试数据；空对象表示当前任务类型不支持重试
     */
    private ObjectNode retryJobPayload(TbJob task) {
        if (task != null && (PublishJobTypeEnum.isPublishJob(task.getType())
                || LegacyPublishJobTypeEnum.contains(task.getType()))) {
            return JobPayloads.objectNode();
        }
        ObjectNode inputPayload = JobPayloads.parseObject(task.getInputJson());
        ObjectNode outputPayload = JobPayloads.parseObject(task.getOutputJson());
        ObjectNode result = JobPayloads.objectNode();
        String type = JobPayloads.text(task.getType());
        // 内容和账号 Owner 负责重试意图；不能复制旧 Command 或重发已开始的收费步骤。
        if (AccountJobTypeEnum.isAccountJob(type) || ContentJobTypeEnum.isContentJob(type)
                || BudgetedGenerationTypeEnum.isJob(type)) {
            return result;
        }
        if ("article_generate".equals(type)) {
            result.put("kind", "article_generate");
            putNullable(result, "user_id", task.getUserId());
            putNullable(result, "account_id", task.getAccountId());
            result.put("source_type", blankDefault(inputPayload.path("source_type"), "title"));
            result.set("payload", inputPayload.has("payload") ? inputPayload.path("payload") : inputPayload);
            return result;
        }
        if (HotspotJobTypeEnum.isRefreshTask(type)) {
            if (List.of("recoverHotspotChannel", "validateAndEnableHotspotChannel")
                    .contains(inputPayload.path("action").asText())) {
                return result;
            }
            result.put("kind", type);
            putNullable(result, "user_id", task.getUserId());
            putNullable(result, "account_id", task.getAccountId());
            return result;
        }
        if (HotspotJobTypeEnum.ADMIN_BATCH_GOVERNANCE.getValue().equals(type)) {
            return jobApplicationService.buildAdminBatchRetryInput(task);
        }
        if ("article_publish".equals(type)) {
            result.put("kind", "article_publish");
            putNullable(result, "user_id", task.getUserId());
            putNullable(result, "account_id", task.getAccountId());
            putNullable(result, "article_id", resolveTaskArticleId(task, inputPayload, outputPayload));
            result.put("cover_path", textValue(inputPayload.path("cover_path")));
            return result;
        }
        if ("sticker_publish".equals(type)) {
            result.put("kind", "sticker_publish");
            putNullable(result, "user_id", task.getUserId());
            putNullable(result, "account_id", task.getAccountId());
            Long contentItemId = longValue(inputPayload.path("contentItemId"));
            Long publishPackageId = longValue(inputPayload.path("publishPackageId"));
            putNullable(result, "contentItemId", contentItemId == null ? longValue(outputPayload.path("contentItemId")) : contentItemId);
            putNullable(result, "publishPackageId", publishPackageId == null ? longValue(outputPayload.path("publishPackageId")) : publishPackageId);
            result.set("images", inputPayload.has("images") ? inputPayload.path("images") : JobPayloads.arrayNode());
            result.put("title", textValue(inputPayload.path("title")));
            return result;
        }
        if ("cover_generate".equals(type)) {
            result.put("kind", "cover_generate");
            putNullable(result, "user_id", task.getUserId());
            putNullable(result, "account_id", task.getAccountId());
            putNullable(result, "article_id", resolveTaskArticleId(task, inputPayload, outputPayload));
            result.put("prompt_hint", textValue(inputPayload.path("prompt_hint")));
            result.put("title_override", textValue(inputPayload.path("title_override")));
            return result;
        }
        if ("article_inline_images".equals(type)) {
            result.put("kind", "article_inline_images");
            putNullable(result, "user_id", task.getUserId());
            putNullable(result, "account_id", task.getAccountId());
            putNullable(result, "article_id", resolveTaskArticleId(task, inputPayload, outputPayload));
            result.set("content_plan", inputPayload.has("content_plan") ? inputPayload.path("content_plan") : JobPayloads.objectNode());
            result.set("parent_task_id", inputPayload.has("parent_task_id") ? inputPayload.path("parent_task_id") : OBJECT_MAPPER.valueToTree(0));
            return result;
        }
        return result;
    }

    /**
     * 为任务动作创建平台 Command，保持当前任务动作结果稳定。
     *
     * @param task           目标任务
     * @param adminTask      是否由系统管理入口发起
     * @param commandType    Command 类型
     * @param idempotencyKey 幂等键；为空时不启用幂等
     * @param riskLevel      风险等级
     * @param commandEntry   业务入口
     * @return Command 记录；缺少当前上下文时返回 null
     */
    private TbCommandRequest createTaskActionCommand(UserRefDTO user, TbJob task, boolean adminTask, String commandType, String idempotencyKey, String riskLevel, String commandEntry) {
        if (task == null || task.getId() == null) {
            return null;
        }
        if (adminTask) jobApplicationService.requireSystemTaskOperator(BasicConstant.SYSTEM_WORKSPACE_ID, user.userId());
        WorkspaceRequestContext context = adminTask
                ? WorkspaceRequestContext.builder().workspaceId(BasicConstant.SYSTEM_WORKSPACE_ID)
                    .operatorUserId(user.userId()).requestSource(commandEntry)
                    .traceId(UUID.randomUUID().toString()).build()
                : workspaceContextResolver.resolveCurrent("web");
        if (context == null) {
            return null;
        }
        if (!adminTask && !Objects.equals(context.getWorkspaceId(), task.getWorkspaceId())) {
            context = context.toBuilder()
                    .workspaceId(task.getWorkspaceId())
                    .operatorUserId(task.getUserId())
                    .requestSource(commandEntry)
                    .traceId(JobPayloads.blankDefault(task.getTraceId(), context.getTraceId()))
                    .build();
        }
        CommandCreateForm request = new CommandCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setActivePlatformAccountId(context.getActivePlatformAccountId());
        request.setCommandType(commandType);
        request.setCommandSource("web");
        request.setIdempotencyKey(JobPayloads.valueOrEmpty(idempotencyKey));
        request.setRiskLevel(JobPayloads.blankDefault(riskLevel, "normal"));
        request.setRequiresConfirmation(false);
        request.setRequestJson(JobPayloads.toJsonString(taskActionRequestJson(task)));
        request.setPolicySnapshotJson("{}");
        request.setMetaJson(JobPayloads.toJsonString(taskActionMetaJson(commandEntry)));
        return commandApplicationService.createCommand(context, request);
    }

    /**
     * 构造任务动作 Command 请求摘要。
     *
     * @param task 目标任务
     * @return 请求 JSON
     */
    private ObjectNode taskActionRequestJson(TbJob task) {
        ObjectNode result = JobPayloads.objectNode();
        putNullable(result, "targetJobId", task.getId());
        putNullable(result, "targetTaskId", task.getId());
        result.put("targetTaskType", JobPayloads.valueOrEmpty(task.getType()));
        result.put("targetTaskStatus", JobPayloads.valueOrEmpty(task.getStatus()));
        putNullable(result, "sourceCommandId", task.getCommandId());
        putNullable(result, "workspaceId", task.getWorkspaceId());
        putNullable(result, "accountId", task.getAccountId());
        putNullable(result, "articleId", resolveTaskArticleId(task));
        return result;
    }

    /**
     * 构造任务动作 Command 元数据。
     *
     * @param commandEntry 业务入口
     * @return 元数据 JSON
     */
    private ObjectNode taskActionMetaJson(String commandEntry) {
        ObjectNode result = JobPayloads.objectNode();
        result.put("commandEntry", JobPayloads.valueOrEmpty(commandEntry));
        result.put("sourceService", "JobCenterService");
        return result;
    }

    /**
     * 记录任务动作事件，不影响当前动作成功或失败。
     *
     * @param command      任务动作 Command
     * @param task         目标或新建任务
     * @param type         事件类型
     * @param stage        执行阶段
     * @param message      事件消息
     * @param beforeStatus 动作前状态
     * @param afterStatus  动作后状态
     */
    private void recordTaskActionEvent(TbCommandRequest command, TbJob task, String type, String stage, String message, String beforeStatus, String afterStatus) {
        if (command == null || task == null || task.getId() == null) {
            return;
        }
        if (command.getWorkspaceId() == null || task.getWorkspaceId() == null || !command.getWorkspaceId().equals(task.getWorkspaceId())) {
            return;
        }
        try {
            WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                    .workspaceId(command.getWorkspaceId())
                    .operatorUserId(command.getOperatorUserId())
                    .requestSource(command.getCommandSource())
                    .activePlatformAccountId(command.getActivePlatformAccountId())
                    .traceId(command.getTraceId())
                    .build();
            ObjectNode payload = JobPayloads.objectNode();
            putNullable(payload, "commandId", command.getId());
            payload.put("commandType", command.getCommandType());
            putNullable(payload, "targetJobId", task.getId());
            putNullable(payload, "targetTaskId", task.getId());
            payload.put("targetTaskType", JobPayloads.valueOrEmpty(task.getType()));
            payload.put("beforeStatus", JobPayloads.valueOrEmpty(beforeStatus));
            payload.put("afterStatus", JobPayloads.valueOrEmpty(afterStatus));

            JobEventAppendForm request = new JobEventAppendForm();
            request.setWorkspaceId(command.getWorkspaceId());
            request.setJobId(task.getId());
            request.setCommandId(command.getId());
            request.setType(type);
            request.setStage(stage);
            request.setMessage(JobPayloads.valueOrEmpty(message));
            request.setPayload(payload);
            request.setVisibility("user");
            request.setStatus(JobPayloads.blankDefault(afterStatus, "recorded"));
            jobApplicationService.appendEvent(context, request);
        } catch (Exception ignored) {
            // 任务动作事件是平台事实补充，不能影响Job取消和重试接口。
        }
    }

    /**
     * 返回任务类型策略。
     *
     * @param taskType 任务类型
     * @return 策略配置
     */
    private ObjectNode jobPolicy(String taskType) {
        int baseTimeout = queueSettings().defaultTimeoutSecondsValue();
        ObjectNode result = JobPayloads.objectNode();
        if (HotspotJobTypeEnum.GLOBAL_REFRESH.getValue().equals(JobPayloads.text(taskType))) {
            result.put("timeout_seconds", 900);
            result.put("max_attempts", 1);
            return result;
        }
        switch (JobPayloads.text(taskType)) {
            case "article_generate" -> {
                result.put("timeout_seconds", Math.max(baseTimeout, 180));
                result.put("max_attempts", 2);
            }
            case "article_publish" -> {
                result.put("timeout_seconds", 120);
                result.put("max_attempts", 2);
            }
            case "sticker_publish" -> {
                result.put("timeout_seconds", 120);
                result.put("max_attempts", 2);
            }
            case "cover_generate" -> {
                result.put("timeout_seconds", 180);
                result.put("max_attempts", 2);
            }
            default -> {
                result.put("timeout_seconds", baseTimeout);
                result.put("max_attempts", 2);
            }
        }
        return result;
    }

    /**
     * 本地化任务类型。
     *
     * @param type 任务类型
     * @return 类型文案
     */
    static String localizeTaskType(String type) {
        if (PublishJobTypeEnum.isPublishJob(type)) return "发布计划";
        if (BudgetedGenerationTypeEnum.HOTSPOT_EXPANSION.getValue().equals(type))
            return BudgetedGenerationTypeEnum.HOTSPOT_EXPANSION.getDesc();
        if (OperationImportJobService.TYPE.equals(type)) return "运营报表导入";
        if (JobService.ASSISTANT_JOB.equals(type)) return "本机助手";
        if (BudgetedGenerationTypeEnum.ASSISTANT_CHAT.getValue().equals(type)) return "平台助手";
        if (ContentJobTypeEnum.isGeneration(type)) {
            return ContentJobTypeEnum.IMAGE_GENERATE.getValue().equals(type)
                    ? ContentJobTypeEnum.IMAGE_GENERATE.getDesc() : ContentJobTypeEnum.ARTICLE_GENERATE.getDesc();
        }
        if (BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue().equals(type)) {
            return BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getDesc();
        }
        if (BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue().equals(type)) {
            return BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getDesc();
        }
        if (BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue().equals(type)) {
            return BudgetedGenerationTypeEnum.ARTICLE_EDIT.getDesc();
        }
        if (BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(type)) {
            return BudgetedGenerationTypeEnum.IMAGE_EDIT.getDesc();
        }
        if (ContentJobTypeEnum.isSourceResolution(type)) {
            return ContentJobTypeEnum.SOURCE_RESOLVE.getDesc();
        }
        if (AccountJobTypeEnum.isAccountJob(type)) {
            return AccountJobTypeEnum.CONNECTION.getDesc();
        }
        if (HotspotJobTypeEnum.isHotspotJobType(type)) {
            return HotspotJobTypeEnum.queueLabelOrRaw(type);
        }
        return switch (JobPayloads.text(type)) {
            case "article_generate" -> "生成正文";
            case "article_inline_images" -> "生成正文配图";
            case "article_publish" -> "发送草稿";
            case "sticker_publish" -> "发送公众号贴图草稿";
            case "cover_generate" -> "生成封面";
            case "pipeline.collect_source" -> "整理素材";
            case "pipeline.plan_outline" -> "规划结构";
            case "pipeline.generate_draft" -> "生成初稿";
            case "pipeline.quality_check" -> "质量检查";
            case "pipeline.save_revision" -> "保存版本";
            default -> JobPayloads.valueOrEmpty(type);
        };
    }

    /**
     * 本地化任务状态。
     *
     * @param status 任务状态
     * @return 状态文案
     */
    private String localizeTaskStatus(String status) {
        return switch (JobPayloads.text(status)) {
            case "queued" -> "排队中";
            case "running" -> "执行中";
            case "completed" -> "已完成";
            case "failed" -> "失败";
            case "unknown" -> "结果待核对";
            case "canceled" -> "已取消";
            default -> JobPayloads.valueOrEmpty(status);
        };
    }

    /**
     * 格式化数据库时间。
     *
     * @param value 时间值
     * @return 时间文本
     */
    private String formatDateTime(LocalDateTime value) {
        return value == null ? "" : DATE_TIME_FORMATTER.format(value);
    }

    /**
     * 返回 UTC ISO 时间文本。
     *
     * @return 时间文本
     */
    private String utcNowText() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
    }

    /**
     * 读取 JSON 长整数。
     *
     * @param object JSON 对象
     * @param key    字段名
     * @return 长整数
     */
    private Long jsonLong(JsonNode object, String key) {
        if (object == null) {
            return null;
        }
        return longValue(object.path(key));
    }

    /**
     * 将对象转为长整数。
     *
     * @param value 原始值
     * @return 长整数
     */
    private Long longValue(Object value) {
        try {
            if (value == null || JobPayloads.text(value).isBlank()) {
                return null;
            }
            Long parsed = Long.valueOf(JobPayloads.text(value));
            return parsed <= 0 ? null : parsed;
        } catch (Exception ignored) {
            return null;
        }
    }

    private Long longValue(JsonNode value) {
        try {
            if (value == null || value.isMissingNode() || value.isNull()) {
                return null;
            }
            if (value.isNumber()) {
                long parsed = value.longValue();
                return parsed <= 0 ? null : parsed;
            }
            String text = textValue(value).trim();
            if (text.isBlank()) {
                return null;
            }
            Long parsed = Long.valueOf(text);
            return parsed <= 0 ? null : parsed;
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * 将对象转为整数。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 整数
     */
    private int intValue(Object value, int defaultValue) {
        try {
            return value == null ? defaultValue : Integer.parseInt(JobPayloads.text(value));
        } catch (Exception ignored) {
            return defaultValue;
        }
    }

    private int intValue(JsonNode value, int defaultValue) {
        try {
            if (value == null || value.isMissingNode() || value.isNull()) {
                return defaultValue;
            }
            if (value.isNumber()) {
                return value.intValue();
            }
            return Integer.parseInt(textValue(value).trim());
        } catch (Exception ignored) {
            return defaultValue;
        }
    }

    /**
     * 将对象转为布尔值。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 布尔值
     */
    private boolean booleanValue(Object value, boolean defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        String text = JobPayloads.text(value).toLowerCase();
        if (Set.of("true", "1", "yes", "on").contains(text)) {
            return true;
        }
        if (Set.of("false", "0", "no", "off").contains(text)) {
            return false;
        }
        return defaultValue;
    }

    private boolean booleanValue(JsonNode value, boolean defaultValue) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            return defaultValue;
        }
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        String text = textValue(value).toLowerCase();
        if (Set.of("true", "1", "yes", "on").contains(text)) {
            return true;
        }
        if (Set.of("false", "0", "no", "off").contains(text)) {
            return false;
        }
        return defaultValue;
    }

    /**
     * 限制整数范围。
     *
     * @param value 原始值
     * @param min   最小值
     * @param max   最大值
     * @return 范围内的值
     */
    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }

    /**
     * 批量将指定状态任务重新入队。
     *
     * @param statuses 状态集合
     * @param limit    最大处理数量
     * @return 处理数量
     */
    private int bulkRequeueTasks(List<String> statuses, int limit) {
        if (statuses == null || statuses.isEmpty()) {
            return 0;
        }
        List<TbJob> tasks = jobMapper.selectList(new LambdaQueryWrapper<TbJob>()
                .in(TbJob::getStatus, statuses)
                .notLikeRight(TbJob::getType, "pipeline.")
                .notIn(TbJob::getType, JobService.ASSISTANT_JOB, BudgetedGenerationTypeEnum.ASSISTANT_CHAT.getValue())
                .ne(TbJob::getType, AccountJobTypeEnum.CONNECTION.getValue())
                .ne(TbJob::getType, ContentJobTypeEnum.SOURCE_RESOLVE.getValue())
                .ne(TbJob::getType, ContentJobTypeEnum.ARTICLE_GENERATE.getValue())
                .ne(TbJob::getType, ContentJobTypeEnum.IMAGE_GENERATE.getValue())
                .ne(TbJob::getType, BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue())
                .ne(TbJob::getType, BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue())
                .ne(TbJob::getType, BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue())
                .ne(TbJob::getType, BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue())
                .ne(TbJob::getType, BudgetedGenerationTypeEnum.SUBSCRIPTION_EXPANSION.getValue())
                .ne(TbJob::getType, BudgetedGenerationTypeEnum.HOTSPOT_EXPANSION.getValue())
                .ne(TbJob::getType, LegacyPublishJobTypeEnum.ARTICLE.getValue())
                .ne(TbJob::getType, LegacyPublishJobTypeEnum.STICKER.getValue())
                .ne(TbJob::getType, PublishJobTypeEnum.PLAN_TARGET_DELIVER.getValue())
                .orderByAsc(TbJob::getUpdateTime)
                .orderByAsc(TbJob::getId)
                .last("limit " + Math.max(1, limit)));
        for (TbJob task : tasks) {
            requeueJob(task.getId(), "管理员已将任务重新入队");
        }
        return tasks.size();
    }

    /**
     * 扫描并重新入队租约已经过期的执行中任务。
     */
    private void requeueStaleTasks() {
        String now = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
        List<TbJob> staleTasks = jobMapper.selectList(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getStatus, "running")
                .notLikeRight(TbJob::getType, "pipeline.")
                .notIn(TbJob::getType, JobService.ASSISTANT_JOB, BudgetedGenerationTypeEnum.ASSISTANT_CHAT.getValue())
                .and(query -> query.lt(TbJob::getLeaseExpireTime, now)
                        .or(fallback -> fallback.isNull(TbJob::getLeaseExpireTime)
                                .and(fallbackLease -> fallbackLease.isNull(TbJob::getLeaseExpiresAt)
                                        .or()
                                        .lt(TbJob::getLeaseExpiresAt, now))))
                .orderByAsc(TbJob::getUpdateTime)
                .orderByAsc(TbJob::getId)
                .last("limit " + STALE_RECOVERY_BATCH_LIMIT));
        for (TbJob task : staleTasks) {
            if (OperationImportJobService.TYPE.equals(task.getType())) {
                jobApplicationService.recoverOperationImport(task.getWorkspaceId(), task.getId());
                continue;
            }
            if (BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue().equals(task.getType())) {
                replicaAnalysisService.recoverJob(task.getWorkspaceId(), task.getId());
                continue;
            }
            if (BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue().equals(task.getType())) {
                workbenchReviews.getObject().recoverJob(task.getWorkspaceId(), task.getId());
                continue;
            }
            if (BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue().equals(task.getType())) {
                contentEditService.recoverJob(task.getWorkspaceId(), task.getId());
                continue;
            }
            if (BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(task.getType())) {
                contentImageEditService.recoverJob(task.getWorkspaceId(), task.getId());
                continue;
            }
            if (BudgetedGenerationTypeEnum.isInspirationExpansionJob(task.getType())) {
                subscriptionExpansionService.recoverJob(task.getWorkspaceId(), task.getId());
                continue;
            }
            if (PublishJobTypeEnum.isPublishJob(task.getType())) {
                try {
                    jobApplicationService.recoverPublishJob(task.getWorkspaceId(), task.getId());
                } catch (Exception exception) {
                    log.warn("发布任务恢复未提交，jobId={}，保留占用等待后续核对", task.getId());
                }
                continue;
            }
            if (ContentJobTypeEnum.isGeneration(task.getType())) {
                creativeGenerationService.recover(task.getWorkspaceId(), task.getId());
                continue;
            }
            if (ContentJobTypeEnum.isSourceResolution(task.getType())) {
                jobApplicationService.recoverSourceResolutionJob(task.getWorkspaceId(), task.getId());
                continue;
            }
            if (AccountJobTypeEnum.isAccountJob(task.getType())) {
                jobApplicationService.recoverConfirmedJob(task.getWorkspaceId(), task.getId());
                continue;
            }
            TbJob recovered = recoverStaleTask(task, now);
            if (recovered != null) {
                jobQueueDispatchService.enqueue(recovered);
            }
        }
        cancelQueuedTasks(now);
    }

    /**
     * 收敛已经被标记取消但仍停留在排队状态的任务。
     *
     * @param now 当前 UTC 时间
     */
    private void cancelQueuedTasks(String now) {
        List<TbJob> tasks = jobMapper.selectList(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getStatus, "queued")
                .eq(TbJob::getCancelRequested, true)
                .notLikeRight(TbJob::getType, "pipeline.")
                .notIn(TbJob::getType, JobService.ASSISTANT_JOB, BudgetedGenerationTypeEnum.ASSISTANT_CHAT.getValue())
                .orderByAsc(TbJob::getUpdateTime)
                .orderByAsc(TbJob::getId)
                .last("limit " + CANCELED_QUEUE_BATCH_LIMIT));
        for (TbJob task : tasks) {
            if (LegacyPublishJobTypeEnum.contains(task.getType()) && legacyPublishHasExecutionEvidence(task)) {
                markLegacyPublishUnknown(task, "queued", now);
                continue;
            }
            if (OperationImportJobService.TYPE.equals(task.getType())) {
                jobApplicationService.recoverOperationImport(task.getWorkspaceId(), task.getId());
                continue;
            }
            if (BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue().equals(task.getType())) {
                replicaAnalysisService.recoverJob(task.getWorkspaceId(), task.getId());
                continue;
            }
            if (BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue().equals(task.getType())) {
                workbenchReviews.getObject().recoverJob(task.getWorkspaceId(), task.getId());
                continue;
            }
            if (BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue().equals(task.getType())) {
                contentEditService.recoverJob(task.getWorkspaceId(), task.getId());
                continue;
            }
            if (BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(task.getType())) {
                contentImageEditService.recoverJob(task.getWorkspaceId(), task.getId());
                continue;
            }
            if (BudgetedGenerationTypeEnum.isInspirationExpansionJob(task.getType())) {
                subscriptionExpansionService.recoverJob(task.getWorkspaceId(), task.getId());
                continue;
            }
            if (PublishJobTypeEnum.isPublishJob(task.getType())) {
                try {
                    jobApplicationService.recoverPublishJob(task.getWorkspaceId(), task.getId());
                } catch (Exception exception) {
                    log.warn("发布任务取消收尾未提交，jobId={}，保留原事实", task.getId());
                }
                continue;
            }
            if (ContentJobTypeEnum.isSourceResolution(task.getType())) {
                jobApplicationService.recoverSourceResolutionJob(task.getWorkspaceId(), task.getId());
                continue;
            }
            if (ContentJobTypeEnum.isGeneration(task.getType())) {
                creativeGenerationService.recover(task.getWorkspaceId(), task.getId());
                continue;
            }
            if (AccountJobTypeEnum.isAccountJob(task.getType())) {
                jobApplicationService.recoverConfirmedJob(task.getWorkspaceId(), task.getId());
                continue;
            }
            task.setStatus("canceled");
            task.setFinishedAt(now);
            task.setWorkerId(null);
            task.setExecutionToken(null);
            task.setLeaseExpiresAt(null);
            task.setLeaseOwner(null);
            task.setLeaseExpireTime(null);
            task.setLastHeartbeatTime(null);
            task.setMessage("任务已取消");
            task.setUpdateTime(LocalDateTime.now());
            jobMapper.updateById(task);
        }
    }

    /**
     * 按取消、重试次数和租约状态收敛单个过期任务。
     *
     * @param task 过期任务
     * @param now  当前 UTC 时间
     */
    private TbJob recoverStaleTask(TbJob task, String now) {
        // 任何发布任务只能经发布 Owner 恢复，不能由通用重试解释外部效果。
        if (task != null && PublishJobTypeEnum.isPublishJob(task.getType())) return null;
        if (task == null || task.getId() == null) {
            return null;
        }
        if (LegacyPublishJobTypeEnum.contains(task.getType())) {
            markLegacyPublishUnknown(task, "running", now);
            return null;
        }
        int attempts = task.getAttempts() == null ? 0 : task.getAttempts();
        int maxAttempts = task.getMaxAttempts() == null ? 1 : Math.max(1, task.getMaxAttempts());
        boolean requeued = false;
        if (Boolean.TRUE.equals(task.getCancelRequested())) {
            task.setStatus("canceled");
            task.setFinishedAt(now);
            task.setMessage("任务已取消（恢复时收敛）");
        } else if (attempts >= maxAttempts) {
            task.setStatus("failed");
            task.setFinishedAt(now);
            task.setMessage("任务超过最大重试次数");
        } else {
            task.setStatus("queued");
            task.setMessage("任务已从异常中恢复，等待重新执行");
            requeued = true;
        }
        String claimedExecutionToken = JobPayloads.text(task.getExecutionToken());
        LambdaUpdateWrapper<TbJob> update = new LambdaUpdateWrapper<TbJob>()
                .eq(TbJob::getId, task.getId())
                .eq(TbJob::getStatus, "running")
                .set(TbJob::getStatus, task.getStatus())
                .set(TbJob::getFinishedAt, task.getFinishedAt())
                .set(TbJob::getMessage, task.getMessage())
                .set(TbJob::getWorkerId, null)
                .set(TbJob::getExecutionToken, null)
                .set(TbJob::getLeaseExpiresAt, null)
                .set(TbJob::getLeaseOwner, null)
                .set(TbJob::getLeaseExpireTime, null)
                .set(TbJob::getLastHeartbeatTime, null)
                .set(TbJob::getUpdateTime, LocalDateTime.now());
        if (claimedExecutionToken.isBlank()) {
            update.isNull(TbJob::getExecutionToken);
        } else {
            update.eq(TbJob::getExecutionToken, claimedExecutionToken);
        }
        boolean updated = jobMapper.update(null, update) == 1;
        return requeued && updated ? jobMapper.selectById(task.getId()) : null;
    }

    private void markLegacyPublishUnknown(TbJob task, String expectedStatus, String now) {
        LambdaUpdateWrapper<TbJob> unknown = new LambdaUpdateWrapper<TbJob>()
                .eq(TbJob::getId, task.getId())
                .eq(TbJob::getWorkspaceId, task.getWorkspaceId())
                .eq(TbJob::getType, task.getType())
                .eq(TbJob::getStatus, expectedStatus)
                .set(TbJob::getStatus, "unknown")
                .set(TbJob::getFinishedAt, now)
                .set(TbJob::getMessage, "历史微信草稿任务执行状态不明，平台结果待核对，禁止自动重试")
                .set(TbJob::getWorkerId, null)
                .set(TbJob::getExecutionToken, null)
                .set(TbJob::getLeaseExpiresAt, null)
                .set(TbJob::getLeaseOwner, null)
                .set(TbJob::getLeaseExpireTime, null)
                .set(TbJob::getLastHeartbeatTime, null)
                .set(TbJob::getUpdateTime, LocalDateTime.now());
        if (task.getAttempts() == null) {
            unknown.isNull(TbJob::getAttempts);
        } else {
            unknown.eq(TbJob::getAttempts, task.getAttempts());
        }
        if (task.getVersion() != null) {
            unknown.eq(TbJob::getVersion, task.getVersion())
                    .set(TbJob::getVersion, task.getVersion() + 1);
        }
        String token = JobPayloads.text(task.getExecutionToken());
        if (token.isBlank()) {
            unknown.isNull(TbJob::getExecutionToken);
        } else {
            unknown.eq(TbJob::getExecutionToken, token);
        }
        if (task.getLeaseExpireTime() == null) {
            unknown.isNull(TbJob::getLeaseExpireTime);
        } else {
            unknown.eq(TbJob::getLeaseExpireTime, task.getLeaseExpireTime());
        }
        if (task.getLeaseExpiresAt() == null) {
            unknown.isNull(TbJob::getLeaseExpiresAt);
        } else {
            unknown.eq(TbJob::getLeaseExpiresAt, task.getLeaseExpiresAt());
        }
        jobMapper.update(null, unknown);
    }

    private boolean legacyPublishHasExecutionEvidence(TbJob task) {
        String output = JobPayloads.text(task.getOutputJson());
        return (task.getAttempts() != null && task.getAttempts() > 0)
                || !JobPayloads.text(task.getStartedAt()).isBlank()
                || !JobPayloads.text(task.getExecutionToken()).isBlank()
                || !JobPayloads.text(task.getWorkerId()).isBlank()
                || !JobPayloads.text(task.getLeaseExpireTime()).isBlank()
                || !JobPayloads.text(task.getLeaseExpiresAt()).isBlank()
                || (!output.isBlank() && !"{}".equals(output));
    }

    /**
     * 将单个任务重新入队。
     *
     * @param taskId  任务 ID
     * @param message 任务消息
     * @return 是否成功更新
     */
    private boolean requeueJob(Long taskId, String message) {
        TbJob task = taskId == null ? null : jobMapper.selectById(taskId);
        if (task == null || JobPayloads.text(task.getType()).startsWith("pipeline.")
                || PublishJobTypeEnum.isPublishJob(task.getType())
                || ContentJobTypeEnum.isContentJob(task.getType())
                || BudgetedGenerationTypeEnum.isJob(task.getType())
                || LegacyPublishJobTypeEnum.contains(task.getType())
                || AccountJobTypeEnum.isAccountJob(task.getType())) {
            return false;
        }
        task.setStatus("queued");
        task.setCancelRequested(false);
        task.setCancelRequestedAt(null);
        task.setFinishedAt(null);
        task.setWorkerId(null);
        task.setExecutionToken(null);
        task.setLeaseExpiresAt(null);
        task.setLeaseOwner(null);
        task.setLeaseExpireTime(null);
        task.setLastHeartbeatTime(null);
        task.setMessage(message);
        task.setUpdateTime(LocalDateTime.now());
        boolean updated = jobMapper.updateById(task) == 1;
        if (updated) {
            jobQueueDispatchService.enqueue(jobMapper.selectById(task.getId()));
        }
        return updated;
    }

    private OperationResult failure(Code code) {
        return new OperationResult(code == null ? Code.STATUS_ERROR : code, OBJECT_MAPPER.createObjectNode());
    }

    /**
     * 动作接口响应结果。
     *
     * @param code       业务错误码
     * @param payload    lowerCamel 业务响应数据
     */
    record OperationResult(Code code, JsonNode payload, String message) {
        OperationResult {
            code = code == null ? Code.STATUS_ERROR : code;
            payload = payload == null ? OBJECT_MAPPER.createObjectNode() : payload;
            message = JobPayloads.valueOrEmpty(message);
        }

        OperationResult(Code code, JsonNode payload) {
            this(code, payload, "");
        }
    }

    /**
     * typed 任务动作接口响应结果。
     *
     * @param data       成功响应数据
     * @param code       业务错误码
     */
    public record JobResult<T>(T data, Code code) {

        public JobResult {
            code = code == null ? Code.STATUS_ERROR : code;
        }

        /**
         * 判断业务动作是否成功。
         *
         * @return 成功时返回 true
         */
        public boolean success() {
            return Code.SUCCESS.equals(code);
        }
    }

    /**
     * 任务归属校验结果。
     *
     * @param task       任务实体
     * @param code       业务错误码
     */
    private record JobResolveResult(TbJob task, Code code) {
    }
}
