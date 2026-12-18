package com.pip.studio.module.inspiration.service.application;

import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.inspiration.model.dto.*;
import com.pip.studio.module.inspiration.model.form.admin.*;
import com.pip.studio.module.inspiration.model.vo.admin.*;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminChannelConfigSchemaService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminChannelRepairQueryService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminBatchResultQueryService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminCatalogQueryService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminOverviewQueryService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminRunQueryService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminSystemQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/** 灵感资讯后台只读用例入口。 */
@Service
@RequiredArgsConstructor
public class InspirationAdminQueryFacade {

    private final InspirationAdminOverviewQueryService overviewQueryService;
    private final InspirationAdminCatalogQueryService catalogQueryService;
    private final InspirationAdminRunQueryService runQueryService;
    private final InspirationAdminSystemQueryService systemQueryService;
    private final InspirationAdminChannelConfigSchemaService channelConfigSchemaService;
    private final InspirationAdminBatchResultQueryService batchResultQueryService;
    private final InspirationAdminChannelRepairQueryService channelRepairQueryService;
    private final com.pip.studio.module.inspiration.service.hotspot.HotspotTrendService trendService;

    public com.pip.studio.module.inspiration.model.vo.HotspotTrendVO hotspotTrend(
            com.pip.studio.module.inspiration.model.form.HotspotTrendForm form) {
        var hotspot = catalogQueryService.getHotspot(form.getItemId());
        form.setHotspotKey(hotspot.getHotspotKey());
        form.setUrl("");
        return trendService.trend(form);
    }

    public InspirationAdminChannelConfigSchemaVO channelConfigSchema(
            Long channelId,
            String sourceKind,
            String collectMode,
            String entryType
    ) {
        return channelConfigSchemaService.schema(channelId, sourceKind, collectMode, entryType);
    }

    public InspirationAdminOverviewVO overview(String range, String scope) {
        return overviewQueryService.overview(range, scope);
    }

    public PageResponseVO<InspirationAdminIssueVO> listIssues(
            String issueType,
            String keyword,
            Integer limit,
            Integer offset
    ) {
        return overviewQueryService.listIssues(issueType, keyword, limit, offset);
    }

    public PageResponseVO<InspirationAdminPlatformVO> listPlatforms(InspirationNewsPlatformQuery query) {
        return catalogQueryService.listPlatforms(query);
    }

    public InspirationAdminPlatformVO getPlatform(String platformKey) {
        return catalogQueryService.getPlatform(platformKey);
    }

    public InspirationAdminPlatformRunSummaryVO getPlatformRunSummary(String platformKey) {
        return catalogQueryService.getPlatformRunSummary(platformKey);
    }

    public InspirationAdminPlatformUserSummaryVO getPlatformUserSummary(String platformKey) {
        return catalogQueryService.getPlatformUserSummary(platformKey);
    }

    public PageResponseVO<InspirationAdminChannelVO> listChannels(HotspotChannelAdminQuery query) {
        return catalogQueryService.listChannels(query);
    }

    /** 查询模板实例分页。 */
    public PageResponseVO<InspirationAdminChannelVO> listChannelInstances(Long channelId, Integer limit, Integer offset) {
        return catalogQueryService.listChannelInstances(channelId, limit, offset);
    }

    public InspirationAdminChannelVO getChannel(Long channelId) {
        return catalogQueryService.getChannel(channelId);
    }

    public PageResponseVO<InspirationAdminChannelRepairVO> listChannelRepairs(InspirationAdminChannelRepairListForm form) {
        return channelRepairQueryService.list(form);
    }

    public InspirationAdminChannelRepairVO getChannelRepair(Long channelId, Long repairId) {
        return channelRepairQueryService.detail(channelId, repairId);
    }

    public InspirationAdminSubscriptionSummaryVO getSubscriptionSummary(Long channelId) {
        return catalogQueryService.getSubscriptionSummary(channelId);
    }

    public InspirationAdminRecoveryProgressVO latestRecovery() {
        return batchResultQueryService.latestRecovery();
    }

    public InspirationAdminBatchResultPageVO listBatchResults(InspirationAdminBatchResultListForm form) {
        return batchResultQueryService.list(form);
    }

    public PageResponseVO<InspirationAdminChannelItemVO> listChannelItems(
            Long channelId,
            String keyword,
            String presenceStatus,
            Integer limit,
            Integer offset
    ) {
        return catalogQueryService.listChannelItems(channelId, keyword, presenceStatus, limit, offset);
    }

    public InspirationAdminChannelItemVO getChannelItem(Long channelId, Long itemId) {
        return catalogQueryService.getChannelItem(channelId, itemId);
    }

    public PageResponseVO<InspirationAdminRunVO> listRuns(
            String platformKey,
            Long channelId,
            Long jobId,
            String status,
            String triggerType,
            LocalDateTime startedFrom,
            LocalDateTime startedTo,
            Integer limit,
            Integer offset
    ) {
        return runQueryService.listRuns(
                platformKey,
                channelId,
                jobId,
                status,
                triggerType,
                startedFrom,
                startedTo,
                limit,
                offset
        );
    }

    public InspirationAdminRunVO getRun(Long recordId) {
        return runQueryService.getRun(recordId);
    }

    public PageResponseVO<InspirationAdminObservationVO> listRunItems(
            Long recordId,
            String keyword,
            Boolean hitInRecord,
            Integer limit,
            Integer offset
    ) {
        return runQueryService.listRunItems(recordId, keyword, hitInRecord, limit, offset);
    }

    public InspirationAdminRunEvidenceVO getRunEvidence(Long recordId) {
        return runQueryService.getRunEvidence(recordId);
    }

    public InspirationAdminHotspotVO getHotspot(Long hotspotId) {
        return catalogQueryService.getHotspot(hotspotId);
    }

    public PageResponseVO<InspirationAdminHotspotSourceVO> listHotspotSources(
            Long hotspotId,
            Integer limit,
            Integer offset
    ) {
        return catalogQueryService.listHotspotSources(hotspotId, limit, offset);
    }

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
        return runQueryService.listAuditLogs(
                resourceType,
                resourceId,
                action,
                result,
                createdFrom,
                createdTo,
                limit,
                offset
        );
    }

    public List<InspirationAdminDependencyVO> dependencies() {
        return systemQueryService.listDependencies();
    }

    public List<InspirationAdminRetentionVO> retention() {
        return systemQueryService.retention();
    }

    public InspirationAdminBatchPolicyVO batchPolicy() {
        return systemQueryService.batchPolicy();
    }

    public List<InspirationAdminConfigProfileVO> profiles() {
        return systemQueryService.listProfiles();
    }

    public InspirationAdminConfigProfileVO profile(Long profileId) {
        return systemQueryService.getProfile(profileId);
    }

    public InspirationAdminCatalogStatusVO catalogStatus() {
        return systemQueryService.catalogStatus();
    }
}
