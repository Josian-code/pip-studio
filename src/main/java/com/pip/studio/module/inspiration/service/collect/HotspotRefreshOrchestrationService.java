package com.pip.studio.module.inspiration.service.collect;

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
import com.pip.studio.module.external.hotspot.HotspotFetchEvidenceException;
import com.pip.studio.module.external.hotspot.HotspotUpstreamRateLimitException;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotCollectExecutionContext;
import com.pip.studio.module.inspiration.model.vo.HotspotChannelRetryVO;
import com.pip.studio.module.inspiration.model.vo.HotspotRefreshVO;
import com.pip.studio.module.inspiration.model.dto.HotspotSourceValidationResult;
import com.pip.studio.module.inspiration.service.cache.HotspotRealtimeCacheWriter;
import com.pip.studio.module.inspiration.service.cache.HotspotRedisKeyPolicy;
import com.pip.studio.module.inspiration.service.channel.HotspotChannelConfigGuard;
import com.pip.studio.module.inspiration.service.limit.HotspotRateLimitService;
import com.pip.studio.module.inspiration.service.websub.HotspotWebSubLifecycleService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.task.TaskExecutor;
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
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * 热点刷新编排服务，按 v1.2.1 的 channel / collect record 模型提交和执行采集。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class HotspotRefreshOrchestrationService {

    /**
     * 热榜渠道未声明榜单规模时使用的默认 Top N，仅用于热度排名归一化。
     */
    private static final int DEFAULT_HOTLIST_SOURCE_TOP_N = 30;
    /**
     * 采集结果不按条目数截断。各协议只完整消费当前响应或渠道明确配置的分页范围。
     */
    private static final int UNBOUNDED_FETCH_LIMIT = 0;
    /**
     * 失败渠道重试默认提交数量。
     */
    private static final int DEFAULT_FAILED_CHANNEL_RETRY_LIMIT = 20;
    /**
     * 失败渠道重试单次最大提交数量。
     */
    private static final int MAX_FAILED_CHANNEL_RETRY_LIMIT = 50;
    /**
     * 渠道默认刷新间隔，单位秒。
     */
    private static final int DEFAULT_CHANNEL_REFRESH_INTERVAL_SECONDS = 1800;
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
     * 渠道级采集锁租约，单位秒。
     */
    private static final int CHANNEL_COLLECT_LOCK_LEASE_SECONDS = GLOBAL_REFRESH_JOB_TIMEOUT_SECONDS;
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
     * 单渠道外部抓取阶段硬超时，单位秒。
     */
    private static final int FETCH_STAGE_TIMEOUT_SECONDS = 60;
    /**
     * 单渠道持久化、归一化和观测写入阶段硬超时，单位秒。
     */
    private static final int PERSISTENCE_STAGE_TIMEOUT_SECONDS = 180;
    /**
     * 可正常参与调度的渠道状态。
     */
    private static final String STATUS_ACTIVE = "active";
    /**
     * 受限但仍可保留调度语义的渠道状态。
     */
    private static final String STATUS_RESTRICTED = "restricted";
    /**
     * 暂停采集的渠道状态。
     */
    private static final String STATUS_PAUSED = "paused";
    /**
     * 可直接执行采集的渠道目录类型。
     */
    private static final String ENTRY_EXECUTABLE_CHANNEL = "executable_channel";
    /**
     * 允许进入采集链路的配置状态。
     */
    private static final String CONFIG_STATUS_READY = "ready";
    /**
     * 允许执行外部采集的合规状态。
     */
    private static final String COMPLIANCE_ALLOWED = "allowed";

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
    private TaskExecutor hotspotFetchExecutor;
    private TaskExecutor hotspotPersistenceExecutor;
    private TransactionTemplate channelSubmissionTransaction;
    private HotspotCollectionTelemetry telemetry;
    private HotspotFailureEvidenceService failureEvidenceService;
    private HotspotWebSubLifecycleService webSubLifecycleService;
    private Clock clock = Clock.systemUTC();

    /**
     * 注入热点外部抓取执行器。单元测试直接构造服务时允许为空并同步执行。
     */
    @Autowired(required = false)
    public void setHotspotFetchExecutor(
            @Qualifier("hotspotFetchExecutor") TaskExecutor hotspotFetchExecutor
    ) {
        this.hotspotFetchExecutor = hotspotFetchExecutor;
    }

    /**
     * 注入热点持久化执行器。单元测试直接构造服务时允许为空并同步执行。
     */
    @Autowired(required = false)
    public void setHotspotPersistenceExecutor(
            @Qualifier("hotspotPersistenceExecutor") TaskExecutor hotspotPersistenceExecutor
    ) {
        this.hotspotPersistenceExecutor = hotspotPersistenceExecutor;
    }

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
    @Transactional(rollbackFor = Exception.class)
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
            String channelKey,
            String idempotencyKey
    ) {
        WorkspaceRequestContext safeContext = refreshContext(context);
        TbInspirationChannel channel = requireAdminChannel(channelKey);
        return submitSourceRefreshJob(
                safeContext,
                channel,
                true,
                ACTION_REFRESH_HOTSPOT_CHANNEL,
                true,
                idempotencyKey
        );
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
            String channelKey,
            String idempotencyKey
    ) {
        WorkspaceRequestContext safeContext = refreshContext(context);
        TbInspirationChannel channel = requireAdminChannel(channelKey);
        return submitSourceRefreshJob(
                safeContext,
                channel,
                true,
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
        return submitAdminSourceRecoveryJob(context, channelKey, "");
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
            String channelKey,
            String idempotencyKey
    ) {
        WorkspaceRequestContext safeContext = refreshContext(context).toBuilder()
                .requestSource(HotspotCollectTriggerTypeEnum.RETRY.getValue())
                .build();
        TbInspirationChannel channel = requireAdminChannel(channelKey);
        if (!isRecoveryCandidate(channel)) {
            throw new BusinessException(
                    Code.HOTSPOT_SOURCE_RESTRICTED,
                    "当前渠道不满足恢复采集条件，请先检查启停、配置和合规状态"
            );
        }
        if (Boolean.TRUE.equals(channel.getManualRequired())) {
            channel.setManualRequired(false);
            channel.setManualRequiredReason("");
            channel.setManualRequiredTime(null);
            if (STATUS_RESTRICTED.equals(clean(channel.getLifecycleStatus()))) {
                channel.setLifecycleStatus(STATUS_ACTIVE);
            }
            channel.setNextCollectTime(utcNow());
            channelMapper.updateById(channel);
        }
        return submitSourceRefreshJob(
                safeContext,
                channel,
                true,
                ACTION_RECOVER_HOTSPOT_CHANNEL,
                true,
                idempotencyKey
        );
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
        if (requireCollectable && !isCollectableChannel(channel)) {
            throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        }
        String traceId = firstNotBlank(safeContext.getTraceId(), UUID.randomUUID().toString());
        String safeChannelKey = channelKey(channel);
        String taskKey = taskIdempotencyKey(safeChannelKey, action, requestedIdempotencyKey, safeContext);
        jobApplicationService.lockHotspotChannelJobCreation(safeChannelKey);
        JobRefDTO activeJob = jobApplicationService.findActiveHotspotChannelJobRef(safeChannelKey);
        if (activeJob != null) {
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
        TbInspirationChannel channel = requireAdminChannel(channelKey);
        if (!isCollectableChannel(channel)) {
            return skippedChannelRefresh(channel, context);
        }
        return refreshChannel(channel, context, safeCancellationChecker(cancellationChecker));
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
        if (context == null || context.jobId() == null) {
            throw new BusinessException(Code.HOTSPOT_REFRESH_FAILED, "热点渠道验证缺少 Job 上下文");
        }
        TbInspirationChannel channel = requireAdminChannel(channelKey);
        String safeChannelKey = channelKey(channel);
        String safeChannelName = channelLabel(channel);
        if (!"executable_channel".equals(clean(channel.getEntryType()))) {
            return validationFailure(
                    safeChannelKey,
                    safeChannelName,
                    "当前渠道是参数模板或非可执行目录项，不能直接联网验证",
                    String.valueOf(Code.INSP_STATE_NOT_ALLOWED.getCode()),
                    "entry_not_executable"
            );
        }
        if ("blocked".equals(clean(channel.getComplianceStatus()))) {
            return validationFailure(
                    safeChannelKey,
                    safeChannelName,
                    "当前渠道被合规状态阻断，不能联网验证",
                    String.valueOf(Code.HOTSPOT_SOURCE_RESTRICTED.getCode()),
                    "compliance_blocked"
            );
        }
        if (safeCancellationChecker(cancellationChecker).getAsBoolean()) {
            return validationFailure(
                    safeChannelKey,
                    safeChannelName,
                    "联网验证在执行前被取消",
                    "canceled",
                    "canceled"
            );
        }
        try {
            channelConfigGuard.validateRawConfigJson(channel.getConfigJson());
            HotspotFetchResult result = executeFetch(() -> fetchChannelResult(channel));
            if (safeCancellationChecker(cancellationChecker).getAsBoolean()) {
                return validationFailure(
                        safeChannelKey,
                        safeChannelName,
                        "联网验证在抓取完成后被取消",
                        "canceled",
                        "canceled"
                );
            }
            if (result == null) {
                return validationFailure(
                        safeChannelKey,
                        safeChannelName,
                        "来源未返回验证结果",
                        String.valueOf(Code.INSP_EXTERNAL_VALIDATION_FAILED.getCode()),
                        "empty_result"
                );
            }
            boolean valid = result.statusCode() >= 200
                    && result.statusCode() < 400
                    && result.errorCode().isBlank()
                    && !result.partial();
            String message = valid
                    ? "来源访问和解析验证通过，未写入当前渠道事实。"
                    : firstNotBlank(result.errorMessage(), "来源返回部分结果或解析诊断未通过");
            return new HotspotSourceValidationResult(
                    safeChannelKey,
                    safeChannelName,
                    valid,
                    message,
                    result.statusCode(),
                    result.items().size(),
                    result.partial(),
                    result.retryable(),
                    result.blockedStage(),
                    result.errorCode(),
                    result.errorMessage(),
                    result.rawPayloadDigest(),
                    result.diagnosticJson(),
                    result.fieldCoverageJson(),
                    result.payloadBytes(),
                    result.durationMillis(),
                    result.fetchedAt()
            );
        } catch (HotspotFetchEvidenceException ex) {
            return validationFailure(
                    safeChannelKey,
                    safeChannelName,
                    safeValidationMessage(ex.getMessage()),
                    String.valueOf(ex.codeInt()),
                    "fetch"
            ).withStatusCode(ex.statusCode());
        } catch (HotspotUpstreamRateLimitException ex) {
            return validationFailure(
                    safeChannelKey,
                    safeChannelName,
                    safeValidationMessage(ex.getMessage()),
                    String.valueOf(Code.HOTSPOT_RATE_LIMITED.getCode()),
                    "rate_limit"
            ).withStatusCode(ex.statusCode());
        } catch (BusinessException ex) {
            return validationFailure(
                    safeChannelKey,
                    safeChannelName,
                    safeValidationMessage(ex.getMessage()),
                    String.valueOf(ex.getCodeInt()),
                    "validation"
            );
        } catch (RuntimeException ex) {
            return validationFailure(
                    safeChannelKey,
                    safeChannelName,
                    safeValidationMessage(ex.getMessage()),
                    String.valueOf(Code.INSP_EXTERNAL_VALIDATION_FAILED.getCode()),
                    "validation"
            );
        }
    }

    private HotspotSourceValidationResult validationFailure(
            String channelKey,
            String channelName,
            String message,
            String errorCode,
            String blockedStage
    ) {
        return new HotspotSourceValidationResult(
                channelKey,
                channelName,
                false,
                message,
                0,
                0,
                false,
                false,
                blockedStage,
                errorCode,
                message,
                "",
                "{}",
                "{}",
                0L,
                0L,
                utcNow().toString()
        );
    }

    private String safeValidationMessage(String message) {
        String text = clean(message);
        if (text.isBlank()) {
            return Code.INSP_EXTERNAL_VALIDATION_FAILED.getMessage();
        }
        return text.length() > 500 ? text.substring(0, 500) : text;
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
        return HotspotRefreshVO.builder()
                .ok(true)
                .message("资讯渠道 " + channelLabel(channel) + " 未进入采集：" + reason + "。")
                .count(0)
                .refreshedCount(0)
                .channelCount(1)
                .failedCount(0)
                .skippedCount(1)
                .cooldownCount(0)
                .triggerType(context.normalizedTriggerType())
                .plannedChannelCount(1)
                .executedChannelCount(1)
                .partialChannelCount(1)
                .cacheUpdatedCount(0)
                .trendPointCount(0)
                .partial(true)
                .failedChannels(List.of())
                .rateLimitedChannels(List.of(issue))
                .traceId(String.valueOf(context.jobId()))
                .build();
    }

    private HotspotRefreshVO refreshChannel(
            TbInspirationChannel channel,
            HotspotCollectExecutionContext context,
            BooleanSupplier cancellationChecker
    ) {
        ChannelCollectLock channelLock = acquireChannelCollectLock(channel);
        if (!channelLock.acquired()) {
            return lockedChannelRefresh(channel, context);
        }
        TbInspirationCollectRecord run = null;
        List<Map<String, Object>> failedChannels = new ArrayList<>();
        List<Map<String, Object>> limitedChannels = new ArrayList<>();
        int cacheUpdatedCount = 0;
        try (channelLock) {
            run = executePersistence(() -> persistenceService.startRun(channel, context));
            if (cancellationChecker.getAsBoolean()) {
                TbInspirationCollectRecord canceledRun = run;
                executePersistence(() -> persistenceService.markRunCanceled(
                        canceledRun,
                        HotspotPersistenceService.PersistResult.empty(),
                        null,
                        "任务在抓取前被取消"
                ));
                return canceledChannelResult(channel, context, HotspotPersistenceService.PersistResult.empty());
            }
            try {
                channelConfigGuard.validateRawConfigJson(channel.getConfigJson());
                HotspotFetchResult fetchResult = executeFetch(() -> fetchChannelResult(channel));
                synchronizeWebSubDiscovery(channel, fetchResult);
                if (cancellationChecker.getAsBoolean()) {
                    TbInspirationCollectRecord canceledRun = run;
                    executePersistence(() -> persistenceService.markRunCanceled(
                            canceledRun,
                            HotspotPersistenceService.PersistResult.empty(),
                            fetchResult,
                            "任务在抓取完成后被取消"
                    ));
                    return canceledChannelResult(channel, context, HotspotPersistenceService.PersistResult.empty());
                }
                if (fetchResult.notModified()) {
                    TbInspirationCollectRecord successfulRun = run;
                    executePersistence(() -> persistenceService.markRunSuccess(
                            successfulRun,
                            HotspotPersistenceService.PersistResult.empty(),
                            false,
                            fetchResult
                    ));
                    return singleChannelResult(
                            channel,
                            context,
                            HotspotPersistenceService.PersistResult.empty(),
                            0,
                            0,
                            0,
                            0,
                            failedChannels,
                            limitedChannels
                    );
                }
                List<HotspotFetchedItem> rows = fetchResult.items();
                boolean authoritativeCandidate = isAuthoritativeSnapshotCandidate(channel, fetchResult);
                TbInspirationCollectRecord persistenceRun = run;
                HotspotPersistenceService.PersistResult result = observePersist(
                        channel,
                        context,
                        () -> executePersistence(
                                () -> persistenceService.persistFetchedItems(
                                        channel,
                                        persistenceRun,
                                        rows,
                                        authoritativeCandidate
                                )
                        )
                );
                recordObservations(channel, context, result);
                if (cancellationChecker.getAsBoolean()) {
                    TbInspirationCollectRecord canceledRun = run;
                    executePersistence(() -> persistenceService.markRunCanceled(
                            canceledRun,
                            result,
                            fetchResult,
                            "任务在持久化完成后被取消"
                    ));
                    return canceledChannelResult(channel, context, result);
                }
                if (fetchResult.partial() && rows.isEmpty()) {
                    String errorCode = firstNotBlank(
                            fetchResult.errorCode(),
                            String.valueOf(Code.HOTSPOT_SOURCE_EMPTY_RESULT.getCode())
                    );
                    String errorMessage = firstNotBlank(
                            fetchResult.errorMessage(),
                            "渠道未形成完整可用结果，blockedStage=" + clean(fetchResult.blockedStage()),
                            Code.HOTSPOT_SOURCE_EMPTY_RESULT.getMessage()
                    );
                    failedChannels.add(realtimeCacheWriter.channelRefreshIssue(
                            channel,
                            errorCode,
                            errorMessage
                    ));
                    TbInspirationCollectRecord failedRun = run;
                    String failureEvidenceJson = captureFailureEvidence(
                            channel,
                            fetchResult.failureEvidenceCandidate().payloadBytes(),
                            fetchResult.failureEvidenceCandidate().contentType()
                    );
                    executePersistence(() -> persistenceService.markRunFailed(
                            failedRun,
                            errorCode,
                            errorMessage,
                            0,
                            failureEvidenceJson
                    ));
                    return singleChannelResult(channel, context, result,
                            1, 0, 0, cacheUpdatedCount, failedChannels, limitedChannels);
                }
                boolean partial = fetchResult.partial()
                        || result.invalidCount() > 0
                        || result.failedCount() > 0;
                if (partial) {
                    String errorCode = firstNotBlank(fetchResult.errorCode(), "partial_collect_failure");
                    String errorMessage = firstNotBlank(
                            fetchResult.errorMessage(),
                            "渠道采集只形成部分可用结果"
                    );
                    failedChannels.add(realtimeCacheWriter.channelRefreshIssue(channel, errorCode, errorMessage));
                    TbInspirationCollectRecord partialRun = run;
                    String failureEvidenceJson = captureFailureEvidence(
                            channel,
                            fetchResult.failureEvidenceCandidate().payloadBytes(),
                            fetchResult.failureEvidenceCandidate().contentType()
                    );
                    executePersistence(() -> persistenceService.markRunPartialFailed(
                            partialRun,
                            result,
                            fetchResult,
                            errorCode,
                            errorMessage,
                            failureEvidenceJson
                    ));
                    return singleChannelResult(channel, context, result,
                            1, 0, 0, cacheUpdatedCount, failedChannels, limitedChannels);
                }
                boolean authoritative = authoritativeCandidate
                        && result.invalidCount() == 0
                        && result.failedCount() == 0;
                TbInspirationCollectRecord successfulRun = run;
                executePersistence(() -> persistenceService.markRunSuccess(
                        successfulRun,
                        result,
                        authoritative,
                        fetchResult
                ));
                cacheUpdatedCount += refreshCachesAfterSuccess(channel, rows);
                return singleChannelResult(channel, context, result,
                        0, 0, 0, cacheUpdatedCount, failedChannels, limitedChannels);
            } catch (HotspotExecutionFencedException ex) {
                throw ex;
            } catch (HotspotFetchEvidenceException ex) {
                if (cancellationChecker.getAsBoolean()) {
                    TbInspirationCollectRecord canceledRun = run;
                    executePersistence(() -> persistenceService.markRunCanceled(
                            canceledRun,
                            HotspotPersistenceService.PersistResult.empty(),
                            null,
                            "任务执行期间被取消"
                    ));
                    return canceledChannelResult(channel, context, HotspotPersistenceService.PersistResult.empty());
                }
                String errorCode = String.valueOf(ex.codeInt());
                failedChannels.add(realtimeCacheWriter.channelRefreshIssue(
                        channel,
                        errorCode,
                        ex.getMessage()
                ));
                String failureEvidenceJson = captureFailureEvidence(
                        channel,
                        ex.evidencePayload().payloadBytes(),
                        ex.evidencePayload().contentType()
                );
                TbInspirationCollectRecord failedRun = run;
                executePersistence(() -> persistenceService.markRunFailed(
                        failedRun,
                        errorCode,
                        ex.getMessage(),
                        0,
                        failureEvidenceJson
                ));
                return singleChannelResult(channel, context, HotspotPersistenceService.PersistResult.empty(),
                        1, 0, 0, cacheUpdatedCount, failedChannels, limitedChannels);
            } catch (HotspotUpstreamRateLimitException ex) {
                if (cancellationChecker.getAsBoolean()) {
                    TbInspirationCollectRecord canceledRun = run;
                    executePersistence(() -> persistenceService.markRunCanceled(
                            canceledRun,
                            HotspotPersistenceService.PersistResult.empty(),
                            null,
                            "任务执行期间被取消"
                    ));
                    return canceledChannelResult(channel, context, HotspotPersistenceService.PersistResult.empty());
                }
                String errorCode = String.valueOf(Code.HOTSPOT_RATE_LIMITED.getCode());
                failedChannels.add(realtimeCacheWriter.channelRefreshIssue(
                        channel,
                        errorCode,
                        ex.getMessage()
                ));
                TbInspirationCollectRecord failedRun = run;
                executePersistence(() -> persistenceService.markRunFailed(
                        failedRun,
                        errorCode,
                        ex.getMessage(),
                        ex.retryAfterSeconds()
                ));
                return singleChannelResult(channel, context, HotspotPersistenceService.PersistResult.empty(),
                        1, 0, 0, cacheUpdatedCount, failedChannels, limitedChannels);
            } catch (BusinessException ex) {
                if (cancellationChecker.getAsBoolean()) {
                    TbInspirationCollectRecord canceledRun = run;
                    executePersistence(() -> persistenceService.markRunCanceled(
                            canceledRun,
                            HotspotPersistenceService.PersistResult.empty(),
                            null,
                            "任务执行期间被取消"
                    ));
                    return canceledChannelResult(channel, context, HotspotPersistenceService.PersistResult.empty());
                }
                failedChannels.add(realtimeCacheWriter.channelRefreshIssue(
                        channel,
                        String.valueOf(ex.getCodeInt()),
                        ex.getMessage()
                ));
                TbInspirationCollectRecord failedRun = run;
                executePersistence(() -> persistenceService.markRunFailed(
                        failedRun,
                        String.valueOf(ex.getCodeInt()),
                        ex.getMessage()
                ));
                return singleChannelResult(channel, context, HotspotPersistenceService.PersistResult.empty(),
                        1, 0, 0, cacheUpdatedCount, failedChannels, limitedChannels);
            } catch (Exception ex) {
                if (cancellationChecker.getAsBoolean()) {
                    TbInspirationCollectRecord canceledRun = run;
                    executePersistence(() -> persistenceService.markRunCanceled(
                            canceledRun,
                            HotspotPersistenceService.PersistResult.empty(),
                            null,
                            "任务执行期间被取消"
                    ));
                    return canceledChannelResult(channel, context, HotspotPersistenceService.PersistResult.empty());
                }
                failedChannels.add(realtimeCacheWriter.channelRefreshIssue(
                        channel,
                        String.valueOf(Code.HOTSPOT_REFRESH_FAILED.getCode()),
                        ex.getMessage()
                ));
                TbInspirationCollectRecord failedRun = run;
                executePersistence(() -> persistenceService.markRunFailed(
                        failedRun,
                        String.valueOf(Code.HOTSPOT_REFRESH_FAILED.getCode()),
                        ex.getMessage()
                ));
                return singleChannelResult(channel, context, HotspotPersistenceService.PersistResult.empty(),
                        1, 0, 0, cacheUpdatedCount, failedChannels, limitedChannels);
            }
        }
    }

    private int refreshCachesAfterSuccess(
            TbInspirationChannel channel,
            List<HotspotFetchedItem> rows
    ) {
        if (realtimeCacheWriter == null) {
            return 0;
        }
        int updatedCount = 0;
        try {
            updatedCount += realtimeCacheWriter.writeChannelLatestCache(channel, rows);
        } catch (Exception ex) {
            log.warn("写入资讯渠道最新缓存失败，数据库采集事实已成功提交，channelKey={}", channelKey(channel), ex);
        }
        try {
            updatedCount += realtimeCacheWriter.preheatCommonListCaches(channel);
        } catch (Exception ex) {
            log.warn("预热资讯热榜缓存失败，数据库采集事实已成功提交，channelKey={}", channelKey(channel), ex);
        }
        return updatedCount;
    }

    private String captureFailureEvidence(
            TbInspirationChannel channel,
            byte[] payload,
            String contentType
    ) {
        if (failureEvidenceService == null || payload == null || payload.length == 0) {
            return "{}";
        }
        try {
            return failureEvidenceService.capture(channel, payload, contentType).diagnosticJson();
        } catch (Exception ex) {
            log.warn("热点失败证据处理异常，采集终态继续按原错误收敛，channelId={}",
                    channel == null ? null : channel.getId(), ex);
            return "{}";
        }
    }

    private void synchronizeWebSubDiscovery(
            TbInspirationChannel channel,
            HotspotFetchResult fetchResult
    ) {
        if (webSubLifecycleService == null) {
            return;
        }
        try {
            webSubLifecycleService.synchronizeDiscovery(channel, fetchResult);
        } catch (Exception ex) {
            log.warn("同步 WebSub hub/topic 发现状态失败，继续完成本次轮询采集，channelId={}",
                    channel == null ? null : channel.getId(), ex);
        }
    }

    private HotspotRefreshVO lockedChannelRefresh(
            TbInspirationChannel channel,
            HotspotCollectExecutionContext context
    ) {
        Map<String, Object> issue = realtimeCacheWriter.channelRefreshIssue(
                channel,
                "channel_locked",
                "渠道正在由其他实例采集"
        );
        return singleChannelResult(
                channel,
                context,
                HotspotPersistenceService.PersistResult.empty(),
                0,
                1,
                0,
                0,
                List.of(),
                List.of(issue)
        );
    }

    private HotspotRefreshVO singleChannelResult(
            TbInspirationChannel channel,
            HotspotCollectExecutionContext context,
            HotspotPersistenceService.PersistResult result,
            int failedCount,
            int skippedCount,
            int cooldownCount,
            int cacheUpdatedCount,
            List<Map<String, Object>> failedChannels,
            List<Map<String, Object>> limitedChannels
    ) {
        HotspotPersistenceService.PersistResult safeResult = result == null
                ? HotspotPersistenceService.PersistResult.empty()
                : result;
        int partialCount = failedCount + skippedCount + cooldownCount;
        return HotspotRefreshVO.builder()
                .ok(true)
                .message(refreshMessage(
                        channelLabel(channel),
                        1,
                        safeResult.fetchedCount(),
                        safeResult.insertedCount(),
                        failedCount,
                        skippedCount,
                        cooldownCount
                ))
                .count(safeResult.fetchedCount())
                .refreshedCount(safeResult.fetchedCount())
                .channelCount(1)
                .failedCount(failedCount)
                .skippedCount(skippedCount)
                .cooldownCount(cooldownCount)
                .batchId(String.valueOf(context.jobId()))
                .triggerType(context.normalizedTriggerType())
                .plannedChannelCount(1)
                .executedChannelCount(1)
                .partialChannelCount(partialCount)
                .degradedChannelCount("restricted".equals(clean(channel.getLifecycleStatus())) ? 1 : 0)
                .qualitySnapshotCount(1)
                .cacheUpdatedCount(cacheUpdatedCount)
                .trendPointCount(safeResult.observationCount())
                .partial(partialCount > 0)
                .canceled(false)
                .failedChannels(failedChannels)
                .rateLimitedChannels(limitedChannels)
                .traceId(String.valueOf(context.jobId()))
                .build();
    }

    private HotspotRefreshVO canceledChannelResult(
            TbInspirationChannel channel,
            HotspotCollectExecutionContext context,
            HotspotPersistenceService.PersistResult result
    ) {
        HotspotPersistenceService.PersistResult safeResult = result == null
                ? HotspotPersistenceService.PersistResult.empty()
                : result;
        return HotspotRefreshVO.builder()
                .ok(true)
                .message("资讯渠道 " + channelLabel(channel) + " 采集任务已取消。")
                .count(safeResult.fetchedCount())
                .refreshedCount(safeResult.fetchedCount())
                .channelCount(1)
                .failedCount(0)
                .skippedCount(0)
                .cooldownCount(0)
                .batchId(String.valueOf(context.jobId()))
                .triggerType(context.normalizedTriggerType())
                .plannedChannelCount(1)
                .executedChannelCount(1)
                .partialChannelCount(1)
                .qualitySnapshotCount(1)
                .cacheUpdatedCount(0)
                .trendPointCount(safeResult.observationCount())
                .partial(true)
                .canceled(true)
                .failedChannels(List.of())
                .rateLimitedChannels(List.of())
                .traceId(String.valueOf(context.jobId()))
                .build();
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

    private String refreshMessage(String channelLabel, int channelCount, int fetchedCount, int insertedCount, int failedCount, int skippedCount, int cooldownCount) {
        String label = JsonPayloads.valueOrEmpty(channelLabel);
        if (!label.isBlank()) {
            return "资讯渠道 " + label + " 采集完成：抓取 " + fetchedCount + " 条，新增 " + insertedCount + " 条，失败 " + failedCount + " 个，跳过 " + skippedCount + " 个，冷却 " + cooldownCount + " 个。";
        }
        return "热点刷新完成：启用渠道 " + channelCount + " 个，抓取 " + fetchedCount + " 条，新增 " + insertedCount + " 条，失败 " + failedCount + " 个，跳过 " + skippedCount + " 个，冷却 " + cooldownCount + " 个。";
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
                || !isManagedSubscriptionSource(channel)
                || !Boolean.TRUE.equals(channel.getSubscriptionEnabled())
                || !"on_follow".equals(clean(channel.getCollectPolicy()))) {
            return false;
        }
        JsonNode meta = JsonPayloads.parseJson(channel.getMetaJson());
        String activationStatus = clean(meta.path("collectionRuntime").path("activationStatus").asText(""));
        return activationStatus.isBlank() || "waiting_activation".equals(activationStatus);
    }

    private boolean isManagedSubscriptionSource(TbInspirationChannel channel) {
        if (channel == null) {
            return false;
        }
        if ("rss".equals(clean(channel.getSourceKind()))) {
            return true;
        }
        JsonNode meta = JsonPayloads.parseJson(channel.getMetaJson());
        return "html".equals(clean(channel.getSourceKind()))
                && "html".equals(clean(channel.getCollectMode()))
                && "generic_html".equals(clean(channel.getAdapterCode()))
                && "workspace".equals(clean(channel.getSourceScope()))
                && meta.path("htmlToRss").asBoolean(false);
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
            inputJson.put("channel_key", channelKey(channel));
            inputJson.put("channel_name", channelLabel(channel));
            inputJson.put("collect_mode", clean(channel.getCollectMode()));
            inputJson.put("adapter_code", clean(channel.getAdapterCode()));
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

    private List<TbInspirationChannel> collectableChannels() {
        return globalRefreshPlanChannels().stream()
                .filter(this::isCollectableChannel)
                .toList();
    }

    private List<TbInspirationChannel> globalRefreshPlanChannels() {
        return channelMapper.selectList(new LambdaQueryWrapper<TbInspirationChannel>()
                        .in(TbInspirationChannel::getLifecycleStatus, List.of(STATUS_ACTIVE, STATUS_RESTRICTED, STATUS_PAUSED))
                        .orderByAsc(TbInspirationChannel::getPriority)
                        .orderByAsc(TbInspirationChannel::getSortWeight)
                        .orderByAsc(TbInspirationChannel::getChannelKey))
                .stream()
                .filter(channel -> !clean(channel.getChannelKey()).isBlank())
                .toList();
    }

    private List<TbInspirationChannel> manualHotlistRefreshPlanChannels() {
        return globalRefreshPlanChannels().stream()
                .filter(channel -> "system".equals(clean(channel.getSourceScope())))
                .filter(channel -> Boolean.TRUE.equals(channel.getHotlistEnabled()))
                .toList();
    }

    private List<TbInspirationChannel> scheduledRefreshPlanChannels(
            LocalDateTime now,
            LocalDateTime reservedUntil,
            int limit
    ) {
        if (channelMapper == null) {
            return List.of();
        }
        int safeLimit = Math.max(1, limit);
        LocalDateTime referenceTime = now == null ? utcNow() : now;
        LocalDateTime claimUntil = reservedUntil == null
                ? referenceTime.plusSeconds(SCHEDULER_CLAIM_LEASE_SECONDS)
                : reservedUntil;
        RefreshClaimQuota quota = refreshClaimQuota(safeLimit);
        List<Long> channelIds = channelMapper.claimDueChannelIds(
                referenceTime,
                claimUntil,
                safeLimit,
                quota.coreHotlistLimit(),
                quota.hotlistLimit(),
                quota.subscriptionLimit(),
                quota.activationLimit()
        );
        if (channelIds == null || channelIds.isEmpty()) {
            return List.of();
        }
        List<TbInspirationChannel> rows = channelMapper.selectBatchIds(channelIds);
        Map<Long, TbInspirationChannel> rowsById = (rows == null ? List.<TbInspirationChannel>of() : rows)
                .stream()
                .filter(channel -> channel != null && channel.getId() != null)
                .collect(Collectors.toMap(
                        TbInspirationChannel::getId,
                        channel -> channel,
                        (left, right) -> left
                ));
        return channelIds.stream()
                .map(rowsById::get)
                .filter(Objects::nonNull)
                .filter(channel -> !clean(channel.getChannelKey()).isBlank())
                .toList();
    }

    private RefreshClaimQuota refreshClaimQuota(int limit) {
        int safeLimit = Math.max(1, limit);
        int coreHotlistLimit = Math.max(1, safeLimit * 35 / 100);
        int hotlistLimit = safeLimit * 25 / 100;
        int subscriptionLimit = safeLimit * 30 / 100;
        int assigned = coreHotlistLimit + hotlistLimit + subscriptionLimit;
        int activationLimit = Math.max(0, safeLimit - assigned);
        return new RefreshClaimQuota(
                coreHotlistLimit,
                hotlistLimit,
                subscriptionLimit,
                activationLimit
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
        if (channels == null || channels.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (TbInspirationChannel channel : channels) {
            if (isCollectableChannel(channel) && !channelDueForRefresh(channel, now)) {
                count++;
            }
        }
        return count;
    }

    private int countNonCollectableChannels(List<TbInspirationChannel> channels) {
        if (channels == null || channels.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (TbInspirationChannel channel : channels) {
            if (!isCollectableChannel(channel)) {
                count++;
            }
        }
        return count;
    }

    private int countDegradedChannels(List<TbInspirationChannel> channels) {
        if (channels == null || channels.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (TbInspirationChannel channel : channels) {
            if (STATUS_RESTRICTED.equals(clean(channel == null ? "" : channel.getLifecycleStatus()))) {
                count++;
            }
        }
        return count;
    }

    private boolean channelDueForRefresh(TbInspirationChannel channel, LocalDateTime now) {
        if (channel == null || Boolean.TRUE.equals(channel.getManualRequired())) {
            return false;
        }
        LocalDateTime referenceTime = now == null ? utcNow() : now;
        if (channel.getNextCollectTime() != null) {
            return !channel.getNextCollectTime().isAfter(referenceTime);
        }
        TbInspirationCollectRecord latest = latestCollectRecord(channel);
        if (latest == null) {
            return true;
        }
        LocalDateTime lastRecordTime = latest.getFinishedTime() == null ? latest.getStartedTime() : latest.getFinishedTime();
        if (lastRecordTime == null) {
            return true;
        }
        return !lastRecordTime.plusSeconds(channelRefreshIntervalSeconds(channel)).isAfter(referenceTime);
    }

    private int channelRefreshIntervalSeconds(TbInspirationChannel channel) {
        Integer configured = channel == null ? null : channel.getRefreshIntervalSeconds();
        return configured == null || configured <= 0 ? DEFAULT_CHANNEL_REFRESH_INTERVAL_SECONDS : configured;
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

    private int channelFetchLimit(TbInspirationChannel channel) {
        return UNBOUNDED_FETCH_LIMIT;
    }

    private int channelSourceTopN(TbInspirationChannel channel) {
        int configured = intConfig(
                channel,
                "sourceTopN",
                intConfig(channel, "topN", DEFAULT_HOTLIST_SOURCE_TOP_N)
        );
        return Math.max(1, configured);
    }

    private TbInspirationChannel requireAdminChannel(String channelKey) {
        TbInspirationChannel channel = findChannelByKey(channelKey);
        if (channel == null) {
            throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        }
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
        if (!isCollectableChannel(channel)) {
            return false;
        }
        return !"manual".equals(clean(channel.getCollectPolicy()));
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
        if (channel == null) {
            return false;
        }
        String lifecycleStatus = clean(channel.getLifecycleStatus());
        if (!STATUS_ACTIVE.equals(lifecycleStatus)) {
            return false;
        }
        if (!ENTRY_EXECUTABLE_CHANNEL.equals(clean(channel.getEntryType()))
                || !CONFIG_STATUS_READY.equals(clean(channel.getConfigStatus()))
                || Boolean.TRUE.equals(channel.getManualRequired())
                || !COMPLIANCE_ALLOWED.equals(clean(channel.getComplianceStatus()))) {
            return false;
        }
        if ("on_follow".equals(clean(channel.getCollectPolicy())) && !hasActiveSubscription(channel)) {
            return false;
        }
        String collectMode = HotspotCollectModeEnum.normalize(channel.getCollectMode());
        if (HotspotCollectModeEnum.isAdapterValue(collectMode)) {
            return hasDedicatedAdapter(channel) && hasExecutableChannelConfig(channel);
        }
        if (!List.of("rss", "json", "html").contains(collectMode)) {
            return false;
        }
        return hasExecutableChannelConfig(channel);
    }

    private boolean isRecoveryCandidate(TbInspirationChannel channel) {
        if (channel == null
                || !ENTRY_EXECUTABLE_CHANNEL.equals(clean(channel.getEntryType()))
                || !CONFIG_STATUS_READY.equals(clean(channel.getConfigStatus()))
                || !COMPLIANCE_ALLOWED.equals(clean(channel.getComplianceStatus()))) {
            return false;
        }
        String lifecycleStatus = clean(channel.getLifecycleStatus());
        if (!STATUS_ACTIVE.equals(lifecycleStatus)
                && !(STATUS_RESTRICTED.equals(lifecycleStatus)
                && Boolean.TRUE.equals(channel.getManualRequired()))) {
            return false;
        }
        String collectMode = HotspotCollectModeEnum.normalize(channel.getCollectMode());
        if (HotspotCollectModeEnum.isAdapterValue(collectMode)) {
            return hasDedicatedAdapter(channel) && hasExecutableChannelConfig(channel);
        }
        return List.of("rss", "json", "html").contains(collectMode)
                && hasExecutableChannelConfig(channel);
    }

    private boolean hasActiveSubscription(TbInspirationChannel channel) {
        if (channel == null || channel.getId() == null) {
            return false;
        }
        if (followMapper == null) {
            return true;
        }
        Long count = followMapper.countActiveSubscriptionWorkspaces(channel.getId());
        return count != null && count > 0L;
    }

    private String nonCollectableChannelReason(TbInspirationChannel channel) {
        if (channel == null) {
            return "渠道不存在";
        }
        String lifecycleStatus = clean(channel.getLifecycleStatus());
        if (!STATUS_ACTIVE.equals(lifecycleStatus)) {
            return lifecycleStatus.isBlank() ? "渠道未启用" : "渠道生命周期状态为 " + lifecycleStatus;
        }
        if (!ENTRY_EXECUTABLE_CHANNEL.equals(clean(channel.getEntryType()))) {
            return "渠道目录类型不是 executable_channel";
        }
        if (!CONFIG_STATUS_READY.equals(clean(channel.getConfigStatus()))) {
            return "渠道配置状态不是 ready";
        }
        if (Boolean.TRUE.equals(channel.getManualRequired())) {
            return "渠道需要人工介入";
        }
        String complianceStatus = clean(channel.getComplianceStatus());
        if (!COMPLIANCE_ALLOWED.equals(complianceStatus)) {
            return "渠道合规状态为 " + defaultText(complianceStatus, "review");
        }
        String collectMode = HotspotCollectModeEnum.normalize(channel.getCollectMode());
        if (HotspotCollectModeEnum.isAdapterValue(collectMode)) {
            String adapterCode = clean(channel.getAdapterCode());
            if (adapterCode.isBlank()) {
                return "adapter 模式缺少 adapterCode，不能进入采集队列";
            }
            if (!hasDedicatedAdapter(channel)) {
                return "adapter 模式 " + adapterCode + " 尚未接入内置适配器，当前不走通用 HTTP 抓取";
            }
            if (!hasExecutableChannelConfig(channel)) {
                return "adapter 模式 " + adapterCode + " 缺少可执行采集配置";
            }
            return "adapter 模式 " + adapterCode + " 当前不能进入采集队列";
        }
        if (!List.of("rss", "json", "html").contains(collectMode)) {
            return collectMode.isBlank() ? "渠道未配置采集模式" : "渠道采集模式不支持：" + collectMode;
        }
        if (!hasExecutableChannelConfig(channel)) {
            return "渠道缺少可执行采集配置";
        }
        return "当前渠道不能进入采集队列";
    }

    private boolean hasExecutableChannelConfig(TbInspirationChannel channel) {
        if (channel == null) {
            return false;
        }
        HotspotFetchChannelDTO fetchChannel = fetchChannel(channel);
        if (HotspotCollectModeEnum.isAdapterValue(channel.getCollectMode())) {
            return builtinAdapterService != null
                    && builtinAdapterService.hasExecutableConfig(channel.getAdapterCode(), fetchChannel);
        }
        return sourceFetchService != null && sourceFetchService.hasExecutableConfig(fetchChannel);
    }

    private boolean hasDedicatedAdapter(TbInspirationChannel channel) {
        return channel != null
                && builtinAdapterService != null
                && builtinAdapterService.supports(channel.getAdapterCode());
    }

    private HotspotFetchResult fetchChannelResult(TbInspirationChannel channel) {
        HotspotFetchChannelDTO requestChannel = fetchChannel(channel);
        int limit = channelFetchLimit(channel);
        if (HotspotCollectModeEnum.isAdapterValue(channel == null ? "" : channel.getCollectMode())) {
            if (builtinAdapterService == null) {
                throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "热点内置 adapter 服务不可用");
            }
            return builtinAdapterService.fetchResult(channel.getAdapterCode(), requestChannel, limit);
        }
        return sourceFetchService.fetchResult(requestChannel, limit);
    }

    private HotspotPersistenceService.PersistResult observePersist(
            TbInspirationChannel channel,
            HotspotCollectExecutionContext context,
            Supplier<HotspotPersistenceService.PersistResult> action
    ) {
        if (telemetry == null) {
            return action.get();
        }
        return telemetry.observe(
                HotspotCollectionTelemetry.PERSIST,
                normalizedTelemetryMode(channel),
                context == null ? "" : context.normalizedTriggerType(),
                action
        );
    }

    private void recordObservations(
            TbInspirationChannel channel,
            HotspotCollectExecutionContext context,
            HotspotPersistenceService.PersistResult result
    ) {
        if (telemetry == null || result == null) {
            return;
        }
        telemetry.record(
                HotspotCollectionTelemetry.OBSERVE,
                normalizedTelemetryMode(channel),
                context == null ? "" : context.normalizedTriggerType(),
                "success",
                result.observationCount()
        );
    }

    private String normalizedTelemetryMode(TbInspirationChannel channel) {
        String mode = HotspotCollectModeEnum.normalize(channel == null ? "" : channel.getCollectMode());
        return HotspotCollectModeEnum.isAdapterValue(mode) ? "adapter" : mode;
    }

    private boolean isAuthoritativeSnapshotCandidate(
            TbInspirationChannel channel,
            HotspotFetchResult fetchResult
    ) {
        return channel != null
                && Boolean.TRUE.equals(channel.getHotlistEnabled())
                && fetchResult != null
                && !fetchResult.partial();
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

    private ChannelCollectLock acquireChannelCollectLock(TbInspirationChannel channel) {
        RedissonClient redissonClient;
        try {
            redissonClient = redissonClientProvider == null ? null : redissonClientProvider.getIfAvailable();
        } catch (Exception ex) {
            log.warn("获取热点渠道采集锁 Redis 客户端失败，跳过本次渠道采集，channelKey={}", channelKey(channel), ex);
            return ChannelCollectLock.skipped();
        }
        if (redissonClient == null) {
            log.warn("热点渠道采集锁 Redis 客户端不可用，跳过本次渠道采集，channelKey={}", channelKey(channel));
            return ChannelCollectLock.skipped();
        }
        try {
            RLock lock = redissonClient.getLock(channelCollectLockKey(channel));
            boolean acquired = lock.tryLock(0L, CHANNEL_COLLECT_LOCK_LEASE_SECONDS, TimeUnit.SECONDS);
            return acquired ? new ChannelCollectLock(true, lock) : ChannelCollectLock.skipped();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return ChannelCollectLock.skipped();
        } catch (Exception ex) {
            log.warn("获取热点渠道采集锁失败，跳过本次渠道采集，channelKey={}", channelKey(channel), ex);
            return ChannelCollectLock.skipped();
        }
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

    private String channelCollectLockKey(TbInspirationChannel channel) {
        return HotspotRedisKeyPolicy.channelLockKey(channelKey(channel));
    }

    private HotspotFetchChannelDTO fetchChannel(TbInspirationChannel channel) {
        JsonNode config = JsonPayloads.parseJson(channel == null ? "" : channel.getConfigJson());
        JsonNode requestConfig = requestConfig(config);
        var runtimeRequestConfig = JsonPayloads.objectNode();
        if (requestConfig != null && requestConfig.isObject()) {
            requestConfig.fields().forEachRemaining(entry -> runtimeRequestConfig.set(entry.getKey(), entry.getValue()));
        }
        runtimeRequestConfig.set(
                "fetchCheckpoint",
                JsonPayloads.parseJson(channel == null ? "" : channel.getFetchCheckpointJson())
        );
        return new HotspotFetchChannelDTO(
                channelKey(channel),
                channelLabel(channel),
                channel == null ? "" : clean(channel.getCollectMode()),
                channel == null ? "" : clean(channel.getHomeUrl()),
                JsonPayloads.toJsonString(runtimeRequestConfig),
                textConfig(config, "platformKey"),
                textConfig(config, "boardKey"),
                defaultText(
                        textConfig(config, "collectionMode"),
                        channel != null && Boolean.TRUE.equals(channel.getHotlistEnabled())
                                ? HotspotFetchedItem.COLLECTION_MODE_HOT_LIST
                                : "subscription"
                ),
                textConfig(config, "timeWindow"),
                defaultText(channel == null ? "" : channel.getRegionOverride(), textConfig(config, "region", "channelOverrides")),
                defaultText(channel == null ? "" : channel.getLanguageOverride(), textConfig(config, "language", "channelOverrides")),
                textConfig(config, "mediaType"),
                channelSourceTopN(channel),
                defaultText(channel == null ? "" : channel.getTimezoneOverride(), textConfig(config, "sourceTimezone")),
                channel == null ? null : channel.getId(),
                channel == null ? "custom" : clean(channel.getSourceKind()),
                channel != null && Boolean.TRUE.equals(channel.getHotlistEnabled()),
                channel != null && Boolean.TRUE.equals(channel.getSubscriptionEnabled()),
                channel != null && Boolean.TRUE.equals(channel.getHotlistEnabled()) ? "hotlist" : ""
        );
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

    private int intConfig(TbInspirationChannel channel, String field, int fallback) {
        JsonNode config = JsonPayloads.parseJson(channel == null ? "" : channel.getConfigJson());
        JsonNode node = config.path(field);
        if (node.isNumber()) {
            return node.asInt(fallback);
        }
        try {
            String text = clean(node.asText(""));
            return text.isBlank() ? fallback : Integer.parseInt(text);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private JsonNode requestConfig(JsonNode config) {
        JsonNode requestConfig = config == null ? null : config.get("requestConfig");
        return requestConfig == null || !requestConfig.isObject() ? config : requestConfig;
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

    private <T> T executeFetch(Supplier<T> action) {
        return executeOn(hotspotFetchExecutor, action, FETCH_STAGE_TIMEOUT_SECONDS, "外部抓取");
    }

    private <T> T executePersistence(Supplier<T> action) {
        return executeOn(hotspotPersistenceExecutor, action, PERSISTENCE_STAGE_TIMEOUT_SECONDS, "持久化");
    }

    private void executePersistence(Runnable action) {
        executeOn(hotspotPersistenceExecutor, () -> {
            action.run();
            return null;
        }, PERSISTENCE_STAGE_TIMEOUT_SECONDS, "持久化");
    }

    private <T> T executeOn(
            TaskExecutor executor,
            Supplier<T> action,
            int timeoutSeconds,
            String stage
    ) {
        if (executor == null) {
            return action.get();
        }
        FutureTask<T> future = new FutureTask<>(action::get);
        try {
            executor.execute(future);
            return future.get(Math.max(1, timeoutSeconds), TimeUnit.SECONDS);
        } catch (TimeoutException ex) {
            future.cancel(true);
            throw new BusinessException(
                    Code.HOTSPOT_REFRESH_FAILED,
                    "热点采集" + defaultText(stage, "执行") + "阶段执行超时",
                    ex
            );
        } catch (InterruptedException ex) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new BusinessException(Code.HOTSPOT_REFRESH_FAILED, "热点采集任务被中断", ex);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new BusinessException(Code.HOTSPOT_REFRESH_FAILED, "热点采集阶段执行失败", cause);
        }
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

    private record ChannelCollectLock(boolean acquired, RLock lock) implements AutoCloseable {

        private static ChannelCollectLock skipped() {
            return new ChannelCollectLock(false, null);
        }

        @Override
        public void close() {
            if (lock == null) {
                return;
            }
            try {
                if (lock.isHeldByCurrentThread()) {
                    lock.unlock();
                }
            } catch (Exception ignored) {
                // 释放失败只能等待 Redisson 租约过期，业务事实仍以数据库采集记录为准。
            }
        }
    }

}
