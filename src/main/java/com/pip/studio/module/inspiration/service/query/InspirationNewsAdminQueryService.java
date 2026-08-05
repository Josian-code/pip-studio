package com.pip.studio.module.inspiration.service.query;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.model.dto.AuditLogQueryDTO;
import com.pip.studio.module.audit.model.dto.AuditLogSummaryDTO;
import com.pip.studio.module.audit.service.AuditLogQueryService;
import com.pip.studio.module.external.hotspot.HotspotDependencyHealthClient;
import com.pip.studio.module.external.hotspot.config.HotspotBrowserWorkerProperties;
import com.pip.studio.module.external.hotspot.config.HotspotFeedParserWorkerProperties;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import com.pip.studio.module.external.hotspot.config.HotspotReadabilityWorkerProperties;
import com.pip.studio.module.external.hotspot.config.HotspotTrafilaturaWorkerProperties;
import com.pip.studio.module.external.hotspot.model.dto.HotspotDependencyProbeResult;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.InspirationNewsAdminMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminQuery;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminCatalogStatusRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchPolicyDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminChannelItemRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminIssueRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminHotspotRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminHotspotSourceRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminObservationRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewBreakdownRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewBacklogRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewTriggerRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewTrendRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminRunRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminSubscriptionSummaryRow;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsConfigProfileDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformQuery;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminCatalogStatusVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminBatchPolicyVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminAuditVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelItemVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminConfigProfileVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminDependencyVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminIssueVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminHotspotSourceVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminHotspotVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminObservationVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminOverviewBreakdownVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminOverviewTriggerVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminOverviewVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminOverviewTrendPointVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminPlatformUserSummaryVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminPlatformRunSummaryVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminPlatformVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminRetentionVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminRunVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminRunEvidenceVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminSubscriptionSummaryVO;
import com.pip.studio.module.inspiration.service.channel.HotspotSubscriptionProviderProperties;
import com.pip.studio.module.inspiration.service.config.InspirationNewsConfigService;
import com.pip.studio.module.inspiration.service.websub.HotspotWebSubProperties;
import com.pip.studio.module.material.service.ObjectStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 灵感资讯选题后台只读查询服务。
 *
 * <p>该服务只组合现有事实查询，不执行外网采集、验证或内容补齐。</p>
 */
@Service
@RequiredArgsConstructor
public class InspirationNewsAdminQueryService {

    private static final int DEFAULT_LIMIT = 30;
    private static final int MAX_LIMIT = 100;
    private static final long RETENTION_DAYS = 7L;
    /** 保留任务正常执行间隔。 */
    private static final Duration RETENTION_CLEANUP_INTERVAL = Duration.ofHours(1);

    private final HotspotChannelGovernanceQueryService governanceQueryService;
    private final AuditLogQueryService auditLogQueryService;
    private final InspirationNewsAdminMapper adminMapper;
    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationPlatformMapper platformMapper;
    private final InspirationNewsConfigService configService;
    private final ObjectStorageService objectStorageService;
    private final HotspotSubscriptionProviderProperties subscriptionProviderProperties;
    private final HotspotWebSubProperties webSubProperties;
    private final HotspotFetchProperties fetchProperties;
    private final HotspotFeedParserWorkerProperties feedParserWorkerProperties;
    private final HotspotReadabilityWorkerProperties readabilityWorkerProperties;
    private final HotspotTrafilaturaWorkerProperties trafilaturaWorkerProperties;
    private final HotspotBrowserWorkerProperties browserWorkerProperties;
    private final HotspotDependencyHealthClient dependencyHealthClient;

    private Clock clock = Clock.systemUTC();

    public void setClock(Clock clock) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    public InspirationAdminOverviewVO overview() {
        return overview("24h", "all");
    }

    public InspirationAdminOverviewVO overview(String range) {
        return overview(range, "all");
    }

    /**
     * 查询运行总览，并按渠道能力范围聚合持续采集调度数据。
     *
     * @param range 时间范围：24h、7d
     * @param scope 渠道范围：all、hotlist、subscription
     * @return 运行总览
     */
    public InspirationAdminOverviewVO overview(String range, String scope) {
        LocalDateTime now = utcNow();
        String safeRange = "7d".equals(clean(range)) ? "7d" : "24h";
        String safeScope = switch (clean(scope)) {
            case "hotlist" -> "hotlist";
            case "subscription" -> "subscription";
            default -> "all";
        };
        LocalDateTime windowStart = "7d".equals(safeRange) ? now.minusDays(7) : now.minusHours(24);
        int bucketSeconds = "7d".equals(safeRange) ? 21_600 : 1_800;
        InspirationAdminOverviewRow row = adminMapper.selectOverview(windowStart, now.minusHours(24), now);
        if (row == null) {
            row = new InspirationAdminOverviewRow();
        }
        long completed = safeLong(row.getCompletedRunCount());
        long successful = safeLong(row.getSuccessfulRunCount());
        long totalLatency = safeLong(row.getTotalLatencyMillis());
        List<InspirationAdminOverviewTrendPointVO> trend = safeList(adminMapper.listOverviewTrend(
                windowStart, now, bucketSeconds, safeScope
        )).stream().map(this::toOverviewTrendPoint).toList();
        InspirationAdminOverviewBacklogRow backlog = adminMapper.selectOverviewBacklog(now, safeScope);
        if (backlog == null) {
            backlog = new InspirationAdminOverviewBacklogRow();
        }
        List<InspirationAdminOverviewTriggerVO> triggerBreakdown = safeList(
                adminMapper.listOverviewTriggerBreakdown(windowStart, now, safeScope)
        ).stream().map(this::toOverviewTrigger).toList();
        long scheduledRunCount = trend.stream()
                .mapToLong(item -> safeLong(item.getScheduledRunCount()))
                .sum();
        long scheduledSuccessCount = trend.stream()
                .mapToLong(item -> safeLong(item.getScheduledSuccessfulRunCount()))
                .sum();
        long scheduledPartialCount = trend.stream()
                .mapToLong(item -> safeLong(item.getScheduledPartialRunCount()))
                .sum();
        long scheduledFailedCount = trend.stream()
                .mapToLong(item -> safeLong(item.getScheduledFailedRunCount()))
                .sum();
        long scheduledRunningCount = trend.stream()
                .mapToLong(item -> safeLong(item.getScheduledRunningRunCount()))
                .sum();
        List<InspirationAdminOverviewBreakdownVO> breakdown = safeList(adminMapper.listOverviewBreakdown()).stream()
                .map(item -> InspirationAdminOverviewBreakdownVO.builder()
                        .dimension(clean(item.getDimension()))
                        .segment(clean(item.getSegment()))
                        .channelCount(safeLong(item.getChannelCount()))
                        .build())
                .toList();
        return InspirationAdminOverviewVO.builder()
                .platformCount(safeLong(row.getPlatformCount()))
                .hotlistPlatformCount(safeLong(row.getHotlistPlatformCount()))
                .availableHotlistPlatformCount(safeLong(row.getAvailableHotlistPlatformCount()))
                .noChannelPlatformCount(safeLong(row.getNoChannelPlatformCount()))
                .platformNewCount(safeLong(row.getPlatformNewCount()))
                .channelCount(safeLong(row.getChannelCount()))
                .availableChannelCount(safeLong(row.getAvailableChannelCount()))
                .hotlistChannelCount(safeLong(row.getHotlistChannelCount()))
                .availableHotlistChannelCount(safeLong(row.getAvailableHotlistChannelCount()))
                .channelNewCount(safeLong(row.getChannelNewCount()))
                .hotlistRecentContentChannelCount(safeLong(row.getHotlistRecentContentChannelCount()))
                .availableSubscriptionChannelCount(safeLong(row.getAvailableSubscriptionChannelCount()))
                .directlySubscribableChannelCount(safeLong(row.getDirectlySubscribableChannelCount()))
                .parameterTemplateCount(safeLong(row.getParameterTemplateCount()))
                .manualRequiredChannelCount(safeLong(row.getManualRequiredChannelCount()))
                .abnormalChannelCount(safeLong(row.getAbnormalChannelCount()))
                .activeSubscriptionCount(safeLong(row.getActiveSubscriptionCount()))
                .activeSubscriptionWorkspaceCount(safeLong(row.getActiveSubscriptionWorkspaceCount()))
                .activeSubscribedChannelCount(safeLong(row.getActiveSubscribedChannelCount()))
                .activeSubscribedRecentContentChannelCount(safeLong(row.getActiveSubscribedRecentContentChannelCount()))
                .completedRunCount(completed)
                .successfulRunCount(successful)
                .failedRunCount(safeLong(row.getFailedRunCount()))
                .emptyRunCount(safeLong(row.getEmptyRunCount()))
                .successRate(rate(successful, completed))
                .averageLatencyMillis(completed == 0L ? null : totalLatency / completed)
                .latestCollectFinishedTime(row.getLatestCollectFinishedTime())
                .validItemCount(safeLong(row.getValidItemCount()))
                .runtimeIncidentCount(safeLong(row.getRuntimeIncidentCount()))
                .governanceBacklogCount(safeLong(row.getGovernanceBacklogCount()))
                .newIssueCount(safeLong(row.getNewIssueCount()))
                .collectionFailedIssueCount(safeLong(row.getCollectionFailedIssueCount()))
                .collectionOverdueIssueCount(safeLong(row.getCollectionOverdueIssueCount()))
                .noSnapshotIssueCount(safeLong(row.getNoSnapshotIssueCount()))
                .activeChannelItemCount(safeLong(row.getActiveChannelItemCount()))
                .activeHotspotCount(safeLong(row.getActiveHotspotCount()))
                .multiChannelHotspotCount(safeLong(row.getMultiChannelHotspotCount()))
                .crossPlatformHotspotCount(safeLong(row.getCrossPlatformHotspotCount()))
                .range(safeRange)
                .collectionScope(safeScope)
                .scheduledRunCount(scheduledRunCount)
                .scheduledSuccessCount(scheduledSuccessCount)
                .scheduledPartialCount(scheduledPartialCount)
                .scheduledFailedCount(scheduledFailedCount)
                .scheduledRunningCount(scheduledRunningCount)
                .scheduleCompletionRate(rate(scheduledSuccessCount, scheduledRunCount))
                .currentBacklogCount(safeLong(backlog.getCurrentBacklogCount()))
                .overdueBacklogCount(safeLong(backlog.getOverdueBacklogCount()))
                .trend(trend)
                .triggerBreakdown(triggerBreakdown)
                .channelBreakdown(breakdown)
                .windowStart(windowStart)
                .windowEnd(now)
                .asOfTime(now)
                .build();
    }

    private InspirationAdminOverviewTrendPointVO toOverviewTrendPoint(InspirationAdminOverviewTrendRow row) {
        long completed = safeLong(row.getCompletedRunCount());
        long successful = safeLong(row.getSuccessfulRunCount());
        long totalLatency = safeLong(row.getTotalLatencyMillis());
        return InspirationAdminOverviewTrendPointVO.builder()
                .bucketTime(row.getBucketTime())
                .runCount(safeLong(row.getRunCount()))
                .scheduledRunCount(safeLong(row.getScheduledRunCount()))
                .scheduledSuccessfulRunCount(safeLong(row.getScheduledSuccessfulRunCount()))
                .scheduledPartialRunCount(safeLong(row.getScheduledPartialRunCount()))
                .scheduledFailedRunCount(safeLong(row.getScheduledFailedRunCount()))
                .scheduledRunningRunCount(safeLong(row.getScheduledRunningRunCount()))
                .completedRunCount(completed)
                .successfulRunCount(successful)
                .partialRunCount(safeLong(row.getPartialRunCount()))
                .failedRunCount(safeLong(row.getFailedRunCount()))
                .runningRunCount(safeLong(row.getRunningRunCount()))
                .authoritativeSnapshotCount(safeLong(row.getAuthoritativeSnapshotCount()))
                .contentUpdatedCount(safeLong(row.getContentUpdatedCount()))
                .successRate(rate(successful, completed))
                .completionRate(rate(
                        safeLong(row.getScheduledSuccessfulRunCount()),
                        safeLong(row.getScheduledRunCount())
                ))
                .validItemCount(safeLong(row.getValidItemCount()))
                .averageLatencyMillis(completed == 0L ? null : totalLatency / completed)
                .build();
    }

    private InspirationAdminOverviewTriggerVO toOverviewTrigger(InspirationAdminOverviewTriggerRow row) {
        long runCount = safeLong(row.getRunCount());
        long successfulRunCount = safeLong(row.getSuccessfulRunCount());
        return InspirationAdminOverviewTriggerVO.builder()
                .triggerType(clean(row.getTriggerType()))
                .runCount(runCount)
                .successfulRunCount(successfulRunCount)
                .failedRunCount(safeLong(row.getFailedRunCount()))
                .validItemCount(safeLong(row.getValidItemCount()))
                .successRate(rate(successfulRunCount, runCount))
                .build();
    }

    private BigDecimal rate(long numerator, long denominator) {
        return denominator == 0L
                ? null
                : BigDecimal.valueOf(numerator * 100D / denominator).setScale(2, RoundingMode.HALF_UP);
    }

    public PageResponseVO<InspirationAdminIssueVO> listIssues(
            String issueType,
            String keyword,
            Integer limit,
            Integer offset
    ) {
        int safeLimit = normalizeLimit(limit);
        int safeOffset = normalizeOffset(offset);
        LocalDateTime now = utcNow();
        List<InspirationAdminIssueVO> records = safeList(adminMapper.listIssues(
                        clean(issueType), clean(keyword), now, safeLimit, safeOffset
                )).stream()
                .map(row -> toIssue(row, now))
                .toList();
        long total = safeLong(adminMapper.countIssues(clean(issueType), clean(keyword), now));
        return new PageResponseVO<>(records, total);
    }

    public PageResponseVO<InspirationAdminPlatformVO> listPlatforms(InspirationNewsPlatformQuery query) {
        InspirationNewsPlatformQuery safe = query == null
                ? InspirationNewsPlatformQuery.builder().build()
                : query;
        var page = governanceQueryService.listAdminPlatforms(safe);
        List<InspirationAdminPlatformVO> records = safeList(page.getItems()).stream()
                .map(this::toPlatform)
                .toList();
        return new PageResponseVO<>(records, safeLong(page.getTotal()));
    }

    public InspirationAdminPlatformVO getPlatform(String platformKey) {
        String key = clean(platformKey);
        if (key.isBlank()) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
        InspirationNewsPlatformQuery query = InspirationNewsPlatformQuery.builder()
                .platformKey(key)
                .limit(1)
                .offset(0)
                .now(utcNow())
                .build();
        var page = governanceQueryService.listAdminPlatforms(query);
        if (page.getItems() == null || page.getItems().isEmpty()) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        return toPlatform(page.getItems().getFirst());
    }

    public InspirationAdminPlatformUserSummaryVO getPlatformUserSummary(String platformKey) {
        InspirationAdminPlatformVO platform = getPlatform(platformKey);
        return InspirationAdminPlatformUserSummaryVO.builder()
                .platformId(platform.getPlatformId())
                .favoriteUserCount(safeLong(platform.getFavoriteUserCount()))
                .favoriteWorkspaceCount(safeLong(platform.getFavoriteWorkspaceCount()))
                .subscriptionCount(safeLong(platform.getSubscriptionCount()))
                .subscriptionWorkspaceCount(safeLong(platform.getSubscriptionWorkspaceCount()))
                .asOfTime(utcNow())
                .build();
    }

    /**
     * 查询一个平台的运行摘要，不触发外网采集。
     *
     * @param platformKey 平台稳定 key
     * @return 平台运行摘要
     */
    public InspirationAdminPlatformRunSummaryVO getPlatformRunSummary(String platformKey) {
        InspirationAdminPlatformVO platform = getPlatform(platformKey);
        return InspirationAdminPlatformRunSummaryVO.builder()
                .platformId(platform.getPlatformId())
                .platformKey(platform.getPlatformKey())
                .collectionStatus(platform.getCollectionStatus())
                .healthStatus(platform.getHealthStatus())
                .channelCount(platform.getChannelCount())
                .collectableChannelCount(platform.getCollectableChannelCount())
                .abnormalChannelCount(platform.getAbnormalChannelCount())
                .lastRunStatus(platform.getLastRunStatus())
                .lastRunFinishedTime(platform.getLastRunFinishedTime())
                .lastSuccessTime(platform.getLastSuccessTime())
                .nextCollectTime(platform.getNextCollectTime())
                .latestErrorCode(platform.getLatestErrorCode())
                .latestErrorMessage(platform.getLatestErrorMessage())
                .asOfTime(utcNow())
                .build();
    }

    public PageResponseVO<InspirationAdminChannelVO> listChannels(HotspotChannelAdminQuery query) {
        HotspotChannelAdminQuery safe = query == null
                ? HotspotChannelAdminQuery.builder().build()
                : query;
        var page = governanceQueryService.listAdminChannels(safe);
        List<InspirationAdminChannelVO> records = safeList(page.getItems()).stream()
                .map(this::toChannel)
                .toList();
        return new PageResponseVO<>(records, safeLong(page.getTotal()));
    }

    public InspirationAdminChannelVO getChannel(Long channelId) {
        if (channelId == null || channelId <= 0) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
        var page = governanceQueryService.listAdminChannels(HotspotChannelAdminQuery.builder()
                .channelId(channelId)
                .limit(1)
                .offset(0)
                .build());
        if (page.getItems() == null || page.getItems().isEmpty()) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        return toChannel(page.getItems().getFirst());
    }

    public PageResponseVO<InspirationAdminChannelItemVO> listChannelItems(
            Long channelId,
            String keyword,
            String presenceStatus,
            Integer limit,
            Integer offset
    ) {
        getChannel(channelId);
        int safeLimit = normalizeLimit(limit);
        int safeOffset = normalizeOffset(offset);
        List<InspirationAdminChannelItemVO> records = safeList(adminMapper.listChannelItems(
                        channelId, clean(keyword), clean(presenceStatus), safeLimit, safeOffset
                )).stream()
                .map(this::toChannelItem)
                .toList();
        long total = safeLong(adminMapper.countChannelItems(channelId, clean(keyword), clean(presenceStatus)));
        return new PageResponseVO<>(records, total);
    }

    public InspirationAdminChannelItemVO getChannelItem(Long channelId, Long itemId) {
        getChannel(channelId);
        requirePositive(itemId);
        InspirationAdminChannelItemRow row = adminMapper.selectChannelItem(channelId, itemId);
        if (row == null) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        return toChannelItem(row);
    }

    public PageResponseVO<InspirationAdminRunVO> listRuns(
            String platformKey,
            Long channelId,
            String status,
            String triggerType,
            LocalDateTime startedFrom,
            LocalDateTime startedTo,
            Integer limit,
            Integer offset
    ) {
        validateTimeRange(startedFrom, startedTo);
        if (channelId != null) {
            getChannel(channelId);
        }
        int safeLimit = normalizeLimit(limit);
        int safeOffset = normalizeOffset(offset);
        List<InspirationAdminRunVO> records = safeList(adminMapper.listRuns(
                        clean(platformKey), channelId, clean(status), clean(triggerType), startedFrom, startedTo,
                        safeLimit, safeOffset
                )).stream()
                .map(this::toRun)
                .toList();
        long total = safeLong(adminMapper.countRuns(
                clean(platformKey), channelId, clean(status), clean(triggerType), startedFrom, startedTo
        ));
        return new PageResponseVO<>(records, total);
    }

    public InspirationAdminRunVO getRun(Long recordId) {
        requirePositive(recordId);
        InspirationAdminRunRow row = adminMapper.selectRun(recordId);
        if (row == null) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        return toRun(row);
    }

    /**
     * 物理分页查询一次采集记录产生的观测条目。
     *
     * @param recordId   采集记录 ID
     * @param keyword    标题或渠道条目关键词
     * @param hitInRecord 是否在本次响应中真实命中
     * @param limit      每页数量
     * @param offset     起始偏移
     * @return 采集批次观测分页
     */
    public PageResponseVO<InspirationAdminObservationVO> listRunItems(
            Long recordId,
            String keyword,
            Boolean hitInRecord,
            Integer limit,
            Integer offset
    ) {
        getRun(recordId);
        int safeLimit = normalizeLimit(limit);
        int safeOffset = normalizeOffset(offset);
        List<InspirationAdminObservationVO> records = safeList(adminMapper.listRunItems(
                        recordId, clean(keyword), hitInRecord, safeLimit, safeOffset
                )).stream()
                .map(this::toObservation)
                .toList();
        long total = safeLong(adminMapper.countRunItems(recordId, clean(keyword), hitInRecord));
        return new PageResponseVO<>(records, total);
    }

    /**
     * 查询一次采集记录的脱敏失败证据元数据。
     *
     * @param recordId 采集记录 ID
     * @return 脱敏失败证据元数据
     */
    public InspirationAdminRunEvidenceVO getRunEvidence(Long recordId) {
        requirePositive(recordId);
        InspirationAdminRunRow row = adminMapper.selectRun(recordId);
        if (row == null) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        JsonNode diagnostic = JsonPayloads.parseJson(row.getDiagnosticJson());
        JsonNode evidence = diagnostic == null ? null : diagnostic.path("failureEvidence");
        String storageKey = evidence == null ? "" : clean(evidence.path("storageKey").asText(""));
        LocalDateTime expiresTime = evidence == null
                ? null
                : parseInstantTime(evidence.path("expiresAt").asText(""));
        boolean available = !storageKey.isBlank()
                && expiresTime != null
                && expiresTime.isAfter(utcNow());
        return InspirationAdminRunEvidenceVO.builder()
                .recordId(recordId)
                .available(available)
                .contentType(evidence == null ? "" : clean(evidence.path("contentType").asText("")))
                .sizeBytes(evidence == null ? 0L : Math.max(0L, evidence.path("sizeBytes").asLong(0L)))
                .payloadHash(evidence == null ? "" : clean(evidence.path("payloadHash").asText("")))
                .expiresTime(expiresTime)
                .unavailableReasonCode(available
                        ? "none"
                        : storageKey.isBlank() ? "evidence_not_recorded" : "evidence_expired")
                .diagnosticSummary(jsonSummary(row.getDiagnosticJson()))
                .build();
    }

    public InspirationAdminSubscriptionSummaryVO getSubscriptionSummary(Long channelId) {
        getChannel(channelId);
        InspirationAdminSubscriptionSummaryRow row = adminMapper.selectSubscriptionSummary(channelId);
        if (row == null) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        return InspirationAdminSubscriptionSummaryVO.builder()
                .channelId(row.getChannelId())
                .subscriptionCount(safeLong(row.getSubscriptionCount()))
                .workspaceCount(safeLong(row.getWorkspaceCount()))
                .inspirationTypeCounts(parseLongMap(row.getInspirationTypeCountsJson()))
                .webSubStatus(clean(row.getWebSubStatus()))
                .webSubVerificationStatus(clean(row.getWebSubVerificationStatus()))
                .webSubLeaseExpiresTime(row.getWebSubLeaseExpiresTime())
                .webSubRenewTime(row.getWebSubRenewTime())
                .webSubLastSuccessTime(row.getWebSubLastSuccessTime())
                .webSubFailureCount(row.getWebSubFailureCount() == null ? 0 : row.getWebSubFailureCount())
                .webSubLastErrorCode(clean(row.getWebSubLastErrorCode()))
                .webSubLastErrorMessage(clean(row.getWebSubLastErrorMessage()))
                .asOfTime(utcNow())
                .build();
    }

    /**
     * 查询归一化热点详情，只返回后台可解释字段。
     *
     * @param hotspotId 归一化热点 ID
     * @return 归一化热点详情
     */
    public InspirationAdminHotspotVO getHotspot(Long hotspotId) {
        requirePositive(hotspotId);
        InspirationAdminHotspotRow row = adminMapper.selectHotspot(hotspotId);
        if (row == null) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        JsonNode sourceIds = JsonPayloads.parseJson(row.getSourceChannelItemIdsJson());
        return InspirationAdminHotspotVO.builder()
                .hotspotId(row.getHotspotId())
                .hotspotKey(clean(row.getHotspotKey()))
                .title(clean(row.getTitle()))
                .summary(clean(row.getSummary()))
                .primaryChannelItemId(row.getPrimaryChannelItemId())
                .sourceCount(sourceIds != null && sourceIds.isArray() ? sourceIds.size() : 0)
                .heatScore(row.getHeatScore())
                .heatChange(row.getHeatChange())
                .heatScoreTime(row.getHeatScoreTime())
                .channelCoverageCount(row.getChannelCoverageCount())
                .platformCoverageCount(row.getPlatformCoverageCount())
                .trendStatus(clean(row.getTrendStatus()))
                .firstSeenTime(row.getFirstSeenTime())
                .lastSeenTime(row.getLastSeenTime())
                .displayStatus(clean(row.getDisplayStatus()))
                .suppressionReason(clean(row.getSuppressionReason()))
                .mergeEvidenceSummary(jsonSummary(row.getMergeEvidenceJson()))
                .updateTime(row.getUpdateTime())
                .asOfTime(utcNow())
                .build();
    }

    /**
     * 物理分页查询归一化热点的渠道来源。
     *
     * @param hotspotId 归一化热点 ID
     * @param limit     每页数量
     * @param offset    起始偏移
     * @return 热点来源分页
     */
    public PageResponseVO<InspirationAdminHotspotSourceVO> listHotspotSources(
            Long hotspotId,
            Integer limit,
            Integer offset
    ) {
        getHotspot(hotspotId);
        int safeLimit = normalizeLimit(limit);
        int safeOffset = normalizeOffset(offset);
        List<InspirationAdminHotspotSourceVO> records = safeList(adminMapper.listHotspotSources(
                        hotspotId, safeLimit, safeOffset
                )).stream()
                .map(this::toHotspotSource)
                .toList();
        long total = safeLong(adminMapper.countHotspotSources(hotspotId));
        return new PageResponseVO<>(records, total);
    }

    public List<InspirationAdminConfigProfileVO> listProfiles() {
        return safeList(configService.listProfiles()).stream().map(this::toProfile).toList();
    }

    public InspirationAdminConfigProfileVO getProfile(Long profileId) {
        requirePositive(profileId);
        return safeList(configService.listProfiles()).stream()
                .filter(profile -> profileId.equals(profile.getProfileId()))
                .findFirst()
                .map(this::toProfile)
                .orElseThrow(() -> new BusinessException(Code.INSP_RESOURCE_NOT_FOUND));
    }

    public List<InspirationAdminDependencyVO> listDependencies() {
        List<InspirationAdminDependencyVO> result = new ArrayList<>();
        String rsshubBaseUrl = clean(subscriptionProviderProperties.getRsshubBaseUrl());
        result.add(httpDependency("rsshub", "RSSHub", rsshubBaseUrl, "/healthz",
                "订阅模板路由", "使用固定 RSS 或标记需参数"));
        String rssBridgeBaseUrl = clean(subscriptionProviderProperties.getRssBridgeBaseUrl());
        result.add(httpDependency("rss_bridge", "RSS-Bridge", rssBridgeBaseUrl, "/",
                "订阅模板路由", "使用固定 RSS 或标记需参数"));
        result.add(httpDependency("feedparser_worker", "Feedparser Worker", feedParserWorkerProperties.isEnabled(),
                feedParserWorkerProperties.getBaseUrl(), "/health", "Feed/Atom 解析", "使用 ROME 或内置解析"));
        result.add(httpDependency("readability_worker", "Readability Worker", readabilityWorkerProperties.isEnabled(),
                readabilityWorkerProperties.getBaseUrl(), "/health", "文章正文抽取", "使用本地 HTML 解析"));
        result.add(httpDependency("trafilatura_worker", "Trafilatura Worker", trafilaturaWorkerProperties.isEnabled(),
                trafilaturaWorkerProperties.getBaseUrl(), "/health", "正文质量降级", "使用 Readability 或本地解析"));
        result.add(httpDependency("browser_worker", "Browser Worker", browserWorkerProperties.isEnabled(),
                browserWorkerProperties.getBaseUrl(), "/health", "动态网页和媒体", "跳过动态增强"));
        result.add(webSubDependency());
        result.add(proxyDependency());
        return result;
    }

    public List<InspirationAdminRetentionVO> retention() {
        LocalDateTime now = utcNow();
        AuditLogSummaryDTO cleanup = auditLogQueryService.latestSystemMaintenanceLog(
                "inspiration_retention", "retention_cleanup"
        );
        InspirationNewsConfigProfileDTO profile = configService.currentPublishedProfile("retention");
        JsonNode policy = JsonPayloads.parseJson(profile == null ? "{}" : profile.getConfigJson());
        String source = profile == null
                ? "HotspotRetentionService 默认策略"
                : "策略档案 " + clean(profile.getConfigVersion());
        return List.of(
                retention("channel_item", retentionDays(policy, "channelItemDays"), source, cleanup, "channelItemDeleted", now),
                retention("hotspot_item", retentionDays(policy, "publicHotspotDays"), source, cleanup, "publicItemDeleted", now),
                retention("observation", retentionDays(policy, "rawObservationDays"), source, cleanup, "observationPartitionsDeleted", now),
                retention("collect_record", retentionDays(policy, "collectRecordDays"), source, cleanup, "collectRecordDeleted", now),
                retention("failure_evidence", retentionDays(policy, "failureEvidenceDays"), source, cleanup, "failureEvidenceObjectCount", now)
        );
    }

    /**
     * 查询批量治理当前运行参数。参数来自已发布 collection 策略，并在每个预览和 Job 中固化。
     *
     * @return 批量治理参数
     */
    public InspirationAdminBatchPolicyVO batchPolicy() {
        InspirationAdminBatchPolicyDTO policy = configService.currentAdminBatchPolicy();
        return InspirationAdminBatchPolicyVO.builder()
                .configVersion(policy.configVersion())
                .maxTargets(policy.maxTargets())
                .previewTtlSeconds(policy.previewTtlSeconds())
                .chunkSize(policy.chunkSize())
                .maxConcurrency(policy.maxConcurrency())
                .objectTimeoutSeconds(policy.objectTimeoutSeconds())
                .jobTimeoutSeconds(policy.jobTimeoutSeconds())
                .maxRetries(policy.maxRetries())
                .source("已发布 collection 策略")
                .asOfTime(utcNow())
                .build();
    }

    public InspirationAdminCatalogStatusVO catalogStatus() {
        InspirationAdminCatalogStatusRow row = adminMapper.selectCatalogStatus();
        if (row == null) {
            row = new InspirationAdminCatalogStatusRow();
        }
        return InspirationAdminCatalogStatusVO.builder()
                .platformCount(safeLong(row.getPlatformCount()))
                .channelCount(safeLong(row.getChannelCount()))
                .hotlistChannelCount(safeLong(row.getHotlistChannelCount()))
                .subscriptionChannelCount(safeLong(row.getSubscriptionChannelCount()))
                .dualCapabilityChannelCount(safeLong(row.getDualCapabilityChannelCount()))
                .executableChannelCount(safeLong(row.getExecutableChannelCount()))
                .templateChannelCount(safeLong(row.getTemplateChannelCount()))
                .workspaceChannelCount(safeLong(row.getWorkspaceChannelCount()))
                .latestPlatformUpdateTime(row.getLatestPlatformUpdateTime())
                .latestChannelUpdateTime(row.getLatestChannelUpdateTime())
                .asOfTime(utcNow())
                .build();
    }

    /**
     * 物理分页查询资讯选题后台系统审计记录。
     *
     * @param resourceType 资源类型
     * @param resourceId   资源 ID
     * @param action       操作动作
     * @param result       操作结果
     * @param createdFrom  开始时间
     * @param createdTo    结束时间
     * @param limit        每页数量
     * @param offset       起始偏移
     * @return 系统审计分页
     */
    public PageResponseVO<InspirationAdminAuditVO> listAuditLogs(
            String resourceType,
            Long resourceId,
            String action,
            String result,
            LocalDateTime createdFrom,
            LocalDateTime createdTo,
            Integer limit,
            Integer offset
    ) {
        validateTimeRange(createdFrom, createdTo);
        PageResponseVO<AuditLogSummaryDTO> page = auditLogQueryService.listSystemAuditLogs(
                AuditLogQueryDTO.builder()
                        .resourceType(clean(resourceType))
                        .resourceId(resourceId)
                        .action(clean(action))
                        .result(clean(result))
                        .createdFrom(createdFrom)
                        .createdTo(createdTo)
                        .limit(normalizeLimit(limit))
                        .offset(normalizeOffset(offset))
                        .build()
        );
        List<InspirationAdminAuditVO> records = safeList(page.getRecords()).stream()
                .map(this::toAudit)
                .toList();
        return new PageResponseVO<>(records, safeLong(page.getTotalCount()));
    }

    private InspirationAdminPlatformVO toPlatform(InspirationNewsPlatformDTO row) {
        return InspirationAdminPlatformVO.builder()
                .platformId(row.getPlatformId())
                .platformKey(clean(row.getPlatformKey()))
                .platformName(clean(row.getPlatformName()))
                .platformType(clean(row.getPlatformType()))
                .region(clean(row.getRegion()))
                .language(clean(row.getLanguage()))
                .timezone(clean(row.getTimezone()))
                .homeUrl(sanitizeUrl(row.getHomeUrl()))
                .logoUrl(publicAsset(row.getLogoStorageKey(), row.getLogoSourceUrl()))
                .logoStatus(clean(row.getLogoStatus()))
                .logoSourceKind(clean(row.getLogoSourceKind()))
                .logoQualityTier(clean(row.getLogoQualityTier()))
                .logoWidth(row.getLogoWidth())
                .logoHeight(row.getLogoHeight())
                .logoHotspotReady(row.getLogoHotspotReady())
                .aliases(safeList(row.getAliases()))
                .catalogVisible(Boolean.TRUE.equals(row.getCatalogVisible()))
                .lifecycleStatus(clean(row.getLifecycleStatus()))
                .heatWeight(row.getHeatWeight())
                .sortWeight(row.getSortWeight())
                .version(row.getVersion())
                .updateTime(row.getUpdateTime())
                .asOfTime(utcNow())
                .channelKeys(safeList(row.getChannelKeys()))
                .collectModes(safeList(row.getCollectModes()))
                .channelCount(row.getChannelCount())
                .executableChannelCount(row.getExecutableChannelCount())
                .templateChannelCount(row.getTemplateChannelCount())
                .configuredHotlistChannelCount(row.getConfiguredHotlistChannelCount())
                .availableHotlistChannelCount(row.getAvailableHotlistChannelCount())
                .configuredSubscriptionChannelCount(row.getConfiguredSubscriptionChannelCount())
                .availableSubscriptionChannelCount(row.getAvailableSubscriptionChannelCount())
                .abnormalChannelCount(row.getAbnormalChannelCount())
                .collectableChannelCount(row.getCollectableChannelCount())
                .healthStatus(clean(row.getHealthStatus()))
                .collectionStatus(clean(row.getCollectionStatus()))
                .qualityLevel(clean(row.getQualityLevel()))
                .qualityScore(row.getQualityScore())
                .qualityReason(clean(row.getQualityReason()))
                .lastRunStatus(clean(row.getLastRunStatus()))
                .lastRunFinishedTime(row.getLastRunFinishedTime())
                .lastSuccessTime(row.getLastSuccessTime())
                .nextCollectTime(row.getNextCollectTime())
                .activeHotspotCount(row.getActiveHotspotCount())
                .coverCoverageRate(row.getCoverCoverageRate())
                .publishedAtCoverageRate(row.getPublishedAtCoverageRate())
                .heatEvidenceCoverageRate(row.getHeatEvidenceCoverageRate())
                .openRiskCount(row.getOpenRiskCount())
                .highestRiskLevel(clean(row.getHighestRiskLevel()))
                .latestErrorCode(clean(row.getLatestErrorCode()))
                .latestErrorMessage(clean(row.getLatestErrorMessage()))
                .favoriteUserCount(row.getFavoriteUserCount())
                .favoriteWorkspaceCount(row.getFavoriteWorkspaceCount())
                .subscriptionCount(row.getSubscriptionCount())
                .subscriptionWorkspaceCount(row.getSubscriptionWorkspaceCount())
                .build();
    }

    private InspirationAdminChannelVO toChannel(HotspotChannelAdminDTO row) {
        return InspirationAdminChannelVO.builder()
                .channelId(row.getChannelId())
                .channelKey(clean(row.getChannelKey()))
                .channelName(clean(row.getChannelName()))
                .channelDescription(clean(row.getChannelDescription()))
                .sourceScope(clean(row.getSourceScope()))
                .workspaceId(row.getWorkspaceId())
                .platformId(row.getPlatformId())
                .platformKey(clean(row.getPlatformKey()))
                .platformName(clean(row.getPlatformName()))
                .iconUrl(publicAsset(row.getIconStorageKey(), row.getIconSourceUrl()))
                .sourceKind(clean(row.getSourceKind()))
                .collectMode(clean(row.getCollectMode()))
                .adapterCode(clean(row.getAdapterCode()))
                .authMode(clean(row.getAuthMode()))
                .credentialStatus(credentialStatus(row.getCredentialProfileKey(), row.getAuthMode()))
                .sourceUrlSummary("已脱敏，详情不回显完整地址")
                .homeUrl(sanitizeUrl(row.getHomeUrl()))
                .regionOverride(clean(row.getRegionOverride()))
                .languageOverride(clean(row.getLanguageOverride()))
                .timezoneOverride(clean(row.getTimezoneOverride()))
                .entryType(clean(row.getEntryType()))
                .hotlistEnabled(Boolean.TRUE.equals(row.getHotlistEnabled()))
                .subscriptionEnabled(Boolean.TRUE.equals(row.getSubscriptionEnabled()))
                .primaryHotlist(Boolean.TRUE.equals(row.getPrimaryHotlist()))
                .recommendedInspirationType(clean(row.getContentType()))
                .hotlistCatalogVisible(Boolean.TRUE.equals(row.getHotlistCatalogVisible()))
                .subscriptionCatalogVisible(Boolean.TRUE.equals(row.getSubscriptionCatalogVisible()))
                .followable(Boolean.TRUE.equals(row.getFollowable()))
                .collectable(Boolean.TRUE.equals(row.getCollectable()))
                .collectBlockReasonCode(clean(row.getCollectBlockReasonCode()))
                .hotlistDiscoverable(Boolean.TRUE.equals(row.getHotlistDiscoverable()))
                .hotlistDiscoverBlockReasonCode(clean(row.getHotlistDiscoverBlockReasonCode()))
                .subscriptionDiscoverable(Boolean.TRUE.equals(row.getSubscriptionDiscoverable()))
                .subscriptionDiscoverBlockReasonCode(clean(row.getSubscriptionDiscoverBlockReasonCode()))
                .followBlockReasonCode(clean(row.getFollowBlockReasonCode()))
                .existingUserReadable(Boolean.TRUE.equals(row.getExistingUserReadable()))
                .readBlockReasonCode(clean(row.getReadBlockReasonCode()))
                .collectPolicy(clean(row.getCollectPolicy()))
                .configSchemaVersion(clean(row.getProfileVersion()))
                .refreshIntervalSeconds(row.getRefreshIntervalSeconds())
                .priority(row.getPriority())
                .lifecycleStatus(clean(row.getStatus()))
                .configStatus(clean(row.getConfigStatus()))
                .complianceStatus(clean(row.getComplianceStatus()))
                .manualRequired(Boolean.TRUE.equals(row.getManualRequired()))
                .manualRequiredReason(clean(row.getManualRequiredReason()))
                .heatWeight(row.getHeatWeight())
                .sortWeight(row.getSortWeight())
                .version(row.getVersion())
                .updateTime(row.getUpdateTime())
                .lastCollectRecordId(row.getLastCollectRecordId())
                .lastSnapshotCollectRecordId(row.getLastSnapshotCollectRecordId())
                .lastAttemptTime(row.getLastRunStartedTime())
                .lastSnapshotTime(row.getDataFreshnessTime())
                .lastSuccessTime(row.getLastSuccessTime())
                .lastRunStatus(clean(row.getLastRunStatus()))
                .lastErrorCode(clean(row.getLastErrorCode()))
                .lastErrorMessage(clean(row.getLastErrorMessage()))
                .nextCollectTime(row.getNextCollectTime())
                .subscriptionCount(0L)
                .subscriptionWorkspaceCount(0L)
                .asOfTime(utcNow())
                .build();
    }

    private InspirationAdminIssueVO toIssue(InspirationAdminIssueRow row, LocalDateTime asOfTime) {
        boolean channel = row.getChannelId() != null;
        return InspirationAdminIssueVO.builder()
                .issueType(clean(row.getIssueType()))
                .severity(clean(row.getSeverity()))
                .objectType(channel ? "channel" : "platform")
                .objectId(channel ? row.getChannelId() : row.getPlatformId())
                .objectKey(channel ? clean(row.getChannelKey()) : clean(row.getPlatformKey()))
                .objectName(channel ? clean(row.getChannelName()) : clean(row.getPlatformName()))
                .platformId(row.getPlatformId())
                .platformKey(clean(row.getPlatformKey()))
                .platformName(clean(row.getPlatformName()))
                .reasonCode(clean(row.getReasonCode()))
                .reasonSummary(clean(row.getReasonSummary()))
                .affectedUserCount(safeLong(row.getAffectedUserCount()))
                .affectedWorkspaceCount(safeLong(row.getAffectedWorkspaceCount()))
                .firstDetectedTime(row.getFirstDetectedTime())
                .lastDetectedTime(row.getLastDetectedTime())
                .asOfTime(asOfTime)
                .build();
    }

    private InspirationAdminRunVO toRun(InspirationAdminRunRow row) {
        return InspirationAdminRunVO.builder()
                .recordId(row.getRecordId())
                .channelId(row.getChannelId())
                .channelKey(clean(row.getChannelKey()))
                .channelName(clean(row.getChannelName()))
                .platformId(row.getPlatformId())
                .platformKey(clean(row.getPlatformKey()))
                .platformName(clean(row.getPlatformName()))
                .workspaceId(row.getWorkspaceId())
                .jobId(row.getJobId())
                .triggerType(clean(row.getTriggerType()))
                .recordType(clean(row.getRecordType()))
                .collectMode(clean(row.getCollectMode()))
                .adapterCode(clean(row.getAdapterCode()))
                .stage(clean(row.getStage()))
                .status(clean(row.getStatus()))
                .statusReason(clean(row.getStatusReason()))
                .snapshotAuthoritative(row.getSnapshotAuthoritative())
                .startedTime(row.getStartedTime())
                .finishedTime(row.getFinishedTime())
                .latencyMillis(latencyMillis(row.getStartedTime(), row.getFinishedTime()))
                .fetchedCount(row.getFetchedCount())
                .validCount(row.getValidCount())
                .invalidCount(row.getInvalidCount())
                .insertedCount(row.getInsertedCount())
                .updatedCount(row.getUpdatedCount())
                .unchangedCount(row.getUnchangedCount())
                .normalizedCount(row.getNormalizedCount())
                .failedCount(row.getFailedCount())
                .skippedCount(row.getSkippedCount())
                .observationCount(row.getObservationCount())
                .qualityScore(row.getQualityScore())
                .qualityLevel(clean(row.getQualityLevel()))
                .qualityReason(clean(row.getQualityReason()))
                .riskType(clean(row.getRiskType()))
                .riskLevel(clean(row.getRiskLevel()))
                .nextAction(clean(row.getNextAction()))
                .errorCode(clean(row.getErrorCode()))
                .errorMessage(clean(row.getErrorMessage()))
                .executionSnapshotSummary(jsonSummary(row.getExecutionSnapshotJson()))
                .diagnosticSummary(jsonSummary(row.getDiagnosticJson()))
                .build();
    }

    private InspirationAdminObservationVO toObservation(InspirationAdminObservationRow row) {
        return InspirationAdminObservationVO.builder()
                .observationDate(row.getObservationDate())
                .observationId(row.getObservationId())
                .collectRecordId(row.getCollectRecordId())
                .channelItemId(row.getChannelItemId())
                .hotspotItemId(row.getHotspotItemId())
                .itemTitle(clean(row.getItemTitle()))
                .capturedTime(row.getCapturedTime())
                .hitInRecord(Boolean.TRUE.equals(row.getHitInRecord()))
                .rankNo(row.getRankNo())
                .heatRankNo(row.getHeatRankNo())
                .heatSource(clean(row.getHeatSource()))
                .rawHeatText(clean(row.getRawHeatText()))
                .rawHeatValue(row.getRawHeatValue())
                .heatScore(row.getHeatScore())
                .channelCoverageCount(row.getChannelCoverageCount())
                .platformCoverageCount(row.getPlatformCoverageCount())
                .trendStatus(clean(row.getTrendStatus()))
                .observationStatus(clean(row.getObservationStatus()))
                .observationReason(clean(row.getObservationReason()))
                .missCount(row.getMissCount())
                .heatConfidence(row.getHeatConfidence())
                .heatReason(clean(row.getHeatReason()))
                .metricJson(JsonPayloads.blankDefault(row.getMetricJson(), "{}"))
                .trackingTier(clean(row.getTrackingTier()))
                .trackingUntil(row.getTrackingUntil())
                .build();
    }

    private InspirationAdminHotspotSourceVO toHotspotSource(InspirationAdminHotspotSourceRow row) {
        return InspirationAdminHotspotSourceVO.builder()
                .itemId(row.getItemId())
                .channelId(row.getChannelId())
                .channelKey(clean(row.getChannelKey()))
                .channelName(clean(row.getChannelName()))
                .platformId(row.getPlatformId())
                .platformKey(clean(row.getPlatformKey()))
                .platformName(clean(row.getPlatformName()))
                .title(clean(row.getTitle()))
                .sourceUrl(sanitizeUrl(row.getSourceUrl()))
                .canonicalUrl(sanitizeUrl(row.getCanonicalUrl()))
                .currentRankNo(row.getCurrentRankNo())
                .currentRawHeatText(clean(row.getCurrentRawHeatText()))
                .currentRawHeatValue(row.getCurrentRawHeatValue())
                .heatScore(row.getHeatScore())
                .metricJson(JsonPayloads.blankDefault(row.getMetricJson(), "{}"))
                .publishedTime(row.getPublishedTime())
                .lastSeenTime(row.getLastSeenTime())
                .presenceStatus(clean(row.getPresenceStatus()))
                .build();
    }

    private InspirationAdminAuditVO toAudit(AuditLogSummaryDTO row) {
        return InspirationAdminAuditVO.builder()
                .auditId(row.getAuditId())
                .operatorUserId(row.getOperatorUserId())
                .resourceType(clean(row.getResourceType()))
                .resourceId(row.getResourceId())
                .action(clean(row.getAction()))
                .beforeStatus(clean(row.getBeforeStatus()))
                .afterStatus(clean(row.getAfterStatus()))
                .result(clean(row.getResult()))
                .code(clean(row.getCode()))
                .commandId(row.getCommandId())
                .jobId(row.getJobId())
                .summaryJson(JsonPayloads.blankDefault(row.getSummaryJson(), "{}"))
                .createTime(row.getCreateTime())
                .build();
    }

    private InspirationAdminChannelItemVO toChannelItem(InspirationAdminChannelItemRow row) {
        return InspirationAdminChannelItemVO.builder()
                .itemId(row.getItemId())
                .channelId(row.getChannelId())
                .workspaceId(row.getWorkspaceId())
                .channelItemKey(clean(row.getChannelItemKey()))
                .externalId(clean(row.getExternalId()))
                .title(clean(row.getTitle()))
                .summary(clean(row.getSummary()))
                .author(clean(row.getAuthor()))
                .contentLanguage(clean(row.getContentLanguage()))
                .sourceUrl(sanitizeUrl(row.getSourceUrl()))
                .canonicalUrl(sanitizeUrl(row.getCanonicalUrl()))
                .coverUrl(publicAsset(row.getCoverStorageKey(), row.getCoverSourceUrl()))
                .contentFormat(clean(row.getContentFormat()))
                .contentSizeBytes(row.getContentSizeBytes())
                .mediaJson(JsonPayloads.blankDefault(row.getMediaJson(), "{}"))
                .publishedTime(row.getPublishedTime())
                .sourceUpdatedTime(row.getSourceUpdatedTime())
                .feedTime(row.getFeedTime())
                .currentRankNo(row.getCurrentRankNo())
                .heatAvailable(row.getHeatAvailable())
                .currentRawHeatText(clean(row.getCurrentRawHeatText()))
                .currentRawHeatValue(row.getCurrentRawHeatValue())
                .heatScore(row.getHeatScore())
                .metricJson(JsonPayloads.blankDefault(row.getMetricJson(), "{}"))
                .complianceStatus(clean(row.getComplianceStatus()))
                .rightsStatus(clean(row.getRightsStatus()))
                .firstSeenTime(row.getFirstSeenTime())
                .lastSeenTime(row.getLastSeenTime())
                .contentChangedTime(row.getContentChangedTime())
                .presenceStatus(clean(row.getPresenceStatus()))
                .updateTime(row.getUpdateTime())
                .build();
    }

    private InspirationAdminConfigProfileVO toProfile(InspirationNewsConfigProfileDTO profile) {
        return InspirationAdminConfigProfileVO.builder()
                .profileId(profile.getProfileId())
                .configType(clean(profile.getConfigType()))
                .configVersion(clean(profile.getConfigVersion()))
                .status(clean(profile.getStatus()))
                .runtimeStatus("unknown")
                .runtimeStatusReason("当前配置服务只保存档案，尚未提供运行实例加载证据")
                .title(clean(profile.getTitle()))
                .summary(clean(profile.getSummary()))
                .configJson(JsonPayloads.blankDefault(profile.getConfigJson(), "{}"))
                .impactPreviewJson(JsonPayloads.blankDefault(profile.getImpactPreviewJson(), "{}"))
                .changeReason(clean(profile.getChangeReason()))
                .publishedTime(profile.getPublishedTime())
                .archivedTime(profile.getArchivedTime())
                .operatorUserId(profile.getOperatorUserId())
                .createTime(profile.getCreateTime())
                .updateTime(profile.getUpdateTime())
                .build();
    }

    private InspirationAdminDependencyVO httpDependency(
            String key,
            String name,
            String baseUrl,
            String healthPath,
            String affectedCapability,
            String fallbackCapability
    ) {
        return httpDependency(key, name, !clean(baseUrl).isBlank(), baseUrl, healthPath,
                affectedCapability, fallbackCapability);
    }

    private InspirationAdminDependencyVO httpDependency(
            String key,
            String name,
            boolean enabled,
            String baseUrl,
            String healthPath,
            String affectedCapability,
            String fallbackCapability
    ) {
        HotspotDependencyProbeResult probe = enabled
                ? dependencyHealthClient.probeHttp(key, appendPath(baseUrl, healthPath))
                : disabledProbe();
        return dependency(key, name, enabled, affectedCapability, fallbackCapability, probe);
    }

    private InspirationAdminDependencyVO webSubDependency() {
        boolean enabled = webSubProperties.isEnabled();
        boolean ready = !clean(webSubProperties.getCallbackBaseUrl()).isBlank()
                && !clean(webSubProperties.getSecretMasterKey()).isBlank();
        HotspotDependencyProbeResult probe = enabled
                ? dependencyHealthClient.configured(ready, ready ? "websub_config_ready" : "websub_config_incomplete")
                : disabledProbe();
        return dependency("websub", "WebSub", enabled, "增量推送", "按轮询调度", probe);
    }

    private InspirationAdminDependencyVO proxyDependency() {
        String host = clean(fetchProperties.getProxyHost());
        int port = fetchProperties.getProxyPort();
        boolean enabled = !host.isBlank() && port > 0;
        HotspotDependencyProbeResult probe = enabled
                ? dependencyHealthClient.probeTcp("http_proxy", host, port)
                : disabledProbe();
        return dependency("http_proxy", "外网代理", enabled,
                "受限来源访问", "直连或渠道失败退避", probe);
    }

    private InspirationAdminDependencyVO dependency(
            String key,
            String name,
            boolean enabled,
            String affectedCapability,
            String fallbackCapability,
            HotspotDependencyProbeResult probe
    ) {
        return InspirationAdminDependencyVO.builder()
                .dependencyKey(key)
                .dependencyName(name)
                .enabled(enabled)
                .status(enabled ? clean(probe.status()) : "disabled")
                .affectedCapability(affectedCapability)
                .fallbackCapability(fallbackCapability)
                .reasonCode(enabled ? clean(probe.reasonCode()) : "dependency_disabled")
                .responseTimeMillis(probe.responseTimeMillis())
                .probeType(clean(probe.probeType()))
                .checkedTime(probe.checkedTime())
                .expiresTime(probe.expiresTime())
                .build();
    }

    private HotspotDependencyProbeResult disabledProbe() {
        LocalDateTime now = utcNow();
        return new HotspotDependencyProbeResult(
                "disabled", "dependency_disabled", null, now, now, "config"
        );
    }

    private String appendPath(String baseUrl, String path) {
        String base = clean(baseUrl);
        String suffix = clean(path);
        if (base.isBlank()) {
            return "";
        }
        if (suffix.isBlank() || "/".equals(suffix)) {
            return base.endsWith("/") ? base : base + "/";
        }
        return base.replaceAll("/+$", "") + "/" + suffix.replaceAll("^/+", "");
    }

    private InspirationAdminRetentionVO retention(
            String type,
            int retentionDays,
            String source,
            AuditLogSummaryDTO cleanup,
            String countField,
            LocalDateTime asOfTime
    ) {
        JsonNode summary = cleanup == null ? null : JsonPayloads.parseJson(cleanup.getSummaryJson());
        LocalDateTime lastCleanupTime = cleanup == null ? null : cleanup.getCreateTime();
        String cleanupStatus = cleanup == null ? "unknown" : clean(cleanup.getResult());
        return InspirationAdminRetentionVO.builder()
                .dataType(type)
                .retentionDays(retentionDays)
                .source(source)
                .protectedReferenceCount(null)
                .lastCleanupTime(lastCleanupTime)
                .lastCleanupStatus(cleanupStatus)
                .lastCleanupReason(cleanup == null || "succeeded".equals(cleanupStatus) ? "" : clean(cleanup.getCode()))
                .lastCleanupDeletedCount(summary == null || !summary.isObject()
                        || !summary.has(countField)
                        || !summary.path(countField).canConvertToLong()
                        ? null
                        : summary.path(countField).asLong())
                .nextCleanupTime(lastCleanupTime == null ? null : lastCleanupTime.plus(RETENTION_CLEANUP_INTERVAL))
                .asOfTime(asOfTime)
                .build();
    }

    private int retentionDays(JsonNode policy, String field) {
        if (policy == null || !policy.isObject() || !policy.path(field).canConvertToInt()) {
            return (int) RETENTION_DAYS;
        }
        return Math.max(1, Math.min(365, policy.path(field).asInt((int) RETENTION_DAYS)));
    }

    private String credentialStatus(String profileKey, String authMode) {
        if (clean(authMode).isBlank() || "none".equalsIgnoreCase(clean(authMode))) {
            return "not_required";
        }
        return clean(profileKey).isBlank() || "none".equalsIgnoreCase(clean(profileKey))
                ? "missing"
                : "configured_redacted";
    }

    private String publicAsset(String storageKey, String sourceUrl) {
        String key = clean(storageKey);
        if (!key.isBlank()) {
            return objectStorageService.resolvePublicUrl(key);
        }
        return clean(sourceUrl);
    }

    private String sanitizeUrl(String value) {
        String url = clean(value);
        if (url.isBlank()) {
            return "";
        }
        try {
            URI uri = URI.create(url);
            if (uri.getQuery() == null || uri.getQuery().isBlank()) {
                return url;
            }
            StringBuilder result = new StringBuilder();
            if (uri.getScheme() != null) {
                result.append(uri.getScheme()).append("://");
            }
            if (uri.getRawAuthority() != null) {
                result.append(uri.getRawAuthority());
            }
            result.append(uri.getRawPath() == null ? "" : uri.getRawPath());
            return result + "?[redacted]";
        } catch (Exception ignored) {
            return "[redacted-url]";
        }
    }

    private String jsonSummary(String value) {
        JsonNode node = JsonPayloads.parseJson(value);
        if (node == null || !node.isObject()) {
            return "{\"redacted\":true}";
        }
        List<String> keys = new ArrayList<>();
        node.fieldNames().forEachRemaining(keys::add);
        Collections.sort(keys);
        return JsonPayloads.toJsonString(Map.of(
                "redacted", true,
                "fieldCount", keys.size(),
                "fields", keys
        ));
    }

    private Map<String, Long> parseLongMap(String value) {
        JsonNode node = JsonPayloads.parseJson(value);
        if (node == null || !node.isObject()) {
            return Map.of();
        }
        Map<String, Long> result = new LinkedHashMap<>();
        node.fields().forEachRemaining(entry -> result.put(entry.getKey(), Math.max(0L, entry.getValue().asLong(0L))));
        return result;
    }

    private long latencyMillis(LocalDateTime started, LocalDateTime finished) {
        if (started == null || finished == null || finished.isBefore(started)) {
            return 0L;
        }
        return java.time.Duration.between(started, finished).toMillis();
    }

    private void validateTimeRange(LocalDateTime startedFrom, LocalDateTime startedTo) {
        if (startedFrom != null && startedTo != null && !startedFrom.isBefore(startedTo)) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
    }

    private void requirePositive(Long value) {
        if (value == null || value <= 0L) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
    }

    private int normalizeLimit(Integer value) {
        if (value == null || value <= 0) {
            return DEFAULT_LIMIT;
        }
        return Math.min(value, MAX_LIMIT);
    }

    private int normalizeOffset(Integer value) {
        return Math.max(0, value == null ? 0 : value);
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private LocalDateTime parseInstantTime(String value) {
        String normalized = clean(value);
        if (normalized.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.ofInstant(Instant.parse(normalized), ZoneOffset.UTC);
        } catch (Exception ignored) {
            return null;
        }
    }

    private long safeLong(Long value) {
        return value == null ? 0L : Math.max(0L, value);
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }
}
