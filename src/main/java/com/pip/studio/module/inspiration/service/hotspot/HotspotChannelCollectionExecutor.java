package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotCollectModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotFetchEvidenceException;
import com.pip.studio.module.external.hotspot.HotspotUpstreamRateLimitException;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.model.dto.HotspotCollectExecutionContext;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.service.ops.HotspotRealtimeCacheWriter;
import com.pip.studio.module.inspiration.service.ops.HotspotWebSubLifecycleService;
import com.pip.studio.common.telemetry.HotspotCollectionTelemetry;
import com.pip.studio.module.inspiration.model.vo.HotspotRefreshVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * 执行单渠道采集批次。
 *
 * <p>该类拥有一次渠道采集的完整执行边界：分布式锁、运行记录、外部抓取、持久化、
 * 取消与失败终态、缓存预热和 WebSub 发现同步。它不负责选择渠道、不创建 Job，
 * 也不决定调度配额。</p>
 */
@Service
@Slf4j
public class HotspotChannelCollectionExecutor {

    private static final int CHANNEL_COLLECT_LOCK_LEASE_SECONDS = 900;

    private final HotspotPersistenceService persistenceService;
    private final HotspotChannelFetchService channelFetchService;
    private final HotspotChannelConfigGuard channelConfigGuard;
    private final HotspotCollectLockService collectLockService;
    private final HotspotCollectStageExecutor stageExecutor;
    private final HotspotCollectResultAssembler resultAssembler;
    private final HotspotRealtimeCacheWriter realtimeCacheWriter;
    private HotspotCollectionTelemetry telemetry;
    private HotspotFailureEvidenceService failureEvidenceService;
    private HotspotWebSubLifecycleService webSubLifecycleService;

    public HotspotChannelCollectionExecutor(
            HotspotPersistenceService persistenceService,
            HotspotChannelFetchService channelFetchService,
            HotspotChannelConfigGuard channelConfigGuard,
            HotspotCollectLockService collectLockService,
            HotspotCollectStageExecutor stageExecutor,
            HotspotCollectResultAssembler resultAssembler,
            HotspotRealtimeCacheWriter realtimeCacheWriter
    ) {
        this.persistenceService = persistenceService;
        this.channelFetchService = channelFetchService;
        this.channelConfigGuard = channelConfigGuard;
        this.collectLockService = collectLockService;
        this.stageExecutor = stageExecutor;
        this.resultAssembler = resultAssembler;
        this.realtimeCacheWriter = realtimeCacheWriter;
    }

    @Autowired(required = false)
    public void setTelemetry(HotspotCollectionTelemetry telemetry) {
        this.telemetry = telemetry;
    }

    @Autowired(required = false)
    public void setFailureEvidenceService(HotspotFailureEvidenceService failureEvidenceService) {
        this.failureEvidenceService = failureEvidenceService;
    }

    @Autowired(required = false)
    public void setWebSubLifecycleService(HotspotWebSubLifecycleService webSubLifecycleService) {
        this.webSubLifecycleService = webSubLifecycleService;
    }

    HotspotRefreshVO execute(
            TbInspirationChannel channel,
            HotspotCollectExecutionContext context,
            BooleanSupplier cancellationChecker
    ) {
        HotspotCollectLockService.LockHandle channelLock = collectLockService.acquire(
                channel,
                CHANNEL_COLLECT_LOCK_LEASE_SECONDS
        );
        if (!channelLock.acquired()) {
            Map<String, Object> issue = realtimeCacheWriter.channelRefreshIssue(
                    channel,
                    "channel_locked",
                    "渠道正在由其他实例采集"
            );
            return resultAssembler.completed(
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
        TbInspirationCollectRecord run = null;
        List<Map<String, Object>> failedChannels = new ArrayList<>();
        List<Map<String, Object>> limitedChannels = new ArrayList<>();
        int cacheUpdatedCount = 0;
        try (channelLock) {
            run = stageExecutor.executePersistence(() -> persistenceService.startRun(channel, context));
            if (cancellationChecker.getAsBoolean()) {
                TbInspirationCollectRecord canceledRun = run;
                HotspotPersistenceService.PersistResult committed = stageExecutor.executePersistence(() -> persistenceService.markRunCanceled(
                        canceledRun,
                        HotspotPersistenceService.PersistResult.empty(),
                        null,
                        "任务在抓取前被取消"
                ));
                return resultAssembler.canceled(
                        channel,
                        context,
                        committed
                );
            }
            try {
                channelConfigGuard.validateRawConfigJson(channel.getConfigJson());
                HotspotFetchResult fetchResult = stageExecutor.executeFetch(
                        () -> com.pip.studio.common.enums.HotspotCollectTriggerTypeEnum.FIRST_FOLLOW.getValue()
                                .equals(context.normalizedTriggerType())
                                ? channelFetchService.fetchFirstFollow(channel, context.workspaceId(), context.operatorUserId())
                                : channelFetchService.fetch(channel)
                );
                synchronizeWebSubDiscovery(channel, fetchResult);
                if (cancellationChecker.getAsBoolean()) {
                    TbInspirationCollectRecord canceledRun = run;
                    HotspotPersistenceService.PersistResult committed = stageExecutor.executePersistence(() -> persistenceService.markRunCanceled(
                            canceledRun,
                            HotspotPersistenceService.PersistResult.empty(),
                            fetchResult,
                            "任务在抓取完成后被取消"
                    ));
                    return resultAssembler.canceled(
                            channel,
                            context,
                            committed
                    );
                }
                if (fetchResult.notModified()) {
                    TbInspirationCollectRecord successfulRun = run;
                    stageExecutor.executePersistence(() -> persistenceService.markRunSuccess(
                            successfulRun,
                            HotspotPersistenceService.PersistResult.empty(),
                            false,
                            fetchResult
                    ));
                    return resultAssembler.completed(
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
                        () -> stageExecutor.executePersistence(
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
                    HotspotPersistenceService.PersistResult committed = stageExecutor.executePersistence(() -> persistenceService.markRunCanceled(
                            canceledRun,
                            result,
                            fetchResult,
                            "任务在持久化完成后被取消"
                    ));
                    return resultAssembler.canceled(channel, context, committed);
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
                    HotspotPersistenceService.PersistResult committed = stageExecutor.executePersistence(() -> persistenceService.markRunFailed(
                            failedRun,
                            errorCode,
                            errorMessage,
                            0,
                            failureEvidenceJson
                    ));
                    return resultAssembler.completed(
                            channel,
                            context,
                            committed,
                            1,
                            0,
                            0,
                            cacheUpdatedCount,
                            failedChannels,
                            limitedChannels
                    );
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
                    stageExecutor.executePersistence(() -> persistenceService.markRunPartialFailed(
                            partialRun,
                            result,
                            fetchResult,
                            errorCode,
                            errorMessage,
                            failureEvidenceJson
                    ));
                    return resultAssembler.completed(
                            channel,
                            context,
                            result,
                            1,
                            0,
                            0,
                            cacheUpdatedCount,
                            failedChannels,
                            limitedChannels
                    );
                }
                boolean authoritative = authoritativeCandidate
                        && result.invalidCount() == 0
                        && result.failedCount() == 0;
                TbInspirationCollectRecord successfulRun = run;
                stageExecutor.executePersistence(() -> persistenceService.markRunSuccess(
                        successfulRun,
                        result,
                        authoritative,
                        fetchResult
                ));
                cacheUpdatedCount += refreshCachesAfterSuccess(channel, rows);
                return resultAssembler.completed(
                        channel,
                        context,
                        result,
                        0,
                        0,
                        0,
                        cacheUpdatedCount,
                        failedChannels,
                        limitedChannels
                );
            } catch (HotspotExecutionFencedException ex) {
                throw ex;
            } catch (HotspotFetchEvidenceException ex) {
                if (cancellationChecker.getAsBoolean()) {
                    TbInspirationCollectRecord canceledRun = run;
                    HotspotPersistenceService.PersistResult committed = stageExecutor.executePersistence(() -> persistenceService.markRunCanceled(
                            canceledRun,
                            HotspotPersistenceService.PersistResult.empty(),
                            null,
                            "任务执行期间被取消"
                    ));
                    return resultAssembler.canceled(
                            channel,
                            context,
                            committed
                    );
                }
                String errorCode = String.valueOf(ex.codeInt());
                failedChannels.add(realtimeCacheWriter.channelRefreshIssue(channel, errorCode, ex.getMessage()));
                String failureEvidenceJson = captureFailureEvidence(
                        channel,
                        ex.evidencePayload().payloadBytes(),
                        ex.evidencePayload().contentType()
                );
                TbInspirationCollectRecord failedRun = run;
                HotspotPersistenceService.PersistResult committed = stageExecutor.executePersistence(() -> persistenceService.markRunFailed(
                        failedRun,
                        errorCode,
                        ex.getMessage(),
                        0,
                        failureEvidenceJson
                ));
                return resultAssembler.completed(
                        channel,
                        context,
                        committed,
                        1,
                        0,
                        0,
                        cacheUpdatedCount,
                        failedChannels,
                        limitedChannels
                );
            } catch (HotspotUpstreamRateLimitException ex) {
                if (cancellationChecker.getAsBoolean()) {
                    TbInspirationCollectRecord canceledRun = run;
                    HotspotPersistenceService.PersistResult committed = stageExecutor.executePersistence(() -> persistenceService.markRunCanceled(
                            canceledRun,
                            HotspotPersistenceService.PersistResult.empty(),
                            null,
                            "任务执行期间被取消"
                    ));
                    return resultAssembler.canceled(
                            channel,
                            context,
                            committed
                    );
                }
                String errorCode = String.valueOf(Code.HOTSPOT_RATE_LIMITED.getCode());
                failedChannels.add(realtimeCacheWriter.channelRefreshIssue(channel, errorCode, ex.getMessage()));
                TbInspirationCollectRecord failedRun = run;
                HotspotPersistenceService.PersistResult committed = stageExecutor.executePersistence(() -> persistenceService.markRunFailed(
                        failedRun,
                        errorCode,
                        ex.getMessage(),
                        ex.retryAfterSeconds()
                ));
                return resultAssembler.completed(
                        channel,
                        context,
                        committed,
                        1,
                        0,
                        0,
                        cacheUpdatedCount,
                        failedChannels,
                        limitedChannels
                );
            } catch (BusinessException ex) {
                if (cancellationChecker.getAsBoolean()) {
                    TbInspirationCollectRecord canceledRun = run;
                    HotspotPersistenceService.PersistResult committed = stageExecutor.executePersistence(() -> persistenceService.markRunCanceled(
                            canceledRun,
                            HotspotPersistenceService.PersistResult.empty(),
                            null,
                            "任务执行期间被取消"
                    ));
                    return resultAssembler.canceled(
                            channel,
                            context,
                            committed
                    );
                }
                failedChannels.add(realtimeCacheWriter.channelRefreshIssue(
                        channel,
                        String.valueOf(ex.getCodeInt()),
                        ex.getMessage()
                ));
                TbInspirationCollectRecord failedRun = run;
                HotspotPersistenceService.PersistResult committed = stageExecutor.executePersistence(() -> persistenceService.markRunFailed(
                        failedRun,
                        String.valueOf(ex.getCodeInt()),
                        ex.getMessage()
                ));
                return resultAssembler.completed(
                        channel,
                        context,
                        committed,
                        1,
                        0,
                        0,
                        cacheUpdatedCount,
                        failedChannels,
                        limitedChannels
                );
            } catch (Exception ex) {
                if (cancellationChecker.getAsBoolean()) {
                    TbInspirationCollectRecord canceledRun = run;
                    HotspotPersistenceService.PersistResult committed = stageExecutor.executePersistence(() -> persistenceService.markRunCanceled(
                            canceledRun,
                            HotspotPersistenceService.PersistResult.empty(),
                            null,
                            "任务执行期间被取消"
                    ));
                    return resultAssembler.canceled(
                            channel,
                            context,
                            committed
                    );
                }
                failedChannels.add(realtimeCacheWriter.channelRefreshIssue(
                        channel,
                        String.valueOf(Code.HOTSPOT_REFRESH_FAILED.getCode()),
                        ex.getMessage()
                ));
                TbInspirationCollectRecord failedRun = run;
                HotspotPersistenceService.PersistResult committed = stageExecutor.executePersistence(() -> persistenceService.markRunFailed(
                        failedRun,
                        String.valueOf(Code.HOTSPOT_REFRESH_FAILED.getCode()),
                        ex.getMessage()
                ));
                return resultAssembler.completed(
                        channel,
                        context,
                        committed,
                        1,
                        0,
                        0,
                        cacheUpdatedCount,
                        failedChannels,
                        limitedChannels
                );
            }
        }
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

    private String channelKey(TbInspirationChannel channel) {
        return clean(channel == null ? "" : channel.getChannelKey());
    }

    private String firstNotBlank(String... values) {
        for (String value : values) {
            String text = clean(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }
}
