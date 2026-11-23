package com.pip.studio.module.inspiration.service.hotspot;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.enums.HotspotCollectModeEnum;
import com.pip.studio.common.enums.HotspotCollectRecordStatusEnum;
import com.pip.studio.common.enums.HotspotCollectTriggerTypeEnum;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.enums.HotspotRateLimitScopeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.common.util.RegistrableDomainNames;
import com.pip.studio.common.telemetry.HotspotCollectionTelemetry;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.external.hotspot.HotspotConfiguredEndpointResolver;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotCollectExecutionContext;
import com.pip.studio.module.inspiration.model.vo.HotspotChannelRetryVO;
import com.pip.studio.module.inspiration.model.vo.HotspotRefreshVO;
import com.pip.studio.module.inspiration.model.dto.HotspotSourceValidationResult;
import com.pip.studio.module.inspiration.service.ops.HotspotRealtimeCacheWriter;
import com.pip.studio.module.inspiration.service.ops.HotspotRateLimitService;
import com.pip.studio.module.inspiration.service.ops.HotspotWebSubLifecycleService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

/**
 * 热点刷新编排服务，按 v1.2.1 的 channel / collect record 模型提交和执行采集。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class HotspotRefreshOrchestrationService {

    /**
     * 失败渠道重试默认提交数量。
     */
    private static final int DEFAULT_FAILED_CHANNEL_RETRY_LIMIT = 20;
    /**
     * 失败渠道重试单次最大提交数量。
     */
    private static final int MAX_FAILED_CHANNEL_RETRY_LIMIT = 50;
    /**
     * 热点刷新 Job 类型，由 execution 队列统一调度。
     */
    private static final String JOB_TYPE_HOTSPOT_REFRESH = HotspotJobTypeEnum.GLOBAL_REFRESH.getValue();
    /**
     * 全球热点刷新动作标识。
     */
    private static final String ACTION_REFRESH_GLOBAL_HOTSPOTS = "refreshGlobalHotspots";
    /**
     * 单渠道热点刷新动作标识。
     */
    private static final String ACTION_REFRESH_HOTSPOT_CHANNEL = "refreshHotspotChannel";
    private static final String ACTION_ADMIN_COLLECT_CHANNEL = "adminCollectHotspotChannel";
    private static final String ACTION_VALIDATE_ENABLE_CHANNEL = "validateAndEnableHotspotChannel";
    /**
     * 管理后台联网验证动作，不写入渠道事实。
     */
    private static final String ACTION_VALIDATE_HOTSPOT_CHANNEL = "validateHotspotChannel";
    /**
     * 管理后台恢复采集动作，执行器仍走标准采集持久化链路。
     */
    private static final String ACTION_RECOVER_HOTSPOT_CHANNEL = "recoverHotspotChannel";
    /**
     * 热点采集 Command 类型。
     */
    private static final String COMMAND_TYPE_COLLECT_HOTSPOTS = "inspiration.collect_hotspots";
    /**
     * 热点刷新 Job 超时时间，单位秒。
     */
    private static final int GLOBAL_REFRESH_JOB_TIMEOUT_SECONDS = 900;
    /**
     * 数据库领取到期渠道后的短期调度预约，避免多实例重复创建 Job。
     */
    private static final int SCHEDULER_CLAIM_LEASE_SECONDS = 120;
    /**
     * 领取后未成功创建 Job 时的快速重试间隔。
     */
    private static final int SCHEDULER_CLAIM_RETRY_SECONDS = 15;
    /**
     * 集群内排队和执行中的热点刷新 Job 总上限，避免调度连续扫描制造无界积压。
     */
    private static final int MAX_ACTIVE_HOTSPOT_JOBS = 512;
    /**
     * 可正常参与调度的渠道状态。
     */
    private static final String STATUS_ACTIVE = "active";
    /**
     * 受限但仍可保留调度语义的渠道状态。
     */
    private static final String STATUS_RESTRICTED = "restricted";
    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationCollectRecordMapper collectRecordMapper;
    private final HotspotSourceFetchService sourceFetchService;
    private final HotspotPersistenceService persistenceService;
    private final CommandService commandApplicationService;
    private final JobService jobApplicationService;
    private final ObjectProvider<RedissonClient> redissonClientProvider;
    private final HotspotRealtimeCacheWriter realtimeCacheWriter;
    private final HotspotRateLimitService rateLimitService;
    private final HotspotChannelConfigGuard channelConfigGuard;
    private final HotspotBuiltinAdapterService builtinAdapterService;
    private final TbInspirationUserFollowMapper followMapper;
    private TransactionTemplate channelSubmissionTransaction;
    private HotspotCollectionTelemetry telemetry;
    private HotspotFailureEvidenceService failureEvidenceService;
    private HotspotWebSubLifecycleService webSubLifecycleService;
    private HotspotCollectLockService collectLockService;
    private HotspotCollectPlanService collectPlanService;
    private HotspotCollectResultAssembler collectResultAssembler;
    private HotspotCollectStageExecutor collectStageExecutor;
    private HotspotChannelFetchService channelFetchService;
    private HotspotChannelValidationService channelValidationService;
    private HotspotChannelCollectionExecutor channelCollectionExecutor;
    private Clock clock = Clock.systemUTC();

    /**
     * 渠道任务提交使用独立事务，避免一次扫描把上千个渠道锁和 Job 放进同一长事务。
     */
    @Autowired(required = false)
    public void setChannelSubmissionTransactionManager(PlatformTransactionManager transactionManager) {
        if (transactionManager == null) {
            return;
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.channelSubmissionTransaction = template;
    }

    @Autowired(required = false)
    public void setTelemetry(HotspotCollectionTelemetry telemetry) {
        this.telemetry = telemetry;
    }

    /**
     * 注入热点失败证据服务。单元测试直接构造编排服务时允许为空并降级为不保存证据。
     */
    @Autowired(required = false)
    public void setFailureEvidenceService(HotspotFailureEvidenceService failureEvidenceService) {
        this.failureEvidenceService = failureEvidenceService;
    }

    /**
     * 注入统一 UTC 时钟，保证多实例调度与持久化使用相同时间口径。
     */
    @Autowired(required = false)
    public void setClock(Clock clock) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @Autowired(required = false)
    public void setWebSubLifecycleService(
            HotspotWebSubLifecycleService webSubLifecycleService
    ) {
        this.webSubLifecycleService = webSubLifecycleService;
    }

    /** 注入渠道采集分布式锁协作者。 */
    @Autowired(required = false)
    public void setCollectLockService(HotspotCollectLockService collectLockService) {
        this.collectLockService = collectLockService;
    }

    /** 注入热点采集计划协作者。 */
    @Autowired(required = false)
    public void setCollectPlanService(HotspotCollectPlanService collectPlanService) {
        this.collectPlanService = collectPlanService;
    }

    /** 注入热点采集结果组装器。 */
    @Autowired(required = false)
    public void setCollectResultAssembler(HotspotCollectResultAssembler collectResultAssembler) {
        this.collectResultAssembler = collectResultAssembler;
    }

    /** 注入热点采集阶段执行器。 */
    @Autowired(required = false)
    public void setCollectStageExecutor(HotspotCollectStageExecutor collectStageExecutor) {
        this.collectStageExecutor = collectStageExecutor;
    }

    /** 注入单渠道抓取服务。 */
    @Autowired(required = false)
    public void setChannelFetchService(HotspotChannelFetchService channelFetchService) {
        this.channelFetchService = channelFetchService;
    }

    /** 注入单渠道只读验证服务。 */
    @Autowired(required = false)
    public void setChannelValidationService(HotspotChannelValidationService channelValidationService) {
        this.channelValidationService = channelValidationService;
    }

    /** 注入单渠道采集执行器。 */
    @Autowired(required = false)
    public void setChannelCollectionExecutor(HotspotChannelCollectionExecutor channelCollectionExecutor) {
        this.channelCollectionExecutor = channelCollectionExecutor;
    }

    /**
     * 提交手动全球热点刷新任务。该方法只创建 Command 和 Job，不在 HTTP 请求内执行采集。
     *
     * @param context 当前 Workspace 请求上下文
     * @return 刷新任务提交结果
     */
    public HotspotRefreshVO submitRefreshJob(WorkspaceRequestContext context) {
        WorkspaceRequestContext safeContext = refreshContext(context);
        String traceId = firstNotBlank(safeContext.getTraceId(), UUID.randomUUID().toString());
        HotspotRateLimitService.RateLimitResult rateLimit = rateLimitService.acquireWorkspaceRefresh(safeContext.getWorkspaceId());
        if (rateLimit != null && !rateLimit.allowed()) {
            return workspaceRefreshRateLimited(traceId, rateLimit);
        }
        List<TbInspirationChannel> channels = manualHotlistRefreshPlanChannels();
        int channelCount = channels.size();
        int skippedCount = countNonCollectableChannels(channels);
        int cooldownCount = 0;
        int submittedCount = 0;
        int failedCount = 0;
        Long firstCommandId = null;
        String firstCommandStatus = "";
        Long firstJobId = null;
        String firstJobStatus = "";
        List<Map<String, Object>> failedChannels = new ArrayList<>();
        List<Map<String, Object>> limitedChannels = new ArrayList<>();
        Set<String> activeChannelKeys = activeRefreshChannelKeys(channels);
        for (TbInspirationChannel channel : channels) {
            if (!isCollectableChannel(channel)) {
                continue;
            }
            try {
                if (activeChannelKeys.contains(channelKey(channel))) {
                    cooldownCount++;
                    limitedChannels.add(realtimeCacheWriter.channelRefreshIssue(
                            channel,
                            "queued",
                            "渠道已有排队或执行中的采集任务"
                    ));
                    continue;
                }
                WorkspaceRequestContext channelContext = safeContext.toBuilder()
                        .requestSource(JsonPayloads.blankDefault(safeContext.getRequestSource(), "web"))
                        .traceId(traceId + ":" + channelKey(channel))
                        .build();
                HotspotRefreshVO submitted = submitSourceRefreshJobInIndependentTransaction(
                        channelContext,
                        channel
                );
                if (submitted == null || submitted.getJobId() == null) {
                    cooldownCount++;
                    if (submitted != null && submitted.getRateLimitedChannels() != null) {
                        limitedChannels.addAll(submitted.getRateLimitedChannels());
                    }
                    continue;
                }
                if (firstJobId == null) {
                    firstCommandId = submitted.getCommandId();
                    firstCommandStatus = JsonPayloads.valueOrEmpty(submitted.getCommandStatus());
                    firstJobId = submitted.getJobId();
                    firstJobStatus = JsonPayloads.valueOrEmpty(submitted.getJobStatus());
                }
                submittedCount++;
                activeChannelKeys.add(channelKey(channel));
            } catch (Exception ex) {
                failedCount++;
                failedChannels.add(realtimeCacheWriter.channelRefreshIssue(
                        channel,
                        String.valueOf(Code.HOTSPOT_REFRESH_FAILED.getCode()),
                        JsonPayloads.valueOrEmpty(ex.getMessage())
                ));
            }
        }
        return HotspotRefreshVO.builder()
                .ok(true)
                .message("热点刷新任务已按渠道提交 " + submittedCount + " 个，冷却 " + cooldownCount
                        + " 个，跳过 " + skippedCount + " 个，失败 " + failedCount + " 个。")
                .count(0)
                .refreshedCount(0)
                .channelCount(channelCount)
                .failedCount(failedCount)
                .skippedCount(skippedCount)
                .cooldownCount(cooldownCount)
                .plannedChannelCount(channelCount)
                .executedChannelCount(submittedCount)
                .partialChannelCount(skippedCount + failedCount + cooldownCount)
                .partial(skippedCount + failedCount + cooldownCount > 0)
                .failedChannels(failedChannels)
                .rateLimitedChannels(limitedChannels)
                .commandId(firstCommandId)
                .commandStatus(firstCommandStatus)
                .jobId(firstJobId)
                .jobStatus(firstJobStatus)
                .traceId(traceId)
                .build();
    }

    /**
     * 扫描生产渠道，只为已到采集时间的渠道提交渠道级 Command / Job。
     *
     * @param context 系统调度请求上下文
     * @return 渠道级任务提交汇总
     */
    public HotspotRefreshVO submitDueSourceRefreshJobs(WorkspaceRequestContext context) {
        WorkspaceRequestContext safeContext = refreshContext(context);
        String traceId = firstNotBlank(safeContext.getTraceId(), UUID.randomUUID().toString());
        WorkspaceRequestContext scanContext = safeContext.toBuilder()
                .requestSource(JsonPayloads.blankDefault(safeContext.getRequestSource(), HotspotCollectTriggerTypeEnum.SCHEDULE.getValue()))
                .traceId(traceId)
                .build();
        HotspotRateLimitService.RefreshBatchBudget budget = refreshBatchBudget();
        long activeJobCount = jobApplicationService == null
                ? 0L
                : jobApplicationService.countActiveHotspotJobs();
        int remainingJobCapacity = (int) Math.max(
                0L,
                Math.min(Integer.MAX_VALUE, MAX_ACTIVE_HOTSPOT_JOBS - activeJobCount)
        );
        int batchSize = Math.min(Math.max(1, budget.batchSize()), remainingJobCapacity);
        LocalDateTime now = utcNow();
        if (batchSize <= 0) {
            Map<String, Object> capacityBudget = new LinkedHashMap<>(budget.asMap());
            capacityBudget.put("activeHotspotJobs", activeJobCount);
            capacityBudget.put("activeHotspotJobLimit", MAX_ACTIVE_HOTSPOT_JOBS);
            capacityBudget.put("remainingHotspotJobCapacity", 0);
            return HotspotRefreshVO.builder()
                    .ok(true)
                    .message("热点系统扫描已背压：活跃热点任务达到 " + activeJobCount
                            + "/" + MAX_ACTIVE_HOTSPOT_JOBS + "。")
                    .count(0)
                    .refreshedCount(0)
                    .channelCount(0)
                    .failedCount(0)
                    .skippedCount(0)
                    .cooldownCount(0)
                    .triggerType(HotspotCollectTriggerTypeEnum.SCHEDULE.getValue())
                    .globalBudget(capacityBudget)
                    .plannedChannelCount(0)
                    .executedChannelCount(0)
                    .partialChannelCount(0)
                    .partial(false)
                    .failedChannels(List.of())
                    .rateLimitedChannels(List.of())
                    .traceId(traceId)
                    .build();
        }
        LocalDateTime reservedUntil = now.plusSeconds(SCHEDULER_CLAIM_LEASE_SECONDS);
        List<TbInspirationChannel> channels = scheduledRefreshPlanChannels(now, reservedUntil, batchSize);
        Map<Long, String> scheduledTriggerTypes = scheduledTriggerTypes(channels);
        Map<ScheduledJobGroupKey, List<ScheduledChannelSubmission>> submissionsByGroup = new LinkedHashMap<>();
        Set<String> submittedChannelKeys = new HashSet<>();
        int submittedCount = 0;
        int failedCount = 0;
        int skippedCount = 0;
        int cooldownCount = 0;
        List<Map<String, Object>> failedChannels = new ArrayList<>();
        List<Map<String, Object>> limitedChannels = new ArrayList<>();
        for (TbInspirationChannel channel : channels) {
            if (!isScheduledCollectableChannel(channel)) {
                skippedCount++;
                limitedChannels.add(realtimeCacheWriter.channelRefreshIssue(
                        channel,
                        "skipped",
                        nonCollectableChannelReason(channel)
                ));
                continue;
            }
            String triggerType = scheduledTriggerTypes.getOrDefault(
                    channel.getId(),
                    HotspotCollectTriggerTypeEnum.SCHEDULE.getValue()
            );
            WorkspaceRequestContext ownerContext = channelRefreshContext(scanContext, channel).toBuilder()
                    .requestSource(triggerType)
                    .build();
            ScheduledJobGroupKey groupKey = new ScheduledJobGroupKey(
                    ownerContext.getWorkspaceId(),
                    ownerContext.getOperatorUserId(),
                    triggerType
            );
            WorkspaceRequestContext groupContext = ownerContext.toBuilder()
                    .traceId(scheduledBatchTraceId(groupKey, now))
                    .build();
            submissionsByGroup.computeIfAbsent(groupKey, ignored -> new ArrayList<>())
                    .add(new ScheduledChannelSubmission(
                            channel,
                            groupContext,
                            refreshKey(groupContext, channel)
                    ));
        }
        for (List<ScheduledChannelSubmission> groupSubmissions : submissionsByGroup.values()) {
            try {
                ScheduledJobBatchResult batchResult = submitScheduledJobBatchInIndependentTransaction(
                        groupSubmissions
                );
                for (ScheduledChannelSubmission submission : groupSubmissions) {
                    JobRefDTO job = batchResult.jobsByKey().get(submission.jobKey());
                    if (job != null && job.jobId() != null) {
                        submittedCount++;
                        submittedChannelKeys.add(channelKey(submission.channel()));
                        continue;
                    }
                    cooldownCount++;
                    limitedChannels.add(realtimeCacheWriter.channelRefreshIssue(
                            submission.channel(),
                            "queued",
                            "渠道已有排队或执行中的采集任务"
                    ));
                }
            } catch (Exception ex) {
                failedCount += groupSubmissions.size();
                for (ScheduledChannelSubmission submission : groupSubmissions) {
                    failedChannels.add(realtimeCacheWriter.channelRefreshIssue(
                            submission.channel(),
                            String.valueOf(Code.HOTSPOT_REFRESH_FAILED.getCode()),
                            JsonPayloads.valueOrEmpty(ex.getMessage())
                    ));
                    log.warn("批量提交热点渠道定时采集任务失败，channelKey={}",
                            channelKey(submission.channel()), ex);
                }
            }
        }
        LocalDateTime retryAt = now.plusSeconds(SCHEDULER_CLAIM_RETRY_SECONDS);
        for (TbInspirationChannel channel : channels) {
            if (!submittedChannelKeys.contains(channelKey(channel))) {
                releaseScheduleClaim(channel, reservedUntil, retryAt);
            }
        }
        int partialCount = failedCount + skippedCount + cooldownCount;
        return HotspotRefreshVO.builder()
                .ok(true)
                .message("热点系统扫描完成：领取 " + channels.size()
                        + " 个渠道，提交 " + submittedCount
                        + " 个，冷却 " + cooldownCount
                        + " 个，跳过 " + skippedCount
                        + " 个，失败 " + failedCount + " 个。")
                .count(0)
                .refreshedCount(submittedCount)
                .channelCount(channels.size())
                .failedCount(failedCount)
                .skippedCount(skippedCount)
                .cooldownCount(cooldownCount)
                .triggerType(HotspotCollectTriggerTypeEnum.SCHEDULE.getValue())
                .globalBudget(schedulerBudget(budget, activeJobCount, remainingJobCapacity))
                .plannedChannelCount(channels.size())
                .executedChannelCount(submittedCount)
                .partialChannelCount(partialCount)
                .degradedChannelCount(countDegradedChannels(channels))
                .qualitySnapshotCount(0)
                .cacheUpdatedCount(0)
                .trendPointCount(0)
                .partial(partialCount > 0)
                .failedChannels(failedChannels)
                .rateLimitedChannels(limitedChannels)
                .traceId(traceId)
                .build();
    }

    /**
     * 提交单个热点渠道刷新任务。
     *
     * @param context   当前 Workspace 请求上下文
     * @param channelKey 渠道 key
     * @return 刷新任务提交结果
     */
    // First-follow submission runs in afterCommit; it needs its own commit for the worker to see the Job.
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public HotspotRefreshVO submitSourceRefreshJob(WorkspaceRequestContext context, String channelKey) {
        WorkspaceRequestContext safeContext = refreshContext(context);
        TbInspirationChannel channel = requireAdminChannel(channelKey);
        return submitSourceRefreshJob(safeContext, channel);
    }

    /**
     * 管理后台提交单渠道立即采集任务。
     *
     * @param context         系统后台任务上下文
     * @param channelKey      渠道 key
     * @param idempotencyKey  调用方幂等键
     * @return 任务提交结果
     */
    @Transactional(rollbackFor = Exception.class)
    public HotspotRefreshVO submitAdminSourceCollectJob(
            WorkspaceRequestContext context,
            Long channelId,
            String idempotencyKey
    ) {
        WorkspaceRequestContext safeContext = refreshContext(context);
        jobApplicationService.requireSystemTaskOperator(safeContext.getWorkspaceId(), safeContext.getOperatorUserId());
        TbInspirationChannel channel = requireAdminChannelById(channelId);
        requireExecutableChannel(channel);
        return submitSourceRefreshJob(
                safeContext,
                channel,
                false,
                ACTION_ADMIN_COLLECT_CHANNEL,
                false,
                idempotencyKey
        );
    }

    @Transactional(rollbackFor = Exception.class)
    public HotspotRefreshVO submitAdminSourceEnableJob(
            WorkspaceRequestContext context, Long channelId, String idempotencyKey
    ) {
        WorkspaceRequestContext safeContext = refreshContext(context);
        jobApplicationService.requireSystemTaskOperator(safeContext.getWorkspaceId(), safeContext.getOperatorUserId());
        TbInspirationChannel channel = requireAdminChannelById(channelId);
        requireExecutableChannel(channel);
        return submitSourceRefreshJob(safeContext, channel, false,
                ACTION_VALIDATE_ENABLE_CHANNEL, false, idempotencyKey);
    }

    /**
     * 管理后台提交单渠道联网验证任务。
     *
     * <p>该任务只做来源访问、协议解析和字段诊断，不写入采集记录或当前内容事实。</p>
     *
     * @param context         系统后台任务上下文
     * @param channelKey      渠道 key
     * @param idempotencyKey  调用方幂等键
     * @return 任务提交结果
     */
    @Transactional(rollbackFor = Exception.class)
    public HotspotRefreshVO submitAdminSourceValidationJob(
            WorkspaceRequestContext context,
            Long channelId,
            String idempotencyKey
    ) {
        WorkspaceRequestContext safeContext = refreshContext(context);
        jobApplicationService.requireSystemTaskOperator(safeContext.getWorkspaceId(), safeContext.getOperatorUserId());
        TbInspirationChannel channel = requireAdminChannelById(channelId);
        requireExecutableChannel(channel);
        return submitSourceRefreshJob(
                safeContext,
                channel,
                false,
                ACTION_VALIDATE_HOTSPOT_CHANNEL,
                false,
                idempotencyKey
        );
    }

    /**
     * WebSub 有效通知提交单渠道权威 Feed 刷新。保留活跃 Job 去重，但不使用用户手动刷新冷却。
     *
     * @param channelKey     渠道 key
     * @param callbackEventId 回调事件摘要
     * @return 刷新任务提交结果
     */
    @Transactional(rollbackFor = Exception.class)
    public HotspotRefreshVO submitWebSubSourceRefreshJob(
            String channelKey,
            String callbackEventId
    ) {
        TbInspirationChannel channel = requireAdminChannel(channelKey);
        WorkspaceRequestContext baseContext = WorkspaceRequestContext.builder()
                .workspaceId(BasicConstant.SYSTEM_WORKSPACE_ID)
                .operatorUserId(BasicConstant.SYSTEM_PRINCIPAL_USER_ID)
                .memberRole(WorkspaceService.ROLE_OWNER)
                .requestSource(HotspotCollectTriggerTypeEnum.WEB_SUB.getValue())
                .traceId("websub:" + firstNotBlank(callbackEventId, UUID.randomUUID().toString()))
                .build();
        WorkspaceRequestContext channelContext = channelRefreshContext(baseContext, channel)
                .toBuilder()
                .requestSource(HotspotCollectTriggerTypeEnum.WEB_SUB.getValue())
                .build();
        return submitSourceRefreshJob(channelContext, channel, false);
    }

    /**
     * 提交用户可见的系统热榜渠道刷新任务。
     *
     * @param context    当前 Workspace 请求上下文
     * @param channelKey 热榜渠道 key
     * @return 刷新任务提交结果
     */
    @Transactional(rollbackFor = Exception.class)
    public HotspotRefreshVO submitHotlistSourceRefreshJob(WorkspaceRequestContext context, String channelKey) {
        WorkspaceRequestContext safeContext = refreshContext(context);
        TbInspirationChannel channel = requireAdminChannel(channelKey);
        if (!"system".equals(clean(channel.getSourceScope()))
                || !Boolean.TRUE.equals(channel.getHotlistEnabled())) {
            throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        }
        return submitSourceRefreshJob(safeContext, channel);
    }

    /**
     * 管理员恢复一个可执行但已进入人工介入状态的渠道，并通过标准 retry Command/Job 链路发起探测。
     * 禁用、暂停、合规阻断、配置未就绪或不可执行模板不会被该动作隐式启用。
     *
     * @param context    管理员 Workspace 请求上下文
     * @param channelKey 渠道 key
     * @return 恢复采集任务提交结果
     */
    @Transactional(rollbackFor = Exception.class)
    public HotspotRefreshVO submitAdminSourceRecoveryJob(
            WorkspaceRequestContext context,
            String channelKey
    ) {
        return submitAdminSourceRecoveryJob(context, requireAdminChannel(channelKey).getId(), "");
    }

    /**
     * 管理后台恢复单渠道采集，并绑定调用方幂等键。
     *
     * @param context         系统后台任务上下文
     * @param channelKey      渠道 key
     * @param idempotencyKey  调用方幂等键
     * @return 任务提交结果
     */
    @Transactional(rollbackFor = Exception.class)
    public HotspotRefreshVO submitAdminSourceRecoveryJob(
            WorkspaceRequestContext context,
            Long channelId,
            String idempotencyKey
    ) {
        return submitAdminSourceRecoveryJob(context, channelId, idempotencyKey, false);
    }

    /** 受理运营修复或 IT 处理后的验证恢复；复用渠道任务锁、限流、幂等和事务。 */
    @Transactional(rollbackFor = Exception.class)
    public HotspotRefreshVO submitAdminSourceRecoveryJob(
            WorkspaceRequestContext context, Long channelId, String idempotencyKey, boolean itVerification
    ) {
        WorkspaceRequestContext safeContext = refreshContext(context).toBuilder()
                .requestSource(HotspotCollectTriggerTypeEnum.RETRY.getValue())
                .build();
        jobApplicationService.requireSystemTaskOperator(safeContext.getWorkspaceId(), safeContext.getOperatorUserId());
        TbInspirationChannel channel = requireAdminChannelById(channelId);
        jobApplicationService.lockHotspotChannelJobCreation(channelKey(channel));
        JobRefDTO active = jobApplicationService.findActiveHotspotChannelJobRef(channelKey(channel), channelId);
        if (active != null) return channelRefreshAlreadyActive(channel, safeContext.getTraceId(), active);
        channelMapper.lockChannelForUpdate(channelId);
        channel = requireAdminChannelById(channelId);
        if (!isRecoveryCandidate(channel)) {
            throw new BusinessException(
                    Code.HOTSPOT_SOURCE_RESTRICTED,
                    "当前渠道不满足恢复采集条件，请先检查启停、配置和合规状态"
            );
        }
        boolean pendingIt = "pending_it".equals(channel.getRecoveryStatus());
        if (pendingIt != itVerification) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_RESTRICTED,
                    pendingIt ? "一键修复已执行，请由 IT 检查后使用验证恢复" : "当前渠道不处于待 IT 处理状态");
        }
        if (!pendingIt && !Boolean.TRUE.equals(channel.getManualRequired())) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_RESTRICTED, "请先等待自动自愈结束");
        }
        HotspotRefreshVO result = submitSourceRefreshJob(
                safeContext,
                channel,
                true,
                ACTION_RECOVER_HOTSPOT_CHANNEL,
                false,
                idempotencyKey
        );
        if (Boolean.TRUE.equals(result.getOk()) && result.getJobId() != null
                && List.of("queued", "running").contains(clean(result.getJobStatus()))) {
            // 保守落为待 IT：排队/运行时由关联 Job 投影为修复中，进程崩溃或取消也不会永久卡住。
            channel.setRecoveryStatus("pending_it");
            if (clean(channel.getRecoveryIncidentId()).isBlank()) {
                channel.setRecoveryIncidentId(UUID.randomUUID().toString());
                channel.setRecoveryStartedTime(utcNow());
            }
            channel.setRecoveryRepairJobId(result.getJobId());
            channel.setRecoveryRepairConfigHash(HotspotChannelRecoveryPolicy.configFingerprint(channel));
            channel.setManualRequired(true);
            channel.setManualRequiredReason("recovery_requires_it");
            if (channelMapper.updateById(channel) != 1) {
                throw new BusinessException(Code.INSP_VERSION_CONFLICT);
            }
        }
        return result;
    }

    private HotspotRefreshVO submitSourceRefreshJob(WorkspaceRequestContext safeContext, TbInspirationChannel channel) {
        return submitSourceRefreshJob(
                safeContext,
                channel,
                true,
                ACTION_REFRESH_HOTSPOT_CHANNEL,
                true,
                ""
        );
    }

    private HotspotRefreshVO submitSourceRefreshJob(
            WorkspaceRequestContext safeContext,
            TbInspirationChannel channel,
            boolean applySubmissionRateLimit
    ) {
        return submitSourceRefreshJob(
                safeContext,
                channel,
                applySubmissionRateLimit,
                ACTION_REFRESH_HOTSPOT_CHANNEL,
                true,
                ""
        );
    }

    private HotspotRefreshVO submitSourceRefreshJob(
            WorkspaceRequestContext safeContext,
            TbInspirationChannel channel,
            boolean applySubmissionRateLimit,
            String action,
            boolean requireCollectable,
            String requestedIdempotencyKey
    ) {
        if (requireCollectable && !collectPlan().isCollectableChannel(
                channel, HotspotCollectTriggerTypeEnum.MANUAL.getValue().equals(refreshTriggerType(safeContext)))) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_RESTRICTED, nonCollectableChannelReason(channel));
        }
        String traceId = firstNotBlank(safeContext.getTraceId(), UUID.randomUUID().toString());
        String safeChannelKey = channelKey(channel);
        String taskKey = taskIdempotencyKey(safeChannelKey, action, requestedIdempotencyKey, safeContext);
        jobApplicationService.lockHotspotChannelJobCreation(safeChannelKey);
        JobRefDTO activeJob = jobApplicationService.findActiveHotspotChannelJobRef(safeChannelKey, channel.getId());
        if (activeJob != null) {
            if (ACTION_VALIDATE_ENABLE_CHANNEL.equals(action)
                    && !action.equals(JsonPayloads.parseJson(activeJob.inputJson()).path("action").asText())) {
                throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "该渠道已有其他任务正在执行，请完成或取消后再检测并启用");
            }
            return channelRefreshAlreadyActive(channel, traceId, activeJob);
        }
        if (applySubmissionRateLimit) {
            HotspotRateLimitService.RateLimitResult rateLimit = rateLimitService.acquireChannelRefresh(
                    safeContext.getWorkspaceId(),
                    safeChannelKey
            );
            if (rateLimit != null && !rateLimit.allowed()) {
                return channelRefreshRateLimited(channel, traceId, rateLimit);
            }
        }
        WorkspaceRequestContext jobContext = safeContext.toBuilder()
                .requestSource(JsonPayloads.blankDefault(safeContext.getRequestSource(), "web"))
                .traceId(traceId)
                .build();
        CommandRefDTO command = commandApplicationService.createCommandRef(
                jobContext,
                refreshCommandForm(jobContext, 1, 0, channel, action, taskKey)
        );
        JobRefDTO job = jobApplicationService.createJobRef(
                jobContext,
                refreshJobForm(jobContext, command, 1, 0, channel, action, taskKey)
        );
        return HotspotRefreshVO.builder()
                .ok(true)
                .message(taskMessage(channel, action))
                .count(0)
                .refreshedCount(0)
                .channelCount(1)
                .failedCount(0)
                .skippedCount(0)
                .cooldownCount(0)
                .commandId(command == null ? null : command.commandId())
                .commandStatus(command == null ? "" : JsonPayloads.valueOrEmpty(command.status()))
                .jobId(job == null ? null : job.jobId())
                .jobStatus(job == null ? "" : JsonPayloads.valueOrEmpty(job.status()))
                .traceId(firstNotBlank(job == null ? "" : job.traceId(), command == null ? "" : command.traceId(), traceId))
                .build();
    }

    private String taskIdempotencyKey(
            String channelKey,
            String action,
            String requestedIdempotencyKey,
            WorkspaceRequestContext context
    ) {
        String requested = clean(requestedIdempotencyKey);
        if (requested.isBlank()) {
            return refreshKey(context, newChannelKeyHolder(channelKey));
        }
        String raw = "inspiration-admin:" + clean(action) + ":" + clean(channelKey) + ":" + requested;
        if (raw.length() <= 128) {
            return raw;
        }
        return raw.substring(0, 96) + ":" + Integer.toUnsignedString(raw.hashCode(), 36);
    }

    private TbInspirationChannel newChannelKeyHolder(String channelKey) {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setChannelKey(channelKey);
        return channel;
    }

    private String taskMessage(TbInspirationChannel channel, String action) {
        String label = channelLabel(channel);
        return switch (clean(action)) {
            case ACTION_VALIDATE_ENABLE_CHANNEL -> "资讯渠道 " + label + " 检测并启用任务已提交，检测失败将保留原启停状态。";
            case ACTION_VALIDATE_HOTSPOT_CHANNEL -> "资讯渠道 " + label + " 联网验证任务已提交。";
            case ACTION_RECOVER_HOTSPOT_CHANNEL -> "资讯渠道 " + label + " 恢复采集任务已提交。";
            default -> "资讯渠道 " + label + " 采集任务已提交，后台正在处理。";
        };
    }

    private HotspotRefreshVO submitSourceRefreshJobInIndependentTransaction(
            WorkspaceRequestContext context,
            TbInspirationChannel channel
    ) {
        if (channelSubmissionTransaction == null) {
            return submitSourceRefreshJob(context, channel);
        }
        HotspotRefreshVO result = channelSubmissionTransaction.execute(
                status -> submitSourceRefreshJob(context, channel)
        );
        if (result == null) {
            throw new BusinessException(Code.HOTSPOT_REFRESH_FAILED, "热点渠道任务事务未返回提交结果");
        }
        return result;
    }

    private ScheduledJobBatchResult submitScheduledJobBatchInIndependentTransaction(
            List<ScheduledChannelSubmission> submissions
    ) {
        if (channelSubmissionTransaction == null) {
            return submitScheduledJobBatch(submissions);
        }
        ScheduledJobBatchResult result = channelSubmissionTransaction.execute(
                status -> submitScheduledJobBatch(submissions)
        );
        if (result == null) {
            throw new BusinessException(Code.HOTSPOT_REFRESH_FAILED, "热点渠道批量任务事务未返回提交结果");
        }
        return result;
    }

    private ScheduledJobBatchResult submitScheduledJobBatch(
            List<ScheduledChannelSubmission> submissions
    ) {
        if (submissions == null || submissions.isEmpty()) {
            return new ScheduledJobBatchResult(Map.of());
        }
        WorkspaceRequestContext groupContext = submissions.getFirst().context();
        CommandRefDTO command = commandApplicationService.createCommandRef(
                groupContext,
                refreshCommandForm(groupContext, submissions.size(), 0, null)
        );
        List<JobCreateForm> jobForms = submissions.stream()
                .map(submission -> refreshJobForm(
                        submission.context(),
                        command,
                        1,
                        0,
                        submission.channel()
                ))
                .toList();
        List<JobRefDTO> jobs = jobApplicationService.createJobRefsBatch(groupContext, jobForms);
        Map<String, JobRefDTO> jobsByKey = (jobs == null ? List.<JobRefDTO>of() : jobs)
                .stream()
                .filter(job -> job != null
                        && job.jobId() != null
                        && !JsonPayloads.valueOrEmpty(job.jobKey()).isBlank())
                .collect(Collectors.toMap(
                        JobRefDTO::jobKey,
                        job -> job,
                        (left, right) -> left,
                        LinkedHashMap::new
                ));
        return new ScheduledJobBatchResult(Map.copyOf(jobsByKey));
    }

    /**
     * 取消指定渠道尚未开始执行的采集 Job。运行中的采集允许完成，避免留下半写入批次。
     *
     * @param channelKey 渠道 key
     * @return 取消的排队 Job 数量
     */
    public int cancelQueuedSourceRefreshJobs(String channelKey) {
        return jobApplicationService.cancelQueuedHotspotChannelJobs(
                channelKey,
                "最后一个订阅已取消，停止该频道待执行采集"
        );
    }

    private HotspotRefreshVO channelRefreshAlreadyActive(
            TbInspirationChannel channel,
            String traceId,
            JobRefDTO activeJob
    ) {
        return HotspotRefreshVO.builder()
                .ok(true)
                .message("资讯渠道 " + channelLabel(channel) + " 已有排队或执行中的采集任务。")
                .count(0)
                .refreshedCount(0)
                .channelCount(1)
                .failedCount(0)
                .skippedCount(0)
                .cooldownCount(1)
                .qualitySnapshotCount(0)
                .cacheUpdatedCount(0)
                .trendPointCount(0)
                .partial(true)
                .failedChannels(List.of())
                .rateLimitedChannels(List.of(
                        realtimeCacheWriter.channelRefreshIssue(
                                channel,
                                "queued",
                                "渠道已有排队或执行中的采集任务"
                        )
                ))
                .commandId(activeJob == null ? null : activeJob.commandId())
                .commandStatus(activeJob == null ? "" : "approved")
                .jobId(activeJob == null ? null : activeJob.jobId())
                .jobStatus(activeJob == null ? "" : JsonPayloads.valueOrEmpty(activeJob.status()))
                .traceId(firstNotBlank(activeJob == null ? "" : activeJob.traceId(), traceId))
                .build();
    }

    private HotspotRefreshVO workspaceRefreshRateLimited(String traceId, HotspotRateLimitService.RateLimitResult rateLimit) {
        return HotspotRefreshVO.builder()
                .ok(true)
                .message("热点全局刷新提交过于频繁，请稍后再试。")
                .count(0)
                .refreshedCount(0)
                .channelCount(0)
                .failedCount(0)
                .skippedCount(0)
                .cooldownCount(1)
                .qualitySnapshotCount(0)
                .cacheUpdatedCount(0)
                .trendPointCount(0)
                .partial(true)
                .failedChannels(List.of())
                .rateLimitedChannels(List.of(rateLimitIssue(HotspotRateLimitScopeEnum.WORKSPACE_REFRESH, null, rateLimit)))
                .traceId(traceId)
                .build();
    }

    private HotspotRefreshVO channelRefreshRateLimited(
            TbInspirationChannel channel,
            String traceId,
            HotspotRateLimitService.RateLimitResult rateLimit
    ) {
        return HotspotRefreshVO.builder()
                .ok(true)
                .message("资讯渠道 " + channelLabel(channel) + " 补采提交过于频繁，请稍后再试。")
                .count(0)
                .refreshedCount(0)
                .channelCount(1)
                .failedCount(0)
                .skippedCount(0)
                .cooldownCount(1)
                .qualitySnapshotCount(0)
                .cacheUpdatedCount(0)
                .trendPointCount(0)
                .partial(true)
                .failedChannels(List.of())
                .rateLimitedChannels(List.of(rateLimitIssue(HotspotRateLimitScopeEnum.SOURCE_REFRESH, channel, rateLimit)))
                .traceId(traceId)
                .build();
    }

    /**
     * 提交失败热点渠道重试任务。
     *
     * @param context 当前 Workspace 请求上下文
     * @param limit   本次最多提交的失败渠道数量
     * @return 失败渠道重试任务提交结果
     */
    public HotspotChannelRetryVO submitFailedChannelRetryJobs(WorkspaceRequestContext context, Integer limit) {
        WorkspaceRequestContext safeContext = refreshContext(context);
        int safeLimit = clamp(limit, DEFAULT_FAILED_CHANNEL_RETRY_LIMIT, MAX_FAILED_CHANNEL_RETRY_LIMIT);
        List<TbInspirationChannel> channels = collectableChannels();
        List<HotspotChannelRetryVO.RetryJob> jobs = new ArrayList<>();
        int failedChannelCount = 0;
        int skippedCount = 0;
        String traceId = firstNotBlank(safeContext.getTraceId(), UUID.randomUUID().toString());
        Set<String> activeChannelKeys = activeRefreshChannelKeys(channels);
        for (TbInspirationChannel channel : channels) {
            if (!requiresFailedChannelRetry(channel)) {
                skippedCount++;
                continue;
            }
            failedChannelCount++;
            if (jobs.size() >= safeLimit) {
                skippedCount++;
                continue;
            }
            String safeChannelKey = channelKey(channel);
            if (activeChannelKeys.contains(safeChannelKey)) {
                skippedCount++;
                continue;
            }
            try {
                WorkspaceRequestContext jobContext = safeContext.toBuilder()
                        .requestSource(HotspotCollectTriggerTypeEnum.RETRY.getValue())
                        .traceId(traceId + ":" + safeChannelKey)
                        .build();
                HotspotRefreshVO submitted = submitSourceRefreshJobInIndependentTransaction(
                        jobContext,
                        channel
                );
                if (submitted == null || submitted.getJobId() == null) {
                    skippedCount++;
                    continue;
                }
                jobs.add(HotspotChannelRetryVO.RetryJob.builder()
                        .channelKey(safeChannelKey)
                        .channelName(channelLabel(channel))
                        .commandId(submitted.getCommandId())
                        .commandStatus(JsonPayloads.valueOrEmpty(submitted.getCommandStatus()))
                        .jobId(submitted.getJobId())
                        .jobStatus(JsonPayloads.valueOrEmpty(submitted.getJobStatus()))
                        .traceId(firstNotBlank(submitted.getTraceId(), traceId))
                        .build());
                activeChannelKeys.add(safeChannelKey);
            } catch (Exception ex) {
                skippedCount++;
                log.warn("提交失败热点渠道重试任务失败，channelKey={}", safeChannelKey, ex);
            }
        }
        return HotspotChannelRetryVO.builder()
                .ok(true)
                .message("失败资讯渠道重试任务已提交 " + jobs.size() + " 个，符合条件 " + failedChannelCount + " 个，跳过 " + skippedCount + " 个。")
                .channelCount(failedChannelCount)
                .submittedCount(jobs.size())
                .skippedCount(skippedCount)
                .limit(safeLimit)
                .jobs(jobs)
                .build();
    }

    /**
     * 执行一个已经领取的单渠道采集 Job。
     *
     * @param context   Job 执行上下文
     * @param channelKey 渠道 key
     * @return 单渠道采集结果
     */
    public HotspotRefreshVO refreshSource(
            HotspotCollectExecutionContext context,
            String channelKey
    ) {
        return refreshSource(context, channelKey, () -> false);
    }

    /**
     * 执行一个支持阶段边界取消检查的单渠道采集 Job。
     *
     * @param context             Job 执行上下文
     * @param channelKey          渠道 key
     * @param cancellationChecker 取消状态检查器
     * @return 单渠道采集结果
     */
    public HotspotRefreshVO refreshSource(
            HotspotCollectExecutionContext context,
            String channelKey,
            BooleanSupplier cancellationChecker
    ) {
        if (context == null || context.jobId() == null) {
            throw new BusinessException(Code.HOTSPOT_REFRESH_FAILED, "热点采集缺少 Job 上下文");
        }
        TbInspirationChannel channel = requireExecutionChannel(context, channelKey);
        if (!collectPlan().isCollectableChannel(
                channel, HotspotCollectTriggerTypeEnum.MANUAL.getValue().equals(context.normalizedTriggerType()))) {
            return skippedChannelRefresh(channel, context);
        }
        return refreshChannel(channel, context, safeCancellationChecker(cancellationChecker));
    }

    /** 管理员显式采集不受调度治理限制；不会替换渠道归属或主动启用渠道。 */
    public HotspotRefreshVO collectAdminSource(
            HotspotCollectExecutionContext context, String channelKey, BooleanSupplier cancellationChecker
    ) {
        requireAdminExecution(context);
        TbInspirationChannel channel = requireExecutionChannel(context, channelKey);
        requireExecutableChannel(channel);
        channel.setFetchCheckpointJson("{}");
        return refreshChannel(channel, context, cancellationChecker == null ? () -> false : cancellationChecker);
    }

    private void requireAdminExecution(HotspotCollectExecutionContext context) {
        if (context == null || context.jobId() == null) {
            throw new BusinessException(Code.INSP_ADMIN_FORBIDDEN);
        }
        jobApplicationService.requireSystemTaskOperator(context.workspaceId(), context.operatorUserId());
    }

    private void requireExecutableChannel(TbInspirationChannel channel) {
        if (!"executable_channel".equals(channel.getEntryType())) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "参数模板需填写参数生成渠道后，再对具体渠道执行检测或采集");
        }
    }

    /**
     * 执行管理员恢复探测。重新检查治理状态，不提前解除人工介入；成功事实落库后才允许恢复调度。
     * 本次忽略旧 HTTP 缓存游标，避免没有可读内容时以 304 误判恢复；失败不清空持久化游标。
     */
    public HotspotRefreshVO recoverSource(
            HotspotCollectExecutionContext context,
            String channelKey,
            BooleanSupplier cancellationChecker
    ) {
        requireAdminExecution(context);
        TbInspirationChannel channel = requireExecutionChannel(context, channelKey);
        if (!isRecoveryCandidate(channel) || !context.jobId().equals(channel.getRecoveryRepairJobId())
                || !HotspotChannelRecoveryPolicy.configFingerprint(channel).equals(channel.getRecoveryRepairConfigHash())) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_RESTRICTED, "渠道状态已改变，恢复未执行");
        }
        channel.setFetchCheckpointJson("{}");
        HotspotRefreshVO result = refreshChannel(channel, context, safeCancellationChecker(cancellationChecker));
        if (result == null || Boolean.TRUE.equals(result.getCanceled())) return result;
        TbInspirationChannel current = requireExecutionChannel(context, channelKey);
        if (Boolean.TRUE.equals(current.getManualRequired())
                || !clean(channel.getConfigHash()).equals(clean(current.getConfigHash()))
                || !clean(channel.getSourceUrl()).equals(clean(current.getSourceUrl()))
                || !STATUS_ACTIVE.equals(current.getLifecycleStatus())
                || !"ready".equals(current.getConfigStatus())
                || !"allowed".equals(current.getComplianceStatus())) {
            return result.toBuilder().ok(false)
                    .message("本次探测未恢复渠道服务，请查看诊断结果；人工限制和运营设置未解除。").build();
        }
        return result;
    }

    /**
     * 执行一个只读的单渠道联网验证。
     *
     * <p>验证会访问来源并运行现有 adapter/协议解析，但不会创建采集记录、持久化渠道条目、更新权威快照、写入归一化热点或追加趋势点。</p>
     *
     * @param context             Job 执行上下文
     * @param channelKey          渠道 key
     * @param cancellationChecker 取消状态检查器
     * @return 只读验证结果
     */
    public HotspotSourceValidationResult validateSource(
            HotspotCollectExecutionContext context,
            String channelKey,
            BooleanSupplier cancellationChecker
    ) {
        requireAdminExecution(context);
        TbInspirationChannel channel = requireExecutionChannel(context, channelKey);
        channel.setFetchCheckpointJson("{}");
        return channelValidationService().validate(channel, cancellationChecker, true);
    }

    /**
     * 在 Job 抢占前非阻塞获取渠道采集的分层分布式并发许可。许可忙时调用方应保持 Job 为 queued，
     * 由数据库恢复扫描重新投递，避免创建假失败或把渠道推迟一个完整采集周期。
     *
     * @param channelKey 渠道 key
     * @return 渠道采集执行许可
     */
    public HotspotRateLimitService.RefreshExecutionPermit tryAcquireRefreshExecutionPermit(String channelKey) {
        TbInspirationChannel channel = findChannelByKey(channelKey);
        if (channel == null || rateLimitService == null) {
            return HotspotRateLimitService.RefreshExecutionPermit.localOnly();
        }
        return rateLimitService.tryAcquireRefreshExecutionPermit(
                channelPlatformConcurrencyKey(channel),
                channelRequestDomain(channel),
                channelBridgeInstanceKey(channel),
                channelAdapterProfileKey(channel)
        );
    }

    private HotspotRefreshVO skippedChannelRefresh(
            TbInspirationChannel channel,
            HotspotCollectExecutionContext context
    ) {
        String reason = nonCollectableChannelReason(channel);
        TbInspirationCollectRecord run = persistenceService.startRun(channel, context);
        persistenceService.markRunSkipped(
                run,
                String.valueOf(Code.HOTSPOT_SOURCE_RESTRICTED.getCode()),
                reason
        );
        Map<String, Object> issue = realtimeCacheWriter.channelRefreshIssue(channel, "skipped", reason);
        return resultAssembler().skipped(channel, context, reason, issue);
    }

    private HotspotRefreshVO refreshChannel(
            TbInspirationChannel channel,
            HotspotCollectExecutionContext context,
            BooleanSupplier cancellationChecker
    ) {
        return channelCollectionExecutor().execute(channel, context, cancellationChecker);
    }
    private Map<String, Object> rateLimitIssue(
            HotspotRateLimitScopeEnum scope,
            TbInspirationChannel channel,
            HotspotRateLimitService.RateLimitResult rateLimit
    ) {
        String message = scope != null && scope.getValue().startsWith("refresh_")
                ? "热点采集并发预算暂不可用，任务将自动重试"
                : "热点刷新提交过于频繁，请稍后再试";
        Map<String, Object> issue = realtimeCacheWriter.channelRefreshIssue(channel, "rate_limited", message);
        issue.put("scope", scope == null ? HotspotRateLimitScopeEnum.WORKSPACE_REFRESH.getValue() : scope.getValue());
        issue.put("cooldownSeconds", rateLimit == null ? 0 : rateLimit.cooldownSeconds());
        issue.put("retryAfterAt", rateLimit == null ? "" : clean(rateLimit.retryAfterAt()));
        return issue;
    }

    private HotspotRateLimitService.RefreshBatchBudget refreshBatchBudget() {
        try {
            HotspotRateLimitService.RefreshBatchBudget budget = rateLimitService == null ? null : rateLimitService.refreshBatchBudget();
            if (budget != null) {
                return budget;
            }
        } catch (Exception ex) {
            log.warn("读取热点刷新批次预算失败，使用默认预算", ex);
        }
        return new HotspotRateLimitService.RefreshBatchBudget(
                16,
                2,
                4,
                4,
                "",
                4,
                4,
                1000,
                0L,
                900_000L
        );
    }

    private Map<String, Object> schedulerBudget(
            HotspotRateLimitService.RefreshBatchBudget budget,
            long activeJobCount,
            int remainingJobCapacity
    ) {
        Map<String, Object> result = new LinkedHashMap<>(
                budget == null ? Map.of() : budget.asMap()
        );
        result.put("activeHotspotJobs", Math.max(0L, activeJobCount));
        result.put("activeHotspotJobLimit", MAX_ACTIVE_HOTSPOT_JOBS);
        result.put("remainingHotspotJobCapacity", Math.max(0, remainingJobCapacity));
        return result;
    }

    private WorkspaceRequestContext refreshContext(WorkspaceRequestContext context) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        return context;
    }

    private String refreshTriggerType(WorkspaceRequestContext context) {
        return HotspotCollectTriggerTypeEnum.normalizeOrDefault(
                clean(context == null ? "" : context.getRequestSource())
        );
    }

    private Map<Long, String> scheduledTriggerTypes(List<TbInspirationChannel> channels) {
        if (channels == null || channels.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> result = new HashMap<>();
        for (TbInspirationChannel channel : channels) {
            if (isWaitingFirstActivation(channel) && channel.getLastCollectRecordId() == null) {
                result.put(channel.getId(), HotspotCollectTriggerTypeEnum.FIRST_FOLLOW.getValue());
            } else if (isViewingPriorityActive(channel)) {
                result.put(channel.getId(), HotspotCollectTriggerTypeEnum.VIEWING.getValue());
            }
        }
        if (collectRecordMapper == null) {
            return result.isEmpty() ? Map.of() : Map.copyOf(result);
        }
        List<Long> recordIds = channels.stream()
                .map(TbInspirationChannel::getLastCollectRecordId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (recordIds.isEmpty()) {
            return result.isEmpty() ? Map.of() : Map.copyOf(result);
        }
        List<TbInspirationCollectRecord> recordRows = collectRecordMapper.selectBatchIds(recordIds);
        Map<Long, TbInspirationCollectRecord> recordsById = (recordRows == null ? List.<TbInspirationCollectRecord>of() : recordRows)
                .stream().collect(Collectors.toMap(
                TbInspirationCollectRecord::getId,
                record -> record,
                (left, right) -> left
        ));
        for (TbInspirationChannel channel : channels) {
            if (channel == null || channel.getId() == null || channel.getLastCollectRecordId() == null) {
                continue;
            }
            TbInspirationCollectRecord lastRecord = recordsById.get(channel.getLastCollectRecordId());
            if (lastRecord != null
                    && (HotspotCollectRecordStatusEnum.isFailedValue(lastRecord.getStatus())
                    || HotspotCollectRecordStatusEnum.isPartialFailureValue(lastRecord.getStatus()))) {
                result.putIfAbsent(channel.getId(), HotspotCollectTriggerTypeEnum.RETRY.getValue());
            }
        }
        return result.isEmpty() ? Map.of() : Map.copyOf(result);
    }

    private boolean isViewingPriorityActive(TbInspirationChannel channel) {
        if (channel == null) {
            return false;
        }
        String expiresAt = clean(
                JsonPayloads.parseJson(channel.getMetaJson())
                        .path("collectionRuntime")
                        .path("viewingPriorityUntil")
                        .asText("")
        );
        if (expiresAt.isBlank()) {
            return false;
        }
        try {
            return !LocalDateTime.parse(expiresAt).isBefore(utcNow());
        } catch (Exception ignored) {
            return false;
        }
    }

    private boolean isWaitingFirstActivation(TbInspirationChannel channel) {
        if (channel == null
                || !"executable_channel".equals(clean(channel.getEntryType()))
                || !Boolean.TRUE.equals(channel.getSubscriptionEnabled())
                || !"on_follow".equals(clean(channel.getCollectPolicy()))) {
            return false;
        }
        JsonNode meta = JsonPayloads.parseJson(channel.getMetaJson());
        String activationStatus = clean(meta.path("collectionRuntime").path("activationStatus").asText(""));
        return activationStatus.isBlank() || "waiting_activation".equals(activationStatus);
    }

    private CommandCreateForm refreshCommandForm(
            WorkspaceRequestContext context,
            int channelCount,
            int cooldownCount,
            TbInspirationChannel channel
    ) {
        return refreshCommandForm(
                context,
                channelCount,
                cooldownCount,
                channel,
                channel == null ? ACTION_REFRESH_GLOBAL_HOTSPOTS : ACTION_REFRESH_HOTSPOT_CHANNEL,
                refreshKey(context, channel)
        );
    }

    private CommandCreateForm refreshCommandForm(
            WorkspaceRequestContext context,
            int channelCount,
            int cooldownCount,
            TbInspirationChannel channel,
            String action,
            String idempotencyKey
    ) {
        var requestJson = JsonPayloads.objectNode();
        requestJson.put("action", clean(action));
        requestJson.put("source", refreshTriggerType(context));
        requestJson.put("workspaceId", context.getWorkspaceId());
        requestJson.put("channelCount", channelCount);
        requestJson.put("cooldownCount", cooldownCount);
        if (channel != null) {
            requestJson.put("channelKey", channelKey(channel));
            requestJson.put("channelName", channelLabel(channel));
            requestJson.put("collectMode", clean(channel.getCollectMode()));
            requestJson.put("adapterCode", clean(channel.getAdapterCode()));
        }

        var metaJson = JsonPayloads.objectNode();
        metaJson.put("commandEntry", channel == null ? "/inspiration/hotspot/refresh" : "/inspiration/hotspot/channel/refresh");
        metaJson.put("businessModule", "inspiration");
        metaJson.put("businessUseCase", channel == null ? "hotspot.global.refresh" : "hotspot.channel.refresh");

        CommandCreateForm request = new CommandCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setCommandType(COMMAND_TYPE_COLLECT_HOTSPOTS);
        request.setCommandSource(JsonPayloads.blankDefault(context.getRequestSource(), "web"));
        request.setIdempotencyKey(clean(idempotencyKey));
        request.setRiskLevel("normal");
        request.setRequiresConfirmation(false);
        request.setRequestJson(JsonPayloads.toJsonString(requestJson));
        request.setPolicySnapshotJson("{}");
        request.setMetaJson(JsonPayloads.toJsonString(metaJson));
        return request;
    }

    private JobCreateForm refreshJobForm(
            WorkspaceRequestContext context,
            CommandRefDTO command,
            int channelCount,
            int cooldownCount,
            TbInspirationChannel channel
    ) {
        return refreshJobForm(
                context,
                command,
                channelCount,
                cooldownCount,
                channel,
                channel == null ? ACTION_REFRESH_GLOBAL_HOTSPOTS : ACTION_REFRESH_HOTSPOT_CHANNEL,
                refreshKey(context, channel)
        );
    }

    private JobCreateForm refreshJobForm(
            WorkspaceRequestContext context,
            CommandRefDTO command,
            int channelCount,
            int cooldownCount,
            TbInspirationChannel channel,
            String action,
            String idempotencyKey
    ) {
        var inputJson = JsonPayloads.objectNode();
        inputJson.put("action", clean(action));
        inputJson.put("source", refreshTriggerType(context));
        inputJson.put("workspace_id", context.getWorkspaceId());
        inputJson.put("user_id", context.getOperatorUserId());
        inputJson.put("channel_count", channelCount);
        inputJson.put("cooldown_count", cooldownCount);
        if (channel != null) {
            inputJson.put("channel_id", channel.getId());
            inputJson.put("channel_key", channelKey(channel));
            inputJson.put("channel_name", channelLabel(channel));
            inputJson.put("collect_mode", clean(channel.getCollectMode()));
            inputJson.put("adapter_code", clean(channel.getAdapterCode()));
            if (ACTION_VALIDATE_ENABLE_CHANNEL.equals(action)) {
                inputJson.put("enable_fingerprint", HotspotChannelRecoveryPolicy.enableFingerprint(channel));
            }
        }

        JobCreateForm request = new JobCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setCommandId(command == null ? null : command.commandId());
        request.setJobKey(clean(idempotencyKey));
        request.setJobType(JOB_TYPE_HOTSPOT_REFRESH);
        request.setInputJson(JsonPayloads.toJsonString(inputJson));
        request.setMessage(taskMessage(channel, action));
        request.setTimeoutSeconds(GLOBAL_REFRESH_JOB_TIMEOUT_SECONDS);
        request.setMaxAttempts(3);
        return request;
    }

    private String refreshKey(WorkspaceRequestContext context, TbInspirationChannel channel) {
        String channelKey = channelKey(channel);
        if (!channelKey.isBlank()) {
            return "hotspot-channel-refresh:"
                    + context.getWorkspaceId()
                    + ":"
                    + channelKey
                    + ":"
                    + JsonPayloads.valueOrEmpty(context.getTraceId());
        }
        return "hotspot-global-refresh:"
                + context.getWorkspaceId()
                + ":"
                + context.getOperatorUserId()
                + ":"
                + JsonPayloads.valueOrEmpty(context.getTraceId());
    }

    private HotspotCollectPlanService collectPlan() {
        if (collectPlanService != null) {
            return collectPlanService;
        }
        return new HotspotCollectPlanService(
                channelMapper,
                collectRecordMapper,
                sourceFetchService,
                builtinAdapterService,
                followMapper
        );
    }

    private HotspotCollectResultAssembler resultAssembler() {
        return collectResultAssembler == null
                ? new HotspotCollectResultAssembler()
                : collectResultAssembler;
    }

    private HotspotCollectStageExecutor stageExecutor() {
        if (collectStageExecutor != null) {
            return collectStageExecutor;
        }
        return new HotspotCollectStageExecutor();
    }

    private HotspotChannelFetchService channelFetchService() {
        if (channelFetchService != null) {
            return channelFetchService;
        }
        return new HotspotChannelFetchService(
                sourceFetchService,
                builtinAdapterService,
                collectPlan()
        );
    }

    private HotspotChannelValidationService channelValidationService() {
        if (channelValidationService != null) {
            return channelValidationService;
        }
        return new HotspotChannelValidationService(
                channelConfigGuard,
                channelFetchService(),
                stageExecutor(),
                clock
        );
    }

    private HotspotChannelCollectionExecutor channelCollectionExecutor() {
        if (channelCollectionExecutor != null) {
            return channelCollectionExecutor;
        }
        HotspotCollectLockService lockService = collectLockService == null
                ? new HotspotCollectLockService(redissonClientProvider)
                : collectLockService;
        HotspotChannelCollectionExecutor executor = new HotspotChannelCollectionExecutor(
                persistenceService,
                channelFetchService(),
                channelConfigGuard,
                lockService,
                stageExecutor(),
                resultAssembler(),
                realtimeCacheWriter
        );
        executor.setTelemetry(telemetry);
        executor.setFailureEvidenceService(failureEvidenceService);
        executor.setWebSubLifecycleService(webSubLifecycleService);
        return executor;
    }

    private List<TbInspirationChannel> collectableChannels() {
        return collectPlan().collectableChannels();
    }

    private List<TbInspirationChannel> globalRefreshPlanChannels() {
        return collectPlan().globalRefreshPlanChannels();
    }

    private List<TbInspirationChannel> manualHotlistRefreshPlanChannels() {
        return collectPlan().manualHotlistRefreshPlanChannels();
    }

    private List<TbInspirationChannel> scheduledRefreshPlanChannels(
            LocalDateTime now,
            LocalDateTime reservedUntil,
            int limit
    ) {
        return collectPlan().scheduledRefreshPlanChannels(
                now == null ? utcNow() : now,
                reservedUntil,
                limit
        );
    }

    private RefreshClaimQuota refreshClaimQuota(int limit) {
        HotspotCollectPlanService.RefreshClaimQuota quota = collectPlan().refreshClaimQuota(limit);
        return new RefreshClaimQuota(
                quota.coreHotlistLimit(),
                quota.hotlistLimit(),
                quota.subscriptionLimit(),
                quota.activationLimit()
        );
    }

    private void releaseScheduleClaim(
            TbInspirationChannel channel,
            LocalDateTime reservedUntil,
            LocalDateTime retryAt
    ) {
        if (channelMapper == null || channel == null || channel.getId() == null) {
            return;
        }
        try {
            channelMapper.releaseDueChannelClaim(channel.getId(), reservedUntil, retryAt);
        } catch (Exception ex) {
            log.warn("释放热点渠道调度预约失败，channelKey={}", channelKey(channel), ex);
        }
    }

    private Set<String> activeRefreshChannelKeys(List<TbInspirationChannel> channels) {
        if (channels == null || channels.isEmpty() || jobApplicationService == null) {
            return new HashSet<>();
        }
        List<String> channelKeys = channels.stream()
                .map(this::channelKey)
                .filter(value -> !value.isBlank())
                .distinct()
                .toList();
        try {
            return new HashSet<>(jobApplicationService.activeHotspotChannelKeys(channelKeys));
        } catch (Exception ex) {
            log.warn("批量检查热点渠道排队任务失败，本轮依赖 Job 幂等键兜底", ex);
            return new HashSet<>();
        }
    }

    private int countCooldownChannels(List<TbInspirationChannel> channels, LocalDateTime now) {
        return collectPlan().countCooldownChannels(channels, now == null ? utcNow() : now);
    }

    private int countNonCollectableChannels(List<TbInspirationChannel> channels) {
        return collectPlan().countNonCollectableChannels(channels);
    }

    private int countDegradedChannels(List<TbInspirationChannel> channels) {
        return collectPlan().countDegradedChannels(channels);
    }

    private boolean channelDueForRefresh(TbInspirationChannel channel, LocalDateTime now) {
        return collectPlan().channelDueForRefresh(channel, now == null ? utcNow() : now);
    }

    private String scheduledBatchTraceId(ScheduledJobGroupKey groupKey, LocalDateTime now) {
        long epochSeconds = now == null
                ? System.currentTimeMillis() / 1000L
                : now.atZone(ZoneId.systemDefault()).toEpochSecond();
        return "scheduled-batch:"
                + (epochSeconds / 2L)
                + ":"
                + groupKey.workspaceId()
                + ":"
                + groupKey.operatorUserId()
                + ":"
                + groupKey.triggerType();
    }

    private WorkspaceRequestContext channelRefreshContext(
            WorkspaceRequestContext baseContext,
            TbInspirationChannel channel
    ) {
        WorkspaceRequestContext.WorkspaceRequestContextBuilder builder = baseContext.toBuilder();
        if (channel != null
                && "workspace".equals(clean(channel.getSourceScope()))
                && channel.getWorkspaceId() != null) {
            builder.workspaceId(channel.getWorkspaceId());
            if (channel.getCreatorUserId() != null) {
                builder.operatorUserId(channel.getCreatorUserId());
            }
        }
        return builder.build();
    }

    private TbInspirationChannel requireAdminChannel(String channelKey) {
        TbInspirationChannel channel = findChannelByKey(channelKey);
        if (channel == null) {
            throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        }
        return channel;
    }

    private TbInspirationChannel requireAdminChannelById(Long channelId) {
        TbInspirationChannel channel = channelId == null ? null : channelMapper.selectById(channelId);
        if (channel == null) throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        return channel;
    }

    private TbInspirationChannel requireExecutionChannel(HotspotCollectExecutionContext context, String channelKey) {
        if (context.channelId() == null) return requireAdminChannel(channelKey);
        TbInspirationChannel channel = requireAdminChannelById(context.channelId());
        if (!clean(channelKey).equals(channel.getChannelKey())) throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        return channel;
    }

    private TbInspirationChannel findChannelByKey(String channelKey) {
        String key = clean(channelKey);
        if (key.isBlank() || channelMapper == null) {
            return null;
        }
        return channelMapper.selectOne(new LambdaQueryWrapper<TbInspirationChannel>()
                .eq(TbInspirationChannel::getChannelKey, key)
                .last("limit 1"));
    }

    private boolean isScheduledCollectableChannel(TbInspirationChannel channel) {
        return collectPlan().isScheduledCollectableChannel(channel);
    }

    private BooleanSupplier safeCancellationChecker(BooleanSupplier cancellationChecker) {
        if (cancellationChecker == null) {
            return () -> false;
        }
        return () -> {
            try {
                return cancellationChecker.getAsBoolean();
            } catch (Exception ex) {
                log.warn("检查热点采集任务取消状态失败，本阶段继续执行", ex);
                return false;
            }
        };
    }

    private boolean isCollectableChannel(TbInspirationChannel channel) {
        return collectPlan().isCollectableChannel(channel);
    }

    private boolean isRecoveryCandidate(TbInspirationChannel channel) {
        return collectPlan().isRecoveryCandidate(channel);
    }

    private boolean hasActiveSubscription(TbInspirationChannel channel) {
        return collectPlan().hasActiveSubscription(channel);
    }

    private String nonCollectableChannelReason(TbInspirationChannel channel) {
        return collectPlan().nonCollectableChannelReason(channel);
    }

    private boolean hasExecutableChannelConfig(TbInspirationChannel channel) {
        return collectPlan().hasExecutableChannelConfig(channel);
    }

    private boolean hasDedicatedAdapter(TbInspirationChannel channel) {
        return collectPlan().hasDedicatedAdapter(channel);
    }

    private boolean requiresFailedChannelRetry(TbInspirationChannel channel) {
        TbInspirationCollectRecord latest = latestCollectRecord(channel);
        if (latest == null) {
            return false;
        }
        return isFailedRecordStatus(latest.getStatus()) || "risk".equals(clean(latest.getRiskLevel()));
    }

    private boolean isFailedRecordStatus(String status) {
        return HotspotCollectRecordStatusEnum.isFailedValue(status);
    }

    private String channelRequestDomain(TbInspirationChannel channel) {
        HotspotFetchChannelDTO requestChannel = fetchChannel(channel);
        JsonNode requestConfig = JsonPayloads.parseJson(requestChannel.rawConfigJson());
        String endpointUrl = HotspotConfiguredEndpointResolver.resolveAnyConfiguredEndpointUrl(requestConfig);
        return uriHost(firstNotBlank(endpointUrl, requestChannel.homeUrl(), channel == null ? "" : channel.getHomeUrl()));
    }

    private String uriHost(String value) {
        String text = clean(value);
        if (text.isBlank()) {
            return "";
        }
        try {
            String host = clean(URI.create(text).getHost());
            return RegistrableDomainNames.resolve(host);
        } catch (Exception ignored) {
            return "";
        }
    }

    private String channelPlatformConcurrencyKey(TbInspirationChannel channel) {
        if (channel == null) {
            return "";
        }
        if (channel.getPlatformId() != null) {
            return String.valueOf(channel.getPlatformId());
        }
        JsonNode config = JsonPayloads.parseJson(channel.getConfigJson());
        return textConfig(config, "platformKey");
    }

    private String channelBridgeInstanceKey(TbInspirationChannel channel) {
        HotspotFetchChannelDTO requestChannel = fetchChannel(channel);
        JsonNode requestConfig = JsonPayloads.parseJson(requestChannel.rawConfigJson());
        String instanceUrl = HotspotConfiguredEndpointResolver.resolveBridgeInstanceUrl(requestConfig);
        String instanceHost = uriHost(instanceUrl);
        return firstNotBlank(
                instanceHost,
                HotspotConfiguredEndpointResolver.resolveBridgeKey(requestConfig),
                instanceUrl
        );
    }

    private String channelAdapterProfileKey(TbInspirationChannel channel) {
        if (channel == null) {
            return "";
        }
        String credentialProfileKey = clean(channel.getCredentialProfileKey());
        if (!credentialProfileKey.isBlank() && !"none".equals(credentialProfileKey)) {
            return credentialProfileKey;
        }
        JsonNode config = JsonPayloads.parseJson(channel.getConfigJson());
        String configuredProfileKey = firstNotBlank(
                textConfig(config, "adapterProfileKey"),
                textConfig(config, "adapter_profile_key")
        );
        if (!configuredProfileKey.isBlank()) {
            return configuredProfileKey;
        }
        return HotspotCollectModeEnum.isAdapterValue(channel.getCollectMode())
                ? clean(channel.getAdapterCode())
                : "";
    }

    private HotspotFetchChannelDTO fetchChannel(TbInspirationChannel channel) {
        return collectPlan().fetchChannel(channel);
    }

    private TbInspirationCollectRecord latestCollectRecord(TbInspirationChannel channel) {
        if (collectRecordMapper == null || channel == null) {
            return null;
        }
        if (channel.getLastCollectRecordId() != null) {
            TbInspirationCollectRecord latest = collectRecordMapper.selectById(channel.getLastCollectRecordId());
            if (latest != null) {
                return latest;
            }
        }
        if (channel.getId() == null) {
            return null;
        }
        return collectRecordMapper.selectOne(new LambdaQueryWrapper<TbInspirationCollectRecord>()
                .eq(TbInspirationCollectRecord::getChannelId, channel.getId())
                .orderByDesc(TbInspirationCollectRecord::getStartedTime)
                .orderByDesc(TbInspirationCollectRecord::getId)
                .last("limit 1"));
    }

    private String channelLabel(TbInspirationChannel channel) {
        String name = clean(channel == null ? "" : channel.getChannelName());
        return name.isBlank() ? channelKey(channel) : name;
    }

    private String channelKey(TbInspirationChannel channel) {
        return clean(channel == null ? "" : channel.getChannelKey());
    }

    private String textConfig(JsonNode config, String field) {
        return textConfig(config, field, "");
    }

    private String textConfig(JsonNode config, String field, String nestedObject) {
        if (config == null || field == null) {
            return "";
        }
        String direct = clean(config.path(field).asText(""));
        if (!direct.isBlank() || nestedObject == null || nestedObject.isBlank()) {
            return direct;
        }
        return clean(config.path(nestedObject).path(field).asText(""));
    }

    private int clamp(Integer value, int defaultValue, int maxValue) {
        int next = value == null ? defaultValue : value;
        return Math.max(1, Math.min(next, maxValue));
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }

    private String defaultText(String value, String fallback) {
        String text = clean(value);
        return text.isBlank() ? clean(fallback) : text;
    }

    private String firstNotBlank(String... values) {
        for (String value : values) {
            String text = JsonPayloads.valueOrEmpty(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private record ScheduledJobGroupKey(
            Long workspaceId,
            Long operatorUserId,
            String triggerType
    ) {
    }

    private record ScheduledChannelSubmission(
            TbInspirationChannel channel,
            WorkspaceRequestContext context,
            String jobKey
    ) {
    }

    private record ScheduledJobBatchResult(
            Map<String, JobRefDTO> jobsByKey
    ) {
    }

    private record RefreshClaimQuota(
            int coreHotlistLimit,
            int hotlistLimit,
            int subscriptionLimit,
            int activationLimit
    ) {
    }

}
