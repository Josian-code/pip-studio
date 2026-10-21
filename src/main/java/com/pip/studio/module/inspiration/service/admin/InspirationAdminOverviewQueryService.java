package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.config.redis.RedisConstant;
import com.pip.studio.module.inspiration.mapper.InspirationNewsAdminMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminIssueRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewBacklogRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewBreakdownRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewTrendRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewTriggerRow;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminIssueVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminOverviewBreakdownVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminOverviewTrendPointVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminOverviewTriggerVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminOverviewVO;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 查询灵感后台运行总览、调度趋势与治理问题。
 */
@Service
@RequiredArgsConstructor
public class InspirationAdminOverviewQueryService {

    private static final int DEFAULT_LIMIT = 30;
    private static final int MAX_LIMIT = 100;
    /** 后台总览最多复用 15 秒的聚合快照，时间窗口随快照冻结。 */
    private static final Duration OVERVIEW_CACHE_TTL = Duration.ofSeconds(15);

    private final InspirationNewsAdminMapper adminMapper;
    private final HotspotCacheService cacheService;
    private final Clock clock;

    /** 查询最近 24 小时的全范围总览，允许复用 15 秒内的聚合快照。 */
    public InspirationAdminOverviewVO overview() {
        return overview("24h", "all");
    }

    /** 按时间范围查询全范围总览，未知范围按最近 24 小时处理。 */
    public InspirationAdminOverviewVO overview(String range) {
        return overview(range, "all");
    }

    /**
     * 按时间和采集范围查询后台总览，短缓存只保存聚合数据；管理员权限由入口实时校验。
     *
     * @param range 24h 或 7d，未知值按 24h 处理
     * @param scope all、hotlist 或 subscription，未知值按 all 处理
     * @return 保留原始统计时间窗口的总览响应
     */
    public InspirationAdminOverviewVO overview(String range, String scope) {
        String safeRange = "7d".equals(clean(range)) ? "7d" : "24h";
        String safeScope = switch (clean(scope)) {
            case "hotlist" -> "hotlist";
            case "subscription" -> "subscription";
            default -> "all";
        };
        OverviewSnapshot snapshot = loadOverviewSnapshot(safeRange, safeScope);
        LocalDateTime now = snapshot.asOfTime();
        LocalDateTime windowStart = "7d".equals(safeRange) ? now.minusDays(7) : now.minusHours(24);
        InspirationAdminOverviewRow row = snapshot.overview();
        if (row == null) {
            row = new InspirationAdminOverviewRow();
        }
        long completed = safeLong(row.getCompletedRunCount());
        long successful = safeLong(row.getSuccessfulRunCount());
        long totalLatency = safeLong(row.getTotalLatencyMillis());
        long expectedSupplyChannelCount = safeLong(row.getExpectedSupplyChannelCount());
        long currentSupplyChannelCount = safeLong(row.getCurrentSupplyChannelCount());
        List<InspirationAdminOverviewTrendPointVO> trend = safeList(snapshot.trend()).stream()
                .map(this::toTrendPoint).toList();
        InspirationAdminOverviewBacklogRow backlog = snapshot.backlog();
        if (backlog == null) {
            backlog = new InspirationAdminOverviewBacklogRow();
        }
        List<InspirationAdminOverviewTriggerVO> triggerBreakdown = safeList(snapshot.triggers()).stream()
                .map(this::toTrigger).toList();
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
        List<InspirationAdminOverviewBreakdownVO> breakdown = safeList(snapshot.breakdown()).stream()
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
                .expectedSupplyChannelCount(expectedSupplyChannelCount)
                .currentSupplyChannelCount(currentSupplyChannelCount)
                .staleSupplyChannelCount(safeLong(row.getStaleSupplyChannelCount()))
                .supplyAvailabilityRate(rate(currentSupplyChannelCount, expectedSupplyChannelCount))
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
                .longestOverdueSeconds(safeLong(row.getLongestOverdueSeconds()))
                .affectedSubscriptionCount(safeLong(row.getAffectedSubscriptionCount()))
                .affectedWorkspaceCount(safeLong(row.getAffectedWorkspaceCount()))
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

    private OverviewSnapshot loadOverviewSnapshot(String range, String scope) {
        String suffix = range + ":" + scope;
        return cacheService.getOrBuild(RedisConstant.INSPIRATION_ADMIN_OVERVIEW + suffix,
                RedisConstant.INSPIRATION_ADMIN_OVERVIEW_LOCK + suffix,
                OverviewSnapshot.class, OVERVIEW_CACHE_TTL, () -> {
                    LocalDateTime now = utcNow();
                    LocalDateTime start = "7d".equals(range) ? now.minusDays(7) : now.minusHours(24);
                    return new OverviewSnapshot(now,
                            adminMapper.selectOverview(start, now.minusHours(24), now),
                            adminMapper.listOverviewTrend(start, now, "7d".equals(range) ? 21_600 : 1_800, scope),
                            adminMapper.selectOverviewBacklog(now, scope),
                            adminMapper.listOverviewTriggerBreakdown(start, now, scope),
                            adminMapper.listOverviewBreakdown());
                });
    }

    /** 只缓存聚合数据及统计时间，不缓存权限或用户会话。 */
    private record OverviewSnapshot(
            LocalDateTime asOfTime,
            InspirationAdminOverviewRow overview,
            List<InspirationAdminOverviewTrendRow> trend,
            InspirationAdminOverviewBacklogRow backlog,
            List<InspirationAdminOverviewTriggerRow> triggers,
            List<InspirationAdminOverviewBreakdownRow> breakdown
    ) {
        private OverviewSnapshot {
            if (asOfTime == null) throw new IllegalArgumentException("总览快照缺少统计时间");
        }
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

    private InspirationAdminOverviewTrendPointVO toTrendPoint(InspirationAdminOverviewTrendRow row) {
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

    private InspirationAdminOverviewTriggerVO toTrigger(InspirationAdminOverviewTriggerRow row) {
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

    private BigDecimal rate(long numerator, long denominator) {
        return denominator == 0L
                ? null
                : BigDecimal.valueOf(numerator * 100D / denominator).setScale(2, RoundingMode.HALF_UP);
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
