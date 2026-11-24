package com.pip.studio.module.inspiration.service.hotspot;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.enums.HotspotCollectRecordStatusEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.entity.TbInspirationItemObservation;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminListDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminQuery;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelGovernanceRow;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformItemDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformItemListDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformListDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformQuery;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformRunDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformRunListDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformSummaryRow;
import com.pip.studio.module.inspiration.model.vo.HotspotChannelStatusVO;
import com.pip.studio.module.inspiration.service.subscription.InspirationChannelStatePolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 热点渠道治理只读查询服务，负责渠道状态、后台渠道列表和平台采集聚合查询。
 */
@Service
public class HotspotChannelGovernanceQueryService {

    /**
     * 渠道运行状态接口默认返回数量。
     */
    private static final int DEFAULT_SOURCE_STATUS_LIMIT = 100;
    /**
     * 渠道运行状态接口单次最大返回数量。
     */
    private static final int MAX_SOURCE_STATUS_LIMIT = 200;
    /**
     * 后台渠道列表默认页大小。
     */
    private static final int DEFAULT_ADMIN_SOURCE_LIMIT = 50;
    /**
     * 后台渠道列表最大页大小。
     */
    private static final int MAX_ADMIN_SOURCE_LIMIT = 200;
    /**
     * 后台平台列表默认页大小。
     */
    private static final int DEFAULT_ADMIN_PLATFORM_LIMIT = 20;
    /**
     * 后台平台列表最大页大小。
     */
    private static final int MAX_ADMIN_PLATFORM_LIMIT = 100;
    /**
     * 后台平台详情默认页大小。
     */
    private static final int DEFAULT_ADMIN_PLATFORM_DETAIL_LIMIT = 30;
    /**
     * 后台平台详情最大页大小。
     */
    private static final int MAX_ADMIN_PLATFORM_DETAIL_LIMIT = 200;
    /**
     * 平台采集统计窗口，单位小时。
     */
    private static final int PLATFORM_RUN_WINDOW_HOURS = 24;
    /**
     * 平台活跃热点统计窗口，单位天。
     */
    private static final int PLATFORM_ACTIVE_ITEM_DAYS = 7;
    /**
     * 平台收藏和订阅用户增量统计窗口，单位天。
     */
    private static final int PLATFORM_USER_INCREMENT_DAYS = 7;
    /**
     * 渠道未配置优先级时使用的后台展示默认值。
     */
    private static final int DEFAULT_SOURCE_MANUAL_WEIGHT = 100;
    /**
     * 后台展示使用的当前热度算法版本。
     */
    private static final String DEFAULT_HEAT_VERSION = HotspotTrendSnapshotCalculator.HEAT_ALGORITHM_VERSION;
    /**
     * 缺少自适应画像时使用的默认刷新间隔秒数。
     */
    private static final int DEFAULT_REFRESH_INTERVAL_SECONDS = 1800;
    /**
     * 数据超过有效刷新间隔两倍时进入陈旧状态。
     */
    private static final int STALENESS_WARNING_MULTIPLIER = 2;
    /**
     * 数据超过建议最大陈旧时间两倍时进入严重陈旧状态。
     */
    private static final int STALENESS_CRITICAL_MULTIPLIER = 2;
    /**
     * 最小建议最大陈旧时间，避免极短刷新间隔导致后台告警抖动。
     */
    private static final long MIN_MAX_STALENESS_SECONDS = 300L;

    private final TbInspirationPlatformMapper platformMapper;
    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationChannelItemMapper channelItemMapper;
    private final TbInspirationCollectRecordMapper collectRecordMapper;
    private final TbInspirationItemObservationMapper observationMapper;
    private Clock clock = Clock.systemUTC();

    @Autowired
    public HotspotChannelGovernanceQueryService(
            TbInspirationPlatformMapper platformMapper,
            TbInspirationChannelMapper channelMapper,
            TbInspirationChannelItemMapper channelItemMapper,
            TbInspirationCollectRecordMapper collectRecordMapper,
            TbInspirationItemObservationMapper observationMapper
    ) {
        this.platformMapper = platformMapper;
        this.channelMapper = channelMapper;
        this.channelItemMapper = channelItemMapper;
        this.collectRecordMapper = collectRecordMapper;
        this.observationMapper = observationMapper;
    }

    /**
     * 注入统一 UTC 时钟，保证后台统计窗口不依赖服务器默认时区。
     *
     * @param clock 系统时钟
     */
    @Autowired(required = false)
    public void setClock(Clock clock) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    /**
     * 查询热点渠道运行状态。
     *
     * @param status      渠道生命周期状态
     * @param region      平台区域
     * @param collectMode 采集模式
     * @param limit       返回数量
     * @param offset      起始偏移
     * @return 渠道状态列表
     */
    public List<HotspotChannelStatusVO> listChannelStatuses(String status, String region, String collectMode, Integer limit, Integer offset) {
        int safeLimit = clamp(limit, DEFAULT_SOURCE_STATUS_LIMIT, MAX_SOURCE_STATUS_LIMIT);
        int safeOffset = Math.max(0, offset == null ? 0 : offset);
        List<HotspotChannelAdminDTO> rows = safeList(channelMapper.listGovernanceChannels(
                null,
                null,
                "",
                clean(status),
                clean(region),
                clean(collectMode),
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                safeLimit,
                safeOffset
        )).stream().map(this::toAdminChannelDTO).toList();
        return rows.stream().map(this::toChannelStatusVO).toList();
    }

    /**
     * 查询后台热点渠道管理列表。
     *
     * @param query 查询条件
     * @return 后台渠道分页列表
     */
    public HotspotChannelAdminListDTO listAdminChannels(HotspotChannelAdminQuery query) {
        HotspotChannelAdminQuery safeQuery = query == null ? HotspotChannelAdminQuery.builder().build() : query;
        int safeLimit = clamp(safeQuery.getLimit(), DEFAULT_ADMIN_SOURCE_LIMIT, MAX_ADMIN_SOURCE_LIMIT);
        int safeOffset = Math.max(0, safeQuery.getOffset() == null ? 0 : safeQuery.getOffset());
        String platformKey = clean(safeQuery.getPlatformKey());
        String status = clean(safeQuery.getStatus());
        String region = clean(safeQuery.getRegion());
        String collectMode = clean(safeQuery.getCollectMode());
        String capability = clean(safeQuery.getCapability());
        String sourceScope = clean(safeQuery.getSourceScope());
        String entryType = clean(safeQuery.getEntryType());
        String inspirationType = clean(safeQuery.getInspirationType());
        String catalogVisibility = clean(safeQuery.getCatalogVisibility());
        String followable = clean(safeQuery.getFollowable());
        String configStatus = clean(safeQuery.getConfigStatus());
        String complianceStatus = clean(safeQuery.getComplianceStatus());
        String manualRequired = clean(safeQuery.getManualRequired());
        String issueStatus = clean(safeQuery.getIssueStatus());
        String keyword = clean(safeQuery.getKeyword());
        List<HotspotChannelAdminDTO> rows = safeList(channelMapper.listGovernanceChannels(
                safeQuery.getChannelId(),
                null,
                platformKey,
                status,
                region,
                collectMode,
                capability,
                sourceScope,
                entryType,
                inspirationType,
                catalogVisibility,
                followable,
                configStatus,
                complianceStatus,
                manualRequired,
                issueStatus,
                keyword,
                safeLimit,
                safeOffset
        )).stream().map(this::toAdminChannelDTO).toList();
        long total = safeQuery.getChannelId() != null && safeOffset == 0
                ? rows.size() : safeLong(channelMapper.countGovernanceChannels(
                safeQuery.getChannelId(),
                null,
                platformKey,
                status,
                region,
                collectMode,
                capability,
                sourceScope,
                entryType,
                inspirationType,
                catalogVisibility,
                followable,
                configStatus,
                complianceStatus,
                manualRequired,
                issueStatus,
                keyword
        ));
        return HotspotChannelAdminListDTO.builder()
                .items(rows)
                .total(total)
                .limit(safeLimit)
                .offset(safeOffset)
                .build();
    }

    /**
     * 查询资讯选题后台平台聚合列表，只读取目标热点事实和采集记录。
     *
     * @param query 查询条件
     * @return 平台聚合分页列表
     */
    public InspirationNewsPlatformListDTO listAdminPlatforms(InspirationNewsPlatformQuery query) {
        InspirationNewsPlatformQuery safeQuery = query == null ? InspirationNewsPlatformQuery.builder().build() : query;
        int safeLimit = clamp(safeQuery.getLimit(), DEFAULT_ADMIN_PLATFORM_LIMIT, MAX_ADMIN_PLATFORM_LIMIT);
        int safeOffset = Math.max(0, safeQuery.getOffset() == null ? 0 : safeQuery.getOffset());
        LocalDateTime now = safeQuery.getNow() == null ? currentTime() : safeQuery.getNow();
        LocalDateTime runSince = now.minusHours(PLATFORM_RUN_WINDOW_HOURS);
        LocalDateTime itemSince = now.minusDays(PLATFORM_ACTIVE_ITEM_DAYS);
        LocalDateTime followSince = now.minusDays(PLATFORM_USER_INCREMENT_DAYS);
        String platformKey = clean(safeQuery.getPlatformKey());
        String accessRegion = clean(safeQuery.getAccessRegion());
        Boolean nsfw = safeQuery.getNsfw();
        String platformType = clean(safeQuery.getPlatformType());
        String catalogVisibility = clean(safeQuery.getCatalogVisibility());
        String healthStatus = clean(safeQuery.getHealthStatus());
        String keyword = clean(safeQuery.getKeyword());
        List<InspirationNewsPlatformDTO> platforms = safeList(platformMapper.listAdminPlatformSummaries(
                platformKey,
                accessRegion,
                nsfw,
                platformType,
                catalogVisibility,
                healthStatus,
                keyword,
                now,
                runSince,
                itemSince,
                followSince,
                safeLimit,
                safeOffset
        )).stream().map(this::toInspirationNewsPlatformDTO).toList();
        long total = safeLong(platformMapper.countAdminPlatformSummaries(
                platformKey,
                accessRegion,
                nsfw,
                platformType,
                catalogVisibility,
                healthStatus,
                keyword,
                now,
                runSince,
                itemSince,
                followSince
        ));
        return InspirationNewsPlatformListDTO.builder()
                .items(platforms)
                .total(total)
                .limit(safeLimit)
                .offset(safeOffset)
                .build();
    }

    /**
     * 查询资讯选题后台某平台的渠道热点事实。
     *
     * @param platformKey 平台 key
     * @param limit       返回数量
     * @param offset      起始偏移
     * @return 平台热点事实分页列表
     */
    public InspirationNewsPlatformItemListDTO listAdminPlatformItems(String platformKey, Integer limit, Integer offset) {
        String key = clean(platformKey);
        int safeLimit = clamp(limit, DEFAULT_ADMIN_PLATFORM_DETAIL_LIMIT, MAX_ADMIN_PLATFORM_DETAIL_LIMIT);
        int safeOffset = Math.max(0, offset == null ? 0 : offset);
        if (key.isBlank() || channelItemMapper == null) {
            return emptyPlatformItems(safeLimit, safeOffset);
        }
        List<TbInspirationChannel> platformChannels = channelsByPlatformKey(key);
        List<Long> channelIds = channelIds(platformChannels);
        if (channelIds.isEmpty()) {
            return emptyPlatformItems(safeLimit, safeOffset);
        }
        Map<Long, TbInspirationChannel> channelsById = channelsById(platformChannels);
        LambdaQueryWrapper<TbInspirationChannelItem> totalQuery = new LambdaQueryWrapper<TbInspirationChannelItem>()
                .in(TbInspirationChannelItem::getChannelId, channelIds);
        long total = safeLong(channelItemMapper.selectCount(totalQuery));
        List<TbInspirationChannelItem> rows = safeList(channelItemMapper.selectList(new LambdaQueryWrapper<TbInspirationChannelItem>()
                .in(TbInspirationChannelItem::getChannelId, channelIds)
                .orderByAsc(TbInspirationChannelItem::getCurrentRankNo)
                .orderByDesc(TbInspirationChannelItem::getLastSeenTime)
                .last("limit " + safeLimit + " offset " + safeOffset)));
        Map<Long, Long> itemIds = hotspotItemIdsByChannelItemId(rows);
        return InspirationNewsPlatformItemListDTO.builder()
                .items(rows.stream()
                        .map(row -> toInspirationNewsPlatformItemDTO(
                                row,
                                itemIds.get(row.getId()),
                                channelsById.get(row.getChannelId()),
                                key
                        ))
                        .toList())
                .total(total)
                .limit(safeLimit)
                .offset(safeOffset)
                .build();
    }

    /**
     * 查询资讯选题后台某平台的渠道采集记录。
     *
     * @param platformKey 平台 key
     * @param limit       返回数量
     * @param offset      起始偏移
     * @return 平台采集记录分页列表
     */
    public InspirationNewsPlatformRunListDTO listAdminPlatformRuns(String platformKey, Integer limit, Integer offset) {
        String key = clean(platformKey);
        int safeLimit = clamp(limit, DEFAULT_ADMIN_PLATFORM_DETAIL_LIMIT, MAX_ADMIN_PLATFORM_DETAIL_LIMIT);
        int safeOffset = Math.max(0, offset == null ? 0 : offset);
        if (key.isBlank() || collectRecordMapper == null) {
            return emptyPlatformRuns(safeLimit, safeOffset);
        }
        List<TbInspirationChannel> platformChannels = channelsByPlatformKey(key);
        List<Long> channelIds = channelIds(platformChannels);
        if (channelIds.isEmpty()) {
            return emptyPlatformRuns(safeLimit, safeOffset);
        }
        Map<Long, TbInspirationChannel> channelsById = channelsById(platformChannels);
        LambdaQueryWrapper<TbInspirationCollectRecord> totalQuery = new LambdaQueryWrapper<TbInspirationCollectRecord>()
                .in(TbInspirationCollectRecord::getChannelId, channelIds);
        long total = safeLong(collectRecordMapper.selectCount(totalQuery));
        List<InspirationNewsPlatformRunDTO> items = safeList(collectRecordMapper.selectList(new LambdaQueryWrapper<TbInspirationCollectRecord>()
                        .in(TbInspirationCollectRecord::getChannelId, channelIds)
                        .orderByDesc(TbInspirationCollectRecord::getStartedTime)
                        .orderByDesc(TbInspirationCollectRecord::getId)
                        .last("limit " + safeLimit + " offset " + safeOffset)))
                .stream()
                .map(record -> toInspirationNewsPlatformRunDTO(record, channelsById.get(record.getChannelId())))
                .toList();
        return InspirationNewsPlatformRunListDTO.builder()
                .items(items)
                .total(total)
                .limit(safeLimit)
                .offset(safeOffset)
                .build();
    }

    private HotspotChannelAdminDTO toAdminChannelDTO(HotspotChannelGovernanceRow row) {
        String collectMode = clean(row.getCollectMode());
        String authMode = clean(row.getAuthMode());
        String lifecycleStatus = firstNotBlank(row.getLifecycleStatus(), "candidate");
        String complianceStatus = firstNotBlank(row.getComplianceStatus(), "review");
        InspirationChannelStatePolicy.State channelState = channelState(row);
        boolean collectable = channelState.collectable();
        boolean recoveryAvailable = isRecoveryAvailable(row);
        String healthStatus = healthStatus(row);
        String qualityLevel = qualityLevel(row, collectable);
        JsonNode runtime = JsonPayloads.parseJson(row.getMetaJson()).path("collectionRuntime");
        int configuredIntervalSeconds = positiveInt(
                row.getRefreshIntervalSeconds(),
                DEFAULT_REFRESH_INTERVAL_SECONDS
        );
        int effectiveIntervalSeconds = positiveInt(
                runtime.path("effectiveIntervalSeconds").asInt(0),
                configuredIntervalSeconds
        );
        long maxStalenessSeconds = Math.max(
                MIN_MAX_STALENESS_SECONDS,
                (long) effectiveIntervalSeconds * STALENESS_WARNING_MULTIPLIER
        );
        LocalDateTime freshnessTime = row.getLastSuccessTime();
        long stalenessSeconds = elapsedSeconds(freshnessTime, currentTime());
        JsonNode failureEvidence = JsonPayloads.parseJson(row.getLastDiagnosticJson()).path("failureEvidence");
        JsonNode parserPolicy = parserPolicy(row.getConfigJson());
        JsonNode parserDiagnostic = parserDiagnostic(row.getLastDiagnosticJson());
        JsonNode parserShadow = parserDiagnostic.path("shadow");
        JsonNode parserDifference = parserShadow.path("difference");
        LocalDateTime failureEvidenceExpiresTime = instantTime(failureEvidence.path("expiresAt").asText(""));
        boolean failureEvidenceAvailable = !clean(failureEvidence.path("storageKey").asText("")).isBlank()
                && failureEvidenceExpiresTime != null
                && failureEvidenceExpiresTime.isAfter(currentTime());
        return HotspotChannelAdminDTO.builder()
                .channelId(row.getChannelId())
                .sourceScope(firstNotBlank(row.getSourceScope(), "system"))
                .workspaceId(row.getWorkspaceId())
                .sourceUrl(row.getSourceUrl())
                .templateChannelId(row.getTemplateChannelId())
                .templateVersion(row.getTemplateVersion())
                .subscriptionCount(row.getSubscriptionCount())
                .subscriptionWorkspaceCount(row.getSubscriptionWorkspaceCount())
                .platformId(row.getPlatformId())
                .channelKey(row.getChannelKey())
                .channelName(row.getChannelName())
                .channelDescription(clean(row.getChannelDescription()))
                .iconSourceUrl(clean(row.getIconSourceUrl()))
                .iconStorageKey(clean(row.getIconStorageKey()))
                .sourceKind(clean(row.getSourceKind()))
                .entryType(clean(row.getEntryType()))
                .hotlistEnabled(Boolean.TRUE.equals(row.getHotlistEnabled()))
                .subscriptionEnabled(Boolean.TRUE.equals(row.getSubscriptionEnabled()))
                .hotlistCatalogVisible(Boolean.TRUE.equals(row.getHotlistCatalogVisible()))
                .subscriptionCatalogVisible(Boolean.TRUE.equals(row.getSubscriptionCatalogVisible()))
                .followable(Boolean.TRUE.equals(row.getFollowable()))
                .hotlistDiscoverable(channelState.hotlistDiscoverable())
                .hotlistDiscoverBlockReasonCode(channelState.hotlistDiscoverBlockReasonCode())
                .subscriptionDiscoverable(channelState.subscriptionDiscoverable())
                .subscriptionDiscoverBlockReasonCode(channelState.subscriptionDiscoverBlockReasonCode())
                .followBlockReasonCode(channelState.followBlockReasonCode())
                .existingUserReadable(channelState.existingUserReadable())
                .readBlockReasonCode(channelState.readBlockReasonCode())
                .channelProjectRefs(List.of())
                .channelProjectRefsJson("[]")
                .collectMode(collectMode)
                .collectPolicy(clean(row.getCollectPolicy()))
                .adapterCode(clean(row.getAdapterCode()))
                .authMode(authMode)
                .credentialProfileKey(firstNotBlank(row.getCredentialProfileKey(), "none"))
                .priority(row.getPriority())
                .platformKey(clean(row.getPlatformKey()))
                .platformName(firstNotBlank(row.getPlatformName(), row.getPlatformKey()))
                .platformLogoSourceUrl(clean(row.getPlatformLogoSourceUrl()))
                .platformLogoStorageKey(clean(row.getPlatformLogoStorageKey()))
                .region(clean(row.getRegion()))
                .language(clean(row.getLanguage()))
                .regionOverride(clean(row.getRegionOverride()))
                .languageOverride(clean(row.getLanguageOverride()))
                .timezoneOverride(clean(row.getTimezoneOverride()))
                .contentType(clean(row.getContentType()))
                .primaryHotlist(Boolean.TRUE.equals(row.getPrimaryHotlist()))
                .defaultIndustry("")
                .profileVersion(row.getConfigSchemaVersion())
                .profileJson(JsonPayloads.blankDefault(row.getConfigJson(), "{}"))
                .boardKey(clean(row.getChannelKey()))
                .collectionMode(collectMode)
                .timeWindow("")
                .mediaType("")
                .sourceTopN(null)
                .sourceTimezone("")
                .catalogStatus(lifecycleStatus)
                .configStatus(firstNotBlank(row.getConfigStatus(), "incomplete"))
                .complianceStatus(complianceStatus)
                .runtimeStatus(firstNotBlank(row.getLastStage(), row.getLastStatus(), lifecycleStatus))
                .collectionAllowed(collectable)
                .robotsPolicy(complianceStatus)
                .termsRisk(complianceStatus)
                .commercialUseAllowed(!"blocked".equals(complianceStatus))
                .legalBlocked("blocked".equals(complianceStatus))
                .allowedCollectionModesJson("[\"rss\",\"json\",\"html\",\"adapter\"]")
                .runtimeBudgetJson("{}")
                .refreshIntervalSeconds(row.getRefreshIntervalSeconds())
                .adaptiveRefreshAlgorithmVersion(clean(runtime.path("algorithmVersion").asText("")))
                .refreshReasonCode(clean(runtime.path("reasonCode").asText("")))
                .effectiveRefreshIntervalSeconds(effectiveIntervalSeconds)
                .previousRefreshIntervalSeconds(positiveInt(
                        runtime.path("previousIntervalSeconds").asInt(0),
                        configuredIntervalSeconds
                ))
                .changeIntervalEwmaSeconds(Math.max(0L, runtime.path("changeIntervalEwmaSeconds").asLong(0L)))
                .unchangedStreak(Math.max(0, runtime.path("unchangedStreak").asInt(0)))
                .sourceHintSeconds(Math.max(0, runtime.path("sourceHintSeconds").asInt(0)))
                .refreshDecisionTime(instantTime(runtime.path("decisionTime").asText("")))
                .nextCollectTime(row.getNextCollectTime())
                .dataStalenessSeconds(stalenessSeconds)
                .maxStalenessSeconds(maxStalenessSeconds)
                .dataStalenessStatus(stalenessStatus(
                        freshnessTime,
                        stalenessSeconds,
                        maxStalenessSeconds
                ))
                .dataFreshnessTime(freshnessTime)
                .activationStatus(activationStatus(row, runtime))
                .manualRequired(Boolean.TRUE.equals(row.getManualRequired()))
                .manualRequiredReason(clean(row.getManualRequiredReason()))
                .manualRequiredTime(row.getManualRequiredTime())
                .recoveryStatus(row.getRecoveryStatus())
                .recoveryIncidentId(row.getRecoveryIncidentId())
                .recoveryStartedTime(row.getRecoveryStartedTime())
                .recoveryFailureCount(row.getRecoveryFailureCount())
                .recoveryRepairJobId(row.getRecoveryRepairJobId())
                .recoveryRepairJobStatus(row.getRecoveryRepairJobStatus())
                .lastCollectRecordId(row.getLastCollectRecordId())
                .lastSnapshotCollectRecordId(row.getLastSnapshotCollectRecordId())
                .heatWeight(row.getHeatWeight())
                .sortWeight(numberOrZero(row.getSortWeight()))
                .version(row.getVersion())
                .updateTime(row.getUpdateTime())
                .failureEvidenceAvailable(failureEvidenceAvailable)
                .failureEvidenceContentType(failureEvidenceAvailable
                        ? clean(failureEvidence.path("contentType").asText(""))
                        : "")
                .failureEvidenceSizeBytes(failureEvidenceAvailable
                        ? Math.max(0L, failureEvidence.path("sizeBytes").asLong(0L))
                        : 0L)
                .failureEvidenceExpiresTime(failureEvidenceAvailable ? failureEvidenceExpiresTime : null)
                .recoveryAvailable(recoveryAvailable)
                .manualWeight(row.getPriority() == null ? DEFAULT_SOURCE_MANUAL_WEIGHT : row.getPriority())
                .authRequired(!authMode.isBlank() && !"none".equals(authMode))
                .antiBotLevel(authMode)
                .status(lifecycleStatus)
                .licenseRisk(complianceStatus)
                .healthStatus(healthStatus)
                .homeUrl(row.getHomeUrl())
                .rawConfigJson(JsonPayloads.blankDefault(row.getConfigJson(), "{}"))
                .parserPrimaryEngine(firstNotBlank(
                        clean(parserPolicy.path("primary").asText("")),
                        "rome"
                ))
                .parserFallbackEngine(parserFallbackEngine(parserPolicy))
                .parserShadowEngine(firstNotBlank(
                        clean(parserPolicy.path("shadow").asText("")),
                        "none"
                ))
                .parserSelectedEngine(clean(parserDiagnostic.path("selectedEngine").asText("")))
                .parserSelectedEngineVersion(clean(parserDiagnostic.path("selectedEngineVersion").asText("")))
                .parserFallbackAttempted(nullableBoolean(parserDiagnostic, "fallbackAttempted"))
                .parserFallbackSucceeded(nullableBoolean(parserDiagnostic, "fallbackSucceeded"))
                .parserShadowAttempted(nullableBoolean(parserShadow, "attempted"))
                .parserShadowSucceeded(nullableBoolean(parserShadow, "succeeded"))
                .parserShadowDifferenceCount(nullableInteger(parserDifference, "differenceCount"))
                .parserShadowSevereDifferenceCount(nullableInteger(parserDifference, "severeDifferenceCount"))
                .parserCandidateReady(nullableBoolean(parserShadow, "candidateReady"))
                .parserRollbackRecommended(nullableBoolean(parserShadow, "rollbackRecommended"))
                .parserDiagnosticJson(parserDiagnostic.isObject()
                        ? JsonPayloads.toJsonString(parserDiagnostic)
                        : "{}")
                .collectable(collectable)
                .collectBlockReasonCode(channelState.collectBlockReasonCode())
                .collectBlockReason(collectBlockReason(row))
                .consecutiveSuccessCount(isSuccessStatus(row.getLastStatus()) ? 1 : 0)
                .consecutiveFailureCount(isFailedStatus(row.getLastStatus()) ? 1 : 0)
                .lastSuccessTime(row.getLastSuccessTime())
                .lastFailureTime(row.getLastFailureTime())
                .lastErrorCode(JsonPayloads.valueOrEmpty(row.getLastErrorCode()))
                .lastErrorMessage(JsonPayloads.valueOrEmpty(row.getLastErrorMessage()))
                .avgLatencyMillis(latencyMillis(row.getLastStartedTime(), row.getLastFinishedTime()))
                .lastRunTriggerType(JsonPayloads.valueOrEmpty(row.getLastTriggerType()))
                .lastRunStatus(JsonPayloads.valueOrEmpty(row.getLastStatus()))
                .lastRunStartedTime(row.getLastStartedTime())
                .lastRunFinishedTime(row.getLastFinishedTime())
                .lastFetchedCount(numberOrZero(row.getLastFetchedCount()))
                .lastInsertedCount(numberOrZero(row.getLastInsertedCount()))
                .lastUpdatedCount(numberOrZero(row.getLastUpdatedCount()))
                .lastFailedCount(numberOrZero(row.getLastFailedCount()))
                .lastRunErrorCode(JsonPayloads.valueOrEmpty(row.getLastErrorCode()))
                .lastRunErrorMessage(JsonPayloads.valueOrEmpty(row.getLastErrorMessage()))
                .lastRunLatencyMillis(latencyMillis(row.getLastStartedTime(), row.getLastFinishedTime()))
                .qualityScore(row.getLastQualityScore() == null
                        ? null
                        : row.getLastQualityScore().setScale(0, java.math.RoundingMode.HALF_UP).intValue())
                .qualityLevel(qualityLevel)
                .qualityReason(firstNotBlank(
                        row.getLastQualityReason(),
                        collectable ? "渠道配置可采集" : collectBlockReason(row)
                ))
                .build();
    }

    private JsonNode parserPolicy(String configJson) {
        JsonNode config = JsonPayloads.parseJson(configJson);
        JsonNode policy = config == null ? null : config.path("feedParserPolicy");
        return policy != null && policy.isObject() ? policy : JsonPayloads.objectNode();
    }

    private String parserFallbackEngine(JsonNode policy) {
        String primary = firstNotBlank(clean(policy.path("primary").asText("")), "rome");
        String fallback = clean(policy.path("fallback").asText(""));
        if (fallback.isBlank()) {
            fallback = "feedparser".equals(primary) ? "rome" : "feedparser";
        }
        return primary.equals(fallback) ? "none" : fallback;
    }

    private JsonNode parserDiagnostic(String diagnosticJson) {
        JsonNode root = JsonPayloads.parseJson(diagnosticJson);
        if (root == null || !root.isObject()) {
            return JsonPayloads.objectNode();
        }
        JsonNode adapterDiagnostic = root.path("adapterDiagnostic");
        JsonNode parser = adapterDiagnostic.path("feedParser");
        if (parser.isObject()) {
            return parser;
        }
        parser = root.path("feedParser");
        return parser.isObject() ? parser : JsonPayloads.objectNode();
    }

    private Boolean nullableBoolean(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() || !value.isBoolean() ? null : value.asBoolean();
    }

    private Integer nullableInteger(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() || !value.isNumber() ? null : value.asInt();
    }

    private HotspotChannelStatusVO toChannelStatusVO(HotspotChannelAdminDTO row) {
        return HotspotChannelStatusVO.builder()
                .channelId(row.getChannelId())
                .channelKey(row.getChannelKey())
                .channelName(row.getChannelName())
                .channelProjectRefs(row.getChannelProjectRefs())
                .collectMode(row.getCollectMode())
                .platformKey(row.getPlatformKey())
                .platformName(row.getPlatformName())
                .region(row.getRegion())
                .language(row.getLanguage())
                .contentType(row.getContentType())
                .defaultIndustry(row.getDefaultIndustry())
                .refreshIntervalSeconds(row.getRefreshIntervalSeconds())
                .authRequired(row.getAuthRequired())
                .antiBotLevel(row.getAntiBotLevel())
                .status(row.getStatus())
                .licenseRisk(row.getLicenseRisk())
                .healthStatus(row.getHealthStatus())
                .collectable(row.getCollectable())
                .collectBlockReasonCode(row.getCollectBlockReasonCode())
                .collectBlockReason(row.getCollectBlockReason())
                .hotlistDiscoverable(row.getHotlistDiscoverable())
                .hotlistDiscoverBlockReasonCode(row.getHotlistDiscoverBlockReasonCode())
                .subscriptionDiscoverable(row.getSubscriptionDiscoverable())
                .subscriptionDiscoverBlockReasonCode(row.getSubscriptionDiscoverBlockReasonCode())
                .followable(row.getFollowable())
                .followBlockReasonCode(row.getFollowBlockReasonCode())
                .existingUserReadable(row.getExistingUserReadable())
                .readBlockReasonCode(row.getReadBlockReasonCode())
                .consecutiveSuccessCount(row.getConsecutiveSuccessCount())
                .consecutiveFailureCount(row.getConsecutiveFailureCount())
                .lastSuccessTime(row.getLastSuccessTime())
                .lastFailureTime(row.getLastFailureTime())
                .lastErrorCode(row.getLastErrorCode())
                .lastErrorMessage(row.getLastErrorMessage())
                .avgLatencyMillis(row.getAvgLatencyMillis())
                .lastRunTriggerType(row.getLastRunTriggerType())
                .lastRunStatus(row.getLastRunStatus())
                .lastRunStartedTime(row.getLastRunStartedTime())
                .lastRunFinishedTime(row.getLastRunFinishedTime())
                .lastFetchedCount(row.getLastFetchedCount())
                .lastInsertedCount(row.getLastInsertedCount())
                .lastUpdatedCount(row.getLastUpdatedCount())
                .lastFailedCount(row.getLastFailedCount())
                .lastRunErrorCode(row.getLastRunErrorCode())
                .lastRunErrorMessage(row.getLastRunErrorMessage())
                .lastRunLatencyMillis(row.getLastRunLatencyMillis())
                .qualityScore(row.getQualityScore())
                .qualityLevel(row.getQualityLevel())
                .qualityReason(row.getQualityReason())
                .build();
    }

    private InspirationNewsPlatformDTO toInspirationNewsPlatformDTO(InspirationNewsPlatformSummaryRow row) {
        return InspirationNewsPlatformDTO.builder()
                .platformId(row.getPlatformId())
                .platformKey(clean(row.getPlatformKey()))
                .platformName(firstNotBlank(row.getPlatformName(), row.getPlatformKey()))
                .platformType(firstNotBlank(row.getPlatformType(), "other"))
                .accessRegion(firstNotBlank(row.getAccessRegion(), "domestic"))
                .nsfw(Boolean.TRUE.equals(row.getNsfw()))
                .homeUrl(clean(row.getHomeUrl()))
                .logoSourceUrl(clean(row.getLogoSourceUrl()))
                .logoStorageKey(clean(row.getLogoStorageKey()))
                .logoStatus(firstNotBlank(row.getLogoStatus(), "missing_logo"))
                .logoSourceKind(clean(row.getLogoSourceKind()))
                .logoQualityTier(clean(row.getLogoQualityTier()))
                .logoWidth(row.getLogoWidth())
                .logoHeight(row.getLogoHeight())
                .logoHotspotReady(row.getLogoHotspotReady())
                .aliases(JsonPayloads.parseTextArray(JsonPayloads.blankDefault(row.getAliasJson(), "[]")))
                .catalogVisible(Boolean.TRUE.equals(row.getCatalogVisible()))
                .heatWeight(row.getHeatWeight())
                .sortWeight(numberOrZero(row.getSortWeight()))
                .version(row.getVersion())
                .updateTime(row.getUpdateTime())
                .defaultIndustry("-")
                .channelKeys(JsonPayloads.parseTextArray(JsonPayloads.blankDefault(row.getChannelKeysJson(), "[]")))
                .collectModes(JsonPayloads.parseTextArray(JsonPayloads.blankDefault(row.getCollectModesJson(), "[]")))
                .channelTypes(JsonPayloads.parseTextArray(JsonPayloads.blankDefault(row.getChannelTypesJson(), "[]")))
                .defaultIndustries(List.of())
                .channelCount(numberOrZero(row.getChannelCount()))
                .executableChannelCount(numberOrZero(row.getExecutableChannelCount()))
                .templateChannelCount(numberOrZero(row.getTemplateChannelCount()))
                .configuredHotlistChannelCount(numberOrZero(row.getConfiguredHotlistChannelCount()))
                .availableHotlistChannelCount(numberOrZero(row.getAvailableHotlistChannelCount()))
                .configuredSubscriptionChannelCount(numberOrZero(row.getConfiguredSubscriptionChannelCount()))
                .availableSubscriptionChannelCount(numberOrZero(row.getAvailableSubscriptionChannelCount()))
                .abnormalHotlistChannelCount(numberOrZero(row.getAbnormalHotlistChannelCount()))
                .abnormalSubscriptionChannelCount(numberOrZero(row.getAbnormalSubscriptionChannelCount()))
                .abnormalChannelCount(numberOrZero(row.getAbnormalChannelCount()))
                .activeChannelCount(numberOrZero(row.getActiveChannelCount()))
                .pausedChannelCount(numberOrZero(row.getPausedChannelCount()))
                .restrictedChannelCount(numberOrZero(row.getRestrictedChannelCount()))
                .authRequiredChannelCount(numberOrZero(row.getAuthRequiredChannelCount()))
                .disabledChannelCount(numberOrZero(row.getDisabledChannelCount()))
                .collectableChannelCount(numberOrZero(row.getCollectableChannelCount()))
                .healthStatus(firstNotBlank(row.getHealthStatus(), "unknown"))
                .qualityScore(row.getQualityScore())
                .qualityLevel(firstNotBlank(row.getQualityLevel(), "pending"))
                .qualityReason(limitJoined(row.getQualityReason(), 3))
                .collectionStatus(firstNotBlank(row.getCollectionStatus(), "no_data"))
                .lastRunTriggerType(JsonPayloads.valueOrEmpty(row.getLastRunTriggerType()))
                .lastRunStatus(JsonPayloads.valueOrEmpty(row.getLastRunStatus()))
                .lastRunStartedTime(row.getLastRunStartedTime())
                .lastRunFinishedTime(row.getLastRunFinishedTime())
                .lastSuccessTime(row.getLastSuccessTime())
                .nextCollectTime(row.getNextCollectTime())
                .fetchedCount24h(numberOrZero(row.getFetchedCount24h()))
                .insertedCount24h(numberOrZero(row.getInsertedCount24h()))
                .updatedCount24h(numberOrZero(row.getUpdatedCount24h()))
                .failedCount24h(numberOrZero(row.getFailedCount24h()))
                .activeHotspotCount(numberOrZero(row.getActiveHotspotCount()))
                .coverCoverageRate(numberOrZero(row.getCoverCoverageRate()))
                .publishedAtCoverageRate(numberOrZero(row.getPublishedAtCoverageRate()))
                .heatEvidenceCoverageRate(numberOrZero(row.getHeatEvidenceCoverageRate()))
                .hasRankEvidence(Boolean.TRUE.equals(row.getHasRankEvidence()))
                .hasMetricEvidence(Boolean.TRUE.equals(row.getHasMetricEvidence()))
                .heatVersion(DEFAULT_HEAT_VERSION)
                .openRiskCount(numberOrZero(row.getOpenRiskCount()))
                .highestRiskLevel(firstNotBlank(row.getHighestRiskLevel(), "none"))
                .latestErrorCode(JsonPayloads.valueOrEmpty(row.getLatestErrorCode()))
                .latestErrorMessage(JsonPayloads.valueOrEmpty(row.getLatestErrorMessage()))
                .favoriteUserCount(safeLong(row.getFavoriteUserCount()))
                .favoriteUserIncrement(safeLong(row.getFavoriteUserIncrement()))
                .favoriteWorkspaceCount(safeLong(row.getFavoriteWorkspaceCount()))
                .subscriptionCount(safeLong(row.getSubscriptionCount()))
                .subscriptionUserCount(safeLong(row.getSubscriptionUserCount()))
                .subscriptionUserIncrement(safeLong(row.getSubscriptionUserIncrement()))
                .subscriptionWorkspaceCount(safeLong(row.getSubscriptionWorkspaceCount()))
                .build();
    }

    private InspirationNewsPlatformItemDTO toInspirationNewsPlatformItemDTO(
            TbInspirationChannelItem item,
            Long hotspotItemId,
            TbInspirationChannel channel,
            String platformKey
    ) {
        String channelKey = channel == null ? "" : clean(channel.getChannelKey());
        return InspirationNewsPlatformItemDTO.builder()
                .channelItemId(item.getId())
                .itemId(hotspotItemId)
                .platformKey(JsonPayloads.valueOrEmpty(platformKey))
                .channelKey(channelKey)
                .title(JsonPayloads.valueOrEmpty(item.getTitle()))
                .author(JsonPayloads.valueOrEmpty(item.getAuthor()))
                .sourceUrl(firstNotBlank(item.getCanonicalUrl(), item.getSourceUrl()))
                .coverUrl(coverUrl(item))
                .latestRank(item.getCurrentRankNo())
                .latestRawHotText(JsonPayloads.valueOrEmpty(item.getCurrentRawHeatText()))
                .latestRawHotValue(item.getCurrentRawHeatValue())
                .heatScore(item.getHeatScore())
                .metricType("")
                .metricUnit("")
                .heatVersion("")
                .heatReason("channel_item")
                .publishedAt(item.getPublishedTime() == null ? "" : item.getPublishedTime().toString())
                .publishedTime(item.getPublishedTime())
                .firstSeenTime(item.getFirstSeenTime())
                .lastSeenTime(item.getLastSeenTime())
                .build();
    }

    private InspirationNewsPlatformRunDTO toInspirationNewsPlatformRunDTO(
            TbInspirationCollectRecord record,
            TbInspirationChannel channel
    ) {
        String channelKey = channel == null ? "" : clean(channel.getChannelKey());
        return InspirationNewsPlatformRunDTO.builder()
                .runId(record.getId())
                .channelId(record.getChannelId())
                .channelKey(channelKey)
                .triggerType(JsonPayloads.valueOrEmpty(record.getTriggerType()))
                .batchId(record.getJobId() == null ? String.valueOf(record.getId()) : String.valueOf(record.getJobId()))
                .status(JsonPayloads.valueOrEmpty(record.getStatus()))
                .startedTime(record.getStartedTime())
                .finishedTime(record.getFinishedTime())
                .fetchedCount(numberOrZero(record.getFetchedCount()))
                .insertedCount(numberOrZero(record.getInsertedCount()))
                .updatedCount(numberOrZero(record.getUpdatedCount()))
                .failedCount(numberOrZero(record.getFailedCount()))
                .errorCode(JsonPayloads.valueOrEmpty(record.getErrorCode()))
                .errorMessage(JsonPayloads.valueOrEmpty(record.getErrorMessage()))
                .latencyMillis(latencyMillis(record))
                .operatorUserId(null)
                .build();
    }

    private List<TbInspirationChannel> channelsByPlatformKey(String platformKey) {
        if (platformMapper == null || channelMapper == null || clean(platformKey).isBlank()) {
            return List.of();
        }
        TbInspirationPlatform platform = platformMapper.selectOne(new LambdaQueryWrapper<TbInspirationPlatform>()
                .eq(TbInspirationPlatform::getPlatformKey, clean(platformKey))
                .last("limit 1"));
        if (platform == null || platform.getId() == null) {
            return List.of();
        }
        return safeList(channelMapper.selectList(new LambdaQueryWrapper<TbInspirationChannel>()
                .eq(TbInspirationChannel::getPlatformId, platform.getId())
                .orderByAsc(TbInspirationChannel::getSortWeight)
                .orderByAsc(TbInspirationChannel::getChannelKey)));
    }

    private List<Long> channelIds(List<TbInspirationChannel> channels) {
        return safeList(channels).stream()
                .map(TbInspirationChannel::getId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
    }

    private Map<Long, TbInspirationChannel> channelsById(List<TbInspirationChannel> channels) {
        Map<Long, TbInspirationChannel> result = new HashMap<>();
        safeList(channels).forEach(channel -> result.put(channel.getId(), channel));
        return result;
    }

    private Map<Long, Long> hotspotItemIdsByChannelItemId(List<TbInspirationChannelItem> rows) {
        if (observationMapper == null || rows == null || rows.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = rows.stream().map(TbInspirationChannelItem::getId).filter(Objects::nonNull).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> result = new LinkedHashMap<>();
        safeList(observationMapper.selectList(new LambdaQueryWrapper<TbInspirationItemObservation>()
                        .in(TbInspirationItemObservation::getChannelItemId, ids)
                        .orderByDesc(TbInspirationItemObservation::getCapturedTime)
                        .orderByDesc(TbInspirationItemObservation::getId)))
                .forEach(row -> result.putIfAbsent(row.getChannelItemId(), row.getHotspotItemId()));
        return result;
    }

    private boolean isCollectable(HotspotChannelGovernanceRow row) {
        return channelState(row).collectable();
    }

    private boolean isRecoveryAvailable(HotspotChannelGovernanceRow row) {
        if (!isExecutableBase(row) || !Boolean.TRUE.equals(row.getManualRequired())
                || List.of("pending_it", "repairing").contains(clean(row.getRecoveryStatus()))) {
            return false;
        }
        String lifecycleStatus = clean(row.getLifecycleStatus());
        return "active".equals(lifecycleStatus)
                || Boolean.TRUE.equals(row.getManualRequired())
                && "restricted".equals(lifecycleStatus);
    }

    private boolean isExecutableBase(HotspotChannelGovernanceRow row) {
        if (row == null
                || !"executable_channel".equals(clean(row.getEntryType()))
                || !"ready".equals(clean(row.getConfigStatus()))
                || !"allowed".equals(clean(row.getComplianceStatus()))) {
            return false;
        }
        return List.of("rss", "json", "html", "adapter").contains(clean(row.getCollectMode()));
    }

    private String collectBlockReason(HotspotChannelGovernanceRow row) {
        String reason = channelState(row).collectBlockReasonCode();
        return "none".equals(reason) ? "" : reason;
    }

    private InspirationChannelStatePolicy.State channelState(HotspotChannelGovernanceRow row) {
        if (row == null) {
            return InspirationChannelStatePolicy.evaluate(null);
        }
        return InspirationChannelStatePolicy.evaluate(
                row.getEntryType(),
                row.getCollectMode(),
                row.getHotlistEnabled(),
                row.getSubscriptionEnabled(),
                row.getHotlistCatalogVisible(),
                row.getSubscriptionCatalogVisible(),
                row.getFollowable(),
                row.getLifecycleStatus(),
                row.getConfigStatus(),
                row.getComplianceStatus(),
                row.getManualRequired(),
                row.getManualRequiredReason()
        );
    }

    private String activationStatus(HotspotChannelGovernanceRow row, JsonNode runtime) {
        if (row == null
                || !Boolean.TRUE.equals(row.getSubscriptionEnabled())
                || !"on_follow".equals(clean(row.getCollectPolicy()))) {
            return "not_applicable";
        }
        if (Boolean.TRUE.equals(row.getManualRequired())) {
            return "failed";
        }
        if (HotspotCollectRecordStatusEnum.RUNNING.getValue().equals(clean(row.getLastStatus()))
                || HotspotCollectRecordStatusEnum.PENDING.getValue().equals(clean(row.getLastStatus()))) {
            return "running";
        }
        String activationStatus = clean(runtime.path("activationStatus").asText(""));
        if (!activationStatus.isBlank()) {
            return activationStatus;
        }
        return row.getLastCollectRecordId() == null ? "waiting_activation" : "ready";
    }

    private String stalenessStatus(
            LocalDateTime freshnessTime,
            long stalenessSeconds,
            long maxStalenessSeconds
    ) {
        if (freshnessTime == null) {
            return "no_data";
        }
        if (stalenessSeconds <= maxStalenessSeconds) {
            return "fresh";
        }
        if (stalenessSeconds <= maxStalenessSeconds * STALENESS_CRITICAL_MULTIPLIER) {
            return "stale";
        }
        return "critical";
    }

    private long elapsedSeconds(LocalDateTime from, LocalDateTime to) {
        if (from == null || to == null) {
            return 0L;
        }
        return Math.max(0L, Duration.between(from, to).getSeconds());
    }

    private LocalDateTime instantTime(String value) {
        String text = clean(value);
        if (text.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.ofInstant(Instant.parse(text), ZoneOffset.UTC);
        } catch (DateTimeParseException ignored) {
            try {
                return LocalDateTime.parse(text);
            } catch (DateTimeParseException ignoredAgain) {
                return null;
            }
        }
    }

    private int positiveInt(Integer value, int fallback) {
        return value == null || value <= 0 ? Math.max(1, fallback) : value;
    }

    private String healthStatus(HotspotChannelGovernanceRow row) {
        if (row.getLastStatus() != null || row.getLastRiskLevel() != null) {
            if ("blocked".equals(clean(row.getLastRiskLevel()))) {
                return "blocked";
            }
            if (!firstNotBlank(row.getLastRiskLevel(), "normal").equals("normal")
                    || isFailedStatus(row.getLastStatus())) {
                return "warning";
            }
            if (isSuccessStatus(row.getLastStatus())) {
                return "healthy";
            }
        }
        return switch (clean(row.getLifecycleStatus())) {
            case "active" -> "healthy";
            case "restricted", "paused" -> "warning";
            case "disabled" -> "blocked";
            default -> "unknown";
        };
    }

    private String qualityLevel(HotspotChannelGovernanceRow row, boolean collectable) {
        return firstNotBlank(row.getLastQualityLevel(), collectable ? "stable" : "warning");
    }

    private Long latencyMillis(TbInspirationCollectRecord record) {
        if (record == null || record.getStartedTime() == null || record.getFinishedTime() == null) {
            return null;
        }
        return latencyMillis(record.getStartedTime(), record.getFinishedTime());
    }

    private Long latencyMillis(LocalDateTime startedTime, LocalDateTime finishedTime) {
        if (startedTime == null || finishedTime == null) {
            return null;
        }
        return Math.max(0L, Duration.between(startedTime, finishedTime).toMillis());
    }

    private String coverUrl(TbInspirationChannelItem item) {
        return item == null ? "" : firstNotBlank(item.getCoverSourceUrl(), item.getCoverStorageKey());
    }

    private boolean isSuccessStatus(String status) {
        return HotspotCollectRecordStatusEnum.isSuccessValue(status);
    }

    private boolean isFailedStatus(String status) {
        return HotspotCollectRecordStatusEnum.isFailedValue(status);
    }

    private InspirationNewsPlatformItemListDTO emptyPlatformItems(int limit, int offset) {
        return InspirationNewsPlatformItemListDTO.builder()
                .items(List.of())
                .total(0L)
                .limit(limit)
                .offset(offset)
                .build();
    }

    private InspirationNewsPlatformRunListDTO emptyPlatformRuns(int limit, int offset) {
        return InspirationNewsPlatformRunListDTO.builder()
                .items(List.of())
                .total(0L)
                .limit(limit)
                .offset(offset)
                .build();
    }

    private String limitJoined(String value, int limit) {
        String text = clean(value);
        if (text.isBlank()) {
            return "";
        }
        return String.join(
                "；",
                java.util.Arrays.stream(text.split("；"))
                        .map(this::clean)
                        .filter(item -> !item.isBlank())
                        .limit(Math.max(1, limit))
                        .toList()
        );
    }

    private int numberOrZero(Integer value) {
        return value == null ? 0 : value;
    }

    private long safeLong(Long value) {
        return value == null ? 0L : value;
    }

    private <T> List<T> safeList(List<T> rows) {
        return rows == null ? List.of() : rows;
    }

    private int clamp(Integer value, int defaultValue, int maxValue) {
        int next = value == null ? defaultValue : value;
        return Math.max(1, Math.min(next, maxValue));
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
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

    private LocalDateTime currentTime() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

}
