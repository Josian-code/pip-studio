package com.pip.studio.module.inspiration.service.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.mapper.InspirationNewsAdminMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminQuery;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminChannelItemRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminHotspotRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminHotspotSourceRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminSubscriptionSummaryRow;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformQuery;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelItemVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminHotspotSourceVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminHotspotVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminPlatformRunSummaryVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminPlatformUserSummaryVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminPlatformVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminSubscriptionSummaryVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotChannelGovernanceQueryService;
import com.pip.studio.module.inspiration.service.content.InspirationMediaCodec;
import com.pip.studio.module.inspiration.service.content.MediaPlaybackResolver;
import com.pip.studio.module.inspiration.model.dto.InspirationMediaDTO;
import com.pip.studio.module.inspiration.service.subscription.InspirationSubscriptionSourceScopePolicy;
import com.pip.studio.module.material.service.ObjectStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 查询灵感后台的平台、渠道、渠道事实与归一化热点目录。
 */
@Service
@RequiredArgsConstructor
public class InspirationAdminCatalogQueryService {

    private static final int DEFAULT_LIMIT = 30;
    private static final int MAX_LIMIT = 100;
    /** 后台正文预览读取上限，单位字节；不触发来源抓取。 */
    private static final long MAX_PREVIEW_CONTENT_BYTES = 1024 * 1024;

    private final HotspotChannelGovernanceQueryService governanceQueryService;
    private final InspirationNewsAdminMapper adminMapper;
    private final ObjectStorageService objectStorageService;
    private final Clock clock;
    private final InspirationMediaCodec mediaCodec;
    private final MediaPlaybackResolver playbackResolver;
    private final InspirationSubscriptionSourceScopePolicy sourceScopePolicy;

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
                .favoriteUserIncrement(safeLong(platform.getFavoriteUserIncrement()))
                .favoriteWorkspaceCount(safeLong(platform.getFavoriteWorkspaceCount()))
                .subscriptionCount(safeLong(platform.getSubscriptionCount()))
                .subscriptionUserCount(safeLong(platform.getSubscriptionUserCount()))
                .subscriptionUserIncrement(safeLong(platform.getSubscriptionUserIncrement()))
                .subscriptionWorkspaceCount(safeLong(platform.getSubscriptionWorkspaceCount()))
                .asOfTime(utcNow())
                .build();
    }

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
        requirePositive(channelId);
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

    /** 子列表只校验渠道存在，不重复构建含历史采集统计的完整详情。 */
    public void requireChannelExists(Long channelId) {
        requirePositive(channelId);
        if (!adminMapper.existsChannel(channelId)) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
    }

    public PageResponseVO<InspirationAdminChannelItemVO> listChannelItems(
            Long channelId,
            String keyword,
            String presenceStatus,
            Integer limit,
            Integer offset
    ) {
        requireChannelExists(channelId);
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
        var channel = getChannel(channelId);
        requirePositive(itemId);
        InspirationAdminChannelItemRow row = adminMapper.selectChannelItem(channelId, itemId);
        if (row == null) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        var builder = toChannelItem(row).toBuilder();
        var media = mediaCodec.withEntryPlaybackCandidate(mediaCodec.decode(
                row.getMediaJson(), mediaUrl(row.getSourceUrl()), mediaUrl(row.getCoverSourceUrl())),
                channel.getRecommendedInspirationType(), mediaUrl(row.getCanonicalUrl()), mediaUrl(row.getCoverSourceUrl()));
        var safeMedia = media.stream().map(item -> new InspirationMediaDTO(item.mediaKey(), item.type(),
                mediaUrl(item.sourceUrl()), mediaUrl(item.posterUrl()), mediaUrl(item.pageUrl()),
                item.source(), item.mimeType(), item.title(), item.sizeBytes(), item.durationSeconds(),
                item.width(), item.height(), item.provider(), item.providerMediaId())).toList();
        builder.media(playbackResolver.resolveAll(safeMedia)).mediaJson(mediaCodec.encode(safeMedia));
        try {
            String body = clean(row.getContentBody());
            if (!clean(row.getContentStorageKey()).isBlank()) {
                body = row.getWorkspaceId() == null
                        ? objectStorageService.readTrustedUtf8Text(row.getContentStorageKey(), MAX_PREVIEW_CONTENT_BYTES)
                        : objectStorageService.readUtf8Text(row.getWorkspaceId(), row.getContentStorageKey(), MAX_PREVIEW_CONTENT_BYTES);
            }
            if ("html".equals(row.getContentFormat())) {
                var document = org.jsoup.Jsoup.parse(body);
                document.select("script,style,noscript").remove();
                body = document.wholeText();
            }
            builder.contentText(body).contentPreviewStatus(clean(body).isBlank() ? "missing" : "ready");
        } catch (RuntimeException exception) {
            builder.contentText("").contentPreviewStatus("unavailable");
        }
        return builder.build();
    }

    private String mediaUrl(String value) {
        String url = clean(value);
        try {
            URI uri = URI.create(url);
            return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null
                    && !sourceScopePolicy.requiresWorkspaceScope(url) ? url : "";
        } catch (IllegalArgumentException exception) {
            return "";
        }
    }

    public InspirationAdminSubscriptionSummaryVO getSubscriptionSummary(Long channelId) {
        requireChannelExists(channelId);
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

    /** 分页查询模板已有实例，只读展示归属和版本，不跨实例修改配置。 */
    public PageResponseVO<InspirationAdminChannelVO> listChannelInstances(Long channelId, Integer limit, Integer offset) {
        InspirationAdminChannelVO template = getChannel(channelId);
        if ("executable_channel".equals(template.getEntryType())) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "可执行渠道不是参数模板");
        }
        var records = safeList(adminMapper.listChannelInstances(channelId, normalizeLimit(limit), normalizeOffset(offset)))
                .stream().map(row -> InspirationAdminChannelVO.builder()
                        .channelId(row.getChannelId()).channelKey(row.getChannelKey()).channelName(row.getChannelName())
                        .sourceScope(row.getSourceScope()).workspaceId(row.getWorkspaceId())
                        .platformName(row.getPlatformName()).templateChannelId(row.getTemplateChannelId())
                        .templateVersion(row.getTemplateVersion()).lifecycleStatus(row.getLifecycleStatus())
                        .configStatus(row.getConfigStatus()).complianceStatus(row.getComplianceStatus())
                        .updateTime(row.getUpdateTime()).build()).toList();
        return new PageResponseVO<>(records, safeLong(adminMapper.countChannelInstances(channelId)));
    }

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

    private InspirationAdminPlatformVO toPlatform(InspirationNewsPlatformDTO row) {
        return InspirationAdminPlatformVO.builder()
                .platformId(row.getPlatformId())
                .platformKey(clean(row.getPlatformKey()))
                .platformName(clean(row.getPlatformName()))
                .platformType(clean(row.getPlatformType()))
                .accessRegion(clean(row.getAccessRegion()))
                .nsfw(Boolean.TRUE.equals(row.getNsfw()))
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
                .abnormalHotlistChannelCount(row.getAbnormalHotlistChannelCount())
                .abnormalSubscriptionChannelCount(row.getAbnormalSubscriptionChannelCount())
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
                .favoriteUserIncrement(row.getFavoriteUserIncrement())
                .favoriteWorkspaceCount(row.getFavoriteWorkspaceCount())
                .subscriptionCount(row.getSubscriptionCount())
                .subscriptionUserCount(row.getSubscriptionUserCount())
                .subscriptionUserIncrement(row.getSubscriptionUserIncrement())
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
                .templateChannelId(row.getTemplateChannelId())
                .templateVersion(row.getTemplateVersion())
                .platformId(row.getPlatformId())
                .platformKey(clean(row.getPlatformKey()))
                .platformName(clean(row.getPlatformName()))
                .platformLogoUrl(publicAsset(row.getPlatformLogoStorageKey(), row.getPlatformLogoSourceUrl()))
                .iconUrl(publicAsset(row.getIconStorageKey(), row.getIconSourceUrl()))
                .sourceKind(clean(row.getSourceKind()))
                .collectMode(clean(row.getCollectMode()))
                .adapterCode(clean(row.getAdapterCode()))
                .authMode(clean(row.getAuthMode()))
                .credentialStatus(credentialStatus(row.getCredentialProfileKey(), row.getAuthMode()))
                .sourceUrlSummary(sanitizeUrl(row.getSourceUrl()))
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
                .recoveryStatus(row.getRecoveryStatus())
                .recoveryIncidentId(row.getRecoveryIncidentId())
                .recoveryStartedTime(row.getRecoveryStartedTime())
                .recoveryFailureCount(row.getRecoveryFailureCount())
                .recoveryRepairJobId(row.getRecoveryRepairJobId())
                .recoveryRepairJobStatus(row.getRecoveryRepairJobStatus())
                .heatWeight(row.getHeatWeight())
                .sortWeight(row.getSortWeight())
                .version(row.getVersion())
                .updateTime(row.getUpdateTime())
                .lastCollectRecordId(row.getLastCollectRecordId())
                .lastSnapshotCollectRecordId(row.getLastSnapshotCollectRecordId())
                .lastAttemptTime(row.getLastRunStartedTime())
                .lastSnapshotTime(row.getDataFreshnessTime())
                .lastSuccessTime(row.getLastSuccessTime())
                .lastFailureTime(row.getLastFailureTime())
                .lastRunStatus(clean(row.getLastRunStatus()))
                .lastErrorCode(clean(row.getLastErrorCode()))
                .lastErrorMessage(clean(row.getLastErrorMessage()))
                .nextCollectTime(row.getNextCollectTime())
                .subscriptionCount(safeLong(row.getSubscriptionCount()))
                .subscriptionWorkspaceCount(safeLong(row.getSubscriptionWorkspaceCount()))
                .asOfTime(utcNow())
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
                .hotspotId(row.getHotspotId())
                .globalHeatScore(row.getGlobalHeatScore())
                .heatChange(row.getHeatChange())
                .trendStatus(row.getTrendStatus())
                .channelCoverageCount(row.getChannelCoverageCount())
                .platformCoverageCount(row.getPlatformCoverageCount())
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

    static String sanitizeUrl(String value) {
        String url = value == null ? "" : value.trim();
        if (url.isBlank()) {
            return "";
        }
        try {
            URI uri = URI.create(url);
            if (!Set.of("http", "https").contains(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null) {
                return "[redacted-url]";
            }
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
        node.fields().forEachRemaining(entry ->
                result.put(entry.getKey(), Math.max(0L, entry.getValue().asLong(0L))));
        return result;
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
