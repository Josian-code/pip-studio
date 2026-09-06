package com.pip.studio.module.inspiration.mapper;

import com.pip.studio.module.inspiration.model.dto.InspirationAdminCatalogStatusRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchImpactRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminChannelItemRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminIssueRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminHotspotRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminHotspotSourceRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminObservationRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewBacklogRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewBreakdownRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewTriggerRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminOverviewTrendRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminRunRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminSubscriptionSummaryRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 资讯选题后台只读聚合 Mapper。
 */
@Mapper
public interface InspirationNewsAdminMapper {

    boolean existsChannel(@Param("channelId") Long channelId);

    InspirationAdminOverviewRow selectOverview(
            @Param("windowStart") LocalDateTime windowStart,
            @Param("recentContentStart") LocalDateTime recentContentStart,
            @Param("now") LocalDateTime now
    );

    List<InspirationAdminOverviewTrendRow> listOverviewTrend(
            @Param("windowStart") LocalDateTime windowStart,
            @Param("windowEnd") LocalDateTime windowEnd,
            @Param("bucketSeconds") Integer bucketSeconds,
            @Param("scope") String scope
    );

    InspirationAdminOverviewBacklogRow selectOverviewBacklog(
            @Param("now") LocalDateTime now,
            @Param("scope") String scope
    );

    List<InspirationAdminOverviewTriggerRow> listOverviewTriggerBreakdown(
            @Param("windowStart") LocalDateTime windowStart,
            @Param("windowEnd") LocalDateTime windowEnd,
            @Param("scope") String scope
    );

    List<InspirationAdminOverviewBreakdownRow> listOverviewBreakdown();

    List<InspirationAdminIssueRow> listIssues(
            @Param("issueType") String issueType,
            @Param("keyword") String keyword,
            @Param("now") LocalDateTime now,
            @Param("limit") Integer limit,
            @Param("offset") Integer offset
    );

    Long countIssues(
            @Param("issueType") String issueType,
            @Param("keyword") String keyword,
            @Param("now") LocalDateTime now
    );

    List<InspirationAdminRunRow> listRuns(
            @Param("platformKey") String platformKey,
            @Param("channelId") Long channelId,
            @Param("jobId") Long jobId,
            @Param("status") String status,
            @Param("triggerType") String triggerType,
            @Param("startedFrom") LocalDateTime startedFrom,
            @Param("startedTo") LocalDateTime startedTo,
            @Param("limit") Integer limit,
            @Param("offset") Integer offset
    );

    Long countRuns(
            @Param("platformKey") String platformKey,
            @Param("channelId") Long channelId,
            @Param("jobId") Long jobId,
            @Param("status") String status,
            @Param("triggerType") String triggerType,
            @Param("startedFrom") LocalDateTime startedFrom,
            @Param("startedTo") LocalDateTime startedTo
    );

    InspirationAdminRunRow selectRun(@Param("recordId") Long recordId);

    List<InspirationAdminObservationRow> listRunItems(
            @Param("recordId") Long recordId,
            @Param("keyword") String keyword,
            @Param("hitInRecord") Boolean hitInRecord,
            @Param("limit") Integer limit,
            @Param("offset") Integer offset
    );

    Long countRunItems(
            @Param("recordId") Long recordId,
            @Param("keyword") String keyword,
            @Param("hitInRecord") Boolean hitInRecord
    );

    List<InspirationAdminChannelItemRow> listChannelItems(
            @Param("channelId") Long channelId,
            @Param("keyword") String keyword,
            @Param("presenceStatus") String presenceStatus,
            @Param("limit") Integer limit,
            @Param("offset") Integer offset
    );

    Long countChannelItems(
            @Param("channelId") Long channelId,
            @Param("keyword") String keyword,
            @Param("presenceStatus") String presenceStatus
    );

    InspirationAdminChannelItemRow selectChannelItem(
            @Param("channelId") Long channelId,
            @Param("itemId") Long itemId
    );

    InspirationAdminSubscriptionSummaryRow selectSubscriptionSummary(@Param("channelId") Long channelId);

    List<com.pip.studio.module.inspiration.model.dto.HotspotChannelGovernanceRow> listChannelInstances(
            @Param("channelId") Long channelId, @Param("limit") Integer limit, @Param("offset") Integer offset);

    Long countChannelInstances(@Param("channelId") Long channelId);

    /**
     * 聚合批量命中渠道的有效订阅影响，避免逐渠道查询和跨渠道重复计算 Workspace。
     */
    InspirationAdminBatchImpactRow selectBatchImpact(@Param("channelIds") List<Long> channelIds);

    InspirationAdminHotspotRow selectHotspot(@Param("hotspotId") Long hotspotId);

    List<InspirationAdminHotspotSourceRow> listHotspotSources(
            @Param("hotspotId") Long hotspotId,
            @Param("limit") Integer limit,
            @Param("offset") Integer offset
    );

    Long countHotspotSources(@Param("hotspotId") Long hotspotId);

    InspirationAdminCatalogStatusRow selectCatalogStatus();
}
