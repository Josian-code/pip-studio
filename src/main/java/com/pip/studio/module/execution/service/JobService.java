package com.pip.studio.module.execution.service;

import com.pip.studio.module.execution.model.dto.JobDetail;
import com.pip.studio.module.execution.model.dto.JobEventSummary;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.dto.JobTaskRowDTO;
import com.pip.studio.module.execution.model.dto.JobTaskRowJobDTO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.exception.BusinessException;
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
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Job 执行底座用例服务，现阶段以 tb_job 作为 Job 主表。
 */
@Service
@RequiredArgsConstructor
public class JobService {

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
    /**
     * 工作台可展示的 Job 类型集合。
     */
    private static final List<String> DASHBOARD_VISIBLE_TASK_TYPES = Stream.concat(
            Stream.of(TASK_TYPE_ARTICLE_GENERATE),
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

    private final TbJobMapper jobMapper;
    private final TbJobEventMapper jobEventMapper;
    private final TbJobArtifactMapper jobArtifactMapper;
    private final WorkspaceService workspaceApplicationService;
    private final CommandService commandApplicationService;
    private final JobQueueDispatchService jobQueueDispatchService;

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
        job.setType(request.getJobType().trim());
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
            if (request == null
                    || request.getJobType() == null
                    || request.getJobType().isBlank()
                    || request.getJobKey() == null
                    || request.getJobKey().isBlank()) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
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
            job.setType(request.getJobType().trim());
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

    private void enqueueAfterCommit(TbJob job) {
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
