package com.pip.studio.module.inspiration.service.hotspot;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.JsonNode;
import com.google.common.collect.Lists;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.enums.HotspotCollectModeEnum;
import com.pip.studio.common.enums.HotspotCollectRecordStatusEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotFeedContentPolicy;
import com.pip.studio.module.external.hotspot.HotspotMetricTextParser;
import com.pip.studio.module.external.hotspot.HotspotTextSanitizer;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.entity.TbInspirationConfigProfile;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustry;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustryRelation;
import com.pip.studio.module.inspiration.entity.TbInspirationItemObservation;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationConfigProfileMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryRelationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotCollectExecutionContext;
import com.pip.studio.module.inspiration.model.dto.HotspotDiscoveredDTO;
import com.pip.studio.module.inspiration.service.content.InspirationMediaCodec;
import com.pip.studio.module.material.service.ObjectStorageService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.IdentityHashMap;
import java.util.function.Supplier;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 灵感渠道采集持久化服务。
 */
@Service
@Slf4j
public class HotspotPersistenceService {

    // 单次掉榜补点允许继续跟踪的最大条目数。
    private static final int MAX_OFF_BOARD_TRACKING_ITEMS = 100;
    /** 每条最多约五十个绑定参数，每批二百条控制 SQL/驱动临时对象且远低于协议上限。 */
    private static final int SQL_WRITE_BATCH_SIZE = 200;
    // 渠道未配置采集间隔时使用的默认秒数。
    private static final int DEFAULT_REFRESH_INTERVAL_SECONDS = 1800;
    // 渠道内容和采集历史的滚动保留天数。
    private static final int ROLLING_RETENTION_DAYS = 7;
    // 公共热榜渠道场景值。
    private static final String CHANNEL_SCENE_HOTLIST = "hotlist";
    // 采集记录运行中状态值。
    private static final String STATUS_RUNNING = HotspotCollectRecordStatusEnum.RUNNING.getValue();
    // 采集记录成功状态值。
    private static final String STATUS_SUCCEEDED = HotspotCollectRecordStatusEnum.SUCCEEDED.getValue();
    // 采集记录部分失败状态值。
    private static final String STATUS_PARTIAL_FAILED = HotspotCollectRecordStatusEnum.PARTIAL_FAILED.getValue();
    // 采集记录失败状态值。
    private static final String STATUS_FAILED = HotspotCollectRecordStatusEnum.FAILED.getValue();
    // 采集记录跳过状态值。
    private static final String STATUS_SKIPPED = HotspotCollectRecordStatusEnum.SKIPPED.getValue();
    // 采集记录取消状态值。
    private static final String STATUS_CANCELED = HotspotCollectRecordStatusEnum.CANCELED.getValue();
    // 采集记录抓取阶段值。
    private static final String STAGE_FETCHING = "fetching";
    // 采集记录完成阶段值。
    private static final String STAGE_COMPLETED = "completed";
    // 没有附加原因时使用的原因代码。
    private static final String REASON_NONE = "none";
    // 来源没有可用热度时使用的热度来源值。
    private static final String HEAT_NOT_AVAILABLE = "not_available";
    // 热度由来源直接提供时使用的热度来源值。
    private static final String HEAT_OBSERVED = "observed";
    // 热度由系统估算时使用的热度来源值。
    private static final String HEAT_ESTIMATED = "estimated";
    // 条目本次被采集命中的观测状态。
    private static final String OBSERVED = "observed";
    // 条目本次未出现在完整榜单中的观测状态。
    private static final String OFF_BOARD = "off_board";
    // 条目快照超过允许陈旧窗口时使用的观测状态。
    private static final String STALE = "stale";
    // 条目结束跟踪并过期时使用的观测状态。
    private static final String EXPIRED = "expired";
    // 来源明确删除条目时使用的事实和观测状态。
    private static final String DELETED = HotspotFetchedItem.SOURCE_LIFECYCLE_DELETED;
    // 来源明确撤回条目时使用的事实和观测状态。
    private static final String RETRACTED = HotspotFetchedItem.SOURCE_LIFECYCLE_RETRACTED;
    // 热榜条目正常活跃跟踪层级。
    private static final String TRACKING_ACTIVE = "active";
    // 热榜掉榜后的衰减跟踪层级。
    private static final String TRACKING_DECAY = "decay";
    // 热榜结束实时跟踪后的归档层级。
    private static final String TRACKING_ARCHIVE = "archive";
    // 执行时可被采用的已发布配置状态。
    private static final String PROFILE_STATUS_PUBLISHED = "published";
    // 全局配置作用域值。
    private static final String PROFILE_SCOPE_GLOBAL = "global";
    // 当前热点热度算法版本。
    private static final String HEAT_ALGORITHM_VERSION =
            HotspotTrendSnapshotCalculator.HEAT_ALGORITHM_VERSION;
    // adapter 未提供真实指标可信度时，已解析到指标使用的保守默认值。
    private static final BigDecimal DEFAULT_METRIC_CONFIDENCE = new BigDecimal("0.7500");
    // adapter 未提供热度信号可信度时，使用排名估算热度的保守默认值。
    private static final BigDecimal DEFAULT_RANK_SIGNAL_CONFIDENCE = new BigDecimal("0.6500");
    // 旧渠道事实没有可信度证据时，跨平台合并使用的保守默认值。
    private static final BigDecimal DEFAULT_LEGACY_MERGE_CONFIDENCE = new BigDecimal("0.7500");
    // 防止年份、时间戳或原始指标被错误映射为榜单排名。
    private static final int MAX_SOURCE_RANK = 100;

    private final TbHotspotItemMapper hotspotItemMapper;
    private final TbInspirationPlatformMapper platformMapper;
    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationChannelItemMapper channelItemMapper;
    private final TbInspirationCollectRecordMapper collectRecordMapper;
    private final TbInspirationItemObservationMapper observationMapper;
    private final TbInspirationIndustryMapper industryMapper;
    private final TbInspirationIndustryRelationMapper itemIndustryMapper;
    private final TbInspirationConfigProfileMapper configProfileMapper;
    private final HotspotIdentityService identityService;
    private final HotspotTextClassifier textClassifier;
    private final HotspotTrendSnapshotCalculator trendSnapshotCalculator;
    private final HotspotAdaptiveRefreshPolicy adaptiveRefreshPolicy;
    private final HotspotDiscoveryEventPublisher discoveryEventPublisher;
    private final Clock clock;
    private final ChannelItemContentStorage contentStorage;
    private final InspirationMediaCodec mediaCodec;
    private final PersistenceExecutionSnapshotFactory executionSnapshotFactory;
    private HotspotChannelRecoveryPolicy recoveryPolicy = new HotspotChannelRecoveryPolicy();

    @Autowired
    public void setRecoveryPolicy(HotspotChannelRecoveryPolicy recoveryPolicy) {
        this.recoveryPolicy = recoveryPolicy;
    }

    @Autowired
    public HotspotPersistenceService(
            TbHotspotItemMapper hotspotItemMapper,
            TbInspirationPlatformMapper platformMapper,
            TbInspirationChannelMapper channelMapper,
            TbInspirationChannelItemMapper channelItemMapper,
            TbInspirationCollectRecordMapper collectRecordMapper,
            TbInspirationItemObservationMapper observationMapper,
            TbInspirationIndustryMapper industryMapper,
            TbInspirationIndustryRelationMapper itemIndustryMapper,
            TbInspirationConfigProfileMapper configProfileMapper,
            HotspotIdentityService identityService,
            HotspotTextClassifier textClassifier,
            HotspotTrendSnapshotCalculator trendSnapshotCalculator,
            InspirationMediaCodec mediaCodec,
            PersistenceExecutionSnapshotFactory executionSnapshotFactory,
            ObjectStorageService objectStorageService,
            HotspotAdaptiveRefreshPolicy adaptiveRefreshPolicy,
            HotspotDiscoveryEventPublisher discoveryEventPublisher,
            Clock clock
    ) {
        this.hotspotItemMapper = hotspotItemMapper;
        this.platformMapper = platformMapper;
        this.channelMapper = channelMapper;
        this.channelItemMapper = channelItemMapper;
        this.collectRecordMapper = collectRecordMapper;
        this.observationMapper = observationMapper;
        this.industryMapper = industryMapper;
        this.itemIndustryMapper = itemIndustryMapper;
        this.configProfileMapper = configProfileMapper;
        this.identityService = identityService;
        this.textClassifier = textClassifier;
        this.trendSnapshotCalculator = trendSnapshotCalculator;
        this.mediaCodec = mediaCodec;
        this.executionSnapshotFactory = executionSnapshotFactory;
        this.adaptiveRefreshPolicy = adaptiveRefreshPolicy;
        this.discoveryEventPublisher = discoveryEventPublisher;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.contentStorage = new ChannelItemContentStorage(objectStorageService);
    }

    /**
     * 在 Job 被领取后创建或复用一条运行中的渠道采集记录。
     *
     * @param channel 渠道
     * @param context Job 执行上下文
     * @return 采集记录
     */
    @Transactional(rollbackFor = Exception.class)
    public TbInspirationCollectRecord startRun(
            TbInspirationChannel channel,
            HotspotCollectExecutionContext context
    ) {
        if (channel == null || channel.getId() == null) {
            throw new IllegalArgumentException("采集渠道不能为空");
        }
        if (context == null || context.jobId() == null) {
            throw new IllegalArgumentException("采集 Job ID 不能为空");
        }
        requireJobExecution(context.jobId(), context.executionToken());
        TbInspirationCollectRecord existing = collectRecordMapper == null ? null
                : collectRecordMapper.selectOne(new LambdaQueryWrapper<TbInspirationCollectRecord>()
                .eq(TbInspirationCollectRecord::getJobId, context.jobId())
                .last("limit 1"));
        if (existing != null
                && clean(existing.getExecutionToken()).equals(clean(context.executionToken()))
                && STATUS_RUNNING.equals(clean(existing.getStatus()))) {
            return existing;
        }
        LocalDateTime now = utcNow();
        TbInspirationCollectRecord record = existing == null ? new TbInspirationCollectRecord() : existing;
        if (record.getId() == null) {
            record.setId(IdWorker.getId());
        }
        initializeRunRecord(record, channel, context, now);
        if (collectRecordMapper != null) {
            if (existing == null) {
                collectRecordMapper.insert(record);
            } else {
                collectRecordMapper.updateById(record);
            }
        }
        return record;
    }

    private void initializeRunRecord(
            TbInspirationCollectRecord record,
            TbInspirationChannel channel,
            HotspotCollectExecutionContext context,
            LocalDateTime now
    ) {
        record.setChannelId(channel.getId());
        record.setWorkspaceId(channelWorkspaceId(channel));
        record.setJobId(context.jobId());
        record.setExecutionToken(clean(context.executionToken()));
        record.setCollectMode(collectMode(channel));
        record.setAdapterCode(adapterCode(channel));
        record.setAuthMode(defaultText(channel.getAuthMode(), "none"));
        record.setChannelConfigSchemaVersion(defaultText(channel.getConfigSchemaVersion(), "inspiration-channel-v1"));
        record.setChannelConfigHash(configHash(channel));
        record.setExecutionSnapshotJson(executionSnapshotJson(channel));
        record.setSourceRevision("unknown");
        record.setInputCheckpointJson(jsonObject(channel.getFetchCheckpointJson()));
        record.setOutputCheckpointJson("{}");
        record.setTriggerType(context.normalizedTriggerType());
        record.setRecordType("collect");
        record.setSnapshotAuthoritative(false);
        record.setStage(STAGE_FETCHING);
        record.setStatus(STATUS_RUNNING);
        record.setStatusReason(REASON_NONE);
        record.setStartedTime(now);
        record.setFinishedTime(null);
        record.setFetchedCount(0);
        record.setValidCount(0);
        record.setInvalidCount(0);
        record.setInsertedCount(0);
        record.setUpdatedCount(0);
        record.setUnchangedCount(0);
        record.setNormalizedCount(0);
        record.setFailedCount(0);
        record.setSkippedCount(0);
        record.setObservationCount(0);
        record.setPayloadBytes(0L);
        record.setQualityScore(BigDecimal.ZERO);
        record.setQualityLevel("unknown");
        record.setQualityReason("not_evaluated");
        record.setRiskType(REASON_NONE);
        record.setRiskLevel("normal");
        record.setNextAction(REASON_NONE);
        record.setRiskEvidenceJson("{}");
        record.setErrorCode(REASON_NONE);
        record.setErrorMessage("");
        record.setDiagnosticJson("{}");
    }

    /**
     * 将本次采集标记为成功，并按权威快照规则推进渠道指针。
     *
     * @param run          采集记录
     * @param result       持久化统计
     * @param authoritative 是否形成完整权威快照
     */
    @Transactional(rollbackFor = Exception.class)
    public void markRunSuccess(
            TbInspirationCollectRecord run,
            PersistResult result,
            boolean authoritative
    ) {
        markRunSuccess(run, result, authoritative, null);
    }

    /**
     * 将本次采集标记为成功，并保存 adapter 结果元数据。
     *
     * @param run           采集记录
     * @param result        持久化统计
     * @param authoritative 是否形成完整权威快照
     * @param fetchResult   adapter 完整抓取结果
     */
    @Transactional(rollbackFor = Exception.class)
    public void markRunSuccess(
            TbInspirationCollectRecord run,
            PersistResult result,
            boolean authoritative,
            HotspotFetchResult fetchResult
    ) {
        if (run == null || run.getId() == null) {
            return;
        }
        requireCollectExecution(run);
        PersistResult safeResult = result == null ? PersistResult.empty() : result;
        TbInspirationCollectRecord record = currentRecord(run);
        LocalDateTime finishedTime = utcNow();
        record.setStage(STAGE_COMPLETED);
        record.setStatus(STATUS_SUCCEEDED);
        record.setStatusReason(REASON_NONE);
        record.setSnapshotAuthoritative(authoritative);
        record.setFinishedTime(finishedTime);
        applyFetchMetadata(record, fetchResult);
        applyCounts(record, safeResult);
        applyPayloadBytes(record, safeResult, fetchResult);
        record.setQualityScore(qualityScore(safeResult));
        record.setQualityLevel(safeResult.invalidCount() == 0 && safeResult.failedCount() == 0 ? "stable" : "warning");
        record.setQualityReason(safeResult.invalidCount() == 0 && safeResult.failedCount() == 0
                ? "collect_succeeded"
                : "collect_completed_with_invalid_items");
        record.setRiskType(REASON_NONE);
        record.setRiskLevel("normal");
        record.setNextAction(REASON_NONE);
        record.setRiskEvidenceJson("{}");
        record.setErrorCode(REASON_NONE);
        record.setErrorMessage("");
        record.setDiagnosticJson(resultDiagnosticJson(safeResult, fetchResult));
        if (collectRecordMapper != null) {
            collectRecordMapper.updateById(record);
        }
        updateChannelAfterSuccess(
                record,
                finishedTime,
                authoritative,
                safeResult,
                fetchResult
        );
    }

    /**
     * 保存可用条目但不形成完整快照的部分失败采集。
     *
     * @param run          采集记录
     * @param result       持久化统计
     * @param fetchResult  adapter 完整抓取结果
     * @param reasonCode   部分失败原因码
     * @param reason       部分失败摘要
     */
    @Transactional(rollbackFor = Exception.class)
    public void markRunPartialFailed(
            TbInspirationCollectRecord run,
            PersistResult result,
            HotspotFetchResult fetchResult,
            String reasonCode,
            String reason
    ) {
        markRunPartialFailed(run, result, fetchResult, reasonCode, reason, "{}");
    }

    /**
     * 保存可用条目但不形成完整快照的部分失败采集，并记录短期失败证据元数据。
     *
     * @param run                    采集记录
     * @param result                 持久化统计
     * @param fetchResult            adapter 完整抓取结果
     * @param reasonCode             部分失败原因码
     * @param reason                 部分失败摘要
     * @param failureEvidenceJson    失败证据最小元数据 JSON
     */
    @Transactional(rollbackFor = Exception.class)
    public void markRunPartialFailed(
            TbInspirationCollectRecord run,
            PersistResult result,
            HotspotFetchResult fetchResult,
            String reasonCode,
            String reason,
            String failureEvidenceJson
    ) {
        if (run == null || run.getId() == null) {
            return;
        }
        requireCollectExecution(run);
        PersistResult safeResult = result == null ? PersistResult.empty() : result;
        TbInspirationCollectRecord record = currentRecord(run);
        LocalDateTime finishedTime = utcNow();
        String safeCode = bounded(defaultText(reasonCode, "partial_collect_failure"), 128);
        String safeReason = bounded(defaultText(reason, "collect_completed_with_partial_result"), 1024);
        record.setStage(STAGE_COMPLETED);
        record.setStatus(STATUS_PARTIAL_FAILED);
        record.setStatusReason(statusReason(safeCode, "partial_collect_failure"));
        record.setSnapshotAuthoritative(false);
        record.setFinishedTime(finishedTime);
        record.setSkippedCount(0);
        applyFetchMetadata(record, fetchResult);
        applyCounts(record, safeResult);
        applyPayloadBytes(record, safeResult, fetchResult);
        record.setQualityScore(qualityScore(safeResult));
        record.setQualityLevel("warning");
        record.setQualityReason(bounded(safeReason, 512));
        record.setRiskType("partial_collect_failure");
        record.setRiskLevel("warning");
        record.setNextAction("retry_channel");
        record.setRiskEvidenceJson(mergeDiagnosticJson(
                fetchDiagnosticJson(fetchResult),
                failureEvidenceJson
        ));
        record.setErrorCode(safeCode);
        record.setErrorMessage(safeReason);
        record.setDiagnosticJson(mergeDiagnosticJson(
                resultDiagnosticJson(safeResult, fetchResult),
                failureEvidenceJson
        ));
        if (collectRecordMapper != null) {
            collectRecordMapper.updateById(record);
        }
        if (safeResult.validCount() > 0) {
            updateChannelWithoutCheckpoint(record, finishedTime, true);
        } else {
            updateChannelAfterFailure(record, finishedTime, safeReason, 0);
        }
    }

    /**
     * 将本次渠道采集标记为失败。
     *
     * @param run          采集记录
     * @param errorCode    错误码
     * @param errorMessage 脱敏错误摘要
     * @return 本次运行已经提交的持久化统计
     */
    @Transactional(rollbackFor = Exception.class)
    public PersistResult markRunFailed(
            TbInspirationCollectRecord run,
            String errorCode,
            String errorMessage
    ) {
        return markRunFailed(run, errorCode, errorMessage, 0);
    }

    /**
     * 将本次渠道采集标记为失败，并让合法的上游 Retry-After 进入下一次调度决策。
     *
     * @param run               采集记录
     * @param errorCode         错误码
     * @param errorMessage      脱敏错误摘要
     * @param retryAfterSeconds 上游要求的退避秒数，0 表示未提供
     * @return 本次运行已经提交的持久化统计
     */
    @Transactional(rollbackFor = Exception.class)
    public PersistResult markRunFailed(
            TbInspirationCollectRecord run,
            String errorCode,
            String errorMessage,
            int retryAfterSeconds
    ) {
        return markRunFailed(run, errorCode, errorMessage, retryAfterSeconds, "{}");
    }

    /**
     * 将本次渠道采集标记为失败，并记录短期失败证据元数据。
     *
     * @param run                    采集记录
     * @param errorCode              错误码
     * @param errorMessage           脱敏错误摘要
     * @param retryAfterSeconds      上游要求的退避秒数，0 表示未提供
     * @param failureEvidenceJson    失败证据最小元数据 JSON
     * @return 本次运行已经提交的持久化统计
     */
    @Transactional(rollbackFor = Exception.class)
    public PersistResult markRunFailed(
            TbInspirationCollectRecord run,
            String errorCode,
            String errorMessage,
            int retryAfterSeconds,
            String failureEvidenceJson
    ) {
        return markRunFailed(run, errorCode, errorMessage, retryAfterSeconds, failureEvidenceJson, null);
    }

    /** 抓取结束后仍保留来源取数证据，落库失败的批次须从原游标重试。 */
    @Transactional(rollbackFor = Exception.class)
    public PersistResult markRunFailed(
            TbInspirationCollectRecord run, String errorCode, String errorMessage, int retryAfterSeconds,
            String failureEvidenceJson, HotspotFetchResult fetched
    ) {
        if (run == null || run.getId() == null) {
            return PersistResult.empty();
        }
        requireCollectExecution(run);
        TbInspirationCollectRecord record = currentRecord(run);
        PersistResult committed = PersistResult.fromRecord(record);
        LocalDateTime finishedTime = utcNow();
        String safeCode = bounded(defaultText(errorCode, "fetch_failed"), 128);
        String safeMessage = bounded(clean(errorMessage), 1024);
        record.setStage(STAGE_COMPLETED);
        record.setStatus(committed.fetchedCount() > 0 ? STATUS_PARTIAL_FAILED : STATUS_FAILED);
        record.setStatusReason(statusReason(safeCode, "fetch_failed"));
        record.setSnapshotAuthoritative(false);
        record.setFinishedTime(finishedTime);
        record.setQualityScore(BigDecimal.ZERO);
        record.setQualityLevel("risk");
        record.setQualityReason(bounded(defaultText(safeMessage, "collect_failed"), 512));
        record.setRiskType(fetched == null ? "collect_failure" : "persistence_failure");
        record.setRiskLevel("risk");
        record.setNextAction(fetched != null ? "inspect_persistence" :
                retryAfterSeconds > 0 ? "retry_after" : "inspect_channel");
        record.setRiskEvidenceJson(mergeDiagnosticJson(
                errorDiagnosticJson(safeCode, safeMessage, retryAfterSeconds),
                failureEvidenceJson
        ));
        record.setErrorCode(safeCode);
        record.setErrorMessage(safeMessage);
        String diagnostic = mergeDiagnosticJson(
                errorDiagnosticJson(safeCode, safeMessage, retryAfterSeconds),
                failureEvidenceJson
        );
        long usableCount = 0;
        if (fetched != null) {
            usableCount = fetched.items().stream().filter(this::usableFetchedItem).count();
            ObjectNode evidence = JsonPayloads.objectNode();
            evidence.put("failureStage", "persistence");
            evidence.put("sourceFetchedCount", fetched.items().size());
            evidence.put("sourceValidCount", usableCount);
            evidence.put("notModified", fetched.notModified());
            diagnostic = mergeDiagnosticJson(diagnostic, evidence.toString());
            applyPayloadBytes(record, committed, fetched);
        }
        record.setDiagnosticJson(diagnostic);
        if (collectRecordMapper != null) {
            collectRecordMapper.updateById(record);
        }
        if (fetched == null) {
            updateChannelAfterFailure(record, finishedTime, safeMessage, retryAfterSeconds);
        } else {
            updateChannelWithoutCheckpoint(record, finishedTime, fetched.notModified() || usableCount > 0);
        }
        return committed;
    }

    /**
     * 将本次渠道采集标记为跳过。
     *
     * @param run        采集记录
     * @param reasonCode 跳过原因代码
     * @param reason     跳过原因
     */
    @Transactional(rollbackFor = Exception.class)
    public void markRunSkipped(
            TbInspirationCollectRecord run,
            String reasonCode,
            String reason
    ) {
        if (run == null || run.getId() == null) {
            return;
        }
        requireCollectExecution(run);
        TbInspirationCollectRecord record = currentRecord(run);
        LocalDateTime finishedTime = utcNow();
        String safeReason = bounded(defaultText(reason, "collect_skipped"), 512);
        record.setStage(STAGE_COMPLETED);
        record.setStatus(STATUS_SKIPPED);
        record.setStatusReason(statusReason(reasonCode, "collect_skipped"));
        record.setSnapshotAuthoritative(false);
        record.setFinishedTime(finishedTime);
        record.setSkippedCount(0);
        record.setQualityScore(BigDecimal.ZERO);
        record.setQualityLevel("warning");
        record.setQualityReason(safeReason);
        record.setRiskType(REASON_NONE);
        record.setRiskLevel("normal");
        record.setNextAction("review_channel");
        record.setRiskEvidenceJson("{}");
        record.setErrorCode(REASON_NONE);
        record.setErrorMessage("");
        record.setDiagnosticJson(errorDiagnosticJson(reasonCode, safeReason));
        if (collectRecordMapper != null) {
            collectRecordMapper.updateById(record);
        }
        updateChannelAfterSkipped(record, finishedTime);
    }

    /**
     * 将已进入领域执行的采集记录收敛为取消终态，不推进渠道 checkpoint 或完整快照指针。
     *
     * @param run         采集记录
     * @param result      取消前已经完成的持久化统计
     * @param fetchResult 取消前已经取得的抓取结果
     * @param reason      取消原因
     * @return 保留已提交批次后的持久化统计
     */
    @Transactional(rollbackFor = Exception.class)
    public PersistResult markRunCanceled(
            TbInspirationCollectRecord run,
            PersistResult result,
            HotspotFetchResult fetchResult,
            String reason
    ) {
        if (run == null || run.getId() == null) {
            return PersistResult.empty();
        }
        requireCollectExecution(run);
        TbInspirationCollectRecord record = currentRecord(run);
        PersistResult committed = PersistResult.fromRecord(record);
        PersistResult safeResult = result == null || committed.fetchedCount() >= result.fetchedCount()
                ? committed : result;
        LocalDateTime finishedTime = utcNow();
        String safeReason = bounded(defaultText(reason, "job_cancel_requested"), 512);
        record.setStage(STAGE_COMPLETED);
        record.setStatus(STATUS_CANCELED);
        record.setStatusReason(statusReason("job_cancel_requested", "collect_canceled"));
        record.setSnapshotAuthoritative(false);
        record.setFinishedTime(finishedTime);
        applyFetchMetadata(record, fetchResult);
        applyCounts(record, safeResult);
        applyPayloadBytes(record, safeResult, fetchResult);
        record.setQualityScore(qualityScore(safeResult));
        record.setQualityLevel("warning");
        record.setQualityReason("collect_canceled");
        record.setRiskType(REASON_NONE);
        record.setRiskLevel("normal");
        record.setNextAction(REASON_NONE);
        record.setRiskEvidenceJson("{}");
        record.setErrorCode(REASON_NONE);
        record.setErrorMessage("");
        record.setDiagnosticJson(errorDiagnosticJson("job_cancel_requested", safeReason));
        if (collectRecordMapper != null) {
            collectRecordMapper.updateById(record);
        }
        updateChannelAfterSkipped(record, finishedTime);
        return safeResult;
    }

    /**
     * 将标准采集结果写入渠道事实、归一化热点、行业关系和 observation。
     *
     * @param channel 渠道
     * @param runId   采集记录 ID
     * @param rows    标准采集条目
     * @return 持久化统计
     */
    public PersistResult persistFetchedItems(
            TbInspirationChannel channel,
            Long runId,
            List<HotspotFetchedItem> rows
    ) {
        return persistFetchedItems(channel, runId, rows, isHotlist(channel));
    }

    /**
     * 仅允许当前执行令牌持有者写入渠道事实和 observation。
     */
    public PersistResult persistFetchedItems(
            TbInspirationChannel channel,
            TbInspirationCollectRecord run,
            List<HotspotFetchedItem> rows,
            boolean authoritativeSnapshotCandidate
    ) {
        if (run == null || run.getId() == null) {
            return PersistResult.empty();
        }
        return persistWithStagedContent(channel, run.getId(), rows, authoritativeSnapshotCandidate, run);
    }

    /**
     * 将标准采集结果写入统一事实，并仅在候选快照完整且条目处理无失败时生成掉榜补点。
     *
     * @param channel                       渠道
     * @param runId                         采集记录 ID
     * @param rows                          标准采集条目
     * @param authoritativeSnapshotCandidate 本次抓取是否具备形成完整热榜快照的前提
     * @return 持久化统计
     */
    public PersistResult persistFetchedItems(
            TbInspirationChannel channel,
            Long runId,
            List<HotspotFetchedItem> rows,
            boolean authoritativeSnapshotCandidate
    ) {
        return persistWithStagedContent(channel, runId, rows, authoritativeSnapshotCandidate, null);
    }

    private TransactionTemplate persistenceTransaction;

    @Autowired
    public void setPersistenceTransactionManager(PlatformTransactionManager manager) {
        persistenceTransaction = new TransactionTemplate(manager);
        persistenceTransaction.setTimeout(150);
    }

    /** 先预备正文，再开启写事务；遇到并发修改时重新读取并保存同一批采集结果。 */
    private PersistResult persistWithStagedContent(TbInspirationChannel channel, Long runId,
            List<HotspotFetchedItem> rows, boolean authoritative, TbInspirationCollectRecord run) {
        if (channel == null || channel.getId() == null || runId == null) return PersistResult.empty();
        // RSS/Atom 是增量事实，不形成全榜掉榜快照。逐批提交限制对象、事件与锁的生命周期；
        // 热榜仍整榜原子提交。每批重新检查 fencing token，失败后的重试按稳定身份幂等写入。
        if (!isHotlist(channel) && rows != null && rows.size() > 200) {
            PersistResult total = PersistResult.empty();
            for (int offset = 0; offset < rows.size(); offset += 200) {
                total = total.plus(persistWithStagedContent(channel, runId,
                        rows.subList(offset, Math.min(rows.size(), offset + 200)), false, run));
            }
            return total;
        }
        for (int attempt = 0; ; attempt++) {
            Map<HotspotFetchedItem, ChannelItemContentStorage.StagedContent> staged = new IdentityHashMap<>();
            try {
                List<PreparedFetchedItem> candidates = prepareFetchedItems(channel, safeRows(rows).stream()
                        .filter(row -> row != null && !row.sourceRemoval() && contentStorage.isLargeBody(row)).toList(), utcNow());
                // 无锁快照只用于避免重复上传；事务内仍会重新读取并校验内容指纹。
                for (PreparedFetchedItem candidate : resolvePreparedChannelItems(channel, candidates, utcNow())) {
                    boolean changed = candidate.inserted() || !Objects.equals(
                            candidate.channelItem().getContentFingerprint(), candidate.contentFingerprint());
                    if (contentStorage.requiresUpload(candidate.row(), candidate.channelItem(), changed)) {
                        staged.put(candidate.row(), contentStorage.stage(channel, candidate.row(), candidate.channelItemKey()));
                    }
                }
                Supplier<PersistResult> write = () -> {
                    if (run != null) requireCollectExecution(run);
                    if (Thread.currentThread().isInterrupted()) throw new IllegalStateException("采集持久化已取消");
                    return persistPreparedItems(channel, runId, rows, authoritative, staged);
                };
                PersistResult result = persistenceTransaction == null ? write.get() : persistenceTransaction.execute(status -> write.get());
                staged.values().forEach(ChannelItemContentStorage.StagedContent::complete);
                return result;
            } catch (ChannelItemContentStorage.StaleContentStageException ex) {
                if (attempt >= 1) throw ex;
            } catch (OptimisticLockingFailureException ex) {
                // 只有独立事务已回滚，才可用同一批采集数据重读、重算并重试。
                if (attempt >= 1 || persistenceTransaction == null
                        || TransactionSynchronizationManager.isActualTransactionActive()) {
                    throw ex;
                }
            } finally {
                staged.values().forEach(ChannelItemContentStorage.StagedContent::close);
            }
        }
    }

    private PersistResult persistPreparedItems(TbInspirationChannel channel, Long runId,
            List<HotspotFetchedItem> rows, boolean authoritativeSnapshotCandidate,
            Map<HotspotFetchedItem, ChannelItemContentStorage.StagedContent> staged) {
        TbInspirationCollectRecord collectRecord = findCollectRecord(runId);
        JsonNode executionProfiles = JsonPayloads.parseJson(collectRecord == null ? "{}" : collectRecord.getExecutionSnapshotJson())
                .path("profiles");
        int retentionDays = com.pip.studio.module.inspiration.service.ops.InspirationConfigPolicy
                .effective("retention", executionProfiles.path("retention").path("config")).path("channelItemDays").asInt();
        LocalDateTime capturedTime = collectRecord == null
                ? utcNow()
                : defaultTime(collectRecord.getStartedTime(), utcNow());
        boolean hotlist = isHotlist(channel);
        TbInspirationPlatform platform = hotlist ? findPlatform(channel.getPlatformId()) : null;
        int fetched = 0;
        int valid = 0;
        int invalid = 0;
        int inserted = 0;
        int updated = 0;
        int unchanged = 0;
        int normalized = 0;
        int failed = 0;
        int skipped = 0;
        int observations = 0;
        long payloadBytes = 0L;
        boolean removalHeatChanged = false;
        int offBoardObservationCount = 0;
        Set<Long> hitChannelItemIds = new LinkedHashSet<>();
        List<HotspotFetchedItem> activeRows = new ArrayList<>();
        List<HotspotFetchedItem> removalRows = new ArrayList<>();
        for (HotspotFetchedItem row : safeRows(rows)) {
            fetched++;
            payloadBytes += payloadBytes(row);
            if (!usableFetchedItem(row)) {
                invalid++;
            } else if (row.sourceRemoval()) {
                removalRows.add(row);
            } else {
                activeRows.add(row);
            }
        }
        boolean authoritativeCurrentState = hotlist
                && authoritativeSnapshotCandidate
                && invalid == 0;
        List<PreparedFetchedItem> preparedItems = prepareFetchedItems(channel, activeRows, capturedTime);
        skipped = Math.max(0, activeRows.size() - preparedItems.size());
        lockPreparedIdentities(channel, preparedItems);
        preparedItems = resolvePreparedChannelItems(channel, preparedItems, capturedTime);
        List<ResolvedRemoval> resolvedRemovals = resolveRemovalItems(channel, removalRows);
        skipped += Math.max(0, removalRows.size() - resolvedRemovals.size());
        List<PreparedChannelResult> channelResults = new ArrayList<>();
        Map<String, BigDecimal> historicalPeaks = new LinkedHashMap<>();
        for (PreparedFetchedItem prepared : preparedItems) {
            PreparedChannelResult result = prepareChannelItem(
                    channel,
                    platform,
                    prepared,
                    channelResults.size() + 1,
                    capturedTime,
                    authoritativeCurrentState,
                    retentionDays,
                    staged.get(prepared.row())
            );
            HotspotFetchedItem row = prepared.row();
            if (authoritativeCurrentState && observationMapper != null && rawHeatValue(row).signum() > 0
                    && !HotspotFetchedItem.METRIC_TYPE_UNKNOWN.equals(row.metricType()) && row.metricConfidence() >= 0.7D) {
                BigDecimal peak = historicalPeaks.computeIfAbsent(row.metricType() + "|" + row.metricUnit(),
                        key -> defaultDecimal(observationMapper.historicalBoardPeak(channel.getId(), row.metricType(),
                                row.metricUnit(), capturedTime.minusDays(7), capturedTime), BigDecimal.ZERO));
                if (peak.signum() > 0) {
                    TbInspirationChannelItem item = prepared.channelItem();
                    ObjectNode meta = (ObjectNode) JsonPayloads.parseJson(item.getMetaJson());
                    ((ObjectNode) meta.get("heatEvidence")).put("historicalMetricFactor",
                            HotspotTrendSnapshotCalculator.historicalMetricFactor(rawHeatValue(row), peak));
                    item.setMetaJson(JsonPayloads.toJsonString(meta));
                }
            }
            channelResults.add(result);
        }
        upsertChannelItems(channelResults);
        PersistenceBatchContext batchContext = preloadBatchContext(
                channel,
                platform,
                runId,
                capturedTime,
                preparedItems,
                resolvedRemovals.stream()
                        .map(ResolvedRemoval::channelItem)
                        .toList()
        );
        List<ClassificationTarget> classificationTargets = new ArrayList<>();
        List<PreparedHotspotResult> hotspotResults = new ArrayList<>();
        List<HotspotDiscoveredDTO> discoveryEvents = new ArrayList<>();
        for (PreparedChannelResult result : channelResults) {
            PreparedFetchedItem prepared = result.prepared();
            TbInspirationChannelItem channelItem = prepared.channelItem();
            valid++;
            hitChannelItemIds.add(channelItem.getId());
            classificationTargets.add(channelItemClassificationTarget(channelItem));
            TbHotspotItem hotspotItem = hotlist
                    ? upsertHotspot(
                    channelItem,
                    channel,
                    prepared.hotspotFingerprint(),
                    capturedTime,
                    authoritativeCurrentState,
                    batchContext
            )
                    : null;
            hotspotResults.add(new PreparedHotspotResult(result, hotspotItem));
            if (result.changeType() == ChangeType.INSERTED) {
                inserted++;
            } else if (result.changeType() == ChangeType.UPDATED) {
                updated++;
            } else {
                unchanged++;
            }
            if (hotspotItem != null) {
                normalized++;
            }
        }
        flushDirtyHotspots(batchContext);
        for (PreparedHotspotResult result : hotspotResults) {
            PreparedFetchedItem prepared = result.channelResult().prepared();
            TbInspirationChannelItem channelItem = prepared.channelItem();
            TbHotspotItem hotspotItem = result.hotspotItem();
            if (hotspotItem != null) {
                classificationTargets.add(hotspotClassificationTarget(hotspotItem));
            }
            boolean observationWritten = hotlist
                    || result.channelResult().changeType() != ChangeType.UNCHANGED;
            if (observationWritten) {
                appendHitObservation(
                        channel,
                        platform,
                        runId,
                        channelItem,
                        hotspotItem,
                        prepared.row(),
                        result.channelResult().fallbackRank(),
                        capturedTime,
                        authoritativeCurrentState,
                        batchContext
                );
                observations++;
            }
            TbInspirationItemObservation observation = observationWritten
                    ? batchContext.currentObservation(channelItem.getId())
                    : null;
            appendDiscoveryEvent(discoveryEvents, discoveryEvent(
                    channel,
                    collectRecord,
                    runId,
                    channelItem,
                    hotspotItem,
                    prepared.row(),
                    result.channelResult().changeType(),
                    observation == null ? null : observation.getId(),
                    capturedTime
            ));
        }
        for (ResolvedRemoval removal : resolvedRemovals) {
            TbInspirationChannelItem channelItem = removal.channelItem();
            HotspotFetchedItem row = removal.row();
            valid++;
            hitChannelItemIds.add(channelItem.getId());
            boolean changed = applySourceRemoval(
                    channel,
                    runId,
                    channelItem,
                    row,
                    capturedTime,
                    batchContext,
                    retentionDays
            );
            if (changed) {
                updated++;
                removalHeatChanged = true;
            } else {
                unchanged++;
            }
            TbHotspotItem hotspotItem = batchContext.hotspotByChannelItemId(channelItem.getId());
            if (hotspotItem != null) {
                normalized++;
            }
            observations++;
            TbInspirationItemObservation observation = batchContext.currentObservation(channelItem.getId());
            appendDiscoveryEvent(discoveryEvents, discoveryEvent(
                    channel,
                    collectRecord,
                    runId,
                    channelItem,
                    hotspotItem,
                    row,
                    ChangeType.DELETED,
                    observation == null ? null : observation.getId(),
                    capturedTime
            ));
        }
        classifyTargets(classificationTargets, executionProfiles.path("industry"));
        if (authoritativeCurrentState && failed == 0) {
            offBoardObservationCount = appendOffBoardObservations(
                    channel,
                    runId,
                    hitChannelItemIds,
                    capturedTime,
                    batchContext
            );
            observations += offBoardObservationCount;
        }
        flushDirtyChannelItems(batchContext);
        flushDirtyHotspots(batchContext);
        synchronizeObservationGlobalHeat(batchContext, runId);
        flushDirtyObservations(batchContext, capturedTime);
        markAffectedHotspotsDirty(
                channel,
                hotlist && (
                        channelResults.stream().anyMatch(PreparedChannelResult::heatInputChanged)
                                || removalHeatChanged
                                || offBoardObservationCount > 0
                )
        );
        if (discoveryEventPublisher != null && !discoveryEvents.isEmpty()) {
            discoveryEventPublisher.publishAfterCommit(discoveryEvents);
        }
        PersistResult result = new PersistResult(
                fetched,
                valid,
                invalid,
                inserted,
                updated,
                unchanged,
                normalized,
                failed,
                skipped,
                observations,
                payloadBytes
        );
        if (collectRecord != null) {
            // 进度与本批事实同事务提交，后续批失败、超时或进程退出也不会漏记。
            applyCounts(collectRecord, PersistResult.fromRecord(collectRecord).plus(result));
            collectRecordMapper.updateById(collectRecord);
        }
        return result;
    }

    private void markAffectedHotspotsDirty(TbInspirationChannel channel, boolean heatChanged) {
        if (!heatChanged || hotspotItemMapper == null || channel == null || channel.getId() == null) {
            return;
        }
        hotspotItemMapper.markHotspotsDirtyByChannelIds(List.of(channel.getId()));
    }

    private List<PreparedFetchedItem> prepareFetchedItems(
            TbInspirationChannel channel,
            List<HotspotFetchedItem> rows,
            LocalDateTime capturedTime
    ) {
        List<PreparedIdentity> identities = new ArrayList<>();
        for (HotspotFetchedItem row : safeRows(rows)) {
            if (row == null || clean(row.title()).isBlank()) {
                continue;
            }
            String canonicalUrl = canonicalUrl(row);
            String primaryMediaHash = clean(row.imageUrl()).isBlank()
                    ? null
                    : identityService.sha256(clean(row.imageUrl()));
            String contentBodyHash = clean(row.contentBody()).isBlank()
                    ? null
                    : identityService.sha256(row.contentBody());
            String sourceMetadataHash = identityService.sha256(String.join(
                    "\n",
                    authorsJson(row),
                    mediaJson(row)
            ));
            String titleFingerprint = identityService.titleFingerprint(row.title());
            String contentFingerprint = identityService.contentFingerprint(
                    row.title(),
                    row.description(),
                    row.author(),
                    canonicalUrl,
                    row.publishedAt(),
                    primaryMediaHash,
                    contentBodyHash,
                    sourceMetadataHash
            );
            String channelItemKey = identityService.stableSourceItemKey(
                    channel.getChannelKey(),
                    row.sourceItemKey(),
                    row.externalId(),
                    canonicalUrl,
                    row.title()
            );
            identities.add(new PreparedIdentity(
                    row,
                    canonicalUrl,
                    primaryMediaHash,
                    titleFingerprint,
                    contentFingerprint,
                    channelItemKey,
                    identityService.itemFingerprint(canonicalUrl, row.title())
            ));
        }
        if (identities.isEmpty()) {
            return List.of();
        }
        Map<String, PreparedFetchedItem> preparedByKey = new LinkedHashMap<>();
        for (PreparedIdentity identity : identities) {
            if (preparedByKey.containsKey(identity.channelItemKey())) {
                continue;
            }
            TbInspirationChannelItem channelItem = new TbInspirationChannelItem();
            channelItem.setId(IdWorker.getId());
            channelItem.setFirstSeenTime(capturedTime);
            preparedByKey.put(identity.channelItemKey(), new PreparedFetchedItem(
                    identity.row(),
                    identity.canonicalUrl(),
                    identity.primaryMediaHash(),
                    identity.titleFingerprint(),
                    identity.contentFingerprint(),
                    identity.channelItemKey(),
                    identity.hotspotFingerprint(),
                    channelItem,
                    true
            ));
        }
        return List.copyOf(preparedByKey.values());
    }

    private boolean usableFetchedItem(HotspotFetchedItem row) {
        return row != null && (row.sourceRemoval() ? hasRemovalIdentity(row) : !clean(row.title()).isBlank());
    }

    private boolean hasRemovalIdentity(HotspotFetchedItem row) {
        return row != null && !firstNotBlank(
                row.sourceItemKey(),
                row.externalId(),
                canonicalUrl(row)
        ).isBlank();
    }

    private List<ResolvedRemoval> resolveRemovalItems(
            TbInspirationChannel channel,
            List<HotspotFetchedItem> rows
    ) {
        if (channelItemMapper == null || channel == null || channel.getId() == null
                || rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<RemovalIdentity> identities = rows.stream()
                .filter(Objects::nonNull)
                .filter(this::hasRemovalIdentity)
                .map(row -> removalIdentity(channel, row))
                .toList();
        Set<String> channelItemKeys = identities.stream()
                .flatMap(identity -> identity.channelItemKeys().stream())
                .filter(value -> !clean(value).isBlank())
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        Set<String> externalIds = identities.stream()
                .map(RemovalIdentity::externalId)
                .filter(value -> !clean(value).isBlank())
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        Set<String> canonicalUrlHashes = identities.stream()
                .map(RemovalIdentity::canonicalUrlHash)
                .filter(value -> !clean(value).isBlank())
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        List<TbInspirationChannelItem> candidates = safeList(
                channelItemMapper.selectRemovalCandidates(
                        channel.getId(),
                        channelItemKeys,
                        externalIds,
                        canonicalUrlHashes
                )
        );
        List<Long> candidateIds = candidates.stream()
                .map(TbInspirationChannelItem::getId)
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
        if (hotspotItemMapper != null && !candidateIds.isEmpty()) {
            hotspotItemMapper.lockChannelItems(candidateIds);
            candidates = safeList(channelItemMapper.selectBatchIds(candidateIds));
        }
        Map<String, TbInspirationChannelItem> byChannelItemKey = new LinkedHashMap<>();
        Map<String, TbInspirationChannelItem> byExternalId = new LinkedHashMap<>();
        Map<String, TbInspirationChannelItem> byCanonicalUrlHash = new LinkedHashMap<>();
        for (TbInspirationChannelItem candidate : candidates) {
            if (candidate == null || candidate.getId() == null
                    || !Objects.equals(channel.getId(), candidate.getChannelId())) {
                continue;
            }
            putIfNotBlank(byChannelItemKey, candidate.getChannelItemKey(), candidate);
            putIfNotBlank(byExternalId, candidate.getExternalId(), candidate);
            putIfNotBlank(byCanonicalUrlHash, candidate.getCanonicalUrlHash(), candidate);
        }
        Set<Long> resolvedIds = new LinkedHashSet<>();
        List<ResolvedRemoval> result = new ArrayList<>();
        for (RemovalIdentity identity : identities) {
            TbInspirationChannelItem matched = identity.channelItemKeys().stream()
                    .map(byChannelItemKey::get)
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse(null);
            if (matched == null && !clean(identity.externalId()).isBlank()) {
                matched = byExternalId.get(identity.externalId());
            }
            if (matched == null && !clean(identity.canonicalUrlHash()).isBlank()) {
                matched = byCanonicalUrlHash.get(identity.canonicalUrlHash());
            }
            if (matched != null && resolvedIds.add(matched.getId())) {
                result.add(new ResolvedRemoval(identity.row(), matched));
            }
        }
        return List.copyOf(result);
    }

    private RemovalIdentity removalIdentity(
            TbInspirationChannel channel,
            HotspotFetchedItem row
    ) {
        String canonicalUrl = canonicalUrl(row);
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        keys.add(identityService.stableSourceItemKey(
                channel.getChannelKey(),
                row.sourceItemKey(),
                row.externalId(),
                canonicalUrl,
                row.title()
        ));
        keys.add(clean(row.sourceItemKey()));
        keys.add(clean(row.externalId()));
        keys.removeIf(value -> value.isBlank() || value.length() > 255);
        return new RemovalIdentity(
                row,
                List.copyOf(keys),
                clean(row.externalId()),
                canonicalUrl.isBlank() ? "" : identityService.sha256(canonicalUrl)
        );
    }

    private <T> void putIfNotBlank(Map<String, T> target, String key, T value) {
        String normalizedKey = clean(key);
        if (!normalizedKey.isBlank()) {
            target.putIfAbsent(normalizedKey, value);
        }
    }

    private PersistenceBatchContext preloadBatchContext(
            TbInspirationChannel channel,
            TbInspirationPlatform platform,
            Long runId,
            LocalDateTime capturedTime,
            List<PreparedFetchedItem> preparedItems,
            Collection<TbInspirationChannelItem> additionalChannelItems
    ) {
        PersistenceBatchContext context = new PersistenceBatchContext();
        context.putChannel(channel);
        if (platform != null) context.platformsById.put(platform.getId(), platform);
        for (PreparedFetchedItem prepared : safeList(preparedItems)) {
            context.putChannelItem(prepared.channelItem());
        }
        context.putChannelItems(additionalChannelItems);
        Set<Long> initialChannelItemIds = context.channelItemIds();
        boolean hotlist = isHotlist(channel);
        if (hotlist && hotspotItemMapper != null && !initialChannelItemIds.isEmpty()) {
            context.putHotspots(hotspotItemMapper.selectBySourceChannelItemIds(initialChannelItemIds));
        }
        Set<String> fingerprints = preparedItems == null ? Set.of() : preparedItems.stream()
                .map(PreparedFetchedItem::hotspotFingerprint)
                .filter(value -> !clean(value).isBlank())
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        if (hotlist && hotspotItemMapper != null && !fingerprints.isEmpty()) {
            context.putHotspots(hotspotItemMapper.selectList(
                    new LambdaQueryWrapper<TbHotspotItem>()
                            .in(TbHotspotItem::getItemFingerprint, fingerprints)
            ));
        }
        if (hotlist) {
            Set<String> titles = safeList(preparedItems).stream()
                    .filter(row -> identityService.isEventTitle(row.row().title()))
                    .flatMap(row -> java.util.stream.Stream.of(row.titleFingerprint(),
                            identityService.eventTitleFingerprint(row.row().title())))
                    .collect(java.util.stream.Collectors.toSet());
            if (hotspotItemMapper != null && !titles.isEmpty()) {
                context.putHotspots(hotspotItemMapper.selectList(new LambdaQueryWrapper<TbHotspotItem>()
                        .in(TbHotspotItem::getTitleFingerprint, titles)
                        .eq(TbHotspotItem::getDisplayStatus, "active")
                        .between(TbHotspotItem::getFirstSeenTime, capturedTime.minusHours(36), capturedTime)));
            }
            preloadCoverageItems(context);
        }
        preloadObservations(context, runId, capturedTime, context.channelItemIds());
        return context;
    }

    private void preloadCoverageItems(PersistenceBatchContext context) {
        Set<Long> sourceItemIds = context.hotspots().stream()
                .flatMap(item -> numericIds(item.getSourceChannelItemIdsJson()).stream())
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        sourceItemIds.removeAll(context.channelItemIds());
        if (channelItemMapper != null && !sourceItemIds.isEmpty()) {
            context.putChannelItems(channelItemMapper.selectBatchIds(sourceItemIds));
        }
        Set<Long> channelIds = context.channelItems().stream()
                .map(TbInspirationChannelItem::getChannelId)
                .filter(Objects::nonNull)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        channelIds.removeAll(context.channelIds());
        if (channelMapper != null && !channelIds.isEmpty()) {
            context.putChannels(channelMapper.selectBatchIds(channelIds));
        }
    }

    private void preloadObservations(
            PersistenceBatchContext context,
            Long runId,
            LocalDateTime capturedTime,
            Collection<Long> channelItemIds
    ) {
        if (observationMapper == null
                || runId == null
                || capturedTime == null
                || channelItemIds == null
                || channelItemIds.isEmpty()) {
            return;
        }
        context.putCurrentObservations(observationMapper.selectList(
                new LambdaQueryWrapper<TbInspirationItemObservation>()
                        .eq(TbInspirationItemObservation::getObservationDate, capturedTime.toLocalDate())
                        .eq(TbInspirationItemObservation::getCollectRecordId, runId)
                        .in(TbInspirationItemObservation::getChannelItemId, channelItemIds)
        ));
        context.putLatestObservations(observationMapper.selectLatestByChannelItemIds(channelItemIds));
    }

    private void lockPreparedIdentities(
            TbInspirationChannel channel,
            List<PreparedFetchedItem> preparedItems
    ) {
        if (hotspotItemMapper == null || preparedItems == null || preparedItems.isEmpty()) {
            return;
        }
        List<String> channelItemKeys = preparedItems.stream()
                .map(PreparedFetchedItem::channelItemKey)
                .filter(value -> !clean(value).isBlank())
                .map(value -> channel.getId() + ":" + value)
                .distinct()
                .sorted()
                .toList();
        if (!channelItemKeys.isEmpty()) {
            hotspotItemMapper.lockChannelItemKeys(channelItemKeys);
        }
        if (!isHotlist(channel)) {
            return;
        }
        List<String> fingerprints = preparedItems.stream()
                .flatMap(row -> identityService.isEventTitle(row.row().title())
                        ? java.util.stream.Stream.of(row.hotspotFingerprint(), "event:" + identityService.eventTitleFingerprint(row.row().title()))
                        : java.util.stream.Stream.of(row.hotspotFingerprint()))
                .filter(value -> !clean(value).isBlank())
                .distinct()
                .sorted()
                .toList();
        if (!fingerprints.isEmpty()) {
            hotspotItemMapper.lockFingerprints(fingerprints);
        }
    }

    private List<PreparedFetchedItem> resolvePreparedChannelItems(
            TbInspirationChannel channel,
            List<PreparedFetchedItem> preparedItems,
            LocalDateTime capturedTime
    ) {
        if (preparedItems == null || preparedItems.isEmpty()) {
            return List.of();
        }
        Set<String> channelItemKeys = preparedItems.stream()
                .map(PreparedFetchedItem::channelItemKey)
                .filter(value -> !clean(value).isBlank())
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        Map<String, TbInspirationChannelItem> channelItemsByKey = new LinkedHashMap<>();
        if (channelItemMapper != null && !channelItemKeys.isEmpty()) {
            for (TbInspirationChannelItem item : safeList(channelItemMapper.selectList(
                    new LambdaQueryWrapper<TbInspirationChannelItem>()
                            .eq(TbInspirationChannelItem::getChannelId, channel.getId())
                            .in(TbInspirationChannelItem::getChannelItemKey, channelItemKeys)
            ))) {
                if (item != null && !clean(item.getChannelItemKey()).isBlank()) {
                    channelItemsByKey.putIfAbsent(item.getChannelItemKey(), item);
                }
            }
        }
        Map<String, TbInspirationChannelItem> newItemsByKey = new LinkedHashMap<>();
        List<PreparedFetchedItem> resolved = new ArrayList<>();
        for (PreparedFetchedItem prepared : preparedItems) {
            TbInspirationChannelItem existing = channelItemsByKey.get(prepared.channelItemKey());
            boolean inserted = existing == null;
            TbInspirationChannelItem channelItem = existing;
            if (channelItem == null) {
                channelItem = newItemsByKey.computeIfAbsent(prepared.channelItemKey(), ignored -> {
                    TbInspirationChannelItem created = prepared.channelItem();
                    created.setFirstSeenTime(capturedTime);
                    return created;
                });
            }
            resolved.add(new PreparedFetchedItem(
                    prepared.row(),
                    prepared.canonicalUrl(),
                    prepared.primaryMediaHash(),
                    prepared.titleFingerprint(),
                    prepared.contentFingerprint(),
                    prepared.channelItemKey(),
                    prepared.hotspotFingerprint(),
                    channelItem,
                    inserted
            ));
        }
        return resolved;
    }

    private PreparedChannelResult prepareChannelItem(
            TbInspirationChannel channel,
            TbInspirationPlatform platform,
            PreparedFetchedItem prepared,
            int fallbackRank,
            LocalDateTime capturedTime,
            boolean authoritativeCurrentState,
            int retentionDays,
            ChannelItemContentStorage.StagedContent staged
    ) {
        HotspotFetchedItem row = prepared.row();
        TbInspirationChannelItem channelItem = prepared.channelItem();
        boolean inserted = prepared.inserted();
        List<Object> previousContent = channelItemContentState(channelItem);
        ChannelHeatInput previousHeatInput = channelHeatInput(channelItem);
        boolean changed = inserted || !Objects.equals(
                channelItem.getContentFingerprint(),
                prepared.contentFingerprint()
        );
        fillChannelItem(
                channelItem,
                channel,
                platform,
                row,
                fallbackRank,
                capturedTime,
                prepared.canonicalUrl(),
                prepared.primaryMediaHash(),
                prepared.titleFingerprint(),
                prepared.contentFingerprint(),
                prepared.channelItemKey(),
                changed,
                inserted,
                authoritativeCurrentState,
                retentionDays,
                staged
        );
        ChangeType changeType = inserted ? ChangeType.INSERTED : changed ? ChangeType.UPDATED : ChangeType.UNCHANGED;
        boolean heatInputChanged = inserted || authoritativeCurrentState
                && !Objects.equals(previousHeatInput, channelHeatInput(channelItem));
        return new PreparedChannelResult(prepared, changeType, fallbackRank, heatInputChanged,
                !inserted && previousContent.equals(channelItemContentState(channelItem)));
    }

    private ChannelHeatInput channelHeatInput(TbInspirationChannelItem item) {
        if (item == null) {
            return ChannelHeatInput.empty();
        }
        return new ChannelHeatInput(
                defaultInt(item.getCurrentRankNo(), 0),
                Boolean.TRUE.equals(item.getHeatAvailable()),
                canonicalDecimal(item.getCurrentRawHeatValue()),
                canonicalDecimal(item.getHeatScore()),
                clean(item.getPresenceStatus()),
                heatEvidenceFingerprint(item.getMetaJson())
        );
    }

    private String heatEvidenceFingerprint(String metaJson) {
        JsonNode evidence = JsonPayloads.parseJson(metaJson);
        evidence = evidence == null ? null : evidence.path("heatEvidence");
        String[] fields = {
                "heatVersion",
                "rankScore",
                "sourceTopN",
                "platformWeight",
                "channelWeight",
                "combinedWeight",
                "rankConfidence",
                "metricConfidence",
                "signalConfidence",
                "compositeConfidence",
                "metricPercentile",
                "momentum",
                "heatScore"
        };
        StringBuilder fingerprint = new StringBuilder();
        for (String field : fields) {
            if (fingerprint.length() > 0) {
                fingerprint.append('|');
            }
            fingerprint.append(field).append('=').append(heatEvidenceValue(evidence, field));
        }
        return fingerprint.toString();
    }

    private String heatEvidenceValue(JsonNode evidence, String field) {
        if (evidence == null || !evidence.isObject()) {
            return "";
        }
        JsonNode value = evidence.get(field);
        if (value == null || value.isNull() || value.isMissingNode()) {
            return "";
        }
        if (value.isNumber()) {
            return canonicalDecimal(value.decimalValue()).toPlainString();
        }
        return clean(value.asText());
    }

    private BigDecimal canonicalDecimal(BigDecimal value) {
        if (value == null) {
            return null;
        }
        return value.compareTo(BigDecimal.ZERO) == 0
                ? BigDecimal.ZERO
                : value.stripTrailingZeros();
    }

    /** 非运行字段逐项相等才走窄更新；不能仅依赖内容指纹，避免漏掉权限、URL、媒体等变化。 */
    private List<Object> channelItemContentState(TbInspirationChannelItem item) {
        return java.util.Arrays.asList(
                item.getWorkspaceId(),
                item.getExternalId(),
                item.getTitleFingerprint(),
                item.getContentFingerprint(),
                item.getTitle(),
                item.getSummary(),
                item.getContentFormat(),
                item.getContentBody(),
                item.getContentStorageKey(),
                item.getContentSizeBytes(),
                item.getAuthor(),
                item.getContentLanguage(),
                item.getSourceUrl(),
                item.getCanonicalUrl(),
                item.getCanonicalUrlHash(),
                item.getCoverSourceUrl(),
                item.getCoverStorageKey(),
                item.getMediaSchemaVersion(),
                item.getMediaJson(),
                item.getPrimaryMediaHash(),
                item.getPublishedTime(),
                item.getSourceUpdatedTime(),
                item.getPublishedTimeReliable(),
                item.getComplianceStatus(),
                item.getComplianceReason(),
                item.getRightsStatus(),
                item.getLicenseCode(),
                item.getAttributionText(),
                item.getFirstSeenTime(),
                item.getContentChangedTime());
    }

    /** 非运行字段逐项相等才走窄更新；不能仅依赖内容指纹，避免漏掉权限、URL、媒体等变化。 */
    private List<Object> hotspotContentState(TbHotspotItem item) {
        return java.util.Arrays.asList(
                item.getItemFingerprint(),
                item.getTitleFingerprint(),
                item.getTitle(),
                item.getSummary(),
                item.getPrimaryChannelItemId(),
                item.getSourceChannelItemIdsJson(),
                item.getChannelCoverageCount(),
                item.getPlatformCoverageCount(),
                item.getFirstSeenTime());
    }

    private void upsertChannelItems(List<PreparedChannelResult> results) {
        if (channelItemMapper == null || results == null || results.isEmpty()) {
            return;
        }
        Map<String, TbInspirationChannelItem> uniqueItems = new LinkedHashMap<>();
        for (PreparedChannelResult result : results) {
            if (result != null
                    && result.prepared() != null
                    && result.prepared().channelItem() != null
                    && !clean(result.prepared().channelItemKey()).isBlank()) {
                uniqueItems.put(result.prepared().channelItemKey(), result.prepared().channelItem());
            }
        }
        Set<String> fullWriteKeys = results.stream()
                .filter(result -> result != null && result.prepared() != null && !result.runtimeOnly())
                .map(result -> result.prepared().channelItemKey()).collect(java.util.stream.Collectors.toSet());
        List<TbInspirationChannelItem> full = uniqueItems.entrySet().stream()
                .filter(entry -> fullWriteKeys.contains(entry.getKey())).map(Map.Entry::getValue).toList();
        List<TbInspirationChannelItem> runtime = uniqueItems.entrySet().stream()
                .filter(entry -> !fullWriteKeys.contains(entry.getKey())).map(Map.Entry::getValue).toList();
        List<TbInspirationChannelItem> persisted = new ArrayList<>();
        if (!full.isEmpty()) {
            persisted.addAll(writeBatches(full, channelItemMapper::upsertBatch));
        }
        if (!runtime.isEmpty()) {
            List<TbInspirationChannelItem> updated = writeBatches(runtime, channelItemMapper::updateRuntimeBatch);
            if (updated.size() != runtime.size()) {
                throw new OptimisticLockingFailureException("渠道条目版本已变化，采集事务需重试");
            }
            persisted.addAll(updated);
        }
        Map<String, Long> persistedIds = persisted.stream()
                .filter(item -> item != null
                        && item.getId() != null
                        && !clean(item.getChannelItemKey()).isBlank())
                .collect(java.util.stream.Collectors.toMap(
                        item -> clean(item.getChannelItemKey()),
                        TbInspirationChannelItem::getId,
                        (left, right) -> left,
                        LinkedHashMap::new
                ));
        for (PreparedChannelResult result : results) {
            TbInspirationChannelItem item = result.prepared().channelItem();
            Long persistedId = persistedIds.get(clean(result.prepared().channelItemKey()));
            if (persistedId != null) {
                item.setId(persistedId);
            }
        }
    }

    private ClassificationTarget channelItemClassificationTarget(TbInspirationChannelItem channelItem) {
        return new ClassificationTarget(
                "channel_item",
                channelItem.getId(),
                channelItem.getWorkspaceId(),
                channelItem.getContentFingerprint(),
                channelItem.getTitle(),
                channelItem.getSummary(),
                ""
        );
    }

    private ClassificationTarget hotspotClassificationTarget(TbHotspotItem hotspotItem) {
        return new ClassificationTarget(
                "hotspot_item",
                hotspotItem.getId(),
                null,
                hotspotItem.getItemFingerprint(),
                hotspotItem.getTitle(),
                hotspotItem.getSummary(),
                ""
        );
    }

    private void fillChannelItem(
            TbInspirationChannelItem item,
            TbInspirationChannel channel,
            TbInspirationPlatform platform,
            HotspotFetchedItem row,
            int fallbackRank,
            LocalDateTime capturedTime,
            String canonicalUrl,
            String primaryMediaHash,
            String titleFingerprint,
            String contentFingerprint,
            String channelItemKey,
            boolean changed,
            boolean inserted,
            boolean authoritativeCurrentState,
            int retentionDays,
            ChannelItemContentStorage.StagedContent staged
    ) {
        boolean hotlist = isHotlist(channel);
        HotspotTrendSnapshotCalculator.HeatScoreCalculation heatCalculation = hotlist
                ? calculateSourceHeatScore(channel, platform, row, effectiveRank(row, fallbackRank))
                : HotspotTrendSnapshotCalculator.HeatScoreCalculation.empty();
        LocalDateTime parsedPublishedTime = parseTime(row.publishedAt());
        boolean publishedReliable = parsedPublishedTime != null && row.publishedAtConfidence() >= 0.5D;
        LocalDateTime effectivePublishedTime = parsedPublishedTime == null
                ? defaultTime(item.getPublishedTime(), capturedTime)
                : parsedPublishedTime;
        item.setChannelId(channel.getId());
        item.setWorkspaceId(channelWorkspaceId(channel));
        item.setChannelItemKey(bounded(channelItemKey, 255));
        item.setExternalId(nullableBounded(row.externalId(), 255));
        item.setTitleFingerprint(titleFingerprint);
        item.setContentFingerprint(contentFingerprint);
        item.setTitle(bounded(row.title(), 512));
        item.setSummary(clean(row.description()));
        contentStorage.persist(item, channel, row, changed, staged);
        item.setAuthor(defaultText(
                bounded(row.author(), 255),
                row.authors().stream()
                        .map(author -> bounded(author.name(), 255))
                        .filter(value -> !clean(value).isBlank())
                        .findFirst()
                        .orElse("unknown")
        ));
        item.setContentLanguage(defaultText(row.language(), defaultText(channel.getLanguageOverride(), "und")));
        item.setSourceUrl(nullableText(row.url()));
        item.setCanonicalUrl(nullableText(canonicalUrl));
        item.setCanonicalUrlHash(canonicalUrl.isBlank() ? null : identityService.sha256(canonicalUrl));
        item.setCoverSourceUrl(nullableText(row.imageUrl()));
        item.setCoverStorageKey(null);
        item.setMediaSchemaVersion(InspirationMediaCodec.SCHEMA_NAME);
        item.setMediaJson(mediaJson(row));
        item.setPrimaryMediaHash(primaryMediaHash);
        item.setPublishedTime(effectivePublishedTime);
        item.setSourceUpdatedTime(parseTime(row.sourceUpdatedAt()));
        item.setPublishedTimeReliable(publishedReliable);
        if (item.getFeedTime() == null) {
            item.setFeedTime(publishedReliable ? effectivePublishedTime : capturedTime);
        }
        if (hotlist && authoritativeCurrentState) {
            int rank = effectiveRank(row, fallbackRank);
            BigDecimal rawHeat = rawHeatValue(row);
            boolean observedHeat = rawHeat.compareTo(BigDecimal.ZERO) > 0;
            item.setCurrentRankNo(rank);
            item.setHeatAvailable(true);
            item.setCurrentRawHeatText(observedHeat
                    ? defaultText(bounded(row.rawHeatText(), 128), rawHeat.stripTrailingZeros().toPlainString())
                    : "unavailable");
            item.setCurrentRawHeatValue(observedHeat ? rawHeat : BigDecimal.ZERO);
            item.setHeatScore(heatCalculation.score());
        } else if (!hotlist || inserted) {
            item.setCurrentRankNo(0);
            item.setHeatAvailable(false);
            item.setCurrentRawHeatText("unavailable");
            item.setCurrentRawHeatValue(BigDecimal.ZERO);
            item.setHeatScore(BigDecimal.ZERO);
        }
        item.setMetricJson(jsonObject(row.metricJson()));
        item.setComplianceStatus(defaultText(item.getComplianceStatus(), "review"));
        item.setComplianceReason(defaultText(item.getComplianceReason(), REASON_NONE));
        item.setRightsStatus(defaultText(item.getRightsStatus(), "unknown"));
        item.setLicenseCode(defaultText(item.getLicenseCode(), "unknown"));
        item.setAttributionText(defaultText(item.getAttributionText(), ""));
        item.setLastSeenTime(capturedTime);
        item.setContentChangedTime(changed ? capturedTime : defaultTime(item.getContentChangedTime(), item.getFirstSeenTime()));
        if (!hotlist || authoritativeCurrentState) {
            item.setPresenceStatus("active");
        } else if (inserted) {
            item.setPresenceStatus("suppressed");
        }
        item.setExpireTime(capturedTime.plusDays(retentionDays));
        item.setMetaJson(channelItemMetaJson(item.getMetaJson(), channel, row, heatCalculation, capturedTime));
    }

    private TbHotspotItem upsertHotspot(
            TbInspirationChannelItem channelItem,
            TbInspirationChannel channel,
            String fingerprint,
            LocalDateTime capturedTime,
            boolean authoritativeCurrentState,
            PersistenceBatchContext batchContext
    ) {
        TbHotspotItem assigned = batchContext.hotspotByChannelItemId(channelItem.getId());
        TbHotspotItem fingerprintMatch = batchContext.hotspotByFingerprint(fingerprint);
        if (identityService.isEventTitle(channelItem.getTitle())) {
            String eventTitle = identityService.eventTitleFingerprint(channelItem.getTitle());
            // 旧链接可能各有一条已入榜记录。复采也要选同一目标，否则重复项会永久保留。
            boolean reassignedUrl = fingerprintMatch != null
                    && "fingerprint_reassigned".equals(fingerprintMatch.getSuppressionReason());
            if (fingerprintMatch == null || reassignedUrl || (
                    fingerprintMatch.getFirstSeenTime() != null
                    && !fingerprintMatch.getFirstSeenTime().isBefore(capturedTime.minusHours(36))
                    && eventTitle.equals(identityService.eventTitleFingerprint(fingerprintMatch.getTitle())))) {
                TbHotspotItem event = batchContext.hotspots().stream()
                        .filter(candidate -> "active".equals(candidate.getDisplayStatus()))
                        .filter(candidate -> candidate.getFirstSeenTime() != null
                                && !candidate.getFirstSeenTime().isBefore(capturedTime.minusHours(36))
                                && !candidate.getFirstSeenTime().isAfter(capturedTime))
                        .filter(candidate -> eventTitle.equals(candidate.getTitleFingerprint())
                                || eventTitle.equals(identityService.eventTitleFingerprint(candidate.getTitle())))
                        .min(Comparator.comparing(TbHotspotItem::getId)).orElse(null);
                if (assigned != null && "active".equals(assigned.getDisplayStatus())
                        && (fingerprintMatch == null || reassignedUrl)
                        && numericIds(assigned.getSourceChannelItemIdsJson()).contains(channelItem.getId())
                        && eventTitle.equals(identityService.eventTitleFingerprint(assigned.getTitle()))
                        && (event == null || assigned.getId() < event.getId())) {
                    event = assigned;
                }
                if (event != null) {
                    fingerprintMatch = event;
                    fingerprint = event.getHotspotKey();
                }
            }
        }
        TbHotspotItem item = fingerprintMatch == null ? assigned : fingerprintMatch;
        if (assigned != null
                && fingerprintMatch != null
                && !Objects.equals(assigned.getId(), fingerprintMatch.getId())) {
            detachChannelItemFromHotspot(
                    assigned,
                    channelItem.getId(),
                    capturedTime,
                    batchContext
            );
        }
        if (item == assigned
                && assigned != null
                && !clean(fingerprint).equals(clean(assigned.getHotspotKey()))) {
            detachChannelItemFromHotspot(
                    assigned,
                    channelItem.getId(),
                    capturedTime,
                    batchContext
            );
            item = null;
        }
        boolean inserted = item == null;
        HotspotFactState previousState = hotspotFactState(item);
        if (item == null) {
            item = new TbHotspotItem();
            item.setId(IdWorker.getId());
            item.setFirstSeenTime(capturedTime);
            item.setHeatScore(BigDecimal.ZERO);
            item.setHeatChange(BigDecimal.ZERO);
            item.setHeatScoreTime(capturedTime);
            item.setTrendStatus("new");
            item.setDisplayStatus(authoritativeCurrentState ? "active" : "suppressed");
            item.setSuppressionReason(authoritativeCurrentState ? REASON_NONE : "non_authoritative_snapshot");
        }
        // f_hotspot_key 是批量 upsert 的唯一冲突键，必须与归一化指纹保持一致。
        item.setHotspotKey(fingerprint);
        item.setItemFingerprint(fingerprint);
        item.setTitleFingerprint(identityService.eventTitleFingerprint(channelItem.getTitle()));
        item.setTitle(channelItem.getTitle());
        item.setSummary(defaultText(channelItem.getSummary(), ""));
        item.setPrimaryChannelItemId(defaultLong(item.getPrimaryChannelItemId(), channelItem.getId()));
        item.setSourceChannelItemIdsJson(appendNumericId(item.getSourceChannelItemIdsJson(), channelItem.getId()));
        refreshHotspotCoverage(item, channelItem, channel, capturedTime, batchContext);
        item.setLastSeenTime(capturedTime);
        if (authoritativeCurrentState) {
            item.setDisplayStatus("active");
            item.setSuppressionReason(REASON_NONE);
        }
        batchContext.putHotspot(item);
        batchContext.assignHotspot(channelItem.getId(), item);
        batchContext.markHotspotDirty(item, inserted || !Objects.equals(previousState, hotspotFactState(item)));
        return item;
    }

    private HotspotFactState hotspotFactState(TbHotspotItem item) {
        if (item == null) {
            return HotspotFactState.empty();
        }
        return new HotspotFactState(
                Set.copyOf(numericIds(item.getSourceChannelItemIdsJson())),
                canonicalDecimal(item.getHeatScore()),
                defaultInt(item.getChannelCoverageCount(), 0),
                defaultInt(item.getPlatformCoverageCount(), 0),
                clean(item.getDisplayStatus()),
                clean(item.getSuppressionReason())
        );
    }

    /**
     * 当同一渠道事实重新计算后命中另一个已存在热点时，将当前关联迁移到目标热点。
     */
    private void detachChannelItemFromHotspot(
            TbHotspotItem hotspotItem,
            Long channelItemId,
            LocalDateTime capturedTime,
            PersistenceBatchContext batchContext
    ) {
        List<Long> remainingSourceIds = numericIds(hotspotItem.getSourceChannelItemIdsJson()).stream()
                .filter(id -> !Objects.equals(id, channelItemId))
                .toList();
        hotspotItem.setSourceChannelItemIdsJson(JsonPayloads.toJsonString(remainingSourceIds));
        CoverageSnapshot coverage = refreshHotspotCoverage(
                hotspotItem,
                null,
                null,
                capturedTime,
                batchContext
        );
        if (coverage.active()) {
            hotspotItem.setDisplayStatus("active");
            hotspotItem.setSuppressionReason(REASON_NONE);
        } else {
            hotspotItem.setHeatScore(BigDecimal.ZERO);
            hotspotItem.setHeatChange(BigDecimal.ZERO);
            hotspotItem.setHeatScoreTime(capturedTime);
            hotspotItem.setTrendStatus(EXPIRED);
            hotspotItem.setDisplayStatus("suppressed");
            hotspotItem.setSuppressionReason("fingerprint_reassigned");
        }
        batchContext.markHotspotDirty(hotspotItem);
    }

    private void appendHitObservation(
            TbInspirationChannel channel,
            TbInspirationPlatform platform,
            Long runId,
            TbInspirationChannelItem channelItem,
            TbHotspotItem hotspotItem,
            HotspotFetchedItem row,
            int fallbackRank,
            LocalDateTime capturedTime,
            boolean authoritativeCurrentState,
            PersistenceBatchContext batchContext
    ) {
        if (observationMapper == null || channelItem == null || channelItem.getId() == null) {
            return;
        }
        ensureObservationPartition(batchContext, capturedTime);
        TbInspirationItemObservation observation = batchContext.currentObservation(channelItem.getId());
        if (observation == null) {
            observation = new TbInspirationItemObservation();
            observation.setId(IdWorker.getId());
        }
        observation.setObservationDate(capturedTime.toLocalDate());
        observation.setWorkspaceId(channelItem.getWorkspaceId());
        observation.setCollectRecordId(runId);
        observation.setChannelItemId(channelItem.getId());
        observation.setHotspotItemId(hotspotItem == null ? null : hotspotItem.getId());
        observation.setCapturedTime(capturedTime);
        observation.setHitInRecord(true);
        observation.setMissCount(0);
        observation.setMetricJson(jsonObject(row.metricJson()));
        if (hotspotItem != null) {
            ObjectNode metrics = (ObjectNode) JsonPayloads.parseJson(observation.getMetricJson());
            metrics.put("rankingMetricType", row.metricType());
            metrics.put("rankingMetricUnit", row.metricUnit());
            observation.setMetricJson(JsonPayloads.toJsonString(metrics));
        }
        observation.setCreateTime(defaultTime(observation.getCreateTime(), capturedTime));
        if (hotspotItem == null) {
            clearHotlistObservationFields(observation);
        } else {
            fillHotlistHitObservation(
                    observation,
                    channel,
                    platform,
                    channelItem,
                    hotspotItem,
                    row,
                    fallbackRank,
                    authoritativeCurrentState,
                    batchContext
            );
        }
        batchContext.putObservation(observation);
        batchContext.markObservationDirty(observation);
    }

    private boolean applySourceRemoval(
            TbInspirationChannel channel,
            Long runId,
            TbInspirationChannelItem channelItem,
            HotspotFetchedItem row,
            LocalDateTime capturedTime,
            PersistenceBatchContext batchContext,
            int retentionDays
    ) {
        String lifecycle = RETRACTED.equals(clean(row.sourceLifecycle())) ? RETRACTED : DELETED;
        boolean changed = !lifecycle.equals(clean(channelItem.getPresenceStatus()));
        channelItem.setPresenceStatus(lifecycle);
        channelItem.setCurrentRankNo(0);
        channelItem.setHeatAvailable(false);
        channelItem.setCurrentRawHeatText("unavailable");
        channelItem.setCurrentRawHeatValue(BigDecimal.ZERO);
        channelItem.setHeatScore(BigDecimal.ZERO);
        channelItem.setSourceUpdatedTime(defaultTime(parseTime(row.sourceUpdatedAt()), capturedTime));
        channelItem.setLastSeenTime(capturedTime);
        channelItem.setExpireTime(capturedTime.plusDays(retentionDays));
        channelItem.setMetricJson(mergeRemovalMetricJson(channelItem.getMetricJson(), row));
        channelItem.setMetaJson(mergeRemovalMetaJson(channelItem.getMetaJson(), row, capturedTime));
        batchContext.markChannelItemDirty(channelItem);

        TbHotspotItem hotspotItem = batchContext.hotspotByChannelItemId(channelItem.getId());
        CoverageSnapshot coverage = hotspotItem == null
                ? new CoverageSnapshot(false, BigDecimal.ZERO, capturedTime)
                : refreshHotspotCoverage(hotspotItem, channelItem, channel, capturedTime, batchContext);
        if (hotspotItem != null) {
            if (coverage.active()) {
                hotspotItem.setHeatScoreTime(defaultTime(coverage.heatScoreTime(), capturedTime));
                hotspotItem.setTrendStatus("stable");
                hotspotItem.setDisplayStatus("active");
                hotspotItem.setSuppressionReason(REASON_NONE);
            } else {
                hotspotItem.setHeatScore(BigDecimal.ZERO);
                hotspotItem.setHeatScoreTime(capturedTime);
                hotspotItem.setTrendStatus(lifecycle);
                hotspotItem.setDisplayStatus(lifecycle);
                hotspotItem.setSuppressionReason("explicit_source_" + lifecycle);
            }
            batchContext.markHotspotDirty(hotspotItem);
        }
        appendRemovalObservation(
                runId,
                channelItem,
                hotspotItem,
                row,
                lifecycle,
                capturedTime,
                batchContext
        );
        return changed;
    }

    private void appendRemovalObservation(
            Long runId,
            TbInspirationChannelItem channelItem,
            TbHotspotItem hotspotItem,
            HotspotFetchedItem row,
            String lifecycle,
            LocalDateTime capturedTime,
            PersistenceBatchContext batchContext
    ) {
        if (observationMapper == null || channelItem == null || channelItem.getId() == null) {
            return;
        }
        ensureObservationPartition(batchContext, capturedTime);
        TbInspirationItemObservation observation = batchContext.currentObservation(channelItem.getId());
        if (observation == null) {
            observation = new TbInspirationItemObservation();
            observation.setId(IdWorker.getId());
        }
        observation.setObservationDate(capturedTime.toLocalDate());
        observation.setWorkspaceId(channelItem.getWorkspaceId());
        observation.setCollectRecordId(runId);
        observation.setChannelItemId(channelItem.getId());
        observation.setHotspotItemId(hotspotItem == null ? null : hotspotItem.getId());
        observation.setCapturedTime(capturedTime);
        observation.setHitInRecord(true);
        observation.setRankNo(null);
        observation.setHeatSource(hotspotItem == null ? null : HEAT_NOT_AVAILABLE);
        observation.setRawHeatText(hotspotItem == null ? null : "unavailable");
        observation.setRawHeatValue(null);
        observation.setHeatScore(hotspotItem == null ? null : nonNegative(hotspotItem.getHeatScore()));
        observation.setChannelCoverageCount(hotspotItem == null ? null : hotspotItem.getChannelCoverageCount());
        observation.setPlatformCoverageCount(hotspotItem == null ? null : hotspotItem.getPlatformCoverageCount());
        observation.setTrendStatus(hotspotItem == null ? null : lifecycle);
        observation.setObservationStatus(lifecycle);
        observation.setObservationReason("explicit_source_" + lifecycle);
        observation.setMissCount(0);
        observation.setHeatConfidence(hotspotItem == null ? null : BigDecimal.ONE.setScale(4));
        observation.setHeatReason(hotspotItem == null ? null : "explicit_source_lifecycle");
        observation.setMetricJson(mergeRemovalMetricJson(channelItem.getMetricJson(), row));
        observation.setTrackingTier(hotspotItem == null ? null : TRACKING_ARCHIVE);
        observation.setTrackingUntil(hotspotItem == null ? null : capturedTime);
        observation.setCreateTime(defaultTime(observation.getCreateTime(), capturedTime));
        batchContext.putObservation(observation);
        batchContext.markObservationDirty(observation);
    }

    private void fillHotlistHitObservation(
            TbInspirationItemObservation observation,
            TbInspirationChannel channel,
            TbInspirationPlatform platform,
            TbInspirationChannelItem channelItem,
            TbHotspotItem hotspotItem,
            HotspotFetchedItem row,
            int fallbackRank,
            boolean authoritativeCurrentState,
            PersistenceBatchContext batchContext
    ) {
        int rank = effectiveRank(row, fallbackRank);
        BigDecimal rawHeat = rawHeatValue(row);
        boolean observedHeat = rawHeat.compareTo(BigDecimal.ZERO) > 0;
        HotspotTrendSnapshotCalculator.HeatScoreCalculation heatCalculation =
                calculateSourceHeatScore(channel, platform, row, rank);
        BigDecimal heatScore = heatCalculation.score();
        TbInspirationItemObservation previous = batchContext.latestObservation(channelItem.getId());
        HotspotTrendSnapshotCalculator.TrendSnapshot trend = trendSnapshot(previous, heatScore, rank);
        String trendStatus = defaultText(trend == null ? null : trend.trendStatus(), previous == null ? "new" : "stable");
        observation.setRankNo(rank);
        observation.setRawHeatText(observedHeat
                ? defaultText(bounded(row.rawHeatText(), 128), rawHeat.stripTrailingZeros().toPlainString())
                : "unavailable");
        observation.setRawHeatValue(observedHeat ? rawHeat : null);
        observation.setHeatScore(nonNegative(hotspotItem.getHeatScore()));
        observation.setHeatSource(observedHeat ? HEAT_OBSERVED : HEAT_ESTIMATED);
        observation.setChannelCoverageCount(hotspotItem.getChannelCoverageCount());
        observation.setPlatformCoverageCount(hotspotItem.getPlatformCoverageCount());
        observation.setTrendStatus(trendStatus);
        observation.setObservationStatus(OBSERVED);
        observation.setObservationReason("present_in_collect_record");
        observation.setHeatConfidence(heatCalculation.compositeConfidence());
        observation.setHeatReason(observedHeat ? "source_metric" : "rank_fallback");
        observation.setTrackingTier(TRACKING_ACTIVE);
        observation.setTrackingUntil(null);
        observation.setHeatReason(observedHeat
                ? "channel_rank_and_source_metric"
                : "channel_rank_fallback");
    }

    private int appendOffBoardObservations(
            TbInspirationChannel channel,
            Long runId,
            Set<Long> hitChannelItemIds,
            LocalDateTime capturedTime,
            PersistenceBatchContext batchContext
    ) {
        if (channelItemMapper == null || observationMapper == null || hotspotItemMapper == null) {
            return 0;
        }
        LambdaQueryWrapper<TbInspirationChannelItem> query = new LambdaQueryWrapper<TbInspirationChannelItem>()
                .eq(TbInspirationChannelItem::getChannelId, channel.getId())
                .in(TbInspirationChannelItem::getPresenceStatus, List.of("active", OFF_BOARD, STALE))
                .orderByDesc(TbInspirationChannelItem::getLastSeenTime)
                .last("limit " + MAX_OFF_BOARD_TRACKING_ITEMS);
        if (hitChannelItemIds != null && !hitChannelItemIds.isEmpty()) {
            query.notIn(TbInspirationChannelItem::getId, hitChannelItemIds);
        }
        List<TbInspirationChannelItem> offBoardItems = safeList(channelItemMapper.selectList(query));
        batchContext.putChannelItems(offBoardItems);
        Set<Long> offBoardItemIds = offBoardItems.stream()
                .map(TbInspirationChannelItem::getId)
                .filter(Objects::nonNull)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        if (!offBoardItemIds.isEmpty()) {
            batchContext.putHotspots(hotspotItemMapper.selectBySourceChannelItemIds(offBoardItemIds));
            preloadCoverageItems(batchContext);
            preloadObservations(batchContext, runId, capturedTime, offBoardItemIds);
        }
        int count = 0;
        for (TbInspirationChannelItem channelItem : offBoardItems) {
            TbHotspotItem hotspotItem = batchContext.hotspotByChannelItemId(channelItem.getId());
            TbInspirationItemObservation previous = batchContext.latestObservation(channelItem.getId());
            if (hotspotItem == null || previous == null || EXPIRED.equals(clean(previous.getObservationStatus()))) {
                continue;
            }
            appendOffBoardObservation(
                    channel,
                    runId,
                    channelItem,
                    hotspotItem,
                    previous,
                    capturedTime,
                    batchContext
            );
            count++;
        }
        return count;
    }

    private void appendOffBoardObservation(
            TbInspirationChannel channel,
            Long runId,
            TbInspirationChannelItem channelItem,
            TbHotspotItem hotspotItem,
            TbInspirationItemObservation previous,
            LocalDateTime capturedTime,
            PersistenceBatchContext batchContext
    ) {
        ensureObservationPartition(batchContext, capturedTime);
        HotspotTrendSnapshotCalculator.TrendSnapshot snapshot = trendSnapshotCalculator == null ? null
                : trendSnapshotCalculator.calculateOffBoard(new HotspotTrendSnapshotCalculator.OffBoardTrackingInput(
                new HotspotTrendSnapshotCalculator.PreviousSnapshot(
                        nonNegative(channelItem.getHeatScore()),
                        previous.getRankNo()
                ),
                Math.max(defaultInt(channelItem.getCurrentRankNo(), 1), 1),
                boardKey(channel),
                collectMode(channel),
                previous.getMissCount(),
                channelItem.getLastSeenTime(),
                capturedTime,
                previous.getRankNo(),
                heatScoreEvidence(channelItem, batchContext).heatScore(),
                refreshIntervalSeconds(channel)
        ));
        int missCount = snapshot == null || snapshot.missCount() == null
                ? Math.max(1, defaultInt(previous.getMissCount(), 0) + 1)
                : snapshot.missCount();
        String observationStatus = defaultText(snapshot == null ? null : snapshot.observationStatus(),
                missCount >= 4 ? EXPIRED : missCount >= 2 ? STALE : OFF_BOARD);
        BigDecimal heatScore = snapshot == null
                ? nonNegative(channelItem.getHeatScore()).multiply(new BigDecimal("0.5"))
                : snapshot.heatScore();
        TbInspirationItemObservation observation = batchContext.currentObservation(channelItem.getId());
        if (observation == null) {
            observation = new TbInspirationItemObservation();
            observation.setId(IdWorker.getId());
        }
        observation.setObservationDate(capturedTime.toLocalDate());
        observation.setWorkspaceId(null);
        observation.setCollectRecordId(runId);
        observation.setChannelItemId(channelItem.getId());
        observation.setHotspotItemId(hotspotItem.getId());
        observation.setCapturedTime(capturedTime);
        observation.setHitInRecord(false);
        observation.setRankNo(null);
        observation.setHeatSource(HEAT_ESTIMATED);
        observation.setRawHeatText("unavailable");
        observation.setRawHeatValue(null);
        observation.setHeatScore(nonNegative(hotspotItem.getHeatScore()));
        observation.setChannelCoverageCount(hotspotItem.getChannelCoverageCount());
        observation.setPlatformCoverageCount(hotspotItem.getPlatformCoverageCount());
        observation.setTrendStatus(defaultText(snapshot == null ? null : snapshot.trendStatus(),
                EXPIRED.equals(observationStatus) ? EXPIRED : "falling"));
        observation.setObservationStatus(observationStatus);
        observation.setObservationReason(EXPIRED.equals(observationStatus)
                ? "tracking_lifecycle_ended"
                : "missing_from_authoritative_snapshot");
        observation.setMissCount(missCount);
        observation.setHeatConfidence(snapshot == null ? new BigDecimal("0.5000") : snapshot.heatConfidence());
        observation.setHeatReason("off_board_decay");
        observation.setMetricJson(jsonObject(channelItem.getMetricJson()));
        observation.setTrackingTier(EXPIRED.equals(observationStatus) ? TRACKING_ARCHIVE : TRACKING_DECAY);
        observation.setTrackingUntil(snapshot == null ? capturedTime.plusDays(ROLLING_RETENTION_DAYS) : snapshot.trackingUntil());
        observation.setCreateTime(defaultTime(observation.getCreateTime(), capturedTime));
        batchContext.putObservation(observation);
        batchContext.markObservationDirty(observation);
        channelItem.setPresenceStatus(observationStatus);
        channelItem.setCurrentRankNo(0);
        channelItem.setHeatAvailable(false);
        channelItem.setCurrentRawHeatText("unavailable");
        channelItem.setCurrentRawHeatValue(BigDecimal.ZERO);
        channelItem.setHeatScore(EXPIRED.equals(observationStatus)
                ? BigDecimal.ZERO
                : nonNegative(heatScore));
        batchContext.markChannelItemDirty(channelItem);
        CoverageSnapshot coverage = refreshHotspotCoverage(
                hotspotItem,
                channelItem,
                channel,
                capturedTime,
                batchContext
        );
        if (coverage.active()) {
            hotspotItem.setHeatScoreTime(defaultTime(coverage.heatScoreTime(), capturedTime));
            if (EXPIRED.equals(clean(hotspotItem.getTrendStatus()))) {
                hotspotItem.setTrendStatus("stable");
            }
            hotspotItem.setDisplayStatus("active");
            hotspotItem.setSuppressionReason(REASON_NONE);
        } else {
            hotspotItem.setHeatScore(BigDecimal.ZERO);
            hotspotItem.setHeatScoreTime(capturedTime);
            hotspotItem.setTrendStatus(observation.getTrendStatus());
            if (EXPIRED.equals(observationStatus)) {
                hotspotItem.setDisplayStatus(EXPIRED);
            }
        }
        batchContext.markHotspotDirty(hotspotItem);
    }

    private <T> List<T> writeBatches(List<T> items, java.util.function.Function<List<T>, List<T>> writer) {
        List<T> persisted = new ArrayList<>(items.size());
        for (List<T> batch : Lists.partition(items, SQL_WRITE_BATCH_SIZE)) {
            persisted.addAll(safeList(writer.apply(batch)));
        }
        return persisted;
    }

    private void flushDirtyChannelItems(PersistenceBatchContext batchContext) {
        if (channelItemMapper == null || batchContext == null) {
            return;
        }
        List<TbInspirationChannelItem> dirty = batchContext.drainDirtyChannelItems();
        if (!dirty.isEmpty()) {
            writeBatches(dirty, channelItemMapper::upsertBatch);
        }
    }

    private void flushDirtyHotspots(PersistenceBatchContext batchContext) {
        if (hotspotItemMapper == null || batchContext == null) {
            return;
        }
        List<TbHotspotItem> dirty = batchContext.drainDirtyHotspots();
        if (dirty.isEmpty()) {
            return;
        }
        Map<String, TbHotspotItem> uniqueByHotspotKey = new LinkedHashMap<>();
        for (TbHotspotItem item : dirty) {
            if (item == null) {
                continue;
            }
            String hotspotKey = firstNotBlank(item.getHotspotKey(), item.getItemFingerprint());
            if (!hotspotKey.isBlank()) {
                uniqueByHotspotKey.put(hotspotKey, item);
            }
        }
        if (uniqueByHotspotKey.isEmpty()) {
            return;
        }
        List<TbHotspotItem> full = new ArrayList<>();
        List<TbHotspotItem> runtime = new ArrayList<>();
        for (TbHotspotItem item : uniqueByHotspotKey.values()) {
            (hotspotContentState(item).equals(batchContext.hotspotContentSnapshots.get(item.getId()))
                    ? runtime : full).add(item);
        }
        List<TbHotspotItem> persisted = new ArrayList<>();
        if (!full.isEmpty()) {
            persisted.addAll(writeBatches(full, hotspotItemMapper::upsertBatch));
        }
        if (!runtime.isEmpty()) {
            List<TbHotspotItem> updated = writeBatches(runtime, hotspotItemMapper::updateRuntimeBatch);
            if (updated.size() != runtime.size()) {
                throw new OptimisticLockingFailureException("热点版本已变化，采集事务需重试");
            }
            persisted.addAll(updated);
        }
        Map<String, TbHotspotItem> persistedByFingerprint = persisted.stream()
                .filter(item -> item != null
                        && item.getId() != null
                        && !clean(item.getItemFingerprint()).isBlank())
                .collect(java.util.stream.Collectors.toMap(
                        item -> clean(item.getItemFingerprint()),
                        item -> item,
                        (left, right) -> left,
                        LinkedHashMap::new
                ));
        for (TbHotspotItem item : dirty) {
            TbHotspotItem persistedItem = persistedByFingerprint.get(clean(item.getItemFingerprint()));
            if (persistedItem != null) {
                batchContext.rekeyHotspot(item, persistedItem.getId());
                item.setVersion(persistedItem.getVersion());
                batchContext.hotspotContentSnapshots.put(item.getId(), hotspotContentState(item));
            }
        }
    }

    private void synchronizeObservationGlobalHeat(
            PersistenceBatchContext batchContext,
            Long collectRecordId
    ) {
        if (batchContext == null || observationMapper == null || hotspotItemMapper == null) {
            return;
        }
        List<TbInspirationItemObservation> observations = batchContext.currentObservations().stream()
                .filter(observation -> observation.getHotspotItemId() != null)
                .toList();
        if (observations.isEmpty()) {
            return;
        }
        List<Long> hotspotIds = observations.stream()
                .map(TbInspirationItemObservation::getHotspotItemId)
                .distinct()
                .toList();
        Map<Long, TbInspirationItemObservation> previousByHotspotId = safeList(
                observationMapper.selectLatestByHotspotItemIds(hotspotIds, collectRecordId)
        ).stream().collect(java.util.stream.Collectors.toMap(
                TbInspirationItemObservation::getHotspotItemId,
                observation -> observation,
                (left, right) -> left,
                LinkedHashMap::new
        ));
        Map<Long, TbHotspotItem> trendFacts = new LinkedHashMap<>();
        for (TbInspirationItemObservation observation : observations) {
            TbHotspotItem hotspotItem = batchContext.hotspot(observation.getHotspotItemId());
            if (hotspotItem == null) {
                continue;
            }
            BigDecimal heatScore = nonNegative(hotspotItem.getHeatScore());
            TbInspirationItemObservation previous = previousByHotspotId.get(hotspotItem.getId());
            ObjectNode metrics = (ObjectNode) JsonPayloads.parseJson(jsonObject(observation.getMetricJson()));
            metrics.put("eventHeatVersion", HEAT_ALGORITHM_VERSION);
            observation.setMetricJson(JsonPayloads.toJsonString(metrics));
            boolean versionChanged = previous != null && !HEAT_ALGORITHM_VERSION.equals(
                    JsonPayloads.parseJson(jsonObject(previous.getMetricJson())).path("eventHeatVersion").asText());
            HotspotTrendSnapshotCalculator.TrendSnapshot trend = trendSnapshotCalculator == null
                    ? null
                    : trendSnapshotCalculator.calculate(
                    previous == null
                            ? null
                            : new HotspotTrendSnapshotCalculator.PreviousSnapshot(
                            versionChanged ? heatScore : defaultDecimal(previous.getHeatScore(), BigDecimal.ZERO),
                            null
                    ),
                    new HotspotTrendSnapshotCalculator.CurrentSnapshot(heatScore, null)
            );
            String lifecycleStatus = clean(observation.getObservationStatus());
            String trendStatus = switch (lifecycleStatus) {
                case DELETED, RETRACTED, EXPIRED -> lifecycleStatus;
                default -> defaultText(
                        trend == null ? null : trend.trendStatus(),
                        previous == null ? "new" : "stable"
                );
            };
            BigDecimal heatChange = trend == null
                    ? BigDecimal.ZERO
                    : defaultDecimal(trend.heatDelta(), BigDecimal.ZERO).setScale(4, RoundingMode.HALF_UP);
            observation.setHeatScore(heatScore);
            // 全网排名由独立的已关闭采集窗口物化任务异步补齐，采集快路径不能扫描全网热点。
            observation.setHeatRankNo(0);
            observation.setChannelCoverageCount(hotspotItem.getChannelCoverageCount());
            observation.setPlatformCoverageCount(hotspotItem.getPlatformCoverageCount());
            observation.setTrendStatus(trendStatus);
            hotspotItem.setHeatChange(heatChange);
            hotspotItem.setTrendStatus(trendStatus);
            trendFacts.put(hotspotItem.getId(), hotspotItem);
        }
        if (!trendFacts.isEmpty()) {
            hotspotItemMapper.updateTrendFacts(trendFacts.values());
        }
    }

    private void flushDirtyObservations(
            PersistenceBatchContext batchContext,
            LocalDateTime capturedTime
    ) {
        if (observationMapper == null || batchContext == null) {
            return;
        }
        List<TbInspirationItemObservation> dirty = batchContext.drainDirtyObservations();
        if (dirty.isEmpty()) {
            return;
        }
        ensureObservationPartition(batchContext, capturedTime);
        for (var batch : Lists.partition(dirty, SQL_WRITE_BATCH_SIZE)) {
            observationMapper.upsertBatch(batch);
        }
    }

    private void ensureObservationPartition(
            PersistenceBatchContext batchContext,
            LocalDateTime capturedTime
    ) {
        if (observationMapper == null
                || capturedTime == null
                || batchContext.observationPartitionReady()) {
            return;
        }
        observationMapper.ensurePartition(capturedTime.toLocalDate());
        batchContext.markObservationPartitionReady();
    }

    private void classifyTargets(List<ClassificationTarget> targets, JsonNode snapshot) {
        if (targets == null
                || targets.isEmpty()
                || itemIndustryMapper == null
                || industryMapper == null
                || configProfileMapper == null
                || textClassifier == null) {
            return;
        }
        TbInspirationConfigProfile industryProfile = snapshot.path("id").canConvertToLong()
                ? configProfileMapper.selectById(snapshot.path("id").asLong())
                : snapshot.has("config") ? null : publishedProfile("industry");
        JsonNode policy = com.pip.studio.module.inspiration.service.ops.InspirationConfigPolicy
                .effective("industry", snapshot.has("config") ? snapshot.path("config")
                        : JsonPayloads.parseJson(industryProfile == null ? "{}" : industryProfile.getConfigJson()));
        if (!policy.path("autoClassificationEnabled").asBoolean()) return;
        int minimumConfidencePercent = policy.path("minimumAutoConfidencePercent").asInt();
        Map<String, TbInspirationIndustry> industriesByKey = safeList(industryMapper.selectList(
                new LambdaQueryWrapper<TbInspirationIndustry>()
                        .eq(TbInspirationIndustry::getClassificationScope, "content")
                        .eq(TbInspirationIndustry::getLifecycleStatus, "active")
        )).stream()
                .filter(industry -> industry != null && !clean(industry.getIndustryKey()).isBlank())
                .collect(java.util.stream.Collectors.toMap(
                        industry -> clean(industry.getIndustryKey()),
                        industry -> industry,
                        (left, right) -> left,
                        LinkedHashMap::new
                ));
        if (industriesByKey.isEmpty()) {
            return;
        }
        var classificationRules = textClassifier.compile(industriesByKey.values());
        Map<IndustryTargetRef, ClassificationTarget> uniqueTargets = new LinkedHashMap<>();
        for (ClassificationTarget target : targets) {
            if (target != null && target.targetId() != null && !clean(target.targetType()).isBlank()) {
                uniqueTargets.put(
                        new IndustryTargetRef(target.targetType(), target.targetId()),
                        target
                );
            }
        }
        Map<IndustryTargetRef, List<TbInspirationIndustryRelation>> relationsByTarget = new LinkedHashMap<>();
        Map<String, List<Long>> targetIdsByType = uniqueTargets.keySet().stream()
                .collect(java.util.stream.Collectors.groupingBy(
                        IndustryTargetRef::targetType,
                        LinkedHashMap::new,
                        java.util.stream.Collectors.mapping(
                                IndustryTargetRef::targetId,
                                java.util.stream.Collectors.toList()
                        )
                ));
        for (Map.Entry<String, List<Long>> entry : targetIdsByType.entrySet()) {
            List<TbInspirationIndustryRelation> relations = safeList(itemIndustryMapper.selectList(
                    new LambdaQueryWrapper<TbInspirationIndustryRelation>()
                            .eq(TbInspirationIndustryRelation::getTargetType, entry.getKey())
                            .in(TbInspirationIndustryRelation::getTargetId, entry.getValue())
            ));
            for (TbInspirationIndustryRelation relation : relations) {
                if (relation == null || relation.getTargetId() == null) {
                    continue;
                }
                IndustryTargetRef ref = new IndustryTargetRef(
                        relation.getTargetType(),
                        relation.getTargetId()
                );
                relationsByTarget.computeIfAbsent(ref, ignored -> new ArrayList<>()).add(relation);
            }
        }
        List<PendingIndustryRelation> pending = new ArrayList<>();
        for (Map.Entry<IndustryTargetRef, ClassificationTarget> entry : uniqueTargets.entrySet()) {
            ClassificationTarget target = entry.getValue();
            List<TbInspirationIndustryRelation> existingRelations = relationsByTarget.getOrDefault(
                    entry.getKey(), List.of());
            if (existingRelations.stream().anyMatch(relation -> "manual".equals(clean(relation.getMatchType())))) {
                continue;
            }
            List<HotspotTextClassifier.IndustryMatch> matches = classificationRules.classify(
                    target.title(),
                    target.summary(),
                    ""
            );
            if (matches == null || matches.isEmpty()) {
                continue;
            }
            HotspotTextClassifier.IndustryMatch match = matches.getFirst();
            if (match.confidence().multiply(BigDecimal.valueOf(100)).compareTo(BigDecimal.valueOf(minimumConfidencePercent)) < 0) {
                continue;
            }
            TbInspirationIndustry industry = industriesByKey.get(clean(match.industryKey()));
            if (industry == null) {
                continue;
            }
            TbInspirationIndustryRelation relation = existingRelations.stream()
                    .filter(candidate -> Objects.equals(candidate.getIndustryId(), industry.getId()))
                    .findFirst()
                    .orElseGet(() -> {
                        TbInspirationIndustryRelation created = new TbInspirationIndustryRelation();
                        created.setId(IdWorker.getId());
                        return created;
                    });
            boolean hasOtherAutomaticPrimary = existingRelations.stream().anyMatch(candidate ->
                    Boolean.TRUE.equals(candidate.getPrimary())
                            && !Objects.equals(candidate.getIndustryId(), industry.getId()));
            if (!hasOtherAutomaticPrimary
                    && matchesAutomaticClassification(relation, target, match, industryProfile)) {
                continue;
            }
            pending.add(new PendingIndustryRelation(
                    target,
                    match,
                    industry,
                    relation
            ));
        }
        Map<String, List<Long>> eligibleTargetIdsByType = pending.stream()
                .collect(java.util.stream.Collectors.groupingBy(
                        item -> item.target().targetType(),
                        LinkedHashMap::new,
                        java.util.stream.Collectors.mapping(
                                item -> item.target().targetId(),
                                java.util.stream.Collectors.toList()
                        )
                ));
        eligibleTargetIdsByType.forEach((targetType, targetIds) ->
                itemIndustryMapper.clearAutomaticPrimaryIndustries(
                        targetType,
                        targetIds.stream().distinct().toList()
                ));
        List<TbInspirationIndustryRelation> relationsToWrite = new ArrayList<>();
        for (PendingIndustryRelation item : pending) {
            ClassificationTarget target = item.target();
            HotspotTextClassifier.IndustryMatch match = item.match();
            TbInspirationIndustryRelation relation = item.relation();
            relation.setWorkspaceId(target.workspaceId());
            relation.setTargetType(target.targetType());
            relation.setTargetId(target.targetId());
            relation.setTargetFingerprint(target.targetFingerprint());
            relation.setIndustryId(item.industry().getId());
            relation.setPrimary(true);
            relation.setMatchType(match.evidence().startsWith("source_default") ? "default" : "keyword");
            relation.setConfidence(clampConfidence(match.confidence()));
            relation.setEvidenceJson(industryEvidenceJson(match));
            relation.setClassifierVersion(defaultText(match.classifierVersion(), "unknown"));
            relation.setIndustryProfileId(industryProfile == null ? null : industryProfile.getId());
            relation.setOperatorUserId(null);
            relation.setCorrectedTime(null);
            relation.setCorrectionReason(REASON_NONE);
            relationsToWrite.add(relation);
        }
        if (!relationsToWrite.isEmpty()) {
            for (var batch : Lists.partition(relationsToWrite, SQL_WRITE_BATCH_SIZE)) {
                itemIndustryMapper.upsertBatch(batch);
            }
        }
    }

    /**
     * 分类计算仍使用本批词库和配置；仅在完整结果未变时避免清除、重写同一主分类。
     * 热点身份指纹不代表标题和摘要未变，因此不能用它跳过上面的实际分类。
     */
    private boolean matchesAutomaticClassification(
            TbInspirationIndustryRelation relation,
            ClassificationTarget target,
            HotspotTextClassifier.IndustryMatch match,
            TbInspirationConfigProfile industryProfile
    ) {
        return Boolean.TRUE.equals(relation.getPrimary())
                && Objects.equals(relation.getWorkspaceId(), target.workspaceId())
                && Objects.equals(relation.getTargetFingerprint(), target.targetFingerprint())
                && Objects.equals(relation.getMatchType(),
                        match.evidence().startsWith("source_default") ? "default" : "keyword")
                && relation.getConfidence() != null
                && relation.getConfidence().compareTo(clampConfidence(match.confidence())) == 0
                && JsonPayloads.parseJson(relation.getEvidenceJson())
                        .equals(JsonPayloads.parseJson(industryEvidenceJson(match)))
                && Objects.equals(relation.getClassifierVersion(), defaultText(match.classifierVersion(), "unknown"))
                && Objects.equals(relation.getIndustryProfileId(), industryProfile == null ? null : industryProfile.getId())
                && relation.getOperatorUserId() == null
                && relation.getCorrectedTime() == null
                && Objects.equals(relation.getCorrectionReason(), REASON_NONE);
    }

    private void updateChannelAfterSuccess(
            TbInspirationCollectRecord record,
            LocalDateTime finishedTime,
            boolean authoritative,
            PersistResult result,
            HotspotFetchResult fetchResult
    ) {
        TbInspirationChannel channel = findChannel(record.getChannelId());
        if (channel == null) {
            return;
        }
        // 旧配置的在途结果不能覆盖管理员刚保存的配置、游标或治理状态。
        if (!matchesExecutionConfig(channel, record)) {
            return;
        }
        boolean wasManualRequired = Boolean.TRUE.equals(channel.getManualRequired());
        channel.setLastCollectRecordId(record.getId());
        if (authoritative) {
            channel.setLastSnapshotCollectRecordId(record.getId());
        }
        channel.setFetchCheckpointJson(jsonObject(record.getOutputCheckpointJson()));
        HotspotAdaptiveRefreshPolicy.RefreshDecision decision = adaptiveRefreshPolicy == null
                ? null
                : adaptiveRefreshPolicy.success(channel, result, fetchResult);
        int effectiveIntervalSeconds = decision == null
                ? refreshIntervalSeconds(channel)
                : decision.effectiveIntervalSeconds();
        if (adaptiveRefreshPolicy != null && decision != null) {
            adaptiveRefreshPolicy.apply(channel, decision);
        }
        channel.setNextCollectTime(finishedTime.plusSeconds(effectiveIntervalSeconds));
        if (fetchResult != null && !fetchResult.partial() && fetchResult.errorCode().isBlank()
                && result != null && (result.validCount() > 0 || authoritative
                || fetchResult.notModified() && channel.getLastSnapshotCollectRecordId() != null)) {
            recoveryPolicy.succeeded(channel, record);
        }
        channelMapper.updateById(channel);
        clearRecoveredManualTime(channel, wasManualRequired);
    }

    private void clearRecoveredManualTime(TbInspirationChannel channel, boolean wasManualRequired) {
        if (wasManualRequired && !Boolean.TRUE.equals(channel.getManualRequired())) {
            channelMapper.update(null, Wrappers.<TbInspirationChannel>lambdaUpdate()
                    .eq(TbInspirationChannel::getId, channel.getId())
                    .set(TbInspirationChannel::getManualRequiredTime, null));
        }
    }

    private void updateChannelAfterFailure(
            TbInspirationCollectRecord record,
            LocalDateTime finishedTime,
            String errorMessage,
            int retryAfterSeconds
    ) {
        TbInspirationChannel channel = findChannel(record.getChannelId());
        if (channel == null || !matchesExecutionConfig(channel, record)) {
            return;
        }
        Long previousRepairJob = channel.getRecoveryRepairJobId();
        int backoffSeconds = recoveryPolicy.failed(channel, record, finishedTime, retryAfterSeconds);
        boolean manualRequired = Boolean.TRUE.equals(channel.getManualRequired());
        channel.setLastCollectRecordId(record.getId());
        channel.setNextCollectTime(finishedTime.plusSeconds(backoffSeconds));
        if (adaptiveRefreshPolicy != null) {
            adaptiveRefreshPolicy.apply(
                    channel,
                    adaptiveRefreshPolicy.failure(
                            channel,
                            backoffSeconds,
                            manualRequired,
                            retryAfterSeconds > 0 ? "upstream_retry_after" : "failure_backoff"
                    )
            );
        }
        channelMapper.updateById(channel);
        if (previousRepairJob != null && channel.getRecoveryRepairJobId() == null) {
            channelMapper.update(null, Wrappers.<TbInspirationChannel>lambdaUpdate()
                    .eq(TbInspirationChannel::getId, channel.getId())
                    .set(TbInspirationChannel::getRecoveryRepairJobId, null)
                    .set(TbInspirationChannel::getRecoveryRepairConfigHash, null));
        }
    }

    private void updateChannelAfterSkipped(TbInspirationCollectRecord record, LocalDateTime finishedTime) {
        updateChannelWithoutCheckpoint(record, finishedTime, false);
    }

    private void updateChannelWithoutCheckpoint(TbInspirationCollectRecord record, LocalDateTime finishedTime,
                                                boolean sourceAvailable) {
        TbInspirationChannel channel = findChannel(record.getChannelId());
        if (channel == null || !matchesExecutionConfig(channel, record)) {
            return;
        }
        channel.setLastCollectRecordId(record.getId());
        channel.setNextCollectTime(finishedTime.plusSeconds(refreshIntervalSeconds(channel)));
        boolean wasManualRequired = Boolean.TRUE.equals(channel.getManualRequired());
        if (sourceAvailable) {
            recoveryPolicy.succeeded(channel, record);
        }
        channelMapper.updateById(channel);
        clearRecoveredManualTime(channel, wasManualRequired);
    }

    private boolean matchesExecutionConfig(TbInspirationChannel channel, TbInspirationCollectRecord record) {
        String fingerprint = JsonPayloads.parseJson(record.getExecutionSnapshotJson())
                .path("channel").path("executionConfigFingerprint").asText("");
        return clean(record.getChannelConfigHash()).equals(configHash(channel))
                && (fingerprint.isBlank() || fingerprint.equals(HotspotChannelRecoveryPolicy.configFingerprint(channel)));
    }

    private void applyCounts(TbInspirationCollectRecord record, PersistResult result) {
        record.setFetchedCount(result.fetchedCount());
        record.setValidCount(result.validCount());
        record.setInvalidCount(result.invalidCount());
        record.setInsertedCount(result.insertedCount());
        record.setUpdatedCount(result.updatedCount());
        record.setUnchangedCount(result.unchangedCount());
        record.setNormalizedCount(result.normalizedCount());
        record.setFailedCount(result.failedCount());
        record.setSkippedCount(result.skippedCount());
        record.setObservationCount(result.observationCount());
        record.setPayloadBytes(result.payloadBytes());
    }

    private void applyPayloadBytes(
            TbInspirationCollectRecord record,
            PersistResult result,
            HotspotFetchResult fetchResult
    ) {
        if (record == null) {
            return;
        }
        long persistedBytes = result == null ? 0L : result.payloadBytes();
        long fetchedBytes = fetchResult == null ? 0L : fetchResult.payloadBytes();
        record.setPayloadBytes(Math.max(persistedBytes, fetchedBytes));
    }

    private TbInspirationCollectRecord currentRecord(TbInspirationCollectRecord fallback) {
        if (collectRecordMapper == null || fallback.getId() == null) {
            return fallback;
        }
        TbInspirationCollectRecord current = collectRecordMapper.selectById(fallback.getId());
        return current == null ? fallback : current;
    }

    private void requireJobExecution(Long jobId, String executionToken) {
        String token = clean(executionToken);
        if (jobId == null || token.isBlank() || collectRecordMapper == null) {
            throw new HotspotExecutionFencedException(jobId);
        }
        Long lockedJobId = collectRecordMapper.lockJobExecution(jobId, token);
        if (!jobId.equals(lockedJobId)) {
            throw new HotspotExecutionFencedException(jobId);
        }
    }

    private void requireCollectExecution(TbInspirationCollectRecord run) {
        if (run == null || run.getId() == null || run.getJobId() == null || collectRecordMapper == null) {
            throw new HotspotExecutionFencedException(run == null ? null : run.getJobId());
        }
        String token = clean(run.getExecutionToken());
        if (token.isBlank()) {
            throw new HotspotExecutionFencedException(run.getJobId());
        }
        Long lockedRecordId = collectRecordMapper.lockCollectExecution(
                run.getId(),
                run.getJobId(),
                token
        );
        if (!run.getId().equals(lockedRecordId)) {
            throw new HotspotExecutionFencedException(run.getJobId());
        }
    }

    private TbInspirationCollectRecord findCollectRecord(Long collectRecordId) {
        return collectRecordMapper == null || collectRecordId == null
                ? null
                : collectRecordMapper.selectById(collectRecordId);
    }

    private TbInspirationChannel findChannel(Long channelId) {
        if (channelMapper == null || channelId == null) return null;
        channelMapper.lockChannelForUpdate(channelId);
        return channelMapper.selectById(channelId);
    }

    private TbInspirationPlatform findPlatform(Long platformId) {
        return platformMapper == null || platformId == null ? null : platformMapper.selectById(platformId);
    }

    private HotspotTrendSnapshotCalculator.TrendSnapshot trendSnapshot(
            TbInspirationItemObservation previous,
            BigDecimal heat,
            Integer rank
    ) {
        if (trendSnapshotCalculator == null) {
            return null;
        }
        return trendSnapshotCalculator.calculate(previousSnapshot(previous),
                new HotspotTrendSnapshotCalculator.CurrentSnapshot(heat, rank));
    }

    private HotspotTrendSnapshotCalculator.PreviousSnapshot previousSnapshot(
            TbInspirationItemObservation previous
    ) {
        if (previous == null) {
            return null;
        }
        return new HotspotTrendSnapshotCalculator.PreviousSnapshot(
                defaultDecimal(previous.getHeatScore(), BigDecimal.ZERO),
                previous.getRankNo()
        );
    }

    private void clearHotlistObservationFields(TbInspirationItemObservation observation) {
        observation.setRankNo(null);
        observation.setHeatRankNo(0);
        observation.setHeatSource(null);
        observation.setRawHeatText(null);
        observation.setRawHeatValue(null);
        observation.setHeatScore(null);
        observation.setChannelCoverageCount(null);
        observation.setPlatformCoverageCount(null);
        observation.setTrendStatus(null);
        observation.setObservationStatus(null);
        observation.setObservationReason(null);
        observation.setHeatConfidence(null);
        observation.setHeatReason(null);
        observation.setTrackingTier(null);
        observation.setTrackingUntil(null);
    }

    private CoverageSnapshot refreshHotspotCoverage(
            TbHotspotItem hotspotItem,
            TbInspirationChannelItem fallbackItem,
            TbInspirationChannel fallbackChannel,
            LocalDateTime calculatedAt,
            PersistenceBatchContext batchContext
    ) {
        List<Long> itemIds = numericIds(hotspotItem.getSourceChannelItemIdsJson());
        List<TbInspirationChannelItem> channelItems = itemIds.stream()
                .map(batchContext::channelItem)
                .filter(Objects::nonNull)
                .toList();
        if (channelItems.isEmpty() && fallbackItem != null) {
            channelItems = List.of(fallbackItem);
        }
        List<TbInspirationChannelItem> activeItems = channelItems.stream()
                .filter(this::isCurrentHotlistItem)
                .toList();
        if (isCurrentHotlistItem(fallbackItem)
                && activeItems.stream().noneMatch(item -> Objects.equals(item.getId(), fallbackItem.getId()))) {
            activeItems = new ArrayList<>(activeItems);
            activeItems.add(fallbackItem);
        }
        boolean active = !activeItems.isEmpty();
        List<TbInspirationChannelItem> coverageItems;
        if (active) {
            coverageItems = activeItems;
            hotspotItem.setSourceChannelItemIdsJson(JsonPayloads.toJsonString(
                    activeItems.stream()
                            .map(TbInspirationChannelItem::getId)
                            .filter(Objects::nonNull)
                            .distinct()
                            .toList()
            ));
        } else if (fallbackItem != null) {
            coverageItems = List.of(fallbackItem);
            hotspotItem.setSourceChannelItemIdsJson(JsonPayloads.toJsonString(List.of(fallbackItem.getId())));
        } else {
            coverageItems = channelItems.isEmpty() ? List.of() : List.of(channelItems.getFirst());
        }
        Set<Long> channelIds = new LinkedHashSet<>();
        TbInspirationChannelItem primary = null;
        LocalDateTime heatScoreTime = null;
        List<HotspotTrendSnapshotCalculator.PlatformEvidence> platformEvidence = new ArrayList<>();
        for (TbInspirationChannelItem item : coverageItems) {
            if (item == null) {
                continue;
            }
            if (item.getChannelId() != null) {
                channelIds.add(item.getChannelId());
            }
            if (primary == null || compareCurrentSource(item, primary) < 0) {
                primary = item;
            }
            if (item.getLastSeenTime() != null
                    && (heatScoreTime == null || item.getLastSeenTime().isAfter(heatScoreTime))) {
                heatScoreTime = item.getLastSeenTime();
            }
            TbInspirationChannel sourceChannel = batchContext.channel(item.getChannelId());
            HeatScoreEvidence heatEvidence = heatScoreEvidence(item, batchContext);
            BigDecimal sourceScore = heatEvidence.heatScore();
            BigDecimal platformWeight = heatEvidence.platformWeight();
            BigDecimal channelWeight = heatEvidence.channelWeight();
            BigDecimal credibility = heatEvidence.compositeConfidence();
            if (sourceChannel != null && trendSnapshotCalculator != null) {
                TbInspirationPlatform sourcePlatform = batchContext.platformsById.computeIfAbsent(
                        sourceChannel.getPlatformId(), this::findPlatform);
                platformWeight = platformWeight(sourcePlatform);
                channelWeight = channelWeight(sourceChannel);
                credibility = channelCredibility(sourceChannel);
                if (heatEvidence.rankScore().signum() > 0) {
                    sourceScore = trendSnapshotCalculator.calculateHeatScoreFromRankScore(
                            heatEvidence.rankScore(), null, platformWeight, channelWeight, credibility).score();
                }
            }
            platformEvidence.add(new HotspotTrendSnapshotCalculator.PlatformEvidence(
                    sourceChannel == null ? null : sourceChannel.getPlatformId(),
                    item.getChannelId(),
                    sourceScore.multiply(jsonDecimal(JsonPayloads.parseJson(item.getMetaJson()).path("heatEvidence"),
                            "historicalMetricFactor", BigDecimal.ONE)),
                    item.getLastSeenTime(),
                    sourceChannel == null
                            ? DEFAULT_REFRESH_INTERVAL_SECONDS
                            : refreshIntervalSeconds(sourceChannel),
                    platformWeight,
                    channelWeight,
                    heatEvidence.rankScore(),
                    credibility,
                    heatEvidence.metricPercentile(),
                    heatEvidence.momentum(),
                    "active".equals(clean(item.getPresenceStatus()))
                            && defaultInt(item.getCurrentRankNo(), 0) > 0,
                    sourceChannel == null ? null : sourceChannel.getSourceUrlHash()
            ));
        }
        Set<Long> platformIds = new LinkedHashSet<>();
        if (!channelIds.isEmpty()) {
            for (Long channelId : channelIds) {
                TbInspirationChannel channel = batchContext.channel(channelId);
                if (channel != null && channel.getPlatformId() != null) {
                    platformIds.add(channel.getPlatformId());
                }
            }
        }
        if (fallbackChannel != null
                && fallbackChannel.getPlatformId() != null
                && coverageItems.stream().anyMatch(item -> Objects.equals(item.getChannelId(), fallbackChannel.getId()))) {
            platformIds.add(fallbackChannel.getPlatformId());
        }
        if (primary != null && primary.getId() != null) {
            hotspotItem.setPrimaryChannelItemId(primary.getId());
            if (active) {
                hotspotItem.setTitle(primary.getTitle());
                hotspotItem.setTitleFingerprint(identityService.eventTitleFingerprint(primary.getTitle()));
                hotspotItem.setSummary(defaultText(primary.getSummary(), ""));
            }
        }
        HotspotTrendSnapshotCalculator.AggregatedHeatScore heatScore = trendSnapshotCalculator == null
                ? new HotspotTrendSnapshotCalculator.AggregatedHeatScore(
                coverageItems.stream()
                        .map(TbInspirationChannelItem::getHeatScore)
                        .filter(Objects::nonNull)
                        .max(BigDecimal::compareTo)
                        .orElse(BigDecimal.ZERO),
                channelIds.size(),
                platformIds.size(),
                BigDecimal.ZERO,
                DEFAULT_LEGACY_MERGE_CONFIDENCE,
                BigDecimal.ONE.setScale(4),
                List.of()
        )
                : trendSnapshotCalculator.aggregateHeatScore(
                        platformEvidence,
                        defaultTime(calculatedAt, utcNow())
                );
        hotspotItem.setChannelCoverageCount(Math.max(1, heatScore.channelCount()));
        hotspotItem.setPlatformCoverageCount(Math.max(
                1,
                Math.min(heatScore.platformCount(), hotspotItem.getChannelCoverageCount())
        ));
        hotspotItem.setHeatScore(active ? heatScore.score() : BigDecimal.ZERO);
        hotspotItem.setHeatScoreTime(defaultTime(calculatedAt, heatScoreTime));
        hotspotItem.setMergeEvidenceJson(mergeEvidenceJson(hotspotItem, heatScore));
        return new CoverageSnapshot(active, hotspotItem.getHeatScore(), heatScoreTime);
    }

    private boolean isCurrentHotlistItem(TbInspirationChannelItem item) {
        if (item == null) {
            return false;
        }
        String presenceStatus = clean(item.getPresenceStatus());
        if ("active".equals(presenceStatus)) {
            return defaultInt(item.getCurrentRankNo(), 0) > 0;
        }
        return (OFF_BOARD.equals(presenceStatus) || STALE.equals(presenceStatus))
                && defaultDecimal(item.getHeatScore(), BigDecimal.ZERO).compareTo(BigDecimal.ZERO) > 0;
    }

    private int compareCurrentSource(
            TbInspirationChannelItem left,
            TbInspirationChannelItem right
    ) {
        int heatCompare = defaultDecimal(right.getHeatScore(), BigDecimal.ZERO)
                .compareTo(defaultDecimal(left.getHeatScore(), BigDecimal.ZERO));
        if (heatCompare != 0) {
            return heatCompare;
        }
        int leftRank = Math.max(1, defaultInt(left.getCurrentRankNo(), Integer.MAX_VALUE));
        int rightRank = Math.max(1, defaultInt(right.getCurrentRankNo(), Integer.MAX_VALUE));
        int rankCompare = Integer.compare(leftRank, rightRank);
        if (rankCompare != 0) {
            return rankCompare;
        }
        return Long.compare(defaultLong(left.getId(), Long.MAX_VALUE), defaultLong(right.getId(), Long.MAX_VALUE));
    }

    private TbInspirationConfigProfile publishedProfile(String configType) {
        if (configProfileMapper == null) {
            return null;
        }
        return configProfileMapper.selectOne(new LambdaQueryWrapper<TbInspirationConfigProfile>()
                .eq(TbInspirationConfigProfile::getConfigType, configType)
                .eq(TbInspirationConfigProfile::getScopeType, PROFILE_SCOPE_GLOBAL)
                .eq(TbInspirationConfigProfile::getScopeKey, PROFILE_SCOPE_GLOBAL)
                .eq(TbInspirationConfigProfile::getStatus, PROFILE_STATUS_PUBLISHED)
                .orderByDesc(TbInspirationConfigProfile::getPublishedTime)
                .orderByDesc(TbInspirationConfigProfile::getId)
                .last("limit 1"));
    }

    private String executionSnapshotJson(TbInspirationChannel channel) {
        return executionSnapshotFactory.create(channel);
    }

    private HotspotTrendSnapshotCalculator.HeatScoreCalculation calculateSourceHeatScore(
            TbInspirationChannel channel,
            TbInspirationPlatform platform,
            HotspotFetchedItem row,
            int rank
    ) {
        if (trendSnapshotCalculator == null) {
            int configuredTopN = row == null || row.sourceTopN() <= 0
                    ? 30
                    : Math.min(row.sourceTopN(), MAX_SOURCE_RANK);
            int topN = Math.max(Math.max(1, rank), configuredTopN);
            double linear = topN <= 1
                    ? 1D
                    : Math.max(0D, Math.min(1D, (double) (topN - Math.max(1, rank)) / (double) (topN - 1)));
            BigDecimal rankScore = BigDecimal.valueOf(
                            80D * (
                                    0.70D * Math.exp(-0.08D * (Math.max(1, rank) - 1D))
                                            + 0.30D * linear
                            )
                    ).setScale(4, RoundingMode.HALF_UP);
            BigDecimal combinedWeight = platformWeight(platform)
                    .multiply(channelWeight(channel))
                    .min(BigDecimal.ONE)
                    .max(new BigDecimal("0.25"))
                    .setScale(4, RoundingMode.HALF_UP);
            BigDecimal credibility = channelCredibility(channel);
            BigDecimal score = rankScore.multiply(combinedWeight).multiply(credibility)
                    .min(new BigDecimal("80"))
                    .setScale(4, RoundingMode.HALF_UP);
            return new HotspotTrendSnapshotCalculator.HeatScoreCalculation(
                    score,
                    rankScore,
                    topN,
                    platformWeight(platform),
                    channelWeight(channel),
                    combinedWeight,
                    credibility,
                    metricConfidence(row, rawHeatValue(row).compareTo(BigDecimal.ZERO) > 0),
                    signalConfidence(row, rawHeatValue(row).compareTo(BigDecimal.ZERO) > 0, rank),
                    credibility
            );
        }
        boolean observedMetric = rawHeatValue(row).compareTo(BigDecimal.ZERO) > 0;
        BigDecimal credibility = channelCredibility(channel);
        return trendSnapshotCalculator.calculateHeatScore(new HotspotTrendSnapshotCalculator.HeatNormalizationInput(
                clean(channel == null ? "" : channel.getChannelKey()),
                clean(row == null ? "" : row.metricType()),
                rawHeatValue(row),
                null,
                rank,
                row == null ? null : row.sourceTopN(),
                platformWeight(platform),
                channelWeight(channel),
                parseTime(row == null ? "" : firstNotBlank(row.observedAt(), row.capturedAt())),
                utcNow(),
                firstNotBlank(row == null ? "" : row.boardKey(), boardKey(channel)),
                collectMode(channel),
                refreshIntervalSeconds(channel),
                credibility,
                metricConfidence(row, observedMetric),
                signalConfidence(row, observedMetric, rank)
        ));
    }

    private String boardKey(TbInspirationChannel channel) {
        JsonNode config = JsonPayloads.parseJson(channel == null ? "" : channel.getConfigJson());
        return defaultText(
                config.path("boardKey").asText(""),
                channel != null && Boolean.TRUE.equals(channel.getHotlistEnabled()) ? "ranking" : "stream"
        );
    }

    private BigDecimal platformWeight(TbInspirationPlatform platform) {
        return positiveWeight(platform == null ? null : platform.getHeatWeight());
    }

    private BigDecimal channelWeight(TbInspirationChannel channel) {
        return positiveWeight(channel == null ? null : channel.getHeatWeight());
    }

    private BigDecimal channelCredibility(TbInspirationChannel channel) {
        JsonNode meta = JsonPayloads.parseJson(channel == null ? "{}" : channel.getMetaJson());
        BigDecimal configured = jsonDecimal(meta, "heatCredibility", BigDecimal.ZERO);
        if (configured.compareTo(BigDecimal.ZERO) > 0) {
            return configured.max(new BigDecimal("0.5000"))
                    .min(BigDecimal.ONE)
                    .setScale(4, RoundingMode.HALF_UP);
        }
        return switch (collectMode(channel)) {
            case "adapter" -> new BigDecimal("1.0000");
            case "json" -> new BigDecimal("0.9700");
            case "html" -> new BigDecimal("0.9000");
            case "rss" -> new BigDecimal("0.8500");
            default -> new BigDecimal("0.8000");
        };
    }

    private String mediaJson(HotspotFetchedItem row) {
        if (row == null) {
            return mediaCodec.encode(List.of());
        }
        return mediaCodec.encodeSourceMedia(
                row.media(),
                row.imageUrl(),
                row.coverSource(),
                firstNotBlank(row.clickUrl(), row.canonicalUrl(), row.url())
        );
    }

    private String channelItemMetaJson(
            String existingJson,
            TbInspirationChannel channel,
            HotspotFetchedItem row,
            HotspotTrendSnapshotCalculator.HeatScoreCalculation heatScore,
            LocalDateTime capturedTime
    ) {
        JsonNode existing = JsonPayloads.parseJson(existingJson);
        ObjectNode meta = existing != null && existing.isObject()
                ? ((ObjectNode) existing).deepCopy()
                : JsonPayloads.objectNode();
        meta.put("source", clean(row.source()));
        meta.put("queryMatched", row.queryMatched());
        meta.put("publishedAtRawText", clean(row.publishedAtRawText()));
        meta.put("publishedAtPrecision", clean(row.publishedAtPrecision()));
        meta.put("sourceTimezone", clean(row.sourceTimezone()));
        meta.set("authors", JsonPayloads.toJsonNode(row.authors()));
        HotspotTrendSnapshotCalculator.HeatScoreCalculation score = heatScore == null
                ? HotspotTrendSnapshotCalculator.HeatScoreCalculation.empty()
                : heatScore;
        ObjectNode heatEvidence = meta.putObject("heatEvidence");
        heatEvidence.put("heatVersion", HEAT_ALGORITHM_VERSION);
        heatEvidence.put("rankScore", score.rankScore());
        heatEvidence.put("sourceTopN", score.effectiveSourceTopN());
        heatEvidence.put("platformWeight", score.platformWeight());
        heatEvidence.put("channelWeight", score.channelWeight());
        heatEvidence.put("combinedWeight", score.combinedWeight());
        heatEvidence.put("rankConfidence", score.rankConfidence());
        heatEvidence.put("metricConfidence", score.metricConfidence());
        heatEvidence.put("signalConfidence", score.heatConfidence());
        heatEvidence.put("compositeConfidence", score.compositeConfidence());
        heatEvidence.put("credibility", score.compositeConfidence());
        heatEvidence.put("metricPercentile", BigDecimal.ZERO.setScale(4));
        heatEvidence.put("momentum", BigDecimal.ZERO.setScale(4));
        heatEvidence.put("heatScore", score.score());
        mergeFeedContentEvidence(meta, channel, row, capturedTime);
        return JsonPayloads.toJsonString(meta);
    }

    /**
     * Feed 内容是采集事实的一部分，和网页原文补齐证据分开维护。
     * 已有可读网页证据不能被一次 Feed 空响应或 Feed 摘要覆盖。
     */
    private void mergeFeedContentEvidence(
            ObjectNode meta,
            TbInspirationChannel channel,
            HotspotFetchedItem row,
            LocalDateTime capturedTime
    ) {
        if (meta == null || row == null || !isFeedChannel(channel)) {
            return;
        }
        JsonNode previousNode = meta.get("contentEvidence");
        ObjectNode previous = previousNode != null && previousNode.isObject()
                ? (ObjectNode) previousNode
                : JsonPayloads.objectNode();
        String previousStatus = clean(JsonPayloads.textField(previous, "status"));
        String previousSource = clean(JsonPayloads.textField(previous, "source"));
        boolean readablePageEvidence = "ready".equalsIgnoreCase(previousStatus)
                && previousSource.startsWith("page-");
        String contentSource = extractPathField(row.extractPathJson(), "contentSource");
        boolean bodyAvailable = !clean(row.contentBody()).isBlank()
                && (contentSource.isBlank()
                || HotspotFeedContentPolicy.isTrustedSource(contentSource)
                || HotspotFeedContentPolicy.isStructuredBody(row.contentBody()));
        boolean summaryAvailable = HotspotTextSanitizer.hasMeaningfulText(row.description(), row.title());
        boolean mediaAvailable = hasFeedBodyMedia(row);
        boolean feedAvailable = bodyAvailable || summaryAvailable || mediaAvailable;

        if (readablePageEvidence || !feedAvailable && "ready".equalsIgnoreCase(previousStatus)) {
            if (!contentSource.isBlank()) {
                previous.put("contentSource", contentSource);
            }
            if (capturedTime != null) {
                previous.put("feedFetchedTime", capturedTime.toString());
            }
            meta.set("contentEvidence", previous);
            return;
        }

        ObjectNode evidence = previous.deepCopy();
        evidence.put("status", feedAvailable ? "ready" : "empty");
        evidence.put("source", bodyAvailable
                ? "feed-content"
                : mediaAvailable ? "feed-media" : summaryAvailable ? "feed-summary" : "");
        evidence.put("extractor", firstNotBlank(
                JsonPayloads.textField(evidence, "extractor"),
                "rome-feed"
        ));
        evidence.put("extractorVersion", firstNotBlank(
                JsonPayloads.textField(evidence, "extractorVersion"),
                "feed-content-v1"
        ));
        evidence.put("quality", bodyAvailable
                ? BigDecimal.ONE.setScale(4)
                : mediaAvailable ? new BigDecimal("0.9000")
                : summaryAvailable ? new BigDecimal("0.5000")
                : BigDecimal.ZERO.setScale(4));
        evidence.put("contentSource", contentSource);
        evidence.put("fetchedTime", capturedTime == null ? "" : capturedTime.toString());
        evidence.put("failureReason", "");
        evidence.putNull("jobId");
        meta.set("contentEvidence", evidence);
    }

    private boolean hasFeedBodyMedia(HotspotFetchedItem row) {
        if (row.media() == null || row.media().isEmpty()) {
            return false;
        }
        String coverUrl = clean(row.imageUrl());
        return row.media().stream().anyMatch(media -> {
            if (media == null || clean(media.sourceUrl()).isBlank()) {
                return false;
            }
            String type = clean(media.type()).toLowerCase(Locale.ROOT);
            if ("video".equals(type) || "audio".equals(type)) {
                return true;
            }
            return "image".equals(type) && !sameUrl(media.sourceUrl(), coverUrl);
        });
    }

    private String extractPathField(String extractPathJson, String field) {
        JsonNode root = JsonPayloads.parseJson(clean(extractPathJson).isBlank() ? "{}" : extractPathJson);
        return clean(JsonPayloads.textField(root, field));
    }

    private boolean sameUrl(String left, String right) {
        return !clean(left).isBlank() && clean(left).equalsIgnoreCase(clean(right));
    }

    private String mergeRemovalMetaJson(
            String existingJson,
            HotspotFetchedItem row,
            LocalDateTime capturedTime
    ) {
        JsonNode existing = JsonPayloads.parseJson(existingJson);
        ObjectNode meta = existing != null && existing.isObject()
                ? ((ObjectNode) existing).deepCopy()
                : JsonPayloads.objectNode();
        ObjectNode lifecycle = JsonPayloads.objectNode();
        lifecycle.put("status", clean(row.sourceLifecycle()));
        lifecycle.put("signalTime", capturedTime == null ? "" : capturedTime.toString());
        lifecycle.put("sourceUpdatedAt", clean(row.sourceUpdatedAt()));
        lifecycle.put("rawPayloadDigest", clean(row.rawPayloadDigest()));
        lifecycle.set("extractPath", JsonPayloads.parseJson(row.extractPathJson()));
        meta.set("sourceLifecycle", lifecycle);
        return JsonPayloads.toJsonString(meta);
    }

    private String mergeRemovalMetricJson(String existingJson, HotspotFetchedItem row) {
        ObjectNode metric = JsonPayloads.objectNode();
        JsonNode existing = JsonPayloads.parseJson(existingJson);
        if (existing != null && existing.isObject()) {
            metric.setAll((ObjectNode) existing);
        }
        JsonNode incoming = JsonPayloads.parseJson(row == null ? "{}" : row.metricJson());
        if (incoming != null && incoming.isObject()) {
            metric.setAll((ObjectNode) incoming);
        }
        metric.put("sourceLifecycle", row == null ? DELETED : clean(row.sourceLifecycle()));
        return JsonPayloads.toJsonString(metric);
    }

    private String authorsJson(HotspotFetchedItem row) {
        return row == null || row.authors() == null || row.authors().isEmpty()
                ? "[]"
                : JsonPayloads.toJsonString(row.authors());
    }

    private void appendDiscoveryEvent(
            List<HotspotDiscoveredDTO> events,
            HotspotDiscoveredDTO event
    ) {
        if (events == null || event == null) {
            return;
        }
        events.removeIf(existing -> Objects.equals(existing.discoveryId(), event.discoveryId()));
        events.add(event);
    }

    private HotspotDiscoveredDTO discoveryEvent(
            TbInspirationChannel channel,
            TbInspirationCollectRecord collectRecord,
            Long collectRecordId,
            TbInspirationChannelItem channelItem,
            TbHotspotItem hotspotItem,
            HotspotFetchedItem row,
            ChangeType changeType,
            Long observationId,
            LocalDateTime discoveredAt
    ) {
        return new HotspotDiscoveredDTO(
                identityService.sha256(collectRecordId + ":" + channelItem.getId()),
                channelItem.getId(),
                hotspotItem == null ? null : hotspotItem.getId(),
                channel.getPlatformId(),
                channel.getId(),
                collectRecordId,
                observationId,
                channelItem.getTitle(),
                channelItem.getSummary(),
                channelItem.getSourceUrl(),
                channelItem.getCanonicalUrl(),
                channelItem.getPublishedTime(),
                discoveredAt,
                channelItem.getSourceUpdatedTime(),
                switch (changeType) {
                    case INSERTED -> "created";
                    case DELETED -> "deleted";
                    default -> "updated";
                },
                changeType == ChangeType.INSERTED || changeType == ChangeType.UPDATED,
                channelItem.getContentFingerprint(),
                defaultText(channelItem.getMediaJson(), "[]"),
                discoveryProvenance(channel, collectRecord, row),
                contentAvailability(channelItem)
        );
    }

    private String discoveryProvenance(
            TbInspirationChannel channel,
            TbInspirationCollectRecord collectRecord,
            HotspotFetchedItem row
    ) {
        ObjectNode provenance = JsonPayloads.objectNode();
        provenance.put("collectMode", defaultText(
                collectRecord == null ? null : collectRecord.getCollectMode(),
                collectMode(channel)
        ));
        provenance.put("adapterCode", defaultText(
                collectRecord == null ? null : collectRecord.getAdapterCode(),
                adapterCode(channel)
        ));
        provenance.put("configSchemaVersion", defaultText(
                collectRecord == null ? null : collectRecord.getChannelConfigSchemaVersion(),
                channel.getConfigSchemaVersion()
        ));
        provenance.put("configHash", defaultText(
                collectRecord == null ? null : collectRecord.getChannelConfigHash(),
                configHash(channel)
        ));
        provenance.put("sourceRevision", defaultText(
                collectRecord == null ? null : collectRecord.getSourceRevision(),
                "unknown"
        ));
        provenance.put("rawPayloadDigest", clean(row == null ? null : row.rawPayloadDigest()));
        provenance.put("sourceLifecycle", row == null
                ? HotspotFetchedItem.SOURCE_LIFECYCLE_ACTIVE
                : clean(row.sourceLifecycle()));
        provenance.put("traceId", collectRecord == null || collectRecord.getJobId() == null
                ? ""
                : String.valueOf(collectRecord.getJobId()));
        provenance.set("extractPath", JsonPayloads.parseJson(row == null ? "{}" : row.extractPathJson()));
        provenance.set("fieldCoverage", JsonPayloads.parseJson(row == null ? "{}" : row.fieldCoverageJson()));
        return JsonPayloads.toJsonString(provenance);
    }

    private String contentAvailability(TbInspirationChannelItem item) {
        if (item != null
                && (!clean(item.getContentBody()).isBlank()
                || !clean(item.getContentStorageKey()).isBlank())) {
            return "feed-content";
        }
        return item != null && !clean(item.getSummary()).isBlank()
                ? "feed-summary"
                : "none";
    }

    private String mergeEvidenceJson(
            TbHotspotItem item,
            HotspotTrendSnapshotCalculator.AggregatedHeatScore heatScore
    ) {
        ObjectNode evidence = JsonPayloads.objectNode();
        evidence.put("strategy", "url_or_recent_event_title");
        evidence.put("sourceCount", numericIds(item.getSourceChannelItemIdsJson()).size());
        evidence.put("channelCount", defaultInt(heatScore == null ? null : heatScore.channelCount(), 0));
        evidence.put("platformCount", defaultInt(heatScore == null ? null : heatScore.platformCount(), 0));
        evidence.put("heatScore", defaultDecimal(
                heatScore == null ? null : heatScore.score(),
                BigDecimal.ZERO
        ));
        evidence.put("resonanceFactor", defaultDecimal(
                heatScore == null ? null : heatScore.resonanceFactor(),
                BigDecimal.ZERO
        ));
        evidence.put("mergeConfidence", defaultDecimal(
                heatScore == null ? null : heatScore.mergeConfidence(),
                BigDecimal.ZERO
        ));
        evidence.put("timeAlignment", defaultDecimal(
                heatScore == null ? null : heatScore.timeAlignment(),
                BigDecimal.ZERO
        ));
        evidence.put("metricPercentile", defaultDecimal(
                heatScore == null ? null : heatScore.metricPercentile(),
                BigDecimal.ZERO
        ));
        evidence.put("momentum", defaultDecimal(
                heatScore == null ? null : heatScore.momentum(),
                BigDecimal.ZERO
        ));
        evidence.set(
                "platformContributions",
                platformContributionsJson(
                        heatScore == null ? List.of() : heatScore.platformContributions()
                )
        );
        evidence.put("heatVersion", HEAT_ALGORITHM_VERSION);
        return JsonPayloads.toJsonString(evidence);
    }

    private ArrayNode platformContributionsJson(
            List<HotspotTrendSnapshotCalculator.PlatformContribution> contributions
    ) {
        ArrayNode result = JsonNodeFactory.instance.arrayNode();
        List<HotspotTrendSnapshotCalculator.PlatformContribution> ordered = safeList(contributions).stream()
                .filter(Objects::nonNull)
                .sorted(Comparator
                        .comparing(
                                HotspotTrendSnapshotCalculator.PlatformContribution::platformId,
                                Comparator.nullsLast(Long::compareTo)
                        )
                        .thenComparing(
                                HotspotTrendSnapshotCalculator.PlatformContribution::channelId,
                                Comparator.nullsLast(Long::compareTo)
                        ))
                .toList();
        for (HotspotTrendSnapshotCalculator.PlatformContribution contribution : ordered) {
            ObjectNode item = result.addObject();
            putNullableLong(item, "platformId", contribution.platformId());
            putNullableLong(item, "channelId", contribution.channelId());
            item.put("freshnessFactor", defaultDecimal(contribution.freshnessFactor(), BigDecimal.ZERO));
            item.put("contribution", contribution.contribution());
            item.put("platformWeight", defaultDecimal(contribution.platformWeight(), BigDecimal.ONE));
            item.put("channelWeight", defaultDecimal(contribution.channelWeight(), BigDecimal.ONE));
            item.put("mergeConfidence", defaultDecimal(contribution.mergeConfidence(), BigDecimal.ZERO));
            item.put("metricPercentile", defaultDecimal(contribution.metricPercentile(), BigDecimal.ZERO));
            item.put("momentum", defaultDecimal(contribution.momentum(), BigDecimal.ZERO));
            if (contribution.lastSeenTime() == null) {
                item.putNull("lastSeenTime");
            } else {
                item.put("lastSeenTime", contribution.lastSeenTime().toString());
            }
            if (contribution.refreshIntervalSeconds() == null) {
                item.putNull("refreshIntervalSeconds");
            } else {
                item.put("refreshIntervalSeconds", contribution.refreshIntervalSeconds());
            }
        }
        return result;
    }

    private void putNullableLong(ObjectNode target, String field, Long value) {
        if (value == null) {
            target.putNull(field);
        } else {
            target.put(field, value);
        }
    }

    private String industryEvidenceJson(HotspotTextClassifier.IndustryMatch match) {
        ObjectNode evidence = JsonPayloads.objectNode();
        evidence.put("evidence", clean(match.evidence()));
        evidence.set("matchedKeywords", JsonPayloads.toJsonNode(match.matchedKeywords()));
        return JsonPayloads.toJsonString(evidence);
    }

    private void applyFetchMetadata(
            TbInspirationCollectRecord record,
            HotspotFetchResult fetchResult
    ) {
        if (record == null) {
            return;
        }
        record.setSourceRevision(sourceRevision(fetchResult));
        record.setOutputCheckpointJson(outputCheckpointJson(record, fetchResult));
    }

    private String sourceRevision(HotspotFetchResult fetchResult) {
        JsonNode diagnostic = JsonPayloads.parseJson(fetchResult == null ? "" : fetchResult.diagnosticJson());
        return defaultText(diagnostic == null ? "" : diagnostic.path("sourceRevision").asText(""), "unknown");
    }

    private String outputCheckpointJson(
            TbInspirationCollectRecord record,
            HotspotFetchResult fetchResult
    ) {
        JsonNode diagnostic = JsonPayloads.parseJson(fetchResult == null ? "" : fetchResult.diagnosticJson());
        JsonNode checkpoint = diagnostic == null ? null : diagnostic.path("outputCheckpoint");
        if (checkpoint != null && checkpoint.isObject()) {
            return JsonPayloads.toJsonString(checkpoint);
        }
        return jsonObject(record == null ? "{}" : record.getInputCheckpointJson());
    }

    private String resultDiagnosticJson(PersistResult result, HotspotFetchResult fetchResult) {
        ObjectNode diagnostic = JsonPayloads.objectNode();
        diagnostic.put("fetchedCount", result.fetchedCount());
        diagnostic.put("validCount", result.validCount());
        diagnostic.put("invalidCount", result.invalidCount());
        diagnostic.put("insertedCount", result.insertedCount());
        diagnostic.put("updatedCount", result.updatedCount());
        diagnostic.put("unchangedCount", result.unchangedCount());
        diagnostic.put("normalizedCount", result.normalizedCount());
        diagnostic.put("failedCount", result.failedCount());
        diagnostic.put("observationCount", result.observationCount());
        diagnostic.put("payloadBytes", result.payloadBytes());
        if (fetchResult != null) {
            diagnostic.put("adapterVersion", clean(fetchResult.adapterVersion()));
            diagnostic.put("configVersion", clean(fetchResult.configVersion()));
            diagnostic.put("partial", fetchResult.partial());
            diagnostic.put("retryable", fetchResult.retryable());
            diagnostic.put("notModified", fetchResult.notModified());
            diagnostic.put("statusCode", fetchResult.statusCode());
            diagnostic.put("responsePayloadBytes", fetchResult.payloadBytes());
            diagnostic.put("durationMillis", fetchResult.durationMillis());
            diagnostic.put("blockedStage", clean(fetchResult.blockedStage()));
            diagnostic.put("rawPayloadDigest", clean(fetchResult.rawPayloadDigest()));
            diagnostic.set("adapterDiagnostic", JsonPayloads.parseJson(fetchResult.diagnosticJson()));
        }
        return JsonPayloads.toJsonString(diagnostic);
    }

    private String fetchDiagnosticJson(HotspotFetchResult fetchResult) {
        if (fetchResult == null) {
            return "{}";
        }
        ObjectNode diagnostic = JsonPayloads.objectNode();
        diagnostic.put("partial", fetchResult.partial());
        diagnostic.put("retryable", fetchResult.retryable());
        diagnostic.put("blockedStage", clean(fetchResult.blockedStage()));
        diagnostic.put("errorCode", clean(fetchResult.errorCode()));
        diagnostic.put("errorMessage", clean(fetchResult.errorMessage()));
        return JsonPayloads.toJsonString(diagnostic);
    }

    private String errorDiagnosticJson(String code, String message) {
        return errorDiagnosticJson(code, message, 0);
    }

    private String errorDiagnosticJson(String code, String message, int retryAfterSeconds) {
        ObjectNode diagnostic = JsonPayloads.objectNode();
        diagnostic.put("code", clean(code));
        diagnostic.put("message", clean(message));
        diagnostic.put("retryAfterSeconds", Math.max(0, retryAfterSeconds));
        return JsonPayloads.toJsonString(diagnostic);
    }

    private String mergeDiagnosticJson(String baseJson, String extraJson) {
        JsonNode base = JsonPayloads.parseJson(baseJson);
        ObjectNode result = base instanceof ObjectNode objectNode
                ? objectNode.deepCopy()
                : JsonPayloads.objectNode();
        JsonNode extra = JsonPayloads.parseJson(extraJson);
        if (extra instanceof ObjectNode extraObject) {
            extraObject.fields().forEachRemaining(entry -> result.set(
                    entry.getKey(),
                    entry.getValue().deepCopy()
            ));
        }
        return JsonPayloads.toJsonString(result);
    }

    private String appendNumericId(String json, Long id) {
        LinkedHashSet<Long> ids = new LinkedHashSet<>(numericIds(json));
        if (id != null) {
            ids.add(id);
        }
        return JsonPayloads.toJsonString(ids);
    }

    private List<Long> numericIds(String json) {
        JsonNode array = JsonPayloads.parseJson(json);
        List<Long> ids = new ArrayList<>();
        if (array != null && array.isArray()) {
            for (JsonNode node : array) {
                if (node.isIntegralNumber() && node.asLong() > 0) {
                    ids.add(node.asLong());
                }
            }
        }
        return ids.stream().distinct().toList();
    }

    private String canonicalUrl(HotspotFetchedItem row) {
        if (row == null) {
            return "";
        }
        return identityService.canonicalUrl(firstNotBlank(
                row.canonicalUrl(),
                row.finalUrl(),
                row.url(),
                row.clickUrl()
        ));
    }

    private BigDecimal rawHeatValue(HotspotFetchedItem row) {
        if (row == null) {
            return BigDecimal.ZERO;
        }
        // 排名估算值只用于计算渠道分，不能冒充来源原始指标。
        double value = row.rawHeatValue();
        return BigDecimal.valueOf(Math.max(0D, value)).setScale(4, RoundingMode.HALF_UP);
    }

    private BigDecimal metricConfidence(HotspotFetchedItem row, boolean observedMetric) {
        if (row != null && row.metricConfidence() > 0D) {
            return confidence(row.metricConfidence());
        }
        return observedMetric ? DEFAULT_METRIC_CONFIDENCE : BigDecimal.ZERO;
    }

    private BigDecimal signalConfidence(
            HotspotFetchedItem row,
            boolean observedMetric,
            int rank
    ) {
        if (row != null && row.heatConfidence() > 0D) {
            return confidence(row.heatConfidence());
        }
        if (observedMetric) {
            return DEFAULT_METRIC_CONFIDENCE;
        }
        return rank > 0 ? DEFAULT_RANK_SIGNAL_CONFIDENCE : BigDecimal.ZERO;
    }

    private BigDecimal confidence(double value) {
        return BigDecimal.valueOf(Math.max(0D, Math.min(1D, value)))
                .setScale(4, RoundingMode.HALF_UP);
    }

    private BigDecimal positiveWeight(BigDecimal value) {
        return value == null || value.compareTo(BigDecimal.ZERO) <= 0
                ? BigDecimal.ONE.setScale(4)
                : value.setScale(4, RoundingMode.HALF_UP);
    }

    private HeatScoreEvidence heatScoreEvidence(
            TbInspirationChannelItem item,
            PersistenceBatchContext batchContext
    ) {
        JsonNode heatEvidence = JsonPayloads.parseJson(item == null ? "{}" : item.getMetaJson())
                .path("heatEvidence");
        TbInspirationItemObservation latest = item == null || batchContext == null
                ? null
                : batchContext.latestObservation(item.getId());
        BigDecimal fallbackConfidence = latest == null || latest.getHeatConfidence() == null
                ? DEFAULT_LEGACY_MERGE_CONFIDENCE
                : clampConfidence(latest.getHeatConfidence());
        return new HeatScoreEvidence(
                jsonDecimal(heatEvidence, "platformWeight", BigDecimal.ONE),
                jsonDecimal(heatEvidence, "channelWeight", BigDecimal.ONE),
                jsonDecimal(heatEvidence, "rankScore", BigDecimal.ZERO),
                jsonDecimal(heatEvidence, "compositeConfidence", fallbackConfidence),
                jsonDecimal(heatEvidence, "metricPercentile", BigDecimal.ZERO),
                jsonDecimal(heatEvidence, "momentum", BigDecimal.ZERO),
                jsonDecimal(
                        heatEvidence,
                        "heatScore",
                        defaultDecimal(item == null ? null : item.getHeatScore(), BigDecimal.ZERO)
                )
        );
    }

    private BigDecimal jsonDecimal(
            JsonNode object,
            String field,
            BigDecimal fallback
    ) {
        if (object == null || !object.isObject()) {
            return fallback.setScale(4, RoundingMode.HALF_UP);
        }
        JsonNode value = object.path(field);
        try {
            if (value.isNumber()) {
                return value.decimalValue().setScale(4, RoundingMode.HALF_UP);
            }
            String text = clean(value.asText(""));
            return text.isBlank()
                    ? fallback.setScale(4, RoundingMode.HALF_UP)
                    : new BigDecimal(text).setScale(4, RoundingMode.HALF_UP);
        } catch (NumberFormatException ignored) {
            return fallback.setScale(4, RoundingMode.HALF_UP);
        }
    }

    private BigDecimal qualityScore(PersistResult result) {
        if (result.fetchedCount() <= 0) {
            return BigDecimal.ZERO;
        }
        double ratio = (double) Math.max(0, result.validCount() - result.failedCount())
                / (double) result.fetchedCount();
        return BigDecimal.valueOf(Math.min(100D, ratio * 100D)).setScale(4, RoundingMode.HALF_UP);
    }

    private long payloadBytes(HotspotFetchedItem row) {
        if (row == null) {
            return 0L;
        }
        String payload = String.join("\n",
                clean(row.title()),
                clean(row.description()),
                clean(row.contentBody()),
                clean(row.url()),
                clean(row.metricJson())
        );
        return payload.getBytes(StandardCharsets.UTF_8).length;
    }

    private int effectiveRank(HotspotFetchedItem row, int fallbackRank) {
        int fallback = Math.max(1, Math.min(fallbackRank, MAX_SOURCE_RANK));
        if (row == null || row.rankNo() <= 0 || row.rankNo() > MAX_SOURCE_RANK) {
            return fallback;
        }
        int sourceTopN = row.sourceTopN() <= 0
                ? MAX_SOURCE_RANK
                : Math.min(row.sourceTopN(), MAX_SOURCE_RANK);
        return row.rankNo() <= sourceTopN ? row.rankNo() : fallback;
    }

    private int refreshIntervalSeconds(TbInspirationChannel channel) {
        Integer seconds = channel == null ? null : channel.getRefreshIntervalSeconds();
        return seconds == null || seconds <= 0 ? DEFAULT_REFRESH_INTERVAL_SECONDS : seconds;
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private Long channelWorkspaceId(TbInspirationChannel channel) {
        return channel != null && "workspace".equals(clean(channel.getSourceScope()))
                ? channel.getWorkspaceId()
                : null;
    }

    private boolean isHotlist(TbInspirationChannel channel) {
        return channel != null
                && Boolean.TRUE.equals(channel.getHotlistEnabled());
    }

    private boolean isFeedChannel(TbInspirationChannel channel) {
        if (channel == null) {
            return false;
        }
        return HotspotCollectModeEnum.isRssValue(channel.getSourceKind())
                || HotspotCollectModeEnum.isRssValue(collectMode(channel));
    }

    private String collectMode(TbInspirationChannel channel) {
        String mode = HotspotCollectModeEnum.normalize(channel == null ? "" : channel.getCollectMode());
        return HotspotCollectModeEnum.isAllowedValue(mode) ? mode : HotspotCollectModeEnum.JSON.getValue();
    }

    private String adapterCode(TbInspirationChannel channel) {
        String code = clean(channel == null ? "" : channel.getAdapterCode());
        if (!code.isBlank()) {
            return code;
        }
        return switch (collectMode(channel)) {
            case "rss" -> "generic_rss";
            case "html" -> "generic_html";
            case "adapter" -> "generic_adapter";
            default -> "generic_json";
        };
    }

    private String configHash(TbInspirationChannel channel) {
        String configured = clean(channel == null ? "" : channel.getConfigHash());
        return configured.length() == 64
                ? configured
                : identityService.sha256(channel == null ? "{}" : jsonObject(channel.getConfigJson()));
    }

    private String statusReason(String value, String fallback) {
        String text = clean(value).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]+", "_");
        text = text.replaceAll("^_+|_+$", "");
        return bounded(defaultText(text, fallback), 128);
    }

    private LocalDateTime parseTime(String value) {
        String text = clean(value);
        if (text.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(text);
        } catch (Exception ignored) {
            try {
                return OffsetDateTime.parse(text).toLocalDateTime();
            } catch (Exception ignoredAgain) {
                return null;
            }
        }
    }

    private BigDecimal clampConfidence(BigDecimal confidence) {
        BigDecimal value = confidence == null ? BigDecimal.ZERO : confidence;
        return value.max(BigDecimal.ZERO).min(BigDecimal.ONE).setScale(4, RoundingMode.HALF_UP);
    }

    private BigDecimal nonNegative(BigDecimal value) {
        return defaultDecimal(value, BigDecimal.ZERO).max(BigDecimal.ZERO).setScale(4, RoundingMode.HALF_UP);
    }

    private String jsonObject(String value) {
        JsonNode node = JsonPayloads.parseJson(value);
        return node != null && node.isObject() ? JsonPayloads.toJsonString(node) : "{}";
    }

    private String nullableText(String value) {
        String text = clean(value);
        return text.isBlank() ? null : text;
    }

    private String nullableBounded(String value, int maxLength) {
        String text = bounded(value, maxLength);
        return text.isBlank() ? null : text;
    }

    private String bounded(String value, int maxLength) {
        String text = clean(value);
        if (text.codePointCount(0, text.length()) <= maxLength) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, maxLength));
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }

    private String defaultText(String value, String fallback) {
        String text = clean(value);
        return text.isBlank() ? clean(fallback) : text;
    }

    private int defaultInt(Integer value, int fallback) {
        return value == null ? fallback : value;
    }

    private Long defaultLong(Long value, Long fallback) {
        return value == null ? fallback : value;
    }

    private LocalDateTime defaultTime(LocalDateTime value, LocalDateTime fallback) {
        return value == null ? fallback : value;
    }

    private BigDecimal defaultDecimal(BigDecimal value, BigDecimal fallback) {
        return value == null ? fallback : value;
    }

    private String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            String text = clean(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }

    private List<HotspotFetchedItem> safeRows(List<HotspotFetchedItem> values) {
        return values == null ? List.of() : values;
    }

    private final class PersistenceBatchContext {
        private final Map<Long, TbInspirationPlatform> platformsById = new LinkedHashMap<>();

        private final Map<Long, TbInspirationChannelItem> channelItemsById = new LinkedHashMap<>();
        private final Map<Long, TbInspirationChannel> channelsById = new LinkedHashMap<>();
        private final Map<Long, List<Object>> hotspotContentSnapshots = new LinkedHashMap<>();
        private final Map<Long, TbHotspotItem> hotspotsById = new LinkedHashMap<>();
        private final Map<Long, TbHotspotItem> hotspotsByChannelItemId = new LinkedHashMap<>();
        private final Map<String, TbHotspotItem> hotspotsByFingerprint = new LinkedHashMap<>();
        private final Map<String, TbHotspotItem> hotspotsByHotspotKey = new LinkedHashMap<>();
        private final Map<Long, TbInspirationItemObservation> currentObservationsByItemId = new LinkedHashMap<>();
        private final Map<Long, TbInspirationItemObservation> latestObservationsByItemId = new LinkedHashMap<>();
        private final Map<Long, TbInspirationChannelItem> dirtyChannelItemsById = new LinkedHashMap<>();
        private final Map<String, TbHotspotItem> dirtyHotspotsByKey = new LinkedHashMap<>();
        private final Map<Long, TbInspirationItemObservation> dirtyObservationsByItemId = new LinkedHashMap<>();
        private boolean observationPartitionReady;

        private void putChannelItem(TbInspirationChannelItem item) {
            if (item != null && item.getId() != null) {
                channelItemsById.put(item.getId(), item);
            }
        }

        private void putChannelItems(Collection<TbInspirationChannelItem> items) {
            if (items != null) {
                items.forEach(this::putChannelItem);
            }
        }

        private void markChannelItemDirty(TbInspirationChannelItem item) {
            if (item != null && item.getId() != null) {
                putChannelItem(item);
                dirtyChannelItemsById.put(item.getId(), item);
            }
        }

        private List<TbInspirationChannelItem> drainDirtyChannelItems() {
            List<TbInspirationChannelItem> dirty = List.copyOf(dirtyChannelItemsById.values());
            dirtyChannelItemsById.clear();
            return dirty;
        }

        private TbInspirationChannelItem channelItem(Long channelItemId) {
            return channelItemId == null ? null : channelItemsById.get(channelItemId);
        }

        private List<TbInspirationChannelItem> channelItems() {
            return List.copyOf(channelItemsById.values());
        }

        private Set<Long> channelItemIds() {
            return new LinkedHashSet<>(channelItemsById.keySet());
        }

        private void putChannel(TbInspirationChannel channel) {
            if (channel != null && channel.getId() != null) {
                channelsById.put(channel.getId(), channel);
            }
        }

        private void putChannels(Collection<TbInspirationChannel> channels) {
            if (channels != null) {
                channels.forEach(this::putChannel);
            }
        }

        private TbInspirationChannel channel(Long channelId) {
            return channelId == null ? null : channelsById.get(channelId);
        }

        private Set<Long> channelIds() {
            return new LinkedHashSet<>(channelsById.keySet());
        }

        private void putHotspot(TbHotspotItem item) {
            if (item == null || item.getId() == null) {
                return;
            }
            hotspotsById.put(item.getId(), item);
            if (!clean(item.getItemFingerprint()).isBlank()) {
                hotspotsByFingerprint.put(item.getItemFingerprint(), item);
            }
            if (!clean(item.getHotspotKey()).isBlank()) {
                hotspotsByHotspotKey.put(item.getHotspotKey(), item);
            }
            for (Long channelItemId : numericIds(item.getSourceChannelItemIdsJson())) {
                hotspotsByChannelItemId.putIfAbsent(channelItemId, item);
            }
            if (item.getPrimaryChannelItemId() != null) {
                hotspotsByChannelItemId.putIfAbsent(item.getPrimaryChannelItemId(), item);
            }
        }

        private void putHotspots(Collection<TbHotspotItem> items) {
            if (items != null) {
                items.forEach(item -> {
                    // 来源和指纹查询可能返回同一行的不同实例；整个批次共用首次载入的实体和写回版本。
                    if (item == null || item.getId() == null || hotspotsById.containsKey(item.getId())) return;
                    hotspotContentSnapshots.put(item.getId(), hotspotContentState(item));
                    putHotspot(item);
                });
            }
        }

        private void assignHotspot(Long channelItemId, TbHotspotItem item) {
            if (channelItemId != null && item != null) {
                hotspotsByChannelItemId.put(channelItemId, item);
            }
        }

        private void markHotspotDirty(TbHotspotItem item) {
            markHotspotDirty(item, true);
        }

        private void markHotspotDirty(TbHotspotItem item, boolean heatDirty) {
            if (item == null) {
                return;
            }
            if (heatDirty) {
                item.setRefreshTime(1L);
            } else if (item.getRefreshTime() == null) {
                item.setRefreshTime(0L);
            }
            String key = firstNotBlank(item.getHotspotKey(), item.getItemFingerprint());
            if (key.isBlank()) {
                return;
            }
            putHotspot(item);
            dirtyHotspotsByKey.put(key, item);
        }

        private List<TbHotspotItem> drainDirtyHotspots() {
            List<TbHotspotItem> dirty = List.copyOf(dirtyHotspotsByKey.values());
            dirtyHotspotsByKey.clear();
            return dirty;
        }

        private void rekeyHotspot(TbHotspotItem item, Long persistedId) {
            if (item == null || persistedId == null || Objects.equals(item.getId(), persistedId)) {
                return;
            }
            hotspotsById.remove(item.getId());
            item.setId(persistedId);
            putHotspot(item);
        }

        private List<TbHotspotItem> hotspots() {
            return List.copyOf(hotspotsById.values());
        }

        private TbHotspotItem hotspotByChannelItemId(Long channelItemId) {
            TbHotspotItem assigned = hotspotsByChannelItemId.get(channelItemId);
            // 同一热点可由多个条目命中；后续批次写入必须使用当前实体的版本。
            return assigned == null ? null : hotspotsById.get(assigned.getId());
        }

        private TbHotspotItem hotspotByFingerprint(String fingerprint) {
            String key = clean(fingerprint);
            if (key.isBlank()) {
                return null;
            }
            TbHotspotItem exact = hotspotsByHotspotKey.get(key);
            if (exact != null) {
                return exact;
            }
            TbHotspotItem legacy = hotspotsByFingerprint.get(key);
            return legacy != null && clean(legacy.getHotspotKey()).isBlank() ? legacy : null;
        }

        private TbHotspotItem hotspot(Long hotspotItemId) {
            return hotspotItemId == null ? null : hotspotsById.get(hotspotItemId);
        }

        private void putCurrentObservations(Collection<TbInspirationItemObservation> observations) {
            if (observations == null) {
                return;
            }
            for (TbInspirationItemObservation observation : observations) {
                if (observation != null && observation.getChannelItemId() != null) {
                    currentObservationsByItemId.put(observation.getChannelItemId(), observation);
                }
            }
        }

        private void putLatestObservations(Collection<TbInspirationItemObservation> observations) {
            if (observations == null) {
                return;
            }
            for (TbInspirationItemObservation observation : observations) {
                mergeLatestObservation(observation);
            }
        }

        private void putObservation(TbInspirationItemObservation observation) {
            if (observation == null || observation.getChannelItemId() == null) {
                return;
            }
            currentObservationsByItemId.put(observation.getChannelItemId(), observation);
            mergeLatestObservation(observation);
        }

        private void markObservationDirty(TbInspirationItemObservation observation) {
            if (observation == null || observation.getChannelItemId() == null) {
                return;
            }
            putObservation(observation);
            dirtyObservationsByItemId.put(observation.getChannelItemId(), observation);
        }

        private List<TbInspirationItemObservation> drainDirtyObservations() {
            List<TbInspirationItemObservation> dirty = List.copyOf(dirtyObservationsByItemId.values());
            dirtyObservationsByItemId.clear();
            return dirty;
        }

        private void mergeLatestObservation(TbInspirationItemObservation observation) {
            if (observation == null || observation.getChannelItemId() == null) {
                return;
            }
            TbInspirationItemObservation current = latestObservationsByItemId.get(observation.getChannelItemId());
            if (current == null
                    || current.getCapturedTime() == null
                    || (observation.getCapturedTime() != null
                    && !observation.getCapturedTime().isBefore(current.getCapturedTime()))) {
                latestObservationsByItemId.put(observation.getChannelItemId(), observation);
            }
        }

        private TbInspirationItemObservation currentObservation(Long channelItemId) {
            return channelItemId == null ? null : currentObservationsByItemId.get(channelItemId);
        }

        private TbInspirationItemObservation latestObservation(Long channelItemId) {
            return channelItemId == null ? null : latestObservationsByItemId.get(channelItemId);
        }

        private List<TbInspirationItemObservation> currentObservations() {
            return List.copyOf(currentObservationsByItemId.values());
        }

        private boolean observationPartitionReady() {
            return observationPartitionReady;
        }

        private void markObservationPartitionReady() {
            observationPartitionReady = true;
        }
    }

    private record PreparedIdentity(
            HotspotFetchedItem row,
            String canonicalUrl,
            String primaryMediaHash,
            String titleFingerprint,
            String contentFingerprint,
            String channelItemKey,
            String hotspotFingerprint
    ) {
    }

    private record PreparedFetchedItem(
            HotspotFetchedItem row,
            String canonicalUrl,
            String primaryMediaHash,
            String titleFingerprint,
            String contentFingerprint,
            String channelItemKey,
            String hotspotFingerprint,
            TbInspirationChannelItem channelItem,
            boolean inserted
    ) {
    }

    private record RemovalIdentity(
            HotspotFetchedItem row,
            List<String> channelItemKeys,
            String externalId,
            String canonicalUrlHash
    ) {
    }

    private record ResolvedRemoval(
            HotspotFetchedItem row,
            TbInspirationChannelItem channelItem
    ) {
    }

    private record ClassificationTarget(
            String targetType,
            Long targetId,
            Long workspaceId,
            String targetFingerprint,
            String title,
            String summary,
            String mediaType
    ) {
    }

    private record IndustryTargetRef(
            String targetType,
            Long targetId
    ) {
    }

    private record PendingIndustryRelation(
            ClassificationTarget target,
            HotspotTextClassifier.IndustryMatch match,
            TbInspirationIndustry industry,
            TbInspirationIndustryRelation relation
    ) {
    }

    private record HeatScoreEvidence(
            BigDecimal platformWeight,
            BigDecimal channelWeight,
            BigDecimal rankScore,
            BigDecimal compositeConfidence,
            BigDecimal metricPercentile,
            BigDecimal momentum,
            BigDecimal heatScore
    ) {
    }

    /**
     * 一次单渠道持久化统计。
     *
     * @param fetchedCount     抓取数量
     * @param validCount       有效数量
     * @param invalidCount     无效数量
     * @param insertedCount    新增事实数量
     * @param updatedCount     更新事实数量
     * @param unchangedCount   未变化事实数量
     * @param normalizedCount  归一化热点数量
     * @param failedCount      单条处理失败数量
     * @param skippedCount     单条跳过数量
     * @param observationCount observation 数量
     * @param payloadBytes     标准载荷字节数
     */
    public record PersistResult(
            int fetchedCount,
            int validCount,
            int invalidCount,
            int insertedCount,
            int updatedCount,
            int unchangedCount,
            int normalizedCount,
            int failedCount,
            int skippedCount,
            int observationCount,
            long payloadBytes
    ) {

        public static PersistResult empty() {
            return new PersistResult(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0L);
        }

        private static PersistResult fromRecord(TbInspirationCollectRecord record) {
            return new PersistResult(
                    Objects.requireNonNullElse(record.getFetchedCount(), 0),
                    Objects.requireNonNullElse(record.getValidCount(), 0),
                    Objects.requireNonNullElse(record.getInvalidCount(), 0),
                    Objects.requireNonNullElse(record.getInsertedCount(), 0),
                    Objects.requireNonNullElse(record.getUpdatedCount(), 0),
                    Objects.requireNonNullElse(record.getUnchangedCount(), 0),
                    Objects.requireNonNullElse(record.getNormalizedCount(), 0),
                    Objects.requireNonNullElse(record.getFailedCount(), 0),
                    Objects.requireNonNullElse(record.getSkippedCount(), 0),
                    Objects.requireNonNullElse(record.getObservationCount(), 0),
                    Objects.requireNonNullElse(record.getPayloadBytes(), 0L));
        }

        private PersistResult plus(PersistResult other) {
            return new PersistResult(fetchedCount + other.fetchedCount, validCount + other.validCount,
                    invalidCount + other.invalidCount, insertedCount + other.insertedCount,
                    updatedCount + other.updatedCount, unchangedCount + other.unchangedCount,
                    normalizedCount + other.normalizedCount, failedCount + other.failedCount,
                    skippedCount + other.skippedCount, observationCount + other.observationCount,
                    payloadBytes + other.payloadBytes);
        }

        public int trendPointCount() {
            return observationCount;
        }
    }

    private enum ChangeType {
        INSERTED,
        UPDATED,
        DELETED,
        UNCHANGED
    }

    private record PreparedChannelResult(
            PreparedFetchedItem prepared,
            ChangeType changeType,
            int fallbackRank,
            boolean heatInputChanged,
            boolean runtimeOnly
    ) {
    }

    private record ChannelHeatInput(
            int rankNo,
            boolean heatAvailable,
            BigDecimal rawHeat,
            BigDecimal heatScore,
            String presenceStatus,
            String heatEvidence
    ) {
        private static ChannelHeatInput empty() {
            return new ChannelHeatInput(0, false, null, null, "", "");
        }
    }

    private record HotspotFactState(
            Set<Long> sourceChannelItemIds,
            BigDecimal heatScore,
            int channelCoverageCount,
            int platformCoverageCount,
            String displayStatus,
            String suppressionReason
    ) {
        private static HotspotFactState empty() {
            return new HotspotFactState(Set.of(), null, 0, 0, "", "");
        }
    }

    private record PreparedHotspotResult(
            PreparedChannelResult channelResult,
            TbHotspotItem hotspotItem
    ) {
    }

    private record CoverageSnapshot(
            boolean active,
            BigDecimal heatScore,
            LocalDateTime heatScoreTime
    ) {
    }
}
