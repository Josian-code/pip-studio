package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.inspiration.mapper.InspirationNewsAdminMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminIssueRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewBacklogRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewTrendRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewTriggerRow;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminIssueVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminOverviewBreakdownVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminOverviewTrendPointVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminOverviewTriggerVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminOverviewVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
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

    private final InspirationNewsAdminMapper adminMapper;
    private final Clock clock;

    public InspirationAdminOverviewVO overview() {
        return overview("24h", "all");
    }

    public InspirationAdminOverviewVO overview(String range) {
        return overview(range, "all");
    }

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
        long expectedSupplyChannelCount = safeLong(row.getExpectedSupplyChannelCount());
        long currentSupplyChannelCount = safeLong(row.getCurrentSupplyChannelCount());
        List<InspirationAdminOverviewTrendPointVO> trend = safeList(adminMapper.listOverviewTrend(
                windowStart, now, bucketSeconds, safeScope
        )).stream().map(this::toTrendPoint).toList();
        InspirationAdminOverviewBacklogRow backlog = adminMapper.selectOverviewBacklog(now, safeScope);
        if (backlog == null) {
            backlog = new InspirationAdminOverviewBacklogRow();
        }
        List<InspirationAdminOverviewTriggerVO> triggerBreakdown = safeList(
                adminMapper.listOverviewTriggerBreakdown(windowStart, now, safeScope)
        ).stream().map(this::toTrigger).toList();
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
