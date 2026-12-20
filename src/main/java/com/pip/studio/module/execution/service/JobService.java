package com.pip.studio.module.execution.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.pip.studio.module.execution.model.dto.JobDetail;
import com.pip.studio.module.execution.model.dto.JobEventSummary;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.dto.PublishTargetJobSummaryDTO;
import com.pip.studio.module.execution.model.dto.JobTaskRowDTO;
import com.pip.studio.module.execution.model.dto.JobTaskRowJobDTO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedJobIntentDTO;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.enums.AccountCommandTypeEnum;
import com.pip.studio.common.enums.AccountJobTypeEnum;
import com.pip.studio.common.enums.ContentJobTypeEnum;
import com.pip.studio.common.enums.PublishCommandTypeEnum;
import com.pip.studio.common.enums.PublishJobTypeEnum;
import com.pip.studio.common.enums.PublishRecoveryDispositionEnum;
import com.pip.studio.module.publish.service.PublishRecoveryService;
import com.pip.studio.module.publish.service.PublishPlanStatusService;
import com.pip.studio.module.execution.model.dto.SourceResolutionJobIntentDTO;
import com.pip.studio.common.enums.ContentCommandTypeEnum;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.LegacyPublishJobTypeEnum;
import com.pip.studio.common.enums.JobCompletionStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.form.JobArtifactAddForm;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.model.form.JobEventAppendForm;
import com.pip.studio.module.execution.model.vo.JobArtifactVO;
import com.pip.studio.module.execution.model.vo.JobDetailVO;
import com.pip.studio.module.execution.model.vo.JobEventVO;
import com.pip.studio.module.execution.model.vo.JobVO;
import com.pip.studio.module.execution.entity.TbJobArtifact;
import com.pip.studio.module.execution.mapper.TbJobArtifactMapper;
import com.pip.studio.module.execution.entity.TbJobEvent;
import com.pip.studio.module.execution.mapper.TbJobEventMapper;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.execution.service.JobQueueDispatchService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Job 执行底座用例服务，现阶段以 tb_job 作为 Job 主表。
 */
@Service
@RequiredArgsConstructor
public class JobService {
    /** 发布结果单次只查询一个计划，计划最多 50 个目标。 */
    private static final int MAX_PUBLISH_RESULT_JOBS = 50;

    /**
     * 按发布 Owner 传入的精确任务键批量返回任务状态，不创建或恢复任务。
     *
     * @param context 当前空间读取上下文，仍需发送记录、账号及任务读取权限
     * @param jobKeys 已由发布 Owner 从目标及冻结版本构造的有限任务键
     * @return 最小任务摘要；不存在的任务不会被猜测为失败或成功
     */
    @Transactional(readOnly = true)
    public List<PublishTargetJobSummaryDTO> publishTargetResults(WorkspaceRequestContext context, List<String> jobKeys) {
        requireWorkspaceMember(context);
        workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_READ);
        workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.ACCOUNT_READ);
        workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.EXECUTION_READ);
        if (jobKeys == null || jobKeys.size() > MAX_PUBLISH_RESULT_JOBS
                || jobKeys.stream().anyMatch(key -> key == null || key.isBlank())) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (jobKeys.isEmpty()) return List.of();
        var rows = jobMapper.selectList(new LambdaQueryWrapper<TbJob>()
                .select(TbJob::getId, TbJob::getAccountId, TbJob::getCommandId, TbJob::getJobKey, TbJob::getStatus)
                .eq(TbJob::getWorkspaceId, context.getWorkspaceId())
                .eq(TbJob::getType, PublishJobTypeEnum.PLAN_TARGET_DELIVER.getValue())
                .eq(TbJob::getDeleted, 0).in(TbJob::getJobKey, jobKeys)
                .orderByAsc(TbJob::getId).last("LIMIT " + (MAX_PUBLISH_RESULT_JOBS + 1)));
        if (rows.size() > MAX_PUBLISH_RESULT_JOBS) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return rows.stream().map(row -> new PublishTargetJobSummaryDTO(row.getId(), row.getAccountId(),
                row.getCommandId(), row.getJobKey(), row.getStatus())).toList();
    }

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final String ADMIN_BATCH_RESULT_ITEM_ARTIFACT_TYPE = "inspiration_admin_batch_result_item";
    /**
     * 任务时间展示格式。
     */
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /**
     * 等待执行的 Job 状态。
     */
    private static final String STATUS_QUEUED = "queued";
    /**
     * 执行中的 Job 状态。
     */
    private static final String STATUS_RUNNING = "running";
    /**
     * 文章生成 Job 类型。
     */
    private static final String TASK_TYPE_ARTICLE_GENERATE = "article_generate";
    /** 旧图文原 Command 的稳定任务键，避免同一请求再次创建模型任务。 */
    private static final String LEGACY_ARTICLE_JOB_KEY_PREFIX = "legacy-article-generate:";
    /**
     * 工作台可展示的 Job 类型集合。
     */
    private static final List<String> DASHBOARD_VISIBLE_TASK_TYPES = Stream.concat(
            Stream.of(TASK_TYPE_ARTICLE_GENERATE, AccountJobTypeEnum.CONNECTION.getValue(),
                    ContentJobTypeEnum.SOURCE_RESOLVE.getValue(), ContentJobTypeEnum.ARTICLE_GENERATE.getValue(),
                    ContentJobTypeEnum.IMAGE_GENERATE.getValue(),
                    BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue(),
                    BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue(),
                    BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue(),
                    BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue()),
            HotspotJobTypeEnum.userVisibleValues().stream()
    ).toList();
    /**
     * 允许写入 Job 产物的受控存储类型。
     */
    private static final Set<String> ALLOWED_ARTIFACT_STORAGE_KINDS = Set.of(
            "inline",
            "database",
            "object_storage",
            "material",
            "execution"
    );
    /**
     * 受控产物存储 Key 允许字符，避免写入本地路径或 URL。
     */
    private static final Pattern ARTIFACT_STORAGE_KEY_PATTERN = Pattern.compile("[A-Za-z0-9._:/@=-]{1,1024}");
    /** 受控任务单次租约上限，单位秒。 */
    private static final int MAX_CONFIRMED_JOB_TIMEOUT_SECONDS = 86_400;
    /** 受控任务崩溃恢复领取次数的硬上限。 */
    private static final int MAX_CONFIRMED_JOB_ATTEMPTS = 10;
    /** 已确认动作与其唯一任务的稳定键前缀。 */
    private static final String CONFIRMED_JOB_KEY_PREFIX = "confirmed:";
    /** 通用执行事件阶段，不携带任何账号或供应商语义。 */
    private static final String EXECUTION_STAGE = "execution";
    /** 来源读取只使用既有后台队列，单次领取最长十五分钟。 */
    public static final int SOURCE_JOB_TIMEOUT_SECONDS = 900;
    /** 本机文字助手由指定设备独占领取，禁止普通队列和通用 HTTP 创建。 */
    public static final String ASSISTANT_JOB = "assistant_text";
    /** 助手任务由原会话受理及回收，不参与通用队列和自动重派。 */
    public static boolean isAssistantJob(String type) {
        return ASSISTANT_JOB.equals(type) || BudgetedGenerationTypeEnum.ASSISTANT_CHAT.getValue().equals(type);
    }
    /** 本机任务的唯一键前缀。 */
    public static final String ASSISTANT_PREFIX = "pip-assistant:";
    /** 只读来源任务最多领取两次；失败后由用户显式重新提交。 */
    private static final int SOURCE_JOB_MAX_ATTEMPTS = 2;
    /** 来源任务幂等命名空间，普通 HTTP 不可伪造此命名空间。 */
    private static final String SOURCE_JOB_KEY_PREFIX = "content-source:";
    /** 单空间同时排队/执行的来源任务上限，避免批量链接占满共享队列。 */
    private static final int MAX_ACTIVE_SOURCE_JOBS = 2;

    private final TbJobMapper jobMapper;
    private final TbJobEventMapper jobEventMapper;
    private final TbJobArtifactMapper jobArtifactMapper;
    private final WorkspaceService workspaceApplicationService;
    private final CommandService commandApplicationService;
    private final JobQueueDispatchService jobQueueDispatchService;
    private final PublishRecoveryService publishRecoveryService;
    private final PublishPlanStatusService publishPlanStatusService;
    private final JobHandoffArtifactQueryService handoffArtifacts;

    /**
     * 旧微信 Worker 只在原认领仍有效时收敛 Job；租约恢复已标未知时仅补充晚到线索。
     *
     * @param claimed 原认领快照
     * @param status 执行结果
     * @param output 原执行回执
     * @param message 执行消息
     * @return 实际保存的任务；已由其他执行收敛则返回 null
     */
    public TbJob finishLegacyPublishJob(TbJob claimed, String status, JsonNode output, String message) {
        if (claimed == null || claimed.getId() == null || claimed.getWorkspaceId() == null
                || !LegacyPublishJobTypeEnum.contains(claimed.getType())
                || status == null || !Set.of("completed", "failed", "canceled", "unknown").contains(status)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        TbJob current = jobMapper.selectById(claimed.getId());
        if (current == null || !Objects.equals(current.getWorkspaceId(), claimed.getWorkspaceId())
                || !Objects.equals(current.getType(), claimed.getType())
                || !Objects.equals(current.getAttempts(), claimed.getAttempts())) {
            return null;
        }
        boolean late = "unknown".equals(current.getStatus());
        if (!late && !"running".equals(current.getStatus())) {
            return null;
        }
        ObjectNode savedOutput = late ? JobPayloads.parseObject(current.getOutputJson()) : JobPayloads.objectNode();
        if (output != null && output.isObject() && !late) {
            savedOutput.setAll((ObjectNode) output);
        } else if (output != null && output.isObject()) {
            output.fields().forEachRemaining(field -> {
                if (!savedOutput.hasNonNull(field.getKey())) {
                    savedOutput.set(field.getKey(), field.getValue());
                }
            });
        }
        // 旧任务的 published 字段是历史实现遗留值，不能继续暴露为公开发布事实。
        // 对晚到回执和正常收尾都统一移除；历史任务仍可通过 legacy reconciliation 读取原始线索。
        savedOutput.remove("published");
        if (late || "unknown".equals(status)) {
            savedOutput.put("externalEffectUnknown", true);
        }
        String savedStatus = late ? "unknown" : status;
        String savedMessage = late
                ? "历史微信草稿任务租约过期后收到执行线索，请核对原包与远端草稿，禁止自动重试"
                : message;
        LambdaUpdateWrapper<TbJob> update = new LambdaUpdateWrapper<TbJob>()
                .eq(TbJob::getId, claimed.getId())
                .eq(TbJob::getWorkspaceId, claimed.getWorkspaceId())
                .eq(TbJob::getType, claimed.getType())
                .eq(TbJob::getStatus, current.getStatus())
                .set(TbJob::getStatus, savedStatus)
                .set(TbJob::getOutputJson, JobPayloads.toJsonString(savedOutput))
                .set(TbJob::getMessage, savedMessage)
                .set(TbJob::getFinishedAt, late ? current.getFinishedAt() : Instant.now().truncatedTo(ChronoUnit.SECONDS).toString())
                .set(TbJob::getWorkerId, null)
                .set(TbJob::getExecutionToken, null)
                .set(TbJob::getLeaseExpiresAt, null)
                .set(TbJob::getLeaseOwner, null)
                .set(TbJob::getLeaseExpireTime, null)
                .set(TbJob::getLastHeartbeatTime, null)
                .set(TbJob::getUpdateTime, LocalDateTime.now());
        if (claimed.getAttempts() == null) {
            update.isNull(TbJob::getAttempts);
        } else {
            update.eq(TbJob::getAttempts, claimed.getAttempts());
        }
        if (current.getVersion() != null) {
            update.eq(TbJob::getVersion, current.getVersion())
                    .set(TbJob::getVersion, current.getVersion() + 1);
        }
        if (late) {
            if (current.getOutputJson() == null) {
                update.isNull(TbJob::getOutputJson);
            } else {
                update.eq(TbJob::getOutputJson, current.getOutputJson());
            }
        } else {
            String token = JobPayloads.text(claimed.getExecutionToken());
            if (token.isBlank()) {
                update.isNull(TbJob::getExecutionToken);
            } else {
                update.eq(TbJob::getExecutionToken, token);
            }
        }
        if (jobMapper.update(null, update) != 1) {
            return null;
        }
        current.setStatus(savedStatus);
        current.setOutputJson(JobPayloads.toJsonString(savedOutput));
        current.setMessage(savedMessage);
        if (current.getVersion() != null) {
            current.setVersion(current.getVersion() + 1);
        }
        if (!late) {
            current.setFinishedAt(Instant.now().truncatedTo(ChronoUnit.SECONDS).toString());
        }
        return current;
    }

    /**
     * 创建一次只读来源解析 Job；由内容 Owner 在同一短事务内校验原 Brief。
     *
     * @param context 明确空间与当前操作者，不使用激活账号
     * @param intent 仅含原草稿版本和读取语义摘要
     * @return 原或新 Job，不创建 Command、扣费、模型或平台动作
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public JobRefDTO createSourceResolutionJobRef(WorkspaceRequestContext context, SourceResolutionJobIntentDTO intent) {
        requireWorkspaceMember(context);
        workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_WRITE);
        if (intent == null || intent.briefId() == null || intent.briefId() <= 0
                || intent.briefVersion() == null || intent.briefVersion() < 0
                || intent.sourceInputHash() == null || !intent.sourceInputHash().matches("[a-f0-9]{64}")
                || intent.readerVersion() == null || !intent.readerVersion().matches("[a-zA-Z0-9_.-]{1,64}")) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        String key = sourceJobKey(context, intent.requestId());
        lockJobCreation("source-resolution", context.getWorkspaceId().toString());
        String json = OBJECT_MAPPER.valueToTree(intent).toString();
        var existing = findByJobKey(context.getWorkspaceId(), key);
        if (existing != null) {
            if (!Objects.equals(existing.getUserId(), context.getOperatorUserId())
                    || !ContentJobTypeEnum.isSourceResolution(existing.getType())
                    || !Objects.equals(JobPayloads.parseJsonNode(existing.getInputJson()), JobPayloads.parseJsonNode(json))) {
                throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
            }
            return ExecutionRefs.toJobRef(existing);
        }
        Long activeCount = jobMapper.selectCount(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getWorkspaceId, context.getWorkspaceId()).eq(TbJob::getType, ContentJobTypeEnum.SOURCE_RESOLVE.getValue())
                .in(TbJob::getStatus, STATUS_QUEUED, STATUS_RUNNING));
        if (activeCount != null && activeCount >= MAX_ACTIVE_SOURCE_JOBS) {
            throw new BusinessException(Code.CREATIVE_SOURCE_BUSY);
        }
        var form = new JobCreateForm();
        form.setWorkspaceId(context.getWorkspaceId());
        form.setJobType(ContentJobTypeEnum.SOURCE_RESOLVE.getValue());
        form.setJobKey(key);
        form.setInputJson(json);
        form.setTimeoutSeconds(SOURCE_JOB_TIMEOUT_SECONDS);
        form.setMaxAttempts(SOURCE_JOB_MAX_ATTEMPTS);
        form.setMessage("等待读取创作资料");
        return createJobRef(context, form);
    }

    /**
     * 只读查找当前操作者的来源提交，用于幂等重放，不重新排队。
     *
     * @param context 当前空间与操作者，要求 content.write
     * @param requestId 初次提交键
     * @return 原 Job 或空
     */
    public JobRefDTO findSourceResolutionJobRef(WorkspaceRequestContext context, String requestId) {
        requireWorkspaceMember(context);
        workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_WRITE);
        return ExecutionRefs.toJobRef(findByJobKey(context.getWorkspaceId(), sourceJobKey(context, requestId)));
    }

    /** 原操作者按永久键只读核对来源任务；不允许创建或重排任务。 */
    public JobRefDTO findSourceResolutionJobRefForRead(WorkspaceRequestContext context, String requestId) {
        requireWorkspaceMember(context);
        workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_READ);
        return ExecutionRefs.toJobRef(findByJobKey(context.getWorkspaceId(), sourceJobKey(context, requestId)));
    }

    private String sourceJobKey(WorkspaceRequestContext context, String requestId) {
        if (requestId == null || !requestId.matches("[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}")) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        return SOURCE_JOB_KEY_PREFIX + context.getOperatorUserId() + ":" + requestId;
    }

    /**
     * 取消本人来源任务；运行中仅请求取消，不能覆盖已提交快照。
     *
     * @param context 仍有 content.write 的原操作者
     * @param jobId 来源任务 ID
     * @return 当前 Job；无模型费用或平台副作用需要撤销
     */
    @Transactional(rollbackFor = Exception.class)
    public JobRefDTO cancelSourceResolutionJob(WorkspaceRequestContext context, Long jobId) {
        requireWorkspaceMember(context);
        workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_WRITE);
        var job = jobMapper.lockExecutionJob(context.getWorkspaceId(), jobId);
        if (job == null || !ContentJobTypeEnum.isSourceResolution(job.getType())
                || !Objects.equals(job.getUserId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.TASK_NOT_FOUND);
        }
        if (!STATUS_QUEUED.equals(job.getStatus()) && !STATUS_RUNNING.equals(job.getStatus())) {
            return ExecutionRefs.toJobRef(job);
        }
        job.setCancelRequested(true);
        job.setCancelRequestedAt(utcNowText());
        if (STATUS_QUEUED.equals(job.getStatus())) {
            finishUnleasedJob(job, Code.JOB_CANCELED);
        } else {
            job.setMessage("已请求取消资料读取");
            requireJobUpdate(job);
        }
        return ExecutionRefs.toJobRef(jobMapper.selectById(jobId));
    }

    /**
     * 持锁回收来源任务，复用既有租约和队列，不让旧扫描覆盖新心跳。
     *
     * @param workspaceId 原空间
     * @param jobId 扫描获得的任务 ID
     * @return 发生恢复时为 true；不读取资料或写快照
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean recoverSourceResolutionJob(Long workspaceId, Long jobId) {
        var job = jobMapper.lockExecutionJob(workspaceId, jobId);
        if (job == null || !ContentJobTypeEnum.isSourceResolution(job.getType())) {
            return false;
        }
        boolean queuedCancel = STATUS_QUEUED.equals(job.getStatus()) && Boolean.TRUE.equals(job.getCancelRequested());
        if (!queuedCancel && (!STATUS_RUNNING.equals(job.getStatus()) || leaseStillValid(job))) {
            return false;
        }
        if (Boolean.TRUE.equals(job.getCancelRequested())) {
            finishUnleasedJob(job, Code.JOB_CANCELED);
        } else if (job.getAttempts() == null || job.getAttempts() >= SOURCE_JOB_MAX_ATTEMPTS) {
            finishUnleasedJob(job, Code.CREATIVE_SOURCE_RESOLUTION_FAILED);
        } else {
            clearExecutionLease(job);
            job.setStatus(STATUS_QUEUED);
            job.setMessage("资料读取已恢复，等待执行");
            requireJobUpdate(job);
            enqueueAfterCommit(job);
        }
        return true;
    }

    /** 只有设备分发服务可收口指定助手任务。执行凭据始终留在服务端。 */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public JobExecutionLeaseDTO deviceLease(WorkspaceRequestContext ctx, Long jobId, String worker) {
        var job = deviceJob(ctx, jobId);
        if (!worker.equals(job.getWorkerId())) throw new BusinessException(Code.JOB_LEASE_LOST);
        var lease = new JobExecutionLeaseDTO(jobId, ctx.getWorkspaceId(), job.getCommandId(), ctx.getOperatorUserId(),
                job.getAccountId(), ASSISTANT_JOB, worker, job.getExecutionToken(), job.getTraceId());
        requireExecutionLease(lease, true);
        return lease;
    }

    private TbJob deviceJob(WorkspaceRequestContext ctx, Long jobId) {
        var job = jobMapper.lockExecutionJob(ctx.getWorkspaceId(), jobId);
        if (job == null || !ASSISTANT_JOB.equals(job.getType()) || !Objects.equals(ctx.getOperatorUserId(), job.getUserId())
                || !List.of(STATUS_RUNNING, STATUS_QUEUED).contains(job.getStatus())) {
            throw new BusinessException(Code.JOB_LEASE_LOST);
        }
        return job;
    }

    /** 运行中取消暂不记为成功停止，等设备确认。 */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void requestDeviceStop(WorkspaceRequestContext ctx, Long jobId) {
        var job = deviceJob(ctx, jobId);
        job.setCancelRequested(true);
        job.setCancelRequestedAt(utcNowText());
        job.setMessage("已请求停止，等待电脑确认");
        requireJobUpdate(job);
        appendJobEvent(job, "job.cancel_requested", EXECUTION_STAGE, job.getMessage(),
                OBJECT_MAPPER.createObjectNode(), "user", STATUS_RUNNING);
    }

    /** 有回执的任务校验原租约，断线或未领取仅按失败、取消或待核对收口。 */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void settleDeviceJob(WorkspaceRequestContext ctx, Long jobId, JobExecutionLeaseDTO lease,
                                String status, ObjectNode output, String message) {
        var job = deviceJob(ctx, jobId);
        if (lease != null) {
            if (!Objects.equals(lease.jobId(), jobId)) throw new BusinessException(Code.JOB_LEASE_LOST);
            var terminal = JobCompletionStatusEnum.valueOf(status.toUpperCase(java.util.Locale.ROOT));
            var completed = finishLeasedJob(lease, terminal, output, message);
            if (!status.equals(completed.status())) throw new BusinessException(Code.JOB_LEASE_LOST);
            if ("completed".equals(status)) {
                addJobArtifactRef(completed, "assistant_turn", "助手回复", output, OBJECT_MAPPER.createObjectNode(), "active");
            }
        } else {
            if (!List.of("canceled", "failed", "unknown").contains(status)) throw new BusinessException(Code.JOB_LEASE_LOST);
            job.setStatus(status);
            job.setMessage(message);
            job.setOutputJson(output.toString());
            job.setFinishedAt(utcNowText());
            clearExecutionLease(job);
            requireJobUpdate(job);
            appendJobEvent(job, "job." + status, EXECUTION_STAGE, message, output, "user", status);
        }
        commandApplicationService.settleAssistantJob(job, status);
    }

    /** 只允许原操作者取消报表，已提交的导入可在登记历史中撤销。 */
    @Transactional(rollbackFor = Exception.class)
    public void cancelOperationImport(WorkspaceRequestContext context, Long id) {
        workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.OPERATION_WRITE);
        var job = jobMapper.lockExecutionJob(context.getWorkspaceId(), id);
        if (job == null || !OperationImportJobService.TYPE.equals(job.getType())
                || !Objects.equals(job.getUserId(), context.getOperatorUserId())) throw new BusinessException(Code.TASK_NOT_FOUND);
        if (!STATUS_RUNNING.equals(job.getStatus()) && !STATUS_QUEUED.equals(job.getStatus())) return;
        job.setCancelRequested(true);
        job.setCancelRequestedAt(utcNowText());
        if (STATUS_QUEUED.equals(job.getStatus())) {
            finishUnleasedJob(job, Code.JOB_CANCELED);
            commandApplicationService.settleReportJob(job, job.getStatus());
        } else {
            job.setMessage("已请求取消运营报表导入");
            requireJobUpdate(job);
        }
    }

    /** 多实例接管前重新锁定任务并复核当前租约。业务写入与任务完成同事务，未提交时可重试。 */
    @Transactional(rollbackFor = Exception.class)
    public void recoverOperationImport(Long workspaceId, Long id) {
        var job = jobMapper.lockExecutionJob(workspaceId, id);
        if (job == null || !OperationImportJobService.TYPE.equals(job.getType())) return;
        boolean canceled = Boolean.TRUE.equals(job.getCancelRequested());
        if (!(STATUS_QUEUED.equals(job.getStatus()) && canceled)
                && (!STATUS_RUNNING.equals(job.getStatus()) || leaseStillValid(job))) return;
        if (canceled || job.getAttempts() == null || job.getAttempts() >= job.getMaxAttempts()) {
            finishUnleasedJob(job, canceled ? Code.JOB_CANCELED : Code.ANALYTICS_IMPORT_FAILED);
            commandApplicationService.settleReportJob(job, job.getStatus());
        } else {
            clearExecutionLease(job);
            job.setStatus(STATUS_QUEUED);
            job.setMessage("运营报表导入已恢复，等待执行");
            requireJobUpdate(job);
            enqueueAfterCommit(job);
        }
    }

    private void finishUnleasedJob(TbJob job, Code reason) {
        job.setStatus(reason == Code.JOB_CANCELED ? JobCompletionStatusEnum.CANCELED.getValue()
                : JobCompletionStatusEnum.FAILED.getValue());
        job.setMessage(reason.getMessage());
        job.setOutputJson(failureOutput(job, reason).toString());
        job.setFinishedAt(utcNowText());
        clearExecutionLease(job);
        requireJobUpdate(job);
        appendJobEvent(job, "job." + job.getStatus(), EXECUTION_STAGE, job.getMessage(),
                failureOutput(job, reason), "user", job.getStatus());
    }

    /**
     * 为已确认的 Owner 意图创建唯一 Job，输入仅保存 Command 引用；不在请求线程执行协议。
     *
     * @param context 当前空间及原始操作者
     * @param intent 任务类型及有界执行预算，账号从已确认 Command 取得
     * @return 同一 Command 对应的持久化任务，重复调用不会重启终态任务
     */
    @Transactional(rollbackFor = Exception.class)
    public JobRefDTO createConfirmedJobRef(WorkspaceRequestContext context, ConfirmedJobIntentDTO intent) {
        requireWorkspaceMember(context);
        if (intent == null || intent.commandId() == null || intent.jobType() == null || intent.jobType().isBlank()
                || intent.timeoutSeconds() < 1 || intent.timeoutSeconds() > MAX_CONFIRMED_JOB_TIMEOUT_SECONDS
                || intent.maxAttempts() < 1 || intent.maxAttempts() > MAX_CONFIRMED_JOB_ATTEMPTS) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        lockJobCreation("confirmed-command", context.getWorkspaceId() + ":" + intent.commandId());
        var command = commandApplicationService.requireCommandRef(context.getWorkspaceId(), intent.commandId());
        boolean generation = BudgetedGenerationTypeEnum.isJob(intent.jobType());
        boolean accountAction = AccountJobTypeEnum.isAccountJob(intent.jobType());
        if (!CommandService.STATUS_APPROVED.equals(command.status()) || command.confirmedTime() == null
                || !Boolean.TRUE.equals(command.requiresConfirmation())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || (!generation && !accountAction) || (accountAction && command.activePlatformAccountId() == null)) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        if (!(generation ? BudgetedGenerationTypeEnum.commandForJob(intent.jobType())
                : AccountJobTypeEnum.CONNECTION.getCommandType().getValue()).equals(command.commandType())
                || (generation && commandApplicationService.workspaceCreationPolicy(command) == null
                    && (command.quotaReservationId() == null || command.quotaReservationId() <= 0))
                || (generation && commandApplicationService.workspaceCreationPolicy(command) != null
                    && command.quotaReservationId() != null)) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                generation ? WorkspacePermissionEnum.CONTENT_WRITE : WorkspacePermissionEnum.ACCOUNT_MANAGE);
        JobCreateForm form = new JobCreateForm();
        form.setWorkspaceId(context.getWorkspaceId());
        form.setCommandId(command.commandId());
        form.setAccountId(command.activePlatformAccountId());
        form.setJobType(intent.jobType());
        form.setJobKey(CONFIRMED_JOB_KEY_PREFIX + command.commandId());
        form.setTimeoutSeconds(intent.timeoutSeconds());
        form.setMaxAttempts(intent.maxAttempts());
        form.setMessage(intent.message());
        form.setInputJson(OBJECT_MAPPER.createObjectNode().put("commandId", command.commandId().toString()).toString());
        var job = createJobRef(context, form);
        if (!Objects.equals(job.commandId(), command.commandId()) || !Objects.equals(job.type(), intent.jobType())
                || !Objects.equals(job.accountId(), command.activePlatformAccountId())
                || !Objects.equals(job.userId(), context.getOperatorUserId())
                || !Objects.equals(job.inputJson(), form.getInputJson())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return job;
    }

    /**
     * 在发布最终确认事务内创建单目标发布 Job；不调用平台，只写入可恢复队列。
     *
     * @param context 当前空间及原始操作者
     * @param intent 已确认发布 Command、明确账号和目标级输入
     * @return 已排队 Job；相同 jobKey 重试返回原任务
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public JobRefDTO createConfirmedPublishJobRef(WorkspaceRequestContext context,
            com.pip.studio.module.execution.model.dto.ConfirmedPublishJobIntentDTO intent) {
        requireWorkspaceMember(context);
        if (intent == null || intent.commandId() == null || intent.accountId() == null || intent.accountId() <= 0
                || intent.jobKey() == null || intent.jobKey().isBlank()
                || intent.inputJson() == null || intent.inputJson().isBlank()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_WRITE);
        lockJobCreation("confirmed-publish-target", context.getWorkspaceId() + ":" + intent.jobKey());
        var command = commandApplicationService.requireCommandRef(context.getWorkspaceId(), intent.commandId());
        if (!PublishCommandTypeEnum.isOwnerAction(command.commandType())
                || !CommandService.STATUS_APPROVED.equals(command.status())
                || command.confirmedTime() == null
                || !Boolean.TRUE.equals(command.requiresConfirmation())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        JobCreateForm form = new JobCreateForm();
        form.setWorkspaceId(context.getWorkspaceId());
        form.setCommandId(intent.commandId());
        form.setAccountId(intent.accountId());
        form.setJobType(PublishJobTypeEnum.PLAN_TARGET_DELIVER.getValue());
        form.setJobKey(intent.jobKey());
        form.setTimeoutSeconds(300);
        form.setMaxAttempts(3);
        form.setMessage(intent.message());
        form.setInputJson(intent.inputJson());
        return createJobRef(context, form);
    }

    /**
     * 回查当前操作者的已确认动作任务，用于提交重放；不重新入队或延长确认。
     *
     * @param context 当前空间及原操作者
     * @param commandId 原始 Command
     * @return 已存在任务，无任务时为空
     */
    public JobRefDTO findConfirmedJobRef(WorkspaceRequestContext context, Long commandId) {
        requireWorkspaceMember(context);
        var job = findByJobKey(context.getWorkspaceId(), CONFIRMED_JOB_KEY_PREFIX + commandId);
        if (job != null && (!Objects.equals(job.getCommandId(), commandId)
                || !Objects.equals(job.getUserId(), context.getOperatorUserId()))) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return ExecutionRefs.toJobRef(job);
    }

    /**
     * 只读回查原发布确认的精确目标任务，不重新入队或读取其他操作者的任务。
     * @param context 当前有发布写权限的原空间成员
     * @param commandId 原发布确认Command
     * @param jobKey 原计划/目标/包版本组成的稳定任务键
     * @return 原任务；未观察到时为空，关联冲突则拒绝
     */
    public JobRefDTO findConfirmedPublishJobRef(WorkspaceRequestContext context, Long commandId, String jobKey) {
        requireWorkspaceMember(context);
        workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_WRITE);
        if (commandId == null || commandId <= 0 || jobKey == null || jobKey.isBlank()) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        var job = findByJobKey(context.getWorkspaceId(), jobKey);
        if (job != null && (!Objects.equals(job.getCommandId(), commandId)
                || !Objects.equals(job.getUserId(), context.getOperatorUserId())
                || !PublishJobTypeEnum.PLAN_TARGET_DELIVER.getValue().equals(job.getType()))) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return ExecutionRefs.toJobRef(job);
    }

    /**
     * 锁定任务并核实当前执行令牌，供 Owner 在同一短事务内读取或提交业务事实。
     *
     * @param lease 真实 Worker 领取身份，不能来自用户表单
     * @param allowCanceled 是否只用于取消/失败收尾，成功写入不得允许取消
     * @return 当前任务引用；租约过期、被接管或对象不符则拒绝
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public JobRefDTO requireExecutionLease(JobExecutionLeaseDTO lease, boolean allowCanceled) {
        return ExecutionRefs.toJobRef(lockExecutionLease(lease, allowCanceled));
    }

    /**
     * 将当前领取收敛到终态，与 Owner 业务事实及 Command 状态同事务提交。
     *
     * @param lease 当前 Worker 执行身份
     * @param status 明确终态
     * @param output 不含秘密的结果
     * @param message 用户可见固定说明
     * @return 已提交的任务引用
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public JobRefDTO finishLeasedJob(JobExecutionLeaseDTO lease, JobCompletionStatusEnum status, JsonNode output, String message) {
        if (status == null || output == null || !output.isObject()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var job = lockExecutionLease(lease, status != JobCompletionStatusEnum.COMPLETED);
        var terminalOutput = preserveWorkspaceCalls(job, (ObjectNode) output);
        String terminal = Boolean.TRUE.equals(job.getCancelRequested()) ? JobCompletionStatusEnum.CANCELED.getValue() : status.getValue();
        int affected = jobMapper.update(null, new LambdaUpdateWrapper<TbJob>()
                .eq(TbJob::getWorkspaceId, lease.workspaceId()).eq(TbJob::getId, lease.jobId())
                .eq(TbJob::getStatus, STATUS_RUNNING).eq(TbJob::getExecutionToken, lease.executionToken())
                .set(TbJob::getStatus, terminal).set(TbJob::getOutputJson, terminalOutput.toString())
                .set(TbJob::getMessage, message).set(TbJob::getFinishedAt, utcNowText())
                .set(TbJob::getExecutionToken, null).set(TbJob::getWorkerId, null).set(TbJob::getLeaseOwner, null)
                .set(TbJob::getLeaseExpireTime, null).set(TbJob::getLeaseExpiresAt, null)
                .set(TbJob::getLastHeartbeatTime, null)
                .set(TbJob::getVersion, job.getVersion() + 1).set(TbJob::getUpdateTime, LocalDateTime.now()));
        if (affected != 1) {
            throw new BusinessException(Code.JOB_LEASE_LOST);
        }
        appendJobEvent(job, "job." + terminal, EXECUTION_STAGE, message, terminalOutput, "user", terminal);
        return ExecutionRefs.toJobRef(jobMapper.selectById(lease.jobId()));
    }

    /**
     * 终结仍持有租约的受控任务及匹配的原始 Command，不要求已离开空间的操作者重新授权。
     *
     * @param lease 本次执行身份
     * @param reason 固定错误码，禁止原始异常或供应商响应
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void failLeasedAction(JobExecutionLeaseDTO lease, Code reason) {
        var job = lockExecutionLease(lease, true);
        Code failure = Boolean.TRUE.equals(job.getCancelRequested()) ? Code.JOB_CANCELED : reason;
        if (failure == null || failure == Code.SUCCESS) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        commandApplicationService.failConfirmedJobAction(job, failure);
        finishLeasedJob(lease, failure == Code.JOB_CANCELED ? JobCompletionStatusEnum.CANCELED
                : JobCompletionStatusEnum.FAILED, failureOutput(job, failure), failure.getMessage());
    }

    /**
     * 取消受控账号或生成任务；生成 Owner 必须在同事务收尾预算，运行态只标记取消。
     *
     * @param context 当前空间及原操作者，要求相应的账号管理或内容写入权限
     * @param jobId 明确任务 ID
     * @return 当前任务快照；已终结时只返回原事实
     */
    @Transactional(rollbackFor = Exception.class)
    public JobRefDTO cancelConfirmedJob(WorkspaceRequestContext context, Long jobId) {
        requireWorkspaceMember(context);
        var job = jobMapper.lockExecutionJob(context.getWorkspaceId(), jobId);
        if (job == null || (!AccountJobTypeEnum.isAccountJob(job.getType()) && !BudgetedGenerationTypeEnum.isJob(job.getType()))
                || !Objects.equals(job.getUserId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.TASK_NOT_FOUND);
        }
        boolean generation = BudgetedGenerationTypeEnum.isJob(job.getType());
        workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                generation ? WorkspacePermissionEnum.CONTENT_WRITE : WorkspacePermissionEnum.ACCOUNT_MANAGE);
        if (!STATUS_QUEUED.equals(job.getStatus()) && !STATUS_RUNNING.equals(job.getStatus())) {
            return ExecutionRefs.toJobRef(job);
        }
        if (Boolean.TRUE.equals(job.getCancelRequested())) {
            return ExecutionRefs.toJobRef(job);
        }
        job.setCancelRequested(true);
        job.setCancelRequestedAt(utcNowText());
        if (STATUS_QUEUED.equals(job.getStatus())) {
            finishUnleasedAction(job, Code.JOB_CANCELED);
        } else {
            job.setMessage(generation ? "已请求取消，已开始的模型调用仍需核对用量" : "已请求取消，等待连接检查收敛");
            requireJobUpdate(job);
            appendJobEvent(job, "job.cancel.requested", EXECUTION_STAGE, job.getMessage(),
                    failureOutput(job, Code.JOB_CANCELED), "user", STATUS_RUNNING);
        }
        return ExecutionRefs.toJobRef(jobMapper.selectById(jobId));
    }

    /**
     * 回收过期的受控账号或生成 Job；持锁重查租约和取消，生成 Owner 负责同事务预算收尾。
     *
     * @param workspaceId 持久化空间
     * @param jobId 扫描所得任务 ID
     * @return 有恢复动作时为 true；不读取账号秘密或执行外部协议
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean recoverConfirmedJob(Long workspaceId, Long jobId) {
        var job = jobMapper.lockExecutionJob(workspaceId, jobId);
        if (job == null || (!AccountJobTypeEnum.isAccountJob(job.getType()) && !BudgetedGenerationTypeEnum.isJob(job.getType()))) {
            return false;
        }
        boolean queuedCancellation = STATUS_QUEUED.equals(job.getStatus()) && Boolean.TRUE.equals(job.getCancelRequested());
        if (!queuedCancellation && (!STATUS_RUNNING.equals(job.getStatus()) || leaseStillValid(job))) {
            return false;
        }
        int attempts = job.getAttempts() == null ? 0 : job.getAttempts();
        int maximum = job.getMaxAttempts() == null ? 1 : job.getMaxAttempts();
        if (Boolean.TRUE.equals(job.getCancelRequested())) {
            finishUnleasedAction(job, Code.JOB_CANCELED);
        } else if (attempts >= maximum) {
            finishUnleasedAction(job, BudgetedGenerationTypeEnum.isJob(job.getType())
                    ? Code.CREATIVE_GENERATION_INTERRUPTED : Code.ACCOUNT_CONNECTION_FAILED);
        } else {
            clearExecutionLease(job);
            job.setStatus(STATUS_QUEUED);
            job.setMessage(BudgetedGenerationTypeEnum.isJob(job.getType())
                    ? "正在恢复生成任务，已开始的模型步骤不会重复调用" : "连接检查已恢复，等待重新执行");
            requireJobUpdate(job);
            appendJobEvent(job, "job.recovered", EXECUTION_STAGE, job.getMessage(),
                    OBJECT_MAPPER.createObjectNode(), "user", STATUS_QUEUED);
            enqueueAfterCommit(job);
        }
        return true;
    }

    /** 自带模型调用前写入原步骤标记；同键不重发，包括返回结果后本地保存失败的情形。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void beginWorkspaceTextCall(JobExecutionLeaseDTO lease, String stepKey, String inputHash) {
        beginWorkspaceCall(lease, stepKey, inputHash);
    }

    /** 单图编辑复用同一原任务派发事实；即使返回未知，也不能自动再次收费。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void beginWorkspaceImageCall(JobExecutionLeaseDTO lease, String stepKey, String inputHash) {
        requireWorkspaceImageStep(lease, stepKey);
        beginWorkspaceCall(lease, stepKey, inputHash);
    }

    /** 托管修订只有朱雀检测可复用调用记录，文本步骤仍必须通过额度账本。 */
    private boolean allowsWorkspaceCall(TbJob job, CommandRefDTO command, String stepKey) {
        if (commandApplicationService.workspaceCreationPolicy(command) != null)
            return command.quotaReservationId() == null;
        return "review.zhuque".equals(stepKey) && command.quotaReservationId() != null
                && command.quotaReservationId() > 0
                && BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue().equals(job.getType())
                && BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getCommandType().equals(command.commandType());
    }

    private void beginWorkspaceCall(JobExecutionLeaseDTO lease, String stepKey, String inputHash) {
        var job = lockExecutionLease(lease, false);
        var command = commandApplicationService.requireCommandRef(job.getWorkspaceId(), job.getCommandId());
        if (!allowsWorkspaceCall(job, command, stepKey)
                || !CommandService.STATUS_APPROVED.equals(command.status()) || command.confirmedTime() == null
                || !Objects.equals(command.operatorUserId(), job.getUserId()) || stepKey == null
                || !stepKey.matches("[a-z][a-zA-Z0-9_.:-]{0,63}") || inputHash == null || !inputHash.matches("[a-f0-9]{64}"))
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        var output = JsonPayloads.parseJson(job.getOutputJson());
        var value = output != null && output.isObject() ? (com.fasterxml.jackson.databind.node.ObjectNode) output
                : OBJECT_MAPPER.createObjectNode();
        var calls = value.withObject("workspaceCalls");
        if (calls.has(stepKey)) throw new BusinessException(Code.CREATIVE_GENERATION_INTERRUPTED);
        calls.putObject(stepKey).put("inputHash", inputHash).put("status", "dispatched");
        if ("article.plan".equals(stepKey)) job.setMessage("正在规划文章…");
        if ("article.compose".equals(stepKey)) job.setMessage("正在撰写正文…");
        job.setOutputJson(value.toString());
        requireJobUpdate(job);
        appendJobEvent(job, "job.model.dispatched", EXECUTION_STAGE, "review.zhuque".equals(stepKey) ? "正在调用朱雀检测" : "正在调用用户配置的模型",
                OBJECT_MAPPER.createObjectNode().put("stepKey", stepKey).put("inputHash", inputHash), "user", STATUS_RUNNING);
    }

    /** 只保存供应商调用观测；不把调用成功转换为平台额度结算，也不保存提示词或回复正文。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void completeWorkspaceTextCall(JobExecutionLeaseDTO lease, String stepKey, String inputHash, JsonNode evidence) {
        completeWorkspaceCall(lease, stepKey, inputHash, evidence);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void completeWorkspaceImageCall(JobExecutionLeaseDTO lease, String stepKey, String inputHash, JsonNode evidence) {
        requireWorkspaceImageStep(lease, stepKey);
        completeWorkspaceCall(lease, stepKey, inputHash, evidence);
    }

    private void requireWorkspaceImageStep(JobExecutionLeaseDTO lease, String stepKey) {
        if (lease == null || !BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(lease.jobType())
                || !ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY.equals(stepKey)) throw new BusinessException(Code.JOB_LEASE_LOST);
    }

    private void completeWorkspaceCall(JobExecutionLeaseDTO lease, String stepKey, String inputHash, JsonNode evidence) {
        var job = lockExecutionLease(lease, false);
        var output = JsonPayloads.parseJson(job.getOutputJson());
        var call = output == null ? null : output.path("workspaceCalls").path(stepKey);
        if (call == null || !call.isObject() || !inputHash.equals(call.path("inputHash").asText())
                || !"dispatched".equals(call.path("status").asText()))
            throw new BusinessException(Code.CREATIVE_GENERATION_INTERRUPTED);
        ((com.fasterxml.jackson.databind.node.ObjectNode) call).put("status", "returned").set("evidence", evidence);
        if ("article.compose".equals(stepKey)) job.setMessage("正在检查正文…");
        job.setOutputJson(output.toString());
        requireJobUpdate(job);
        var event = OBJECT_MAPPER.createObjectNode().put("stepKey", stepKey).put("inputHash", inputHash);
        event.set("evidence", evidence);
        appendJobEvent(job, "job.model.returned", EXECUTION_STAGE, "用户模型已返回结果", event, "user", STATUS_RUNNING);
    }

    /** 原租约读取唯一已返回步骤产物；其他步骤、空间或输入不能复用。 */
    @Transactional(rollbackFor = Exception.class)
    public JsonNode workspaceTextArtifact(JobExecutionLeaseDTO lease, String stepKey, String inputHash) {
        return workspaceTextArtifact(lockExecutionLease(lease, false), stepKey, inputHash);
    }

    /** 持原 Job 行锁保存真实模型步骤产物，供后续步骤或进程恢复使用。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void storeWorkspaceTextArtifact(JobExecutionLeaseDTO lease, String stepKey, String inputHash, JsonNode result) {
        var job = lockExecutionLease(lease, false);
        var existing = workspaceTextArtifact(job, stepKey, inputHash);
        if (result == null || !result.isObject() || result.toString().length() > 160_000) {
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        }
        requireReturnedWorkspaceCall(job, stepKey, inputHash);
        if (existing != null) {
            if (!existing.equals(result)) throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
            return;
        }
        var payload = OBJECT_MAPPER.createObjectNode().put("stepKey", stepKey).put("inputHash", inputHash);
        payload.set("result", result.deepCopy());
        var summary = OBJECT_MAPPER.createObjectNode().put("stepKey", stepKey).put("inputHash", inputHash);
        if (addJobArtifact(job, "model.workspace." + stepKey, "模型步骤产物", payload, summary, "active") == null)
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        appendJobEvent(job, "job.model.artifact", EXECUTION_STAGE, "创作规划已保存", summary, "user", STATUS_RUNNING);
    }

    private JsonNode workspaceTextArtifact(TbJob job, String stepKey, String inputHash) {
        if (stepKey == null || !stepKey.matches("[a-z][a-zA-Z0-9_.-]{0,63}")
                || inputHash == null || !inputHash.matches("[a-f0-9]{64}")) throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        var rows = jobArtifactMapper.selectHandoffArtifacts(job.getWorkspaceId(), job.getId(), "model.workspace." + stepKey);
        if (rows.isEmpty()) return null;
        var row = rows.getFirst();
        var payload = JsonPayloads.parseJson(row.getPayloadJson());
        if (rows.size() != 1 || !Objects.equals(row.getDeleted(), 0) || !"active".equals(row.getStatus())
                || !Objects.equals(row.getCommandId(), job.getCommandId()) || payload == null || !payload.isObject()
                || !stepKey.equals(payload.path("stepKey").asText()) || !inputHash.equals(payload.path("inputHash").asText())
                || !payload.path("result").isObject()) throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        requireReturnedWorkspaceCall(job, stepKey, inputHash);
        return payload.get("result").deepCopy();
    }

    private void requireReturnedWorkspaceCall(TbJob job, String stepKey, String inputHash) {
        var command = commandApplicationService.requireCommandRef(job.getWorkspaceId(), job.getCommandId());
        var output = JsonPayloads.parseJson(job.getOutputJson());
        var call = output == null ? null : output.path("workspaceCalls").path(stepKey);
        if (!allowsWorkspaceCall(job, command, stepKey)
                || !CommandService.STATUS_APPROVED.equals(command.status()) || command.confirmedTime() == null
                || !Objects.equals(command.operatorUserId(), job.getUserId()) || call == null || !call.isObject()
                || !inputHash.equals(call.path("inputHash").asText()) || !"returned".equals(call.path("status").asText()))
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
    }

    /** 工作台 Owner 独占输入；Worker 只能在原有效租约中读取同 Command 的唯一产物。 */
    @Transactional(rollbackFor = Exception.class)
    public JsonNode readWorkspaceOwnerArtifact(JobExecutionLeaseDTO lease, String artifactType) {
        var job = lockExecutionLease(lease, false);
        var command = commandApplicationService.requireCommandRef(job.getWorkspaceId(), job.getCommandId());
        if (!BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue().equals(job.getType())
                || !"content.workbench.review.input".equals(artifactType)
                || !allowsWorkspaceCall(job, command, "review.zhuque")
                || !CommandService.STATUS_APPROVED.equals(command.status()) || command.confirmedTime() == null
                || !Objects.equals(command.operatorUserId(), job.getUserId())) throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        var rows = jobArtifactMapper.selectHandoffArtifacts(job.getWorkspaceId(), job.getId(), artifactType);
        if (rows.size() != 1) throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        var row = rows.getFirst();
        var payload = JsonPayloads.parseJson(row.getPayloadJson());
        if (!Objects.equals(row.getDeleted(), 0) || !"active".equals(row.getStatus())
                || !Objects.equals(row.getCommandId(), job.getCommandId()) || payload == null || !payload.isObject())
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        return payload;
    }

    /**
     * 在单一短事务内恢复新发布链路的过期任务或排队取消，复用 Owner 判断及提交后队列通知。
     *
     * @param workspaceId 扫描得到的空间，不采用当前激活空间
     * @param jobId 待复查任务 ID，必须重新取得 Job 行锁
     * @return 是否处理；已续租或已终结返回 false，异常回滚而非回退到通用重试
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean recoverPublishJob(Long workspaceId, Long jobId) {
        var job = jobMapper.lockExecutionJob(workspaceId, jobId);
        if (job == null || !PublishJobTypeEnum.isPublishJob(job.getType())) return false;
        boolean queuedCancellation = STATUS_QUEUED.equals(job.getStatus())
                && Boolean.TRUE.equals(job.getCancelRequested());
        if (!queuedCancellation && (!STATUS_RUNNING.equals(job.getStatus()) || !publishLeaseExpired(job))) {
            return false;
        }
        int attempts = job.getAttempts() == null ? 0 : job.getAttempts();
        int maximum = job.getMaxAttempts() == null ? 1 : job.getMaxAttempts();
        var command = commandApplicationService.requireCommandRef(workspaceId, job.getCommandId());
        if (!PublishCommandTypeEnum.PLAN_EXECUTE.getValue().equals(command.commandType())
                || !Objects.equals(command.operatorUserId(), job.getUserId()) || command.confirmedTime() == null) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        boolean mayRequeue = !Boolean.TRUE.equals(job.getCancelRequested()) && attempts < maximum
                && CommandService.STATUS_APPROVED.equals(command.status());
        var decision = publishRecoveryService.recoverExpiredJob(ExecutionRefs.toJobRef(job), mayRequeue);
        var output = OBJECT_MAPPER.createObjectNode().put("planId", decision.planId().toString())
                .put("recoveryDisposition", decision.disposition().getValue())
                .put("externalEffectUnknown", decision.disposition() == PublishRecoveryDispositionEnum.UNKNOWN);
        if (decision.attemptId() != null) output.put("publishAttemptId", decision.attemptId().toString());
        clearExecutionLease(job);
        job.setOutputJson(output.toString());
        if (decision.disposition() == PublishRecoveryDispositionEnum.REQUEUE_UNSTARTED) {
            job.setStatus(STATUS_QUEUED);
            job.setFinishedAt(null);
            job.setMessage("任务尚未开始平台尝试，已恢复排队");
            requireJobUpdate(job);
            appendJobEvent(job, "job.recovered", EXECUTION_STAGE, job.getMessage(), output, "user", STATUS_QUEUED);
            enqueueAfterCommit(job);
            return true;
        }
        // 已发生的成功不会因取消请求而伪装成撤回；unknown 同样不能标为已取消外部操作。
        var completion = decision.disposition() == PublishRecoveryDispositionEnum.SUCCEEDED
                ? JobCompletionStatusEnum.COMPLETED
                : decision.attemptId() == null && Boolean.TRUE.equals(job.getCancelRequested())
                    ? JobCompletionStatusEnum.CANCELED : JobCompletionStatusEnum.FAILED;
        job.setStatus(completion.getValue());
        job.setFinishedAt(utcNowText());
        job.setMessage(switch (decision.disposition()) {
            case SUCCEEDED -> "已恢复记录的平台执行结果";
            case UNKNOWN -> "平台结果待核实，已停止自动重试";
            case FAILED -> decision.attemptId() == null ? "未开始的平台任务已停止" : "已恢复记录的失败结果";
            default -> throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        });
        requireJobUpdate(job);
        appendJobEvent(job, "job." + job.getStatus(), EXECUTION_STAGE, job.getMessage(), output, "user", job.getStatus());
        var context = WorkspaceRequestContext.builder().workspaceId(workspaceId).operatorUserId(job.getUserId())
                .requestSource("job").traceId(job.getTraceId()).build();
        var summary = publishPlanStatusService.refresh(workspaceId, decision.planId(), job.getUserId());
        if (summary.executionSettled()) {
            commandApplicationService.settleConfirmedPublishPlan(context, job.getCommandId(), summary);
        }
        return true;
    }

    /**
     * 已终结目标 Job 遗留的发布 Command 按原计划事实补齐聚合；不调用平台或重排目标。
     * 扫描仅提供空间和命令定位，真实状态及原确认人从数据库重新读取。
     *
     * @param workspaceId 原命令空间
     * @param commandId 原发布确认命令
     * @return 目标事实足以收敛 Command 时返回 true；仍有未决目标返回 false
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean settleOrphanedPublishCommand(Long workspaceId, Long commandId) {
        var command = commandApplicationService.requireCommandRef(workspaceId, commandId);
        if (!PublishCommandTypeEnum.PLAN_EXECUTE.getValue().equals(command.commandType())
                || !CommandService.STATUS_APPROVED.equals(command.status())
                || command.confirmedTime() == null || !Boolean.TRUE.equals(command.requiresConfirmation())
                || command.operatorUserId() == null) {
            return false;
        }
        JsonNode request = com.pip.studio.common.util.JsonPayloads.parseJson(command.requestJson());
        String rawPlanId = request == null ? "" : request.path("planId").asText("");
        if (!rawPlanId.matches("[1-9]\\d{0,18}")) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        Long planId;
        try {
            planId = Long.valueOf(rawPlanId);
        } catch (NumberFormatException exception) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var summary = publishPlanStatusService.refresh(workspaceId, planId, command.operatorUserId());
        if (!summary.executionSettled()) return false;
        var context = WorkspaceRequestContext.builder().workspaceId(workspaceId)
                .operatorUserId(command.operatorUserId()).requestSource("job")
                .traceId(command.traceId()).build();
        commandApplicationService.settleConfirmedPublishPlan(context, commandId, summary);
        return true;
    }

    /** 发布恢复不能把格式错误或缺失的租约当成过期证明，兼容字段只在主字段为空时读取。 */
    private boolean publishLeaseExpired(TbJob job) {
        String expiresAt = job.getLeaseExpireTime();
        if (expiresAt == null || expiresAt.isBlank()) expiresAt = job.getLeaseExpiresAt();
        try {
            return !Instant.parse(expiresAt).isAfter(Instant.now());
        } catch (java.time.format.DateTimeParseException | NullPointerException exception) {
            return false;
        }
    }

    // 调用方已经锁定 Job。取消和耗尽次数只终结执行事实，不改变账号授权或平台状态。
    private void finishUnleasedAction(TbJob job, Code reason) {
        commandApplicationService.failConfirmedJobAction(job, reason);
        job.setStatus(reason == Code.JOB_CANCELED ? JobCompletionStatusEnum.CANCELED.getValue()
                : JobCompletionStatusEnum.FAILED.getValue());
        job.setMessage(reason.getMessage());
        job.setOutputJson(failureOutput(job, reason).toString());
        job.setFinishedAt(utcNowText());
        clearExecutionLease(job);
        requireJobUpdate(job);
        appendJobEvent(job, "job." + job.getStatus(), EXECUTION_STAGE, job.getMessage(),
                failureOutput(job, reason), "user", job.getStatus());
    }

    private ObjectNode failureOutput(TbJob job, Code reason) {
        return preserveWorkspaceCalls(job, OBJECT_MAPPER.createObjectNode().put("jobId", job.getId().toString())
                .put("errorCode", reason.name()).put("errorMessage", reason.getMessage()));
    }

    private ObjectNode preserveWorkspaceCalls(TbJob job, ObjectNode output) {
        var saved = output.deepCopy();
        var previous = JsonPayloads.parseJson(job.getOutputJson());
        // 终态仍保留出站及归档证据，取消后也能找回已生成图片。
        if (previous != null && previous.path("workspaceCalls").isObject()) {
            saved.set("workspaceCalls", previous.get("workspaceCalls").deepCopy());
        }
        return saved;
    }

    private void clearExecutionLease(TbJob job) {
        job.setExecutionToken(null);
        job.setWorkerId(null);
        job.setLeaseOwner(null);
        job.setLeaseExpireTime(null);
        job.setLeaseExpiresAt(null);
        job.setLastHeartbeatTime(null);
    }

    private void requireJobUpdate(TbJob job) {
        // 只更新执行字段，显式写入空租约，不把加载时的输入和业务引用覆盖回数据库。
        if (jobMapper.update(null, new LambdaUpdateWrapper<TbJob>()
                .eq(TbJob::getWorkspaceId, job.getWorkspaceId()).eq(TbJob::getId, job.getId())
                .eq(TbJob::getVersion, job.getVersion())
                .set(TbJob::getStatus, job.getStatus()).set(TbJob::getOutputJson, job.getOutputJson())
                .set(TbJob::getMessage, job.getMessage()).set(TbJob::getFinishedAt, job.getFinishedAt())
                .set(TbJob::getCancelRequested, job.getCancelRequested()).set(TbJob::getCancelRequestedAt, job.getCancelRequestedAt())
                .set(TbJob::getExecutionToken, job.getExecutionToken()).set(TbJob::getWorkerId, job.getWorkerId())
                .set(TbJob::getLeaseOwner, job.getLeaseOwner()).set(TbJob::getLeaseExpireTime, job.getLeaseExpireTime())
                .set(TbJob::getLeaseExpiresAt, job.getLeaseExpiresAt()).set(TbJob::getLastHeartbeatTime, job.getLastHeartbeatTime())
                .set(TbJob::getVersion, job.getVersion() + 1).set(TbJob::getUpdateTime, LocalDateTime.now())) != 1) {
            throw new BusinessException(Code.JOB_LEASE_LOST);
        }
    }

    private boolean leaseStillValid(TbJob job) {
        try {
            return Instant.parse(job.getLeaseExpireTime()).isAfter(Instant.now());
        } catch (java.time.format.DateTimeParseException | NullPointerException exception) {
            return false;
        }
    }

    private TbJob lockExecutionLease(JobExecutionLeaseDTO lease, boolean allowCanceled) {
        if (lease == null || lease.jobId() == null || lease.workspaceId() == null
                || lease.executionToken() == null || lease.executionToken().isBlank()
                || lease.workerId() == null || lease.workerId().isBlank()) {
            throw new BusinessException(Code.JOB_LEASE_LOST);
        }
        var job = jobMapper.lockExecutionJob(lease.workspaceId(), lease.jobId());
        if (job == null || !STATUS_RUNNING.equals(job.getStatus())
                || !Objects.equals(job.getType(), lease.jobType()) || !Objects.equals(job.getCommandId(), lease.commandId())
                || !Objects.equals(job.getTraceId(), lease.traceId())
                || !Objects.equals(job.getUserId(), lease.operatorUserId()) || !Objects.equals(job.getAccountId(), lease.accountId())
                || !Objects.equals(job.getWorkerId(), lease.workerId()) || !Objects.equals(job.getLeaseOwner(), lease.workerId())
                || !Objects.equals(job.getExecutionToken(), lease.executionToken())) {
            throw new BusinessException(Code.JOB_LEASE_LOST);
        }
        if (!leaseStillValid(job)) {
            throw new BusinessException(Code.JOB_LEASE_LOST);
        }
        if (!allowCanceled && Boolean.TRUE.equals(job.getCancelRequested())) {
            throw new BusinessException(Code.JOB_CANCELED);
        }
        return job;
    }

    /**
     * 创建 Job，并写入初始事件。
     *
     * @param context 工作空间上下文
     * @param request 创建请求
     * @return Job 记录
     */
    @Transactional(rollbackFor = Exception.class)
    public TbJob createJob(WorkspaceRequestContext context, JobCreateForm request) {
        requireWorkspaceMember(context);
        String requestedType = request == null ? "" : blankDefault(request.getJobType(), "").trim();
        // 旧微信投递任务只允许作为历史数据被回收、核对或由旧 Worker 收尾，
        // 新入口不得再写入同名任务，否则会重新打开第二套发布状态机。
        if (LegacyPublishJobTypeEnum.contains(requestedType)) {
            throw new BusinessException(Code.PUBLISH_LEGACY_ENTRY_RETIRED);
        }
        if (request.getCommandId() != null) {
            commandApplicationService.requireCommandRef(context.getWorkspaceId(), request.getCommandId());
        }
        String jobKey = blankDefault(request.getJobKey(), "");
        if (!jobKey.isBlank()) {
            TbJob existing = findByJobKey(context.getWorkspaceId(), jobKey);
            if (existing != null) {
                enqueueAfterCommit(existing);
                return existing;
            }
        }

        TbJob job = new TbJob();
        job.setWorkspaceId(context.getWorkspaceId());
        job.setCommandId(request.getCommandId());
        job.setParentJobId(request.getParentJobId());
        job.setJobKey(jobKey);
        job.setTraceId(blankDefault(context.getTraceId(), ""));
        job.setUserId(context.getOperatorUserId());
        job.setAccountId(request.getAccountId());
        job.setArticleId(request.getArticleId());
        job.setType(requestedType);
        job.setStatus("queued");
        job.setInputJson(normalizeJson(request.getInputJson(), "inputJson"));
        job.setOutputJson("{}");
        job.setMessage(blankDefault(request.getMessage(), "Job 已提交"));
        job.setAttempts(0);
        job.setMaxAttempts(request.getMaxAttempts() == null ? 3 : request.getMaxAttempts());
        job.setTimeoutSeconds(request.getTimeoutSeconds() == null ? 300 : request.getTimeoutSeconds());
        job.setCancelRequested(false);
        try {
            jobMapper.insert(job);
        } catch (DuplicateKeyException ex) {
            if (!jobKey.isBlank()) {
                TbJob existing = findByJobKey(context.getWorkspaceId(), jobKey);
                if (existing != null) {
                    enqueueAfterCommit(existing);
                    return existing;
                }
            }
            throw ex;
        }
        enqueueAfterCommit(job);
        appendSystemEvent(context, job, "job.created", "Job 已提交");
        return job;
    }

    /**
     * 创建 Job 并返回 HTTP 展示对象。
     *
     * @param context 工作空间上下文
     * @param request 创建请求
     * @return Job 响应
     */
    @Transactional(rollbackFor = Exception.class)
    public JobVO createJobResponse(WorkspaceRequestContext context, JobCreateForm request) {
        if (ASSISTANT_JOB.equals(blankDefault(request.getJobType(), "").trim())
                || OperationImportJobService.TYPE.equals(blankDefault(request.getJobType(), "").trim())
                || blankDefault(request.getJobKey(), "").trim().startsWith(OperationImportJobService.PREFIX)
                || blankDefault(request.getJobKey(), "").trim().startsWith(ASSISTANT_PREFIX)
                || AccountJobTypeEnum.isAccountJob(blankDefault(request.getJobType(), ""))
                || ContentJobTypeEnum.isContentJob(request.getJobType())
                || BudgetedGenerationTypeEnum.isJob(request.getJobType())
                || LegacyPublishJobTypeEnum.contains(request.getJobType())
                || PublishJobTypeEnum.isPublishJob(blankDefault(request.getJobType(), "").trim())
                || blankDefault(request.getJobKey(), "").trim().startsWith("publish-plan-target:")
                || blankDefault(request.getJobKey(), "").startsWith(SOURCE_JOB_KEY_PREFIX)
                || blankDefault(request.getJobKey(), "").startsWith(CONFIRMED_JOB_KEY_PREFIX)) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        if (request.getCommandId() != null) {
            String commandType = commandApplicationService.requireCommandRef(context.getWorkspaceId(), request.getCommandId()).commandType();
            if (AccountCommandTypeEnum.isOwnerAction(commandType)
                    || OperationImportJobService.COMMAND.equals(commandType)
                    || BudgetedGenerationTypeEnum.isCommand(commandType)
                    || PublishCommandTypeEnum.isOwnerAction(commandType)) {
                throw new BusinessException(Code.COMMAND_STATUS_INVALID);
            }
        }
        return toJobVO(createJob(context, request));
    }

    /**
     * 创建 Job 并返回跨模块引用快照。
     *
     * @param context 工作空间上下文
     * @param request 创建请求
     * @return Job 引用快照
     */
    @Transactional(rollbackFor = Exception.class)
    public JobRefDTO createJobRef(WorkspaceRequestContext context, JobCreateForm request) {
        return ExecutionRefs.toJobRef(createJob(context, request));
    }

    /**
     * 旧图文入口以原 Command 串行化建任务；历史无键 Job 也必须先核对，禁止重入再次生成。
     *
     * @param context 原空间与操作者
     * @param request 冻结的本次旧图文输入，必须含原 Command 和账号
     * @return 原任务或首次创建的任务；历史歧义和输入变化直接拒绝
     */
    @Transactional(rollbackFor = Exception.class)
    public JobRefDTO createOrReplayLegacyArticleGenerationRef(WorkspaceRequestContext context, JobCreateForm request) {
        requireWorkspaceMember(context);
        workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.CONTENT_WRITE);
        if (request == null || request.getCommandId() == null || request.getAccountId() == null
                || !Objects.equals(request.getWorkspaceId(), context.getWorkspaceId())
                || !TASK_TYPE_ARTICLE_GENERATE.equals(request.getJobType())) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var requestedInput = com.pip.studio.common.util.JsonPayloads.parseJson(request.getInputJson());
        if (requestedInput == null || !requestedInput.isObject()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var command = commandApplicationService.requireCommandRef(context.getWorkspaceId(), request.getCommandId());
        if (!Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !"content.generate_article".equals(command.commandType())
                || command.activePlatformAccountId() != null
                    && !Objects.equals(command.activePlatformAccountId(), request.getAccountId())) {
            throw new BusinessException(Code.COMMAND_NOT_FOUND);
        }
        lockJobCreation("legacy-article-generate", context.getWorkspaceId() + ":" + request.getCommandId());
        var existing = jobMapper.listLegacyCreationJobs(context.getWorkspaceId(),
                context.getOperatorUserId(), request.getCommandId(), 2);
        if (existing != null && !existing.isEmpty()) {
            if (existing.size() != 1 || !Objects.equals(existing.getFirst().getAccountId(), request.getAccountId())
                    || !Objects.equals(com.pip.studio.common.util.JsonPayloads.parseJson(existing.getFirst().getInputJson()),
                        requestedInput)
                    || !Objects.equals(existing.getFirst().getDeleted(), 0)) {
                throw new BusinessException(Code.COMMAND_STATUS_INVALID);
            }
            var original = jobMapper.selectById(existing.getFirst().getId());
            if (original == null || !Objects.equals(original.getWorkspaceId(), context.getWorkspaceId())
                    || !Objects.equals(original.getCommandId(), request.getCommandId())
                    || !Objects.equals(original.getUserId(), context.getOperatorUserId())
                    || !Objects.equals(original.getAccountId(), request.getAccountId())
                    || !TASK_TYPE_ARTICLE_GENERATE.equals(original.getType())
                    || !Objects.equals(com.pip.studio.common.util.JsonPayloads.parseJson(original.getInputJson()),
                        requestedInput)) {
                throw new BusinessException(Code.COMMAND_STATUS_INVALID);
            }
            return ExecutionRefs.toJobRef(original);
        }
        request.setJobKey(LEGACY_ARTICLE_JOB_KEY_PREFIX + request.getCommandId());
        return ExecutionRefs.toJobRef(createJob(context, request));
    }

    /**
     * 批量创建同一 Workspace 下的排队 Job，并批量写入初始事件和 Redis 唤醒消息。
     */
    @Transactional(rollbackFor = Exception.class)
    public List<JobRefDTO> createJobRefsBatch(
            WorkspaceRequestContext context,
            List<JobCreateForm> requests
    ) {
        requireWorkspaceMember(context);
        if (requests == null || requests.isEmpty()) {
            return List.of();
        }
        if (requests.size() > 2_000) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "单次批量 Job 数量不能超过 2000");
        }
        LinkedHashMap<String, JobCreateForm> formsByKey = new LinkedHashMap<>();
        for (JobCreateForm request : requests) {
            String requestedType = request == null ? "" : blankDefault(request.getJobType(), "").trim();
            if (request == null
                    || requestedType.isBlank()
                    || request.getJobKey() == null
                    || request.getJobKey().isBlank()) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            if (LegacyPublishJobTypeEnum.contains(requestedType)) {
                throw new BusinessException(Code.PUBLISH_LEGACY_ENTRY_RETIRED);
            }
            if (request.getWorkspaceId() != null
                    && !context.getWorkspaceId().equals(request.getWorkspaceId())) {
                throw new BusinessException(Code.ACCESS_DENIED);
            }
            formsByKey.putIfAbsent(request.getJobKey().trim(), request);
        }
        formsByKey.values().stream()
                .map(JobCreateForm::getCommandId)
                .filter(Objects::nonNull)
                .distinct()
                .forEach(commandId ->
                        commandApplicationService.requireCommandRef(context.getWorkspaceId(), commandId));

        Map<String, TbJob> existingByKey = jobsByKey(context.getWorkspaceId(), formsByKey.keySet());
        List<TbJob> planned = new ArrayList<>();
        for (Map.Entry<String, JobCreateForm> entry : formsByKey.entrySet()) {
            if (existingByKey.containsKey(entry.getKey())) {
                continue;
            }
            JobCreateForm request = entry.getValue();
            String requestedType = blankDefault(request.getJobType(), "").trim();
            TbJob job = new TbJob();
            job.setId(IdWorker.getId());
            job.setWorkspaceId(context.getWorkspaceId());
            job.setCommandId(request.getCommandId());
            job.setParentJobId(request.getParentJobId());
            job.setJobKey(entry.getKey());
            job.setTraceId(blankDefault(context.getTraceId(), ""));
            job.setUserId(context.getOperatorUserId());
            job.setAccountId(request.getAccountId());
            job.setArticleId(request.getArticleId());
            job.setType(requestedType);
            job.setStatus(STATUS_QUEUED);
            job.setInputJson(normalizeJson(request.getInputJson(), "inputJson"));
            job.setOutputJson("{}");
            job.setMessage(blankDefault(request.getMessage(), "Job 已提交"));
            job.setAttempts(0);
            job.setMaxAttempts(request.getMaxAttempts() == null ? 3 : request.getMaxAttempts());
            job.setTimeoutSeconds(request.getTimeoutSeconds() == null ? 300 : request.getTimeoutSeconds());
            job.setCancelRequested(false);
            planned.add(job);
        }
        if (!planned.isEmpty()) {
            jobMapper.insertBatchIgnoreDuplicate(planned);
        }

        Map<String, TbJob> persistedByKey = jobsByKey(context.getWorkspaceId(), formsByKey.keySet());
        Set<Long> plannedIds = planned.stream().map(TbJob::getId).collect(java.util.stream.Collectors.toSet());
        List<TbJob> inserted = persistedByKey.values().stream()
                .filter(job -> plannedIds.contains(job.getId()))
                .toList();
        if (!inserted.isEmpty()) {
            List<TbJobEvent> events = inserted.stream()
                    .map(job -> createdEvent(context, job))
                    .toList();
            jobEventMapper.insertBatch(events);
            enqueueAfterCommit(inserted);
        }
        return formsByKey.keySet().stream()
                .map(persistedByKey::get)
                .filter(Objects::nonNull)
                .map(ExecutionRefs::toJobRef)
                .toList();
    }

    /**
     * 判断指定幂等键是否已有排队或执行中的 Job。
     *
     * @param workspaceId 工作空间 ID
     * @param jobKey      Job 幂等键
     * @return 是否存在活跃 Job
     */
    public boolean hasActiveJob(Long workspaceId, String jobKey) {
        String safeJobKey = blankDefault(jobKey, "");
        if (workspaceId == null || safeJobKey.isBlank()) {
            return false;
        }
        Long count = jobMapper.selectCount(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getWorkspaceId, workspaceId)
                .eq(TbJob::getJobKey, safeJobKey)
                .in(TbJob::getStatus, List.of(STATUS_QUEUED, STATUS_RUNNING)));
        return count != null && count > 0L;
    }

    /**
     * 判断任意 Workspace 是否已有同一热点渠道的排队或执行中 Job。
     *
     * @param channelKey 渠道 key
     * @return 是否存在活跃采集 Job
     */
    public boolean hasActiveHotspotChannelJob(String channelKey) {
        String safeChannelKey = blankDefault(channelKey, "");
        if (safeChannelKey.isBlank()) {
            return false;
        }
        return activeHotspotChannelKeys(List.of(safeChannelKey)).contains(safeChannelKey);
    }

    /**
     * 返回一个渠道当前活跃热点采集 Job 的跨模块引用。
     */
    public JobRefDTO findActiveHotspotChannelJobRef(String channelKey) {
        String safeChannelKey = blankDefault(channelKey, "");
        if (safeChannelKey.isBlank()) {
            return null;
        }
        return ExecutionRefs.toJobRef(jobMapper.selectActiveHotspotChannelJob(safeChannelKey));
    }

    public JobRefDTO findActiveHotspotChannelJobRef(String channelKey, Long channelId) {
        if (channelId == null) return findActiveHotspotChannelJobRef(channelKey);
        return ExecutionRefs.toJobRef(jobMapper.selectOne(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getType, HotspotJobTypeEnum.GLOBAL_REFRESH.getValue())
                .in(TbJob::getStatus, "queued", "running")
                .apply("f_input_json::jsonb ->> 'channel_id' = {0}", channelId.toString())
                .orderByDesc(TbJob::getId)
                .last("LIMIT 1")));
    }

    /**
     * 批量查询已有排队或执行中热点采集 Job 的渠道。
     *
     * @param channelKeys 候选渠道 key
     * @return 活跃热点采集渠道 key 集合
     */
    public Set<String> activeHotspotChannelKeys(Collection<String> channelKeys) {
        LinkedHashSet<String> normalizedKeys = new LinkedHashSet<>();
        if (channelKeys != null) {
            for (String channelKey : channelKeys) {
                String safeChannelKey = blankDefault(channelKey, "");
                if (!safeChannelKey.isBlank()) {
                    normalizedKeys.add(safeChannelKey);
                }
            }
        }
        if (normalizedKeys.isEmpty()) {
            return Set.of();
        }
        List<String> activeKeys = jobMapper.selectActiveHotspotChannelKeys(normalizedKeys);
        if (activeKeys == null || activeKeys.isEmpty()) {
            return Set.of();
        }
        return activeKeys.stream()
                .map(value -> blankDefault(value, ""))
                .filter(value -> !value.isBlank())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    /**
     * 返回整个集群当前排队或执行中的热点刷新 Job 数量。
     *
     * @return 活跃热点刷新 Job 数量
     */
    public long countActiveHotspotJobs() {
        Long count = jobMapper.countActiveHotspotJobs();
        return count == null ? 0L : Math.max(0L, count);
    }

    /**
     * 在当前数据库事务内锁定热点渠道 Job 创建过程。
     *
     * @param channelKey 渠道 key
     */
    public void lockHotspotChannelJobCreation(String channelKey) {
        String safeChannelKey = blankDefault(channelKey, "");
        if (safeChannelKey.isBlank()) {
            return;
        }
        lockJobCreation("hotspot-channel-job", safeChannelKey);
    }

    /**
     * 在当前数据库事务中锁定指定业务身份的 Job 创建过程，供多实例幂等提交复用。
     *
     * @param scope    业务锁命名空间
     * @param identity 业务稳定身份
     */
    public void lockJobCreation(String scope, String identity) {
        String safeScope = blankDefault(scope, "");
        String safeIdentity = blankDefault(identity, "");
        if (safeScope.isBlank() || safeIdentity.isBlank()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        jobMapper.lockHotspotChannelJob(safeScope + ":" + safeIdentity);
    }

    /**
     * 取消指定热点渠道尚未开始执行的 Job。
     *
     * @param channelKey 渠道 key
     * @param reason     取消原因
     * @return 取消数量
     */
    @Transactional(rollbackFor = Exception.class)
    public int cancelQueuedHotspotChannelJobs(String channelKey, String reason) {
        String safeChannelKey = blankDefault(channelKey, "");
        if (safeChannelKey.isBlank()) {
            return 0;
        }
        return jobMapper.cancelQueuedHotspotChannelJobs(
                safeChannelKey,
                Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(),
                blankDefault(reason, "热点渠道采集任务已取消")
        );
    }

    /**
     * 更新 Job 输入 JSON。用于业务模块在创建下游业务事实后补充 Job 入参中的引用 ID。
     *
     * @param workspaceId 工作空间 ID
     * @param jobId       Job ID
     * @param input       新输入 JSON
     * @return 更新后的 Job
     */
    @Transactional(rollbackFor = Exception.class)
    public TbJob updateJobInput(Long workspaceId, Long jobId, JsonNode input) {
        TbJob job = requireJob(workspaceId, jobId);
        job.setInputJson(normalizeJson(jsonString(input), "inputJson"));
        jobMapper.updateById(job);
        return job;
    }

    /**
     * 更新 Job 输入 JSON 并返回跨模块引用快照。
     *
     * @param workspaceId 工作空间 ID
     * @param jobId       Job ID
     * @param input       新输入 JSON
     * @return Job 引用快照
     */
    @Transactional(rollbackFor = Exception.class)
    public JobRefDTO updateJobInputRef(Long workspaceId, Long jobId, JsonNode input) {
        return ExecutionRefs.toJobRef(updateJobInput(workspaceId, jobId, input));
    }

    /**
     * 按 Job ID 查询跨模块执行快照。
     *
     * @param jobId Job ID
     * @return Job 快照；不存在时返回 null
     */
    public JobRefDTO findJobRef(Long jobId) {
        if (jobId == null) {
            return null;
        }
        return ExecutionRefs.toJobRef(jobMapper.selectById(jobId));
    }

    /** 批量读取指定执行记录的跨模块快照；空集合不查询，无写入副作用，调用方负责业务授权。 */
    public List<JobRefDTO> findJobRefs(List<Long> jobIds) {
        if (jobIds == null || jobIds.isEmpty()) return List.of();
        return jobMapper.selectList(new LambdaQueryWrapper<TbJob>().in(TbJob::getId, jobIds))
                .stream().map(ExecutionRefs::toJobRef).toList();
    }

    /**
     * 判断已认领任务是否收到取消请求，且校验当前执行令牌仍然有效。
     */
    public boolean isCancellationRequested(TbJob claimedJob) {
        if (claimedJob == null || claimedJob.getId() == null) {
            return true;
        }
        TbJob latest = jobMapper.selectById(claimedJob.getId());
        return latest == null
                || !STATUS_RUNNING.equals(blankDefault(latest.getStatus(), ""))
                || !blankDefault(claimedJob.getExecutionToken(), "")
                .equals(blankDefault(latest.getExecutionToken(), ""))
                || Boolean.TRUE.equals(latest.getCancelRequested());
    }

    /**
     * 为灵感后台批量治理构造重试输入，只保留失败或版本冲突对象。
     */
    public ObjectNode buildAdminBatchRetryInput(TbJob sourceJob) {
        ObjectNode empty = OBJECT_MAPPER.createObjectNode();
        if (sourceJob == null || sourceJob.getId() == null
                || !HotspotJobTypeEnum.ADMIN_BATCH_GOVERNANCE.getValue().equals(sourceJob.getType())) {
            return empty;
        }
        List<TbJobArtifact> retryableRows = jobArtifactMapper.selectList(new LambdaQueryWrapper<TbJobArtifact>()
                .eq(TbJobArtifact::getWorkspaceId, sourceJob.getWorkspaceId())
                .eq(TbJobArtifact::getJobId, sourceJob.getId())
                .eq(TbJobArtifact::getArtifactType, ADMIN_BATCH_RESULT_ITEM_ARTIFACT_TYPE)
                .in(TbJobArtifact::getStatus, List.of("failed", "conflict"))
                .orderByAsc(TbJobArtifact::getId));
        if (retryableRows == null || retryableRows.isEmpty()) {
            return empty;
        }

        Set<Long> retryableChannelIds = retryableRows.stream()
                .map(TbJobArtifact::getPayloadJson)
                .map(JobPayloads::parseJsonNode)
                .map(node -> node.path("channelId"))
                .filter(JsonNode::isIntegralNumber)
                .map(JsonNode::asLong)
                .filter(id -> id > 0L)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        if (retryableChannelIds.isEmpty()) {
            return empty;
        }

        ObjectNode sourceInput = JobPayloads.parseObject(sourceJob.getInputJson());
        ArrayNode retryTargets = OBJECT_MAPPER.createArrayNode();
        JsonNode sourceTargets = sourceInput.path("targets");
        if (sourceTargets.isArray()) {
            sourceTargets.forEach(target -> {
                JsonNode channelId = target.path("channelId");
                if (channelId.isIntegralNumber() && retryableChannelIds.contains(channelId.asLong())) {
                    retryTargets.add(target.deepCopy());
                }
            });
        }
        if (retryTargets.isEmpty()) {
            return empty;
        }

        ObjectNode retryInput = sourceInput.deepCopy();
        retryInput.set("targets", retryTargets);
        retryInput.put("retry_of_job_id", sourceJob.getId());
        retryInput.put("retry_target_count", retryTargets.size());
        return retryInput;
    }

    /**
     * 合并 Job 输出并更新执行状态。
     *
     * @param jobId   Job ID
     * @param status  新状态
     * @param patch   输出补丁
     * @param message 用户可见消息
     * @return 更新后的 Job 快照；不存在时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public JobRefDTO mergeJobOutputRef(Long jobId, String status, JsonNode patch, String message) {
        TbJob job = jobMapper.selectById(jobId);
        if (job == null) {
            return null;
        }
        JsonNode current = JobPayloads.parseJsonNode(job.getOutputJson());
        ObjectNode output = current != null && current.isObject() ? (ObjectNode) current : OBJECT_MAPPER.createObjectNode();
        if (patch != null && patch.isObject()) {
            patch.fields().forEachRemaining(entry -> output.set(entry.getKey(), entry.getValue()));
        }
        job.setStatus(blankDefault(status, job.getStatus()));
        job.setOutputJson(normalizeJson(jsonString(output), "outputJson"));
        job.setMessage(blankDefault(message, ""));
        job.setUpdateTime(LocalDateTime.now());
        jobMapper.updateById(job);
        return ExecutionRefs.toJobRef(jobMapper.selectById(jobId));
    }

    /**
     * 将 Job 收敛到终态并释放执行租约。
     *
     * @param jobId   Job ID
     * @param status  终态
     * @param output  最终输出
     * @param message 用户可见消息
     * @return 更新后的 Job 快照；不存在时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public JobRefDTO finishJobRef(Long jobId, String status, JsonNode output, String message) {
        TbJob job = jobMapper.selectById(jobId);
        if (job == null) {
            return null;
        }
        job.setStatus(blankDefault(status, job.getStatus()));
        job.setOutputJson(normalizeJson(jsonString(output), "outputJson"));
        job.setMessage(blankDefault(message, ""));
        job.setFinishedAt(utcNowText());
        job.setWorkerId(null);
        job.setLeaseExpiresAt(null);
        job.setLeaseOwner(null);
        job.setLeaseExpireTime(null);
        job.setLastHeartbeatTime(null);
        job.setUpdateTime(LocalDateTime.now());
        jobMapper.updateById(job);
        return ExecutionRefs.toJobRef(jobMapper.selectById(jobId));
    }

    /**
     * 将 Job 关联到生成后的文章事实。
     *
     * @param jobId          Job ID
     * @param operatorUserId 操作者用户 ID
     * @param articleId      文章 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void linkJobArticle(Long jobId, Long operatorUserId, Long articleId) {
        if (jobId == null || operatorUserId == null || articleId == null) {
            return;
        }
        TbJob job = jobMapper.selectById(jobId);
        if (job == null || !operatorUserId.equals(job.getUserId())) {
            return;
        }
        job.setArticleId(articleId);
        job.setUpdateTime(LocalDateTime.now());
        jobMapper.updateById(job);
    }

    /**
     * 记录已有 Job 快照的执行事件。
     *
     * @param job        Job 快照
     * @param type       事件类型
     * @param stage      执行阶段
     * @param message    用户可见消息
     * @param payload    事件摘要
     * @param visibility 可见性
     * @param status     事件状态
     */
    @Transactional(rollbackFor = Exception.class)
    public void appendJobEventRef(
            JobRefDTO job,
            String type,
            String stage,
            String message,
            JsonNode payload,
            String visibility,
            String status
    ) {
        appendJobEvent(toEntityRef(job), type, stage, message, payload, visibility, status);
    }

    /**
     * 记录已有 Job 快照的内联产物摘要。
     *
     * @param job          Job 快照
     * @param artifactType 产物类型
     * @param artifactName 产物名称
     * @param payload      产物定位信息
     * @param summary      产物摘要
     * @param status       产物状态
     */
    @Transactional(rollbackFor = Exception.class)
    public void addJobArtifactRef(
            JobRefDTO job,
            String artifactType,
            String artifactName,
            JsonNode payload,
            JsonNode summary,
            String status
    ) {
        addJobArtifact(toEntityRef(job), artifactType, artifactName, payload, summary, status);
    }

    /**
     * 单图编辑持原Job行锁登记唯一候选产物；重复本地恢复不能多写或替换产物。
     * @param lease 原编辑租约
     * @param candidateId 唯一内容候选ID
     * @param assetId 原不可变生成图ID
     * @param documentHash 完整候选文档摘要
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void storeImageEditArtifact(JobExecutionLeaseDTO lease, Long candidateId, Long assetId, String documentHash) {
        var job = lockExecutionLease(lease, false);
        if (!BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(job.getType())
                || candidateId == null || candidateId <= 0 || assetId == null || assetId <= 0
                || documentHash == null || !documentHash.matches("[a-f0-9]{64}")) {
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        }
        String type = BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue();
        var payload = OBJECT_MAPPER.createObjectNode().put("candidateId", candidateId.toString())
                .put("assetId", assetId.toString()).put("documentHash", documentHash);
        var existing = jobArtifactMapper.selectHandoffArtifacts(job.getWorkspaceId(), job.getId(), type);
        if (!existing.isEmpty()) {
            var artifact = existing.get(0);
            if (existing.size() != 1 || !Objects.equals(artifact.getDeleted(), 0)
                    || !Objects.equals(artifact.getCommandId(), job.getCommandId())
                    || !Objects.equals(artifact.getPayloadJson(), payload.toString())
                    || !"active".equals(artifact.getStatus())) throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
            return;
        }
        if (addJobArtifact(job, type, "单图编辑候选", payload, OBJECT_MAPPER.createObjectNode(), "active") == null) {
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        }
    }

    /**
     * 只领取图片已归档后的本地收敛租约，不增加模型尝试次数、不再入生成队列。
     * @param workspaceId 原任务空间
     * @param jobId 原专用编辑任务
     * @param commandId 内容Owner已核验的原确认定位
     * @return 专用本地租约；仍有效、已取消或终态返回null
     */
    @Transactional(rollbackFor = Exception.class)
    public JobExecutionLeaseDTO claimImageEditLocalRecovery(Long workspaceId, Long jobId, Long commandId) {
        var job = jobMapper.lockExecutionJob(workspaceId, jobId);
        if (job == null || !BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(job.getType())
                || !Objects.equals(job.getCommandId(), commandId) || job.getAccountId() != null
                || !STATUS_RUNNING.equals(job.getStatus()) || Boolean.TRUE.equals(job.getCancelRequested())
                || leaseStillValid(job)) return null;
        var command = commandApplicationService.requireCommandRef(workspaceId, commandId);
        if (!BudgetedGenerationTypeEnum.IMAGE_EDIT.getCommandType().equals(command.commandType())
                || !Objects.equals(command.operatorUserId(), job.getUserId())
                || !CommandService.STATUS_APPROVED.equals(command.status()) || command.confirmedTime() == null
                || (commandApplicationService.workspaceCreationPolicy(command) == null
                    ? command.quotaReservationId() == null : command.quotaReservationId() != null))
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        String worker = "image-edit-local:" + UUID.randomUUID();
        job.setWorkerId(worker);
        job.setLeaseOwner(worker);
        job.setExecutionToken(UUID.randomUUID().toString());
        // 恢复只有本地结算和写入，沿原来源任务的稳定短租约上限。
        String expiry = Instant.now().plusSeconds(SOURCE_JOB_TIMEOUT_SECONDS).truncatedTo(ChronoUnit.SECONDS).toString();
        job.setLeaseExpireTime(expiry);
        job.setLeaseExpiresAt(expiry);
        job.setLastHeartbeatTime(utcNowText());
        job.setMessage("原图片已归档，正在恢复编辑候选");
        requireJobUpdate(job);
        appendJobEvent(job, "job.recovered.local", EXECUTION_STAGE, job.getMessage(),
                OBJECT_MAPPER.createObjectNode(), "user", STATUS_RUNNING);
        return new JobExecutionLeaseDTO(job.getId(), job.getWorkspaceId(), job.getCommandId(), job.getUserId(),
                job.getAccountId(), job.getType(), worker, job.getExecutionToken(), job.getTraceId());
    }

    /**
     * 持租约在原 Job 锁事务内登记唯一交接材料，与发布 ready/Job 终态原子提交。
     * @param lease 原投递 Worker 租约，不能由 HTTP 提供
     * @param packageVersionId 原冻结发布包版本
     * @param payloadJson 发布 Owner 构造的固定版本清单
     * @return 原或新产物定位；同 Job 不同内容拒绝，不覆盖旧材料
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public com.pip.studio.module.execution.model.dto.JobHandoffArtifactRefDTO storeHandoffArtifact(
            JobExecutionLeaseDTO lease, Long packageVersionId, String payloadJson) {
        var job = lockExecutionLease(lease, false);
        if (!PublishJobTypeEnum.PLAN_TARGET_DELIVER.getValue().equals(job.getType())
                || packageVersionId == null || packageVersionId <= 0 || payloadJson == null
                || payloadJson.length() > JobHandoffArtifactQueryService.MAX_PAYLOAD_BYTES) {
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        }
        var payload = com.pip.studio.common.util.JsonPayloads.parseJson(payloadJson);
        if (payload == null || !payload.isObject() || !payload.path("packageVersionId").isIntegralNumber()
                || !payload.path("packageVersionId").canConvertToLong()
                || payload.path("packageVersionId").longValue() != packageVersionId
                || !payload.path("jobId").isIntegralNumber() || !payload.path("jobId").canConvertToLong()
                || payload.path("jobId").longValue() != job.getId()
                || !payload.path("workspaceId").isIntegralNumber() || !payload.path("workspaceId").canConvertToLong()
                || payload.path("workspaceId").longValue() != job.getWorkspaceId()) {
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        }
        byte[] bytes = payloadJson.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > JobHandoffArtifactQueryService.MAX_PAYLOAD_BYTES) {
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        }
        String checksum = DigestUtil.sha256Hex(bytes);
        var existing = handoffArtifacts.find(job.getWorkspaceId(), job.getId());
        if (existing != null) {
            if (!checksum.equals(existing.checksum()) || !payloadJson.equals(existing.payloadJson())
                    || !Objects.equals(job.getCommandId(), existing.commandId())) {
                throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
            }
            return existing;
        }
        var artifact = addJobArtifact(job, JobHandoffArtifactQueryService.ARTIFACT_TYPE,
                "客户端交接清单", payload, OBJECT_MAPPER.createObjectNode()
                    .put("packageVersionId", packageVersionId).put("providerVerified", false), "ready");
        if (artifact == null) throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        artifact.setPayloadJson(payloadJson);
        artifact.setChecksum(checksum);
        artifact.setSizeBytes((long) bytes.length);
        if (jobArtifactMapper.updateById(artifact) != 1) {
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        }
        return handoffArtifacts.find(job.getWorkspaceId(), job.getId());
    }

    /**
     * 追加 Job 事件。
     *
     * @param context 工作空间上下文
     * @param request 事件请求
     * @return 事件记录
     */
    @Transactional(rollbackFor = Exception.class)
    public TbJobEvent appendEvent(WorkspaceRequestContext context, JobEventAppendForm request) {
        requireWorkspaceMember(context);
        TbJob job = requireJob(context.getWorkspaceId(), request.getJobId());
        Long commandId = commandIdFromRequestOrJob(context.getWorkspaceId(), request.getCommandId(), job);
        TbJobEvent event = new TbJobEvent();
        LocalDateTime now = LocalDateTime.now();
        event.setWorkspaceId(context.getWorkspaceId());
        event.setCommandId(commandId);
        event.setJobId(job.getId());
        event.setEventSeq(request.getEventSeq() == null ? nextEventSeq(job.getId()) : request.getEventSeq());
        event.setType(truncate(request.getType().trim(), 96));
        event.setStage(truncate(blankDefault(request.getStage(), request.getType()), 96));
        event.setMessage(blankDefault(request.getMessage(), ""));
        event.setPayloadJson(normalizeJson(jsonString(request.getPayload()), "payload"));
        event.setVisibility(blankDefault(request.getVisibility(), "user"));
        event.setTraceId(blankDefault(job.getTraceId(), context.getTraceId()));
        event.setStatus(blankDefault(request.getStatus(), "recorded"));
        event.setMetaJson("{}");
        event.setCreateUserId(context.getOperatorUserId());
        event.setUpdateUserId(context.getOperatorUserId());
        event.setCreateTime(now);
        event.setUpdateTime(now);
        jobEventMapper.insert(event);
        return event;
    }

    /**
     * 追加 Job 事件并返回 HTTP 展示对象。
     *
     * @param context 工作空间上下文
     * @param request 事件请求
     * @return 事件响应
     */
    @Transactional(rollbackFor = Exception.class)
    public JobEventVO appendEventResponse(WorkspaceRequestContext context, JobEventAppendForm request) {
        rejectAccountJobHttpMutation(context, request.getJobId());
        return toJobEventVO(appendEvent(context, request));
    }

    /**
     * 添加 Job 产物。
     *
     * @param context 工作空间上下文
     * @param request 产物请求
     * @return 产物记录
     */
    @Transactional(rollbackFor = Exception.class)
    public TbJobArtifact addArtifact(WorkspaceRequestContext context, JobArtifactAddForm request) {
        if (request == null || request.getArtifactType() == null || request.getArtifactType().isBlank()
                || JobHandoffArtifactQueryService.ARTIFACT_TYPE.equals(request.getArtifactType().trim())
                || request.getArtifactType().trim().startsWith("model.workspace.")
                || request.getArtifactType().trim().startsWith("content.workbench.review.")) {
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        }
        requireWorkspaceMember(context);
        TbJob job = requireJob(context.getWorkspaceId(), request.getJobId());
        Long commandId = commandIdFromRequestOrJob(context.getWorkspaceId(), request.getCommandId(), job);
        TbJobArtifact artifact = new TbJobArtifact();
        artifact.setWorkspaceId(context.getWorkspaceId());
        artifact.setCommandId(commandId);
        artifact.setJobId(job.getId());
        artifact.setArtifactType(request.getArtifactType().trim());
        artifact.setArtifactName(blankDefault(request.getArtifactName(), request.getArtifactType()));
        String storageKind = normalizeArtifactStorageKind(request.getStorageKind());
        artifact.setStorageKind(storageKind);
        artifact.setStorageKey(normalizeArtifactStorageKey(storageKind, request.getStorageKey()));
        artifact.setContentType(truncate(blankDefault(request.getContentType(), artifactContentType(storageKind)), 128));
        artifact.setChecksum(normalizeArtifactChecksum(request.getChecksum()));
        artifact.setSizeBytes(request.getSizeBytes() == null ? 0L : request.getSizeBytes());
        artifact.setPayloadJson(normalizeJson(request.getPayloadJson(), "payloadJson"));
        artifact.setSummaryJson(normalizeJson(request.getSummaryJson(), "summaryJson"));
        artifact.setStatus(truncate(blankDefault(request.getStatus(), "active"), 32));
        artifact.setMetaJson("{}");
        artifact.setCreateUserId(context.getOperatorUserId());
        artifact.setUpdateUserId(context.getOperatorUserId());
        jobArtifactMapper.insert(artifact);
        appendSystemEvent(context, job, "job.artifact.created", "Job 产物已记录");
        return artifact;
    }

    /**
     * 添加 Job 产物并返回 HTTP 展示对象。
     *
     * @param context 工作空间上下文
     * @param request 产物请求
     * @return 产物响应
     */
    @Transactional(rollbackFor = Exception.class)
    public JobArtifactVO addArtifactResponse(WorkspaceRequestContext context, JobArtifactAddForm request) {
        rejectAccountJobHttpMutation(context, request.getJobId());
        return toJobArtifactVO(addArtifact(context, request));
    }

    /**
     * 记录已有 Job 的执行事件。
     *
     * @param job        Job 记录
     * @param type       事件类型
     * @param stage      执行阶段
     * @param message    用户可见消息
     * @param payload    事件摘要
     * @param visibility 可见性
     * @param status     事件状态
     * @return 事件记录；Job 缺少 workspace 或操作者时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public TbJobEvent appendJobEvent(
            TbJob job,
            String type,
            String stage,
            String message,
            JsonNode payload,
            String visibility,
            String status
    ) {
        TbJob persisted = recordableJob(job, type);
        if (persisted == null) {
            return null;
        }
        TbJobEvent event = new TbJobEvent();
        LocalDateTime now = LocalDateTime.now();
        event.setWorkspaceId(persisted.getWorkspaceId());
        event.setCommandId(commandIdFromJob(persisted));
        event.setJobId(persisted.getId());
        event.setEventSeq(nextEventSeq(persisted.getId()));
        event.setType(truncate(type.trim(), 96));
        event.setStage(truncate(blankDefault(stage, type), 96));
        event.setMessage(truncate(blankDefault(message, ""), 1024));
        event.setPayloadJson(normalizeJson(jsonString(payload), "payload"));
        event.setVisibility(truncate(blankDefault(visibility, "user"), 32));
        event.setTraceId(blankDefault(persisted.getTraceId(), ""));
        event.setStatus(truncate(blankDefault(status, "recorded"), 32));
        event.setMetaJson("{}");
        event.setCreateUserId(persisted.getUserId());
        event.setUpdateUserId(persisted.getUserId());
        event.setCreateTime(now);
        event.setUpdateTime(now);
        jobEventMapper.insert(event);
        return event;
    }

    /**
     * 记录已有 Job 的内联产物摘要。
     *
     * @param job          Job 记录
     * @param artifactType 产物类型
     * @param artifactName 产物名称
     * @param payload      产物定位信息
     * @param summary      产物摘要
     * @param status       产物状态
     * @return 产物记录；Job 缺少 workspace 或操作者时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public TbJobArtifact addJobArtifact(
            TbJob job,
            String artifactType,
            String artifactName,
            JsonNode payload,
            JsonNode summary,
            String status
    ) {
        TbJob persisted = recordableJob(job, artifactType);
        if (persisted == null) {
            return null;
        }
        String payloadJson = normalizeJson(jsonString(payload), "payloadJson");
        TbJobArtifact artifact = new TbJobArtifact();
        artifact.setWorkspaceId(persisted.getWorkspaceId());
        artifact.setCommandId(commandIdFromJob(persisted));
        artifact.setJobId(persisted.getId());
        artifact.setArtifactType(truncate(artifactType.trim(), 64));
        artifact.setArtifactName(truncate(blankDefault(artifactName, artifactType), 255));
        artifact.setStorageKind("inline");
        artifact.setStorageKey("");
        artifact.setContentType("application/json");
        artifact.setChecksum("");
        artifact.setSizeBytes((long) payloadJson.getBytes(StandardCharsets.UTF_8).length);
        artifact.setPayloadJson(payloadJson);
        artifact.setSummaryJson(normalizeJson(jsonString(summary), "summaryJson"));
        artifact.setStatus(truncate(blankDefault(status, "active"), 32));
        artifact.setMetaJson("{}");
        artifact.setCreateUserId(persisted.getUserId());
        artifact.setUpdateUserId(persisted.getUserId());
        jobArtifactMapper.insert(artifact);
        return artifact;
    }

    /**
     * 批量记录对象级 Job 结果。每个结果独立成一条 Artifact，供数据库分页和筛选读取。
     */
    @Transactional(rollbackFor = Exception.class)
    public List<TbJobArtifact> addJobArtifactRows(
            TbJob job,
            String artifactType,
            String artifactNamePrefix,
            List<? extends JsonNode> rows
    ) {
        TbJob persisted = recordableJob(job, artifactType);
        if (persisted == null || rows == null || rows.isEmpty()) {
            return List.of();
        }
        String normalizedType = truncate(artifactType == null ? "" : artifactType.trim(), 64);
        if (normalizedType.isBlank()) {
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID, "artifactType 不能为空");
        }
        List<TbJobArtifact> artifacts = new ArrayList<>(rows.size());
        for (int index = 0; index < rows.size(); index++) {
            JsonNode row = rows.get(index);
            String payloadJson = normalizeJson(jsonString(row), "payloadJson");
            TbJobArtifact artifact = new TbJobArtifact();
            artifact.setId(IdWorker.getId());
            artifact.setWorkspaceId(persisted.getWorkspaceId());
            artifact.setCommandId(commandIdFromJob(persisted));
            artifact.setJobId(persisted.getId());
            artifact.setArtifactType(normalizedType);
            artifact.setArtifactName(truncate(
                    blankDefault(artifactNamePrefix, normalizedType) + " #" + (index + 1),
                    255
            ));
            artifact.setStorageKind("inline");
            artifact.setStorageKey("");
            artifact.setContentType("application/json");
            artifact.setChecksum("");
            artifact.setSizeBytes((long) payloadJson.getBytes(StandardCharsets.UTF_8).length);
            artifact.setPayloadJson(payloadJson);
            artifact.setSummaryJson(payloadJson);
            artifact.setStatus(truncate(blankDefault(row == null ? "" : row.path("status").asText(""), "unknown"), 32));
            artifact.setMetaJson("{}");
            artifact.setCreateUserId(persisted.getUserId());
            artifact.setUpdateUserId(persisted.getUserId());
            artifacts.add(artifact);
        }
        for (int from = 0; from < artifacts.size(); from += 200) {
            int to = Math.min(artifacts.size(), from + 200);
            jobArtifactMapper.insertBatch(artifacts.subList(from, to));
        }
        return List.copyOf(artifacts);
    }

    /**
     * 查询 Job 详情。
     *
     * @param workspaceId    工作空间 ID
     * @param jobId          Job ID
     * @param operatorUserId 操作者用户 ID
     * @return Job 详情
     */
    public JobDetail getJobDetail(Long workspaceId, Long jobId, Long operatorUserId) {
        requireWorkspaceMember(workspaceId, operatorUserId);
        TbJob job = requireJob(workspaceId, jobId);
        if (OperationImportJobService.TYPE.equals(job.getType())) {
            workspaceApplicationService.requirePermission(workspaceId, operatorUserId, WorkspacePermissionEnum.OPERATION_READ);
        }
        if ((isAssistantJob(job.getType()) || OperationImportJobService.TYPE.equals(job.getType()))
                && !Objects.equals(job.getUserId(), operatorUserId)) {
            throw new BusinessException(Code.JOB_NOT_FOUND);
        }
        if (AccountJobTypeEnum.isAccountJob(job.getType())) {
            workspaceApplicationService.requirePermission(workspaceId, operatorUserId, WorkspacePermissionEnum.ACCOUNT_READ);
        }
        if (PublishJobTypeEnum.isPublishJob(job.getType()) || LegacyPublishJobTypeEnum.contains(job.getType())) {
            workspaceApplicationService.requirePermission(workspaceId, operatorUserId, WorkspacePermissionEnum.PUBLISH_READ);
        }
        if (ContentJobTypeEnum.isContentJob(job.getType()) || BudgetedGenerationTypeEnum.isJob(job.getType())) {
            workspaceApplicationService.requirePermission(workspaceId, operatorUserId, WorkspacePermissionEnum.CONTENT_READ);
        }
        List<TbJobEvent> events = jobEventMapper.selectList(new LambdaQueryWrapper<TbJobEvent>()
                .eq(TbJobEvent::getWorkspaceId, workspaceId)
                .eq(TbJobEvent::getJobId, jobId)
                .orderByAsc(TbJobEvent::getEventSeq)
                .orderByAsc(TbJobEvent::getCreateTime)
                .orderByAsc(TbJobEvent::getId));
        List<TbJobArtifact> artifacts = jobArtifactMapper.selectList(new LambdaQueryWrapper<TbJobArtifact>()
                .eq(TbJobArtifact::getWorkspaceId, workspaceId)
                .eq(TbJobArtifact::getJobId, jobId)
                .ne(TbJobArtifact::getArtifactType, ADMIN_BATCH_RESULT_ITEM_ARTIFACT_TYPE)
                .orderByAsc(TbJobArtifact::getCreateTime)
                .orderByAsc(TbJobArtifact::getId));
        return JobDetail.builder()
                .job(toJobVO(job))
                .events(events.stream().map(this::toJobEventVO).toList())
                .artifacts(artifacts.stream().map(this::toJobArtifactVO).toList())
                .build();
    }

    /**
     * 查询 Job 详情并返回 HTTP 展示对象。
     *
     * @param workspaceId    工作空间 ID
     * @param jobId          Job ID
     * @param operatorUserId 操作者用户 ID
     * @return Job 详情响应
     */
    public JobDetailVO getJobDetailResponse(Long workspaceId, Long jobId, Long operatorUserId) {
        JobDetail detail = getJobDetail(workspaceId, jobId, operatorUserId);
        return JobDetailVO.builder()
                .job(detail.getJob())
                .events(detail.getEvents())
                .artifacts(detail.getArtifacts())
                .build();
    }

    /**
     * 批量查询 Job 事件摘要，用于任务列表展示 JobEvent 事实。
     *
     * @param workspaceId    工作空间 ID
     * @param jobIds         Job ID 集合
     * @param operatorUserId 操作者用户 ID
     * @return Job 事件摘要列表
     */
    public List<JobEventSummary> summarizeJobEvents(Long workspaceId, Collection<Long> jobIds, Long operatorUserId) {
        if (workspaceId == null || jobIds == null || jobIds.isEmpty()) {
            return List.of();
        }
        List<Long> normalizedJobIds = jobIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (normalizedJobIds.isEmpty()) {
            return List.of();
        }
        requireWorkspaceMember(workspaceId, operatorUserId);
        List<TbJobEvent> events = jobEventMapper.selectList(new LambdaQueryWrapper<TbJobEvent>()
                .eq(TbJobEvent::getWorkspaceId, workspaceId)
                .in(TbJobEvent::getJobId, normalizedJobIds)
                .orderByAsc(TbJobEvent::getJobId)
                .orderByAsc(TbJobEvent::getEventSeq)
                .orderByAsc(TbJobEvent::getCreateTime)
                .orderByAsc(TbJobEvent::getId));
        Map<Long, MutableJobEventSummary> mutableSummaries = new HashMap<>();
        for (TbJobEvent event : events) {
            if (event == null || event.getJobId() == null) {
                continue;
            }
            mutableSummaries.computeIfAbsent(event.getJobId(), MutableJobEventSummary::new).accept(event);
        }
        return normalizedJobIds.stream()
                .map(mutableSummaries::get)
                .filter(Objects::nonNull)
                .map(MutableJobEventSummary::toSummary)
                .toList();
    }

    /**
     * 统计指定文章仍在排队或执行中的 Job 数量。
     *
     * @param articleIds 文章 ID 集合
     * @return 活动 Job 数量
     */
    public long countActiveArticleJobs(Collection<Long> articleIds) {
        List<Long> normalizedArticleIds = normalizeIds(articleIds);
        if (normalizedArticleIds.isEmpty()) {
            return 0;
        }
        return jobMapper.selectCount(new LambdaQueryWrapper<TbJob>()
                .in(TbJob::getArticleId, normalizedArticleIds)
                .in(TbJob::getStatus, List.of(STATUS_QUEUED, STATUS_RUNNING)));
    }

    /**
     * 查询明确空间内仍在执行的创作引用；调用方须持有对应 Brief/作品锁防止并发启动。
     * @param context 当前空间与操作者，复查内容写权限
     * @param briefId 对应草稿 ID
     * @param contentItemId 可选作品 ID
     * @return 是否存在排队或运行中的来源读取、分析、生成或编辑任务
     */
    public boolean hasActiveCreativeRecordJobs(WorkspaceRequestContext context, Long briefId, Long contentItemId) {
        requireWorkspaceMember(context);
        workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_WRITE);
        if (briefId == null || briefId <= 0 || contentItemId != null && contentItemId <= 0)
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        return jobMapper.hasActiveCreativeRecordJobs(context.getWorkspaceId(), briefId, contentItemId);
    }

    /**
     * 统计用户仍在排队或执行中的文章生成 Job 数量。
     *
     * @param operatorUserId 操作者用户 ID
     * @return 活动文章生成 Job 数量
     */
    public long countUserActiveArticleGenerationJobs(Long operatorUserId) {
        if (operatorUserId == null) {
            return 0;
        }
        return jobMapper.selectCount(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getUserId, operatorUserId)
                .eq(TbJob::getType, TASK_TYPE_ARTICLE_GENERATE)
                .in(TbJob::getStatus, List.of(STATUS_QUEUED, STATUS_RUNNING)));
    }

    /**
     * 查询工作空间可见根任务列表并返回跨模块任务行快照。
     *
     * @param workspaceId 工作空间 ID
     * @param accountId   平台账号 ID，为空时不过滤账号
     * @param limit       数量限制
     * @return 任务行快照列表
     */
    public List<JobTaskRowDTO> listWorkspaceTaskRows(Long workspaceId, Long accountId, Integer limit) {
        if (workspaceId == null) {
            return List.of();
        }
        LambdaQueryWrapper<TbJob> query = new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getWorkspaceId, workspaceId)
                .in(TbJob::getType, DASHBOARD_VISIBLE_TASK_TYPES)
                .orderByDesc(TbJob::getCreateTime)
                .orderByDesc(TbJob::getId)
                .last("limit " + Math.max(1, limit == null ? 10 : limit));
        if (accountId != null) {
            query.eq(TbJob::getAccountId, accountId);
        }
        return jobMapper.selectList(query).stream()
                .map(this::toTaskRow)
                .toList();
    }

    /**
     * 统计工作空间仍在排队或执行中的文章生成 Job 数量。
     *
     * @param workspaceId 工作空间 ID
     * @return 活动文章生成 Job 数量
     */
    public long countWorkspaceActiveArticleGenerationJobs(Long workspaceId) {
        if (workspaceId == null) {
            return 0L;
        }
        Long count = jobMapper.selectCount(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getWorkspaceId, workspaceId)
                .eq(TbJob::getType, TASK_TYPE_ARTICLE_GENERATE)
                .in(TbJob::getStatus, List.of(STATUS_QUEUED, STATUS_RUNNING)));
        return count == null ? 0L : count;
    }

    /**
     * 删除指定用户文章关联的 Job 记录。
     *
     * @param operatorUserId 操作者用户 ID
     * @param articleIds     文章 ID 集合
     * @return 删除数量
     */
    public int deleteArticleJobsByArticleIds(Long operatorUserId, Collection<Long> articleIds) {
        List<Long> normalizedArticleIds = normalizeIds(articleIds);
        if (operatorUserId == null || normalizedArticleIds.isEmpty()) {
            return 0;
        }
        return jobMapper.delete(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getUserId, operatorUserId)
                .in(TbJob::getArticleId, normalizedArticleIds));
    }

    private JobTaskRowDTO toTaskRow(TbJob task) {
        return JobTaskRowDTO.builder()
                .id(task.getId())
                .jobId(task.getId())
                .workspaceId(task.getWorkspaceId())
                .type(blank(task.getType()))
                .displayType(localizeTaskType(task.getType()))
                .status(blank(task.getStatus()))
                .statusLabel(localizeTaskStatus(task.getStatus()))
                .message(blank(task.getMessage()))
                .updatedAt(formatDateTime(task.getUpdateTime()))
                .articleId(task.getArticleId())
                .job(JobTaskRowJobDTO.builder()
                        .jobId(task.getId())
                        .workspaceId(task.getWorkspaceId())
                        .eventCount(0L)
                        .build())
                .build();
    }

    private String blank(String value) {
        return value == null ? "" : value.trim();
    }

    private String formatDateTime(LocalDateTime value) {
        return value == null ? "" : DATE_TIME_FORMATTER.format(value);
    }

    private String localizeTaskType(String type) {
        if (OperationImportJobService.TYPE.equals(type)) return "运营报表导入";
        if (ContentJobTypeEnum.isGeneration(type)) {
            return ContentJobTypeEnum.IMAGE_GENERATE.getValue().equals(type)
                    ? ContentJobTypeEnum.IMAGE_GENERATE.getDesc() : ContentJobTypeEnum.ARTICLE_GENERATE.getDesc();
        }
        if (ContentJobTypeEnum.isSourceResolution(type)) {
            return ContentJobTypeEnum.SOURCE_RESOLVE.getDesc();
        }
        if (AccountJobTypeEnum.isAccountJob(type)) {
            return AccountJobTypeEnum.CONNECTION.getDesc();
        }
        if (HotspotJobTypeEnum.isHotspotJobType(type)) {
            return HotspotJobTypeEnum.descOrRaw(type);
        }
        return switch (blank(type)) {
            case "article_generate" -> "文章生成";
            case "sticker_publish" -> "贴图生成";
            case "article_cover_generate" -> "封面生成";
            case "article_inline_image_generate" -> "配图生成";
            case "publish_article" -> "发布执行";
            default -> blank(type);
        };
    }

    private String localizeTaskStatus(String status) {
        return switch (blank(status)) {
            case "queued" -> "排队中";
            case "running" -> "处理中";
            case "completed" -> "已完成";
            case "failed", "error" -> "失败";
            case "canceled" -> "已取消";
            default -> blank(status);
        };
    }

    private TbJob requireJob(Long workspaceId, Long jobId) {
        TbJob job = jobMapper.selectOne(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getWorkspaceId, workspaceId)
                .eq(TbJob::getId, jobId)
                .last("limit 1"));
        if (job == null) {
            throw new BusinessException(Code.JOB_NOT_FOUND);
        }
        return job;
    }

    private void rejectAccountJobHttpMutation(WorkspaceRequestContext context, Long jobId) {
        requireWorkspaceMember(context);
        String type = requireJob(context.getWorkspaceId(), jobId).getType();
        if (ASSISTANT_JOB.equals(type) || OperationImportJobService.TYPE.equals(type)
                || AccountJobTypeEnum.isAccountJob(type) || ContentJobTypeEnum.isContentJob(type) || BudgetedGenerationTypeEnum.isJob(type)
                || LegacyPublishJobTypeEnum.contains(type)
                || PublishJobTypeEnum.isPublishJob(type)) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
    }

    private JobVO toJobVO(TbJob job) {
        return JobVO.builder()
                .jobId(job.getId())
                .workspaceId(job.getWorkspaceId())
                .commandId(job.getCommandId())
                .parentJobId(job.getParentJobId())
                .jobKey(job.getJobKey())
                .traceId(job.getTraceId())
                .userId(job.getUserId())
                .accountId(job.getAccountId())
                .articleId(job.getArticleId())
                .jobType(job.getType())
                .status(job.getStatus())
                .inputJson(job.getInputJson())
                .outputJson(job.getOutputJson())
                .message(job.getMessage())
                .attempts(job.getAttempts())
                .maxAttempts(job.getMaxAttempts())
                .timeoutSeconds(job.getTimeoutSeconds())
                .createTime(job.getCreateTime())
                .updateTime(job.getUpdateTime())
                .build();
    }

    private JobEventVO toJobEventVO(TbJobEvent event) {
        return JobEventVO.builder()
                .eventId(event.getId())
                .jobId(event.getJobId())
                .commandId(event.getCommandId())
                .eventSeq(event.getEventSeq())
                .type(event.getType())
                .stage(event.getStage())
                .status(event.getStatus())
                .message(event.getMessage())
                .payload(JobPayloads.parseJsonNode(event.getPayloadJson()))
                .createdAt(event.getCreateTime())
                .visibility(event.getVisibility())
                .traceId(event.getTraceId())
                .build();
    }

    private JobArtifactVO toJobArtifactVO(TbJobArtifact artifact) {
        return JobArtifactVO.builder()
                .artifactId(artifact.getId())
                .jobId(artifact.getJobId())
                .commandId(artifact.getCommandId())
                .artifactType(artifact.getArtifactType())
                .artifactName(artifact.getArtifactName())
                .storageKind(artifact.getStorageKind())
                .storageKey(artifact.getStorageKey())
                .contentType(artifact.getContentType())
                .checksum(artifact.getChecksum())
                .sizeBytes(artifact.getSizeBytes())
                .payloadJson(artifact.getPayloadJson())
                .summaryJson(artifact.getSummaryJson())
                .status(artifact.getStatus())
                .build();
    }

    private TbJob findByJobKey(Long workspaceId, String jobKey) {
        return jobMapper.selectOne(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getWorkspaceId, workspaceId)
                .eq(TbJob::getJobKey, jobKey)
                .last("limit 1"));
    }

    private Map<String, TbJob> jobsByKey(Long workspaceId, Collection<String> jobKeys) {
        if (workspaceId == null || jobKeys == null || jobKeys.isEmpty()) {
            return Map.of();
        }
        List<TbJob> jobs = jobMapper.selectList(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getWorkspaceId, workspaceId)
                .in(TbJob::getJobKey, jobKeys));
        if (jobs == null || jobs.isEmpty()) {
            return Map.of();
        }
        return jobs.stream()
                .filter(job -> job != null && !blankDefault(job.getJobKey(), "").isBlank())
                .collect(java.util.stream.Collectors.toMap(
                        TbJob::getJobKey,
                        job -> job,
                        (left, right) -> left,
                        LinkedHashMap::new
                ));
    }

    private TbJobEvent createdEvent(WorkspaceRequestContext context, TbJob job) {
        TbJobEvent event = new TbJobEvent();
        event.setId(IdWorker.getId());
        event.setWorkspaceId(context.getWorkspaceId());
        event.setCommandId(job.getCommandId());
        event.setJobId(job.getId());
        event.setEventSeq(1L);
        event.setType("job.created");
        event.setStage("job.created");
        event.setMessage("Job 已提交");
        event.setPayloadJson("{}");
        event.setVisibility("system");
        event.setTraceId(blankDefault(job.getTraceId(), context.getTraceId()));
        event.setStatus("recorded");
        event.setMetaJson("{}");
        event.setCreateUserId(context.getOperatorUserId());
        event.setUpdateUserId(context.getOperatorUserId());
        return event;
    }

    /** 复用提交后投递，避免任务中心创建的后继 Job 在事务提交前被领取。 */
    void enqueueAfterCommit(TbJob job) {
        if (job != null && isAssistantJob(job.getType())) return;
        if (job == null || job.getId() == null || !STATUS_QUEUED.equals(blankDefault(job.getStatus(), ""))) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            jobQueueDispatchService.enqueue(job);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                jobQueueDispatchService.enqueue(job);
            }
        });
    }

    private void enqueueAfterCommit(Collection<TbJob> jobs) {
        if (jobs == null || jobs.isEmpty()) {
            return;
        }
        List<TbJob> queuedJobs = jobs.stream()
                .filter(job -> job != null
                        && job.getId() != null
                        && STATUS_QUEUED.equals(blankDefault(job.getStatus(), "")))
                .toList();
        if (queuedJobs.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            jobQueueDispatchService.enqueueAll(queuedJobs);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                jobQueueDispatchService.enqueueAll(queuedJobs);
            }
        });
    }

    private List<Long> normalizeIds(Collection<Long> ids) {
        if (ids == null) {
            return List.of();
        }
        return ids.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    private Long commandIdFromRequestOrJob(Long workspaceId, Long requestCommandId, TbJob job) {
        Long commandId = requestCommandId == null ? job.getCommandId() : requestCommandId;
        if (commandId != null) {
            CommandRefDTO command = commandApplicationService.requireCommandRef(workspaceId, commandId);
            return command == null ? null : command.commandId();
        }
        return null;
    }

    private Long commandIdFromJob(TbJob job) {
        if (job.getCommandId() == null) {
            return null;
        }
        CommandRefDTO command = commandApplicationService.requireCommandRef(job.getWorkspaceId(), job.getCommandId());
        return command == null ? null : command.commandId();
    }

    private TbJob recordableJob(TbJob job, String type) {
        if (job == null || job.getId() == null || job.getWorkspaceId() == null || job.getUserId() == null
                || type == null || type.isBlank()) {
            return null;
        }
        TbJob persisted = jobMapper.selectById(job.getId());
        if (persisted == null || persisted.getWorkspaceId() == null || persisted.getUserId() == null
                || !job.getWorkspaceId().equals(persisted.getWorkspaceId())) {
            return null;
        }
        return persisted;
    }

    private TbJob toEntityRef(JobRefDTO job) {
        if (job == null || job.jobId() == null) {
            return null;
        }
        TbJob ref = new TbJob();
        ref.setId(job.jobId());
        ref.setWorkspaceId(job.workspaceId());
        ref.setCommandId(job.commandId());
        ref.setTraceId(job.traceId());
        ref.setUserId(job.userId());
        ref.setArticleId(job.articleId());
        return ref;
    }

    private Long nextEventSeq(Long jobId) {
        Long count = jobEventMapper.selectCount(new LambdaQueryWrapper<TbJobEvent>()
                .eq(TbJobEvent::getJobId, jobId));
        return count + 1;
    }

    private void appendSystemEvent(WorkspaceRequestContext context, TbJob job, String type, String message) {
        TbJobEvent event = new TbJobEvent();
        LocalDateTime now = LocalDateTime.now();
        event.setWorkspaceId(context.getWorkspaceId());
        event.setCommandId(job.getCommandId());
        event.setJobId(job.getId());
        event.setEventSeq(nextEventSeq(job.getId()));
        event.setType(type);
        event.setStage(type);
        event.setMessage(message);
        event.setPayloadJson("{}");
        event.setVisibility("system");
        event.setTraceId(blankDefault(job.getTraceId(), context.getTraceId()));
        event.setStatus("recorded");
        event.setMetaJson("{}");
        event.setCreateUserId(context.getOperatorUserId());
        event.setUpdateUserId(context.getOperatorUserId());
        event.setCreateTime(now);
        event.setUpdateTime(now);
        jobEventMapper.insert(event);
    }

    private void requireWorkspaceMember(WorkspaceRequestContext context) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        requireWorkspaceMember(context.getWorkspaceId(), context.getOperatorUserId());
    }

    private void requireWorkspaceMember(Long workspaceId, Long operatorUserId) {
        if (!workspaceApplicationService.isActiveMember(workspaceId, operatorUserId)
                && !workspaceApplicationService.isSystemWorkspaceOperator(workspaceId, operatorUserId)) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
    }

    public void requireSystemTaskOperator(Long workspaceId, Long operatorUserId) {
        if (!workspaceApplicationService.isSystemWorkspaceOperator(workspaceId, operatorUserId)) {
            throw new BusinessException(Code.INSP_ADMIN_FORBIDDEN);
        }
    }

    /** 调用方事务内锁定仍有效的管理员任务，防止取消或失去租约后提交治理变更。 */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public JobRefDTO lockRunningAdminJob(Long jobId, String executionToken, Long workspaceId, Long operatorUserId) {
        requireSystemTaskOperator(workspaceId, operatorUserId);
        if (jobId == null || executionToken == null || executionToken.isBlank()) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "检测任务已失效，请重新检测");
        }
        TbJob job = jobMapper.selectOne(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getId, jobId)
                .eq(TbJob::getWorkspaceId, workspaceId)
                .eq(TbJob::getUserId, operatorUserId)
                .eq(TbJob::getStatus, "running")
                .eq(TbJob::getExecutionToken, executionToken)
                .eq(TbJob::getCancelRequested, false)
                .apply("NULLIF(f_lease_expires_at, '')::timestamptz > clock_timestamp()")
                .last("FOR UPDATE"));
        if (job == null) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "检测任务已取消或租约失效，未启用渠道");
        }
        return ExecutionRefs.toJobRef(job);
    }

    private String normalizeArtifactStorageKind(String value) {
        String storageKind = blankDefault(value, "inline");
        if (!ALLOWED_ARTIFACT_STORAGE_KINDS.contains(storageKind)) {
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        }
        return storageKind;
    }

    private String normalizeArtifactStorageKey(String storageKind, String value) {
        String storageKey = blankDefault(value, "");
        if ("inline".equals(storageKind) || "database".equals(storageKind)) {
            if (!storageKey.isBlank()) {
                throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
            }
            return "";
        }
        if (storageKey.isBlank()) {
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        }
        if (storageKey.startsWith("/") || storageKey.matches("^[A-Za-z]:.*") || storageKey.contains("..")
                || storageKey.contains("\\") || storageKey.contains("//") || !ARTIFACT_STORAGE_KEY_PATTERN.matcher(storageKey).matches()) {
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        }
        return storageKey;
    }

    private String normalizeArtifactChecksum(String value) {
        String checksum = blankDefault(value, "");
        if (checksum.isBlank()) {
            return "";
        }
        if (!checksum.matches("[A-Za-z0-9:_-]{1,128}")) {
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        }
        return checksum;
    }

    private String artifactContentType(String storageKind) {
        return "inline".equals(storageKind) || "database".equals(storageKind) ? "application/json" : "";
    }

    private String normalizeJson(String value, String fieldName) {
        String text = blankDefault(value, "{}");
        try {
            OBJECT_MAPPER.readTree(text);
            return text;
        } catch (Exception ex) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private String jsonString(JsonNode node) {
        return node == null || node.isNull() ? "{}" : node.toString();
    }

    private String blankDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    private String utcNowText() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    private final class MutableJobEventSummary {

        private final Long jobId;
        private long eventCount;
        private Long lastEventSeq;
        private TbJobEvent latestEvent;

        private MutableJobEventSummary(Long jobId) {
            this.jobId = jobId;
        }

        private void accept(TbJobEvent event) {
            eventCount++;
            Long eventSeq = event.getEventSeq();
            if (latestEvent == null || eventSeq == null || lastEventSeq == null || eventSeq >= lastEventSeq) {
                lastEventSeq = eventSeq;
                latestEvent = event;
            }
        }

        private JobEventSummary toSummary() {
            return JobEventSummary.builder()
                    .jobId(jobId)
                    .eventCount(eventCount)
                    .lastEventSeq(lastEventSeq)
                    .latestEvent(toJobEventVO(latestEvent))
                    .build();
        }
    }
}
