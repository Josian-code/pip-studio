package com.pip.studio.module.inspiration.service.query;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotCacheStatusEnum;
import com.pip.studio.common.enums.HotspotTrendStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustry;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustryRelation;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryRelationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotHeatRankRow;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelItemRow;
import com.pip.studio.module.inspiration.model.dto.HotspotSnapshotStateRow;
import com.pip.studio.module.inspiration.model.form.HotspotListForm;
import com.pip.studio.module.inspiration.model.vo.HotspotChannelVO;
import com.pip.studio.module.inspiration.model.vo.HotspotDetailIndustryVO;
import com.pip.studio.module.inspiration.model.vo.HotspotDetailChannelOccurrenceVO;
import com.pip.studio.module.inspiration.model.vo.HotspotDetailVO;
import com.pip.studio.module.inspiration.model.vo.HotspotInventoryVO;
import com.pip.studio.module.inspiration.model.vo.HotspotItemVO;
import com.pip.studio.module.inspiration.model.vo.HotspotListVO;
import com.pip.studio.module.inspiration.model.vo.HotspotPaginationVO;
import com.pip.studio.module.inspiration.service.content.InspirationContentFacadePolicy;
import com.pip.studio.module.inspiration.service.content.InspirationMediaCodec;
import com.pip.studio.module.inspiration.service.content.OriginalContentReadabilityPolicy;
import com.pip.studio.module.inspiration.service.media.InspirationAssetUrlService;
import com.pip.studio.module.inspiration.service.time.HotspotUtcTimeCodec;
import com.pip.studio.module.inspiration.service.trend.HotspotTrendSnapshotCalculator;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 热点轻量索引只读查询服务，从 v1.2.1 目标事实模型读取 PostgreSQL 兜底数据。
 */
@Service
public class HotspotLightIndexQueryService {

    /**
     * 公共热榜默认页大小。
     */
    private static final int DEFAULT_LIMIT = 30;
    /**
     * 公共热榜最大页大小。
     */
    private static final int MAX_LIMIT = 50;
    /**
     * 热点公开 key 的当前结构版本。
     */
    private static final String DEFAULT_KEY_VERSION = "v1.2.1";
    /**
     * 当前热度算法版本。
     */
    private static final String DEFAULT_HEAT_VERSION =
            HotspotTrendSnapshotCalculator.HEAT_ALGORITHM_VERSION;
    /**
     * 前台可展示热点状态。
     */
    private static final String DISPLAY_ACTIVE = "active";
    /**
     * 渠道条目仍在当前榜单。
     */
    private static final String CHANNEL_ITEM_ACTIVE = "active";
    /**
     * 渠道条目已下榜但仍处于热度衰减窗口。
     */
    private static final String CHANNEL_ITEM_OFF_BOARD = "off_board";
    /**
     * 渠道条目采集陈旧但仍保留有效衰减热度。
     */
    private static final String CHANNEL_ITEM_STALE = "stale";
    /**
     * 最新权威快照最大陈旧天数。
     */
    private static final int HOTSPOT_RETENTION_DAYS = 7;
    /**
     * 同一热点多个来源事实的代表项选择顺序。
     */
    private static final Comparator<TbInspirationChannelItem> CURRENT_SOURCE_ORDER =
            Comparator.<TbInspirationChannelItem>comparingInt(
                            item -> item.getCurrentRankNo() == null || item.getCurrentRankNo() <= 0
                            ? Integer.MAX_VALUE
                            : item.getCurrentRankNo()
                    )
                    .thenComparing(
                            TbInspirationChannelItem::getHeatScore,
                            Comparator.nullsLast(Comparator.reverseOrder())
                    )
                    .thenComparing(
                            TbInspirationChannelItem::getLastSeenTime,
                            Comparator.nullsLast(Comparator.reverseOrder())
                    )
                    .thenComparing(
                            TbInspirationChannelItem::getId,
                            Comparator.nullsLast(Comparator.naturalOrder())
                    );

    private final TbHotspotItemMapper itemMapper;
    private final TbInspirationIndustryRelationMapper itemIndustryMapper;
    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationChannelItemMapper channelItemMapper;
    private final TbInspirationIndustryMapper industryMapper;
    private final TbInspirationPlatformMapper platformMapper;
    private final InspirationMediaCodec mediaCodec = new InspirationMediaCodec();
    private InspirationAssetUrlService assetUrlService;
    private Clock clock = Clock.systemUTC();

    @Autowired
    public HotspotLightIndexQueryService(
            TbHotspotItemMapper itemMapper,
            TbInspirationIndustryRelationMapper itemIndustryMapper,
            TbInspirationChannelMapper channelMapper,
            TbInspirationChannelItemMapper channelItemMapper,
            TbInspirationIndustryMapper industryMapper,
            TbInspirationPlatformMapper platformMapper
    ) {
        this.itemMapper = itemMapper;
        this.itemIndustryMapper = itemIndustryMapper;
        this.channelMapper = channelMapper;
        this.channelItemMapper = channelItemMapper;
        this.industryMapper = industryMapper;
        this.platformMapper = platformMapper;
    }

    public HotspotLightIndexQueryService(
            TbHotspotItemMapper itemMapper,
            TbInspirationIndustryRelationMapper itemIndustryMapper,
            TbInspirationChannelMapper channelMapper,
            TbInspirationChannelItemMapper channelItemMapper,
            TbInspirationIndustryMapper industryMapper
    ) {
        this(itemMapper, itemIndustryMapper, channelMapper, channelItemMapper, industryMapper, null);
    }

    /**
     * 注入统一 UTC 时钟，保证列表时间范围和权威快照新鲜度不依赖服务器默认时区。
     *
     * @param clock 系统时钟
     */
    @Autowired(required = false)
    public void setClock(Clock clock) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @Autowired(required = false)
    public void setAssetUrlService(InspirationAssetUrlService assetUrlService) {
        this.assetUrlService = assetUrlService;
    }

    /**
     * 从 PostgreSQL 轻量索引读取热点列表。该方法只读，不触发采集。
     *
     * @param form 查询参数
     * @return 热点列表响应
     */
    public HotspotListVO listHotspotsFromPostgres(HotspotListForm form) {
        return listHotspotsFromPostgres(form, null);
    }

    /**
     * 从 PostgreSQL 读取热点列表，并在 followed 视图按当前用户关注关系过滤。
     *
     * @param form    查询参数
     * @param context Workspace 请求上下文
     * @return 热点列表响应
     */
    public HotspotListVO listHotspotsFromPostgres(
            HotspotListForm form,
            WorkspaceRequestContext context
    ) {
        HotspotListForm safeForm = form == null ? new HotspotListForm() : form;
        safeForm.setKeyword(normalizeSearchKeyword(safeForm.getKeyword()));
        validatePublishedRange(safeForm);
        int limit = clamp(safeForm.getLimit(), DEFAULT_LIMIT, MAX_LIMIT);
        int offset = Math.max(0, safeForm.getOffset() == null ? 0 : safeForm.getOffset());
        List<HotspotChannelVO> channels = offset == 0 ? listChannelFilters() : null;
        if (isChannelScope(safeForm)) {
            return listChannelHotspots(safeForm, context, limit, offset, channels);
        }
        String keyword = safeForm.getKeyword();
        LocalDateTime cutoffTime = currentTime().minusDays(HOTSPOT_RETENTION_DAYS);
        long total;
        List<TbHotspotItem> rows;
        if (keyword.isBlank()) {
            LambdaQueryWrapper<TbHotspotItem> baseQuery = hotspotQuery(safeForm);
            total = safeLong(itemMapper.selectCount(baseQuery));
            rows = itemMapper.selectList(hotspotQuery(safeForm).last(sortAndPageSql(limit, offset)));
        } else {
            String industryKey = normalizedFilterKey(safeForm.getIndustryKey());
            total = safeLong(itemMapper.countGlobalSearchHotspots(
                    keyword,
                    industryKey,
                    safeForm.getPublishedStart(),
                    safeForm.getPublishedEnd(),
                    cutoffTime
            ));
            rows = itemMapper.listGlobalSearchHotspots(
                    keyword,
                    industryKey,
                    safeForm.getPublishedStart(),
                    safeForm.getPublishedEnd(),
                    cutoffTime,
                    limit,
                    offset
            );
        }
        rows = rows == null ? List.of() : rows;
        Map<Long, HotspotHeatRankRow> globalHeatById = globalHeatById(rows);
        GlobalSourceContext sourceContext = globalSourceContext(rows);
        Map<Long, List<HotspotDetailIndustryVO>> industriesByHotspotId =
                industriesByHotspotIds(rows.stream().map(TbHotspotItem::getId).toList());
        List<HotspotItemVO> items = new ArrayList<>(rows.size());
        for (int index = 0; index < rows.size(); index++) {
            TbHotspotItem item = rows.get(index);
            HotspotHeatRankRow globalHeat = globalHeatById.get(item.getId());
            if (globalHeat != null && globalHeat.getHeatScore() != null) {
                item.setHeatScore(globalHeat.getHeatScore());
            }
            items.add(toHotspotItemVO(
                            item,
                            sourceContext.representatives().get(item.getId()),
                            sourceContext.channelContext()
                    )
                    .toBuilder()
                    .heatRankNo(globalHeat == null
                            ? offset + index + 1
                            : globalHeat.getHeatRankNo())
                    .industries(industriesByHotspotId.getOrDefault(item.getId(), List.of()))
                    .build());
        }
        return HotspotListVO.builder()
                .ok(true)
                .items(items)
                .channels(channels)
                .hotspotInventory(HotspotInventoryVO.builder()
                        .currentCount(total)
                        .filling(false)
                        .source(sourceFilter(safeForm))
                        .targetCount(limit)
                        .build())
                .pagination(HotspotPaginationVO.builder()
                        .limit(limit)
                        .offset(offset)
                        .total((int) Math.min(Integer.MAX_VALUE, total))
                        .nextOffset(offset + items.size())
                        .hasMore(offset + items.size() < total)
                        .build())
                .cacheStatus(items.isEmpty() ? HotspotCacheStatusEnum.EMPTY.getValue() : HotspotCacheStatusEnum.FALLBACK.getValue())
                .partial(false)
                .failedChannels(List.of())
                .fetchedAt(latestSeen(rows))
                .refreshRecommended(items.isEmpty())
                .rateLimited(false)
                .channelHealthSummary(Map.of("channelCount", channels == null ? 0 : channels.size(), "itemCount", items.size()))
                .build();
    }

    private HotspotListVO listChannelHotspots(
            HotspotListForm form,
            WorkspaceRequestContext context,
            int limit,
            int offset,
            List<HotspotChannelVO> channels
    ) {
        boolean followed = "followed".equalsIgnoreCase(clean(form.getFollowScope()));
        if (followed && (context == null
                || context.getWorkspaceId() == null
                || context.getOperatorUserId() == null)) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        Long platformId = positiveId(form.getPlatformId());
        Long channelId = positiveId(form.getChannelId());
        String platformKey = normalizedFilterKey(form.getPlatformKey());
        String channelKey = normalizedFilterKey(form.getChannelKey());
        String industryKey = normalizedFilterKey(form.getIndustryKey());
        String keyword = clean(form.getKeyword());
        LocalDateTime now = currentTime();
        LocalDateTime cutoffTime = now.minusDays(HOTSPOT_RETENTION_DAYS);
        LocalDateTime publishedStart = form.getPublishedStart();
        LocalDateTime publishedEnd = form.getPublishedEnd();
        Long workspaceId = followed ? context.getWorkspaceId() : null;
        Long userId = followed ? context.getOperatorUserId() : null;
        long total = safeLong(itemMapper.countChannelHotspots(
                platformId,
                channelId,
                platformKey,
                channelKey,
                keyword,
                industryKey,
                publishedStart,
                publishedEnd,
                cutoffTime,
                followed,
                workspaceId,
                userId
        ));
        List<HotspotChannelItemRow> channelRows = safeList(itemMapper.listChannelHotspots(
                platformId,
                channelId,
                platformKey,
                channelKey,
                keyword,
                industryKey,
                publishedStart,
                publishedEnd,
                cutoffTime,
                followed,
                workspaceId,
                userId,
                limit,
                offset
        ));
        List<Long> hotspotIds = channelRows.stream()
                .map(HotspotChannelItemRow::getHotspotItemId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, TbHotspotItem> hotspotsById = new HashMap<>();
        if (!hotspotIds.isEmpty()) {
            safeList(itemMapper.selectByIds(hotspotIds))
                    .forEach(item -> hotspotsById.put(item.getId(), item));
        }
        Map<Long, List<HotspotDetailIndustryVO>> industriesByHotspotId =
                industriesByHotspotIds(hotspotIds);
        List<Long> channelItemIds = channelRows.stream()
                .map(HotspotChannelItemRow::getChannelItemId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, TbInspirationChannelItem> channelItemsById = new HashMap<>();
        if (!channelItemIds.isEmpty()) {
            safeList(channelItemMapper.selectByIds(channelItemIds))
                    .forEach(item -> channelItemsById.put(item.getId(), item));
        }
        Map<Long, List<HotspotDetailIndustryVO>> industriesByChannelItemId =
                industriesByChannelItemIds(channelItemIds);
        ChannelContext channelContext = channelContext(channelItemsById.values().stream().toList());
        List<HotspotItemVO> items = new ArrayList<>(channelRows.size());
        for (int index = 0; index < channelRows.size(); index++) {
            HotspotChannelItemRow row = channelRows.get(index);
            HotspotItemVO item = toChannelHotspotItemVO(
                    row,
                    hotspotsById.get(row.getHotspotItemId()),
                    channelItemsById.get(row.getChannelItemId()),
                    channelContext,
                    offset + items.size() + 1
            );
            if (item != null) {
                List<HotspotDetailIndustryVO> sourceIndustries = industriesByChannelItemId
                        .getOrDefault(row.getChannelItemId(), List.of());
                if (sourceIndustries.isEmpty() && row.getHotspotItemId() != null) {
                    sourceIndustries = industriesByHotspotId.getOrDefault(row.getHotspotItemId(), List.of());
                }
                items.add(item.toBuilder()
                        .industries(sourceIndustries)
                        .build());
            }
        }
        HotspotSnapshotStateRow state = itemMapper.snapshotState(
                platformId,
                channelId,
                platformKey,
                channelKey,
                cutoffTime
        );
        long activeChannelCount = state == null ? 0L : safeLong(state.getActiveChannelCount());
        long freshChannelCount = state == null ? 0L : safeLong(state.getFreshChannelCount());
        if ((platformId != null || channelId != null || !platformKey.isBlank() || !channelKey.isBlank())
                && activeChannelCount == 0) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        boolean stale = activeChannelCount > 0 && freshChannelCount == 0;
        boolean partial = freshChannelCount > 0 && freshChannelCount < activeChannelCount;
        LocalDateTime latestSnapshotTime = state == null ? null : state.getLatestSnapshotTime();
        return HotspotListVO.builder()
                .ok(true)
                .items(items)
                .channels(channels)
                .hotspotInventory(HotspotInventoryVO.builder()
                        .currentCount(total)
                        .filling(false)
                        .source(sourceFilter(form))
                        .targetCount(limit)
                        .build())
                .pagination(HotspotPaginationVO.builder()
                        .limit(limit)
                        .offset(offset)
                        .total((int) Math.min(Integer.MAX_VALUE, total))
                        .nextOffset(offset + items.size())
                        .hasMore(offset + items.size() < total)
                        .build())
                .cacheStatus(stale
                        ? HotspotCacheStatusEnum.STALE.getValue()
                        : items.isEmpty()
                                ? HotspotCacheStatusEnum.EMPTY.getValue()
                                : HotspotCacheStatusEnum.FALLBACK.getValue())
                .partial(partial)
                .failedChannels(List.of())
                .fetchedAt(formatTime(latestSnapshotTime))
                .staleAt(formatTime(latestSnapshotTime == null
                        ? null
                        : latestSnapshotTime.plusDays(HOTSPOT_RETENTION_DAYS)))
                .refreshRecommended(stale)
                .rateLimited(false)
                .channelHealthSummary(Map.of(
                        "activeChannelCount", activeChannelCount,
                        "freshChannelCount", freshChannelCount,
                        "staleChannelCount", Math.max(0L, activeChannelCount - freshChannelCount),
                        "itemCount", items.size()
                ))
                .build();
    }

    private HotspotItemVO toChannelHotspotItemVO(
            HotspotChannelItemRow row,
            TbHotspotItem hotspot,
            TbInspirationChannelItem channelItem,
            ChannelContext context,
            int displayRank
    ) {
        if (row == null || channelItem == null) {
            return null;
        }
        HotspotItemVO base = hotspot == null
                ? toChannelItemSnapshotVO(channelItem, context)
                : toHotspotItemVO(hotspot, channelItem, context);
        TbInspirationChannel channel = context.channels().get(channelItem.getChannelId());
        TbInspirationPlatform platform = platform(channel, context);
        String platformKey = platform == null ? "" : clean(platform.getPlatformKey());
        String platformName = platform == null ? platformKey : clean(platform.getPlatformName());
        String channelName = firstNotBlank(channel == null ? "" : channel.getChannelName(), channel == null ? "" : channel.getChannelKey());
        Integer sourceRank = channelItem.getCurrentRankNo() != null && channelItem.getCurrentRankNo() > 0
                ? channelItem.getCurrentRankNo()
                : displayRank;
        Integer platformRank = row.getScopeRankNo() != null && row.getScopeRankNo() > 0
                ? row.getScopeRankNo()
                : displayRank;
        Double visibleHeat = hotspot == null ? null : doubleValue(hotspot.getHeatScore());
        String sourceTitle = firstNotBlank(channelItem.getTitle(), base.getTitle());
        String sourceSummary = firstNotBlank(channelItem.getSummary(), base.getSummary());
        String sourceUrl = firstNotBlank(channelItem.getCanonicalUrl(), channelItem.getSourceUrl());
        String publishedAt = formatTime(channelItem.getPublishedTime());
        HotspotItemVO.PlatformChannel platformChannel = HotspotItemVO.PlatformChannel.builder()
                .platformKey(platformKey)
                .platformName(platformName)
                .platformLogoUrl(platformLogoUrl(platform))
                .channelKey(channel == null ? "" : clean(channel.getChannelKey()))
                .channelName(channelName)
                .boardKey(channel == null ? "" : clean(channel.getChannelKey()))
                .rankNo(sourceRank)
                .rawHeatText(clean(row.getRawHeatText()))
                .rawHeatValue(doubleValue(row.getRawHeatValue()))
                .metricType("")
                .metricJson(clean(channelItem.getMetricJson()))
                .publishedAt(formatTime(channelItem.getPublishedTime()))
                .coverUrl(coverUrl(channelItem))
                .heatReason(hotspot == null ? "" : "global_heat_score")
                .build();
        return base.toBuilder()
                .channelItemId(channelItem.getId())
                .title(sourceTitle)
                .translatedTitle(sourceTitle)
                .displayTitle(sourceTitle)
                .summary(sourceSummary)
                .channelItemKey(channelItem.getChannelItemKey())
                .source(channelName)
                .platformKey(platformKey)
                .platformName(platformName)
                .platformLogoUrl(platformLogoUrl(platform))
                .channelKey(channel == null ? "" : clean(channel.getChannelKey()))
                .channelName(channelName)
                .url(sourceUrl)
                .clickUrl(sourceUrl)
                .mobileUrl(sourceUrl)
                .imageUrl(coverUrl(channelItem))
                .rawHeatText(clean(row.getRawHeatText()))
                .rawHeatValue(doubleValue(row.getRawHeatValue()))
                .rankNo(platformRank)
                .heatScore(visibleHeat)
                .heatReason(hotspot == null ? "" : "global_heat_score")
                .platformChannels(List.of(platformChannel))
                .heatEvidence(HotspotItemVO.HeatEvidence.builder()
                        .rankNo(sourceRank)
                        .rawHeatText(clean(row.getRawHeatText()))
                        .rawHeatValue(doubleValue(row.getRawHeatValue()))
                        .metricJson(clean(channelItem.getMetricJson()))
                        .sourceWeight(1D)
                        .heatConfidence(1D)
                        .heatReason(hotspot == null ? "" : "global_heat_score")
                        .heatVersion(DEFAULT_HEAT_VERSION)
                        .build())
                .channelCoverageCount(row.getChannelCount())
                .timeLabel(publishedAt)
                .publishedAt(publishedAt)
                .firstSeenAt(formatTime(channelItem.getFirstSeenTime()))
                .lastSeenAt(formatTime(row.getSnapshotTime()))
                .build();
    }

    private HotspotItemVO toChannelItemSnapshotVO(
            TbInspirationChannelItem channelItem,
            ChannelContext context
    ) {
        TbInspirationChannel channel = context.channels().get(channelItem.getChannelId());
        TbInspirationPlatform platform = platform(channel, context);
        String platformKey = platform == null ? "" : clean(platform.getPlatformKey());
        String platformName = platform == null ? platformKey : clean(platform.getPlatformName());
        String channelKey = channel == null ? "" : clean(channel.getChannelKey());
        String channelName = firstNotBlank(channel == null ? "" : channel.getChannelName(), channelKey);
        String title = clean(channelItem.getTitle());
        String clickUrl = firstNotBlank(channelItem.getCanonicalUrl(), channelItem.getSourceUrl());
        Double heatScore = doubleValue(channelItem.getHeatScore());
        return HotspotItemVO.builder()
                .id(null)
                .hotspotKey("channel-item:" + channelItem.getId())
                .channelItemKey(channelItem.getChannelItemKey())
                .keyVersion(DEFAULT_KEY_VERSION)
                .title(title)
                .translatedTitle(title)
                .displayTitle(title)
                .summary(clean(channelItem.getSummary()))
                .source(channelName)
                .platformKey(platformKey)
                .platformName(platformName)
                .platformLogoUrl(platformLogoUrl(platform))
                .channelKey(channelKey)
                .channelName(channelName)
                .sourceHost("")
                .url(clickUrl)
                .clickUrl(clickUrl)
                .mobileUrl(clickUrl)
                .imageUrl(coverUrl(channelItem))
                .tags(List.of())
                .fitLabel("")
                .rawHeatText(clean(channelItem.getCurrentRawHeatText()))
                .rawHeatValue(doubleValue(channelItem.getCurrentRawHeatValue()))
                .rankNo(channelItem.getCurrentRankNo())
                .heatScore(heatScore)
                .sourceWeight(1D)
                .heatConfidence(1D)
                .heatReason("latest_authoritative_channel_snapshot")
                .heatVersion(DEFAULT_HEAT_VERSION)
                .platformChannels(platformChannels(
                        channelItem,
                        channel,
                        platformKey,
                        platformName,
                        platformLogoUrl(platform),
                        channelName
                ))
                .heatEvidence(heatEvidence(channelItem))
                .timeEvidence(timeEvidence(channelItem, null))
                .coverEvidence(coverEvidence(channelItem))
                .cacheStatus(HotspotCacheStatusEnum.FALLBACK.getValue())
                .partial(false)
                .trendStatus(HotspotTrendStatusEnum.UNKNOWN.getValue())
                .channelCoverageCount(1)
                .timeLabel(formatTime(channelItem.getPublishedTime()))
                .publishedAt(formatTime(channelItem.getPublishedTime()))
                .firstSeenAt(formatTime(channelItem.getFirstSeenTime()))
                .lastSeenAt(formatTime(channelItem.getLastSeenTime()))
                .build();
    }

    private boolean isChannelScope(HotspotListForm form) {
        return form != null && (
                positiveId(form.getPlatformId()) != null
                        || positiveId(form.getChannelId()) != null
                        || !normalizedFilterKey(form.getPlatformKey()).isBlank()
                        || !normalizedFilterKey(form.getChannelKey()).isBlank()
                        || "followed".equalsIgnoreCase(clean(form.getFollowScope()))
        );
    }

    /**
     * 从 PostgreSQL 目标事实模型读取热点详情。
     *
     * @param itemId 热点条目 ID
     * @return 热点详情
     */
    public HotspotDetailVO detailFromPostgres(Long itemId) {
        if (itemId == null || itemId <= 0) {
            throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        }
        TbHotspotItem item = itemMapper.selectById(itemId);
        if (item == null) {
            throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        }
        HotspotHeatRankRow globalHeat = globalHeatById(List.of(item)).get(item.getId());
        if (globalHeat != null && globalHeat.getHeatScore() != null) {
            item.setHeatScore(globalHeat.getHeatScore());
        }
        List<TbInspirationChannelItem> channelItems = channelItemsForItem(item);
        ChannelContext sourceContext = channelContext(channelItems);
        channelItems = channelItems.stream()
                .filter(channelItem -> isHotlistChannel(channelItem, sourceContext))
                .toList();
        ChannelContext channelContext = channelContext(channelItems);
        TbInspirationChannelItem primary = representativeChannelItem(item, channelItems);
        List<HotspotDetailIndustryVO> industries = detailIndustries(itemId);
        return HotspotDetailVO.of(
                toHotspotItemVO(item, primary, channelContext)
                        .toBuilder()
                        .industries(industries)
                        .build(),
                industries,
                toChannelOccurrences(channelItems, channelContext)
        );
    }

    private LambdaQueryWrapper<TbHotspotItem> hotspotQuery(HotspotListForm form) {
        LambdaQueryWrapper<TbHotspotItem> query = new LambdaQueryWrapper<TbHotspotItem>()
                .eq(TbHotspotItem::getDisplayStatus, DISPLAY_ACTIVE);
        query.apply("""
                EXISTS (
                    SELECT 1
                    FROM tb_inspiration_channel_item ci
                    JOIN tb_inspiration_channel c
                      ON c.f_id = ci.f_channel_id
                     AND c.f_hotlist_enabled = true
                     AND c.f_lifecycle_status = 'active'
                     AND c.f_entry_type = 'executable_channel'
                     AND c.f_config_status = 'ready'
                     AND c.f_compliance_status = 'allowed'
                     AND c.f_collect_policy <> 'manual'
                     AND c.f_manual_required = false
                     AND c.f_deleted = 0
                    JOIN tb_inspiration_platform p
                      ON p.f_id = c.f_platform_id
                     AND p.f_lifecycle_status = 'active'
                     AND p.f_deleted = 0
                    WHERE ci.f_id = tb_hotspot_item.f_primary_channel_item_id
                      AND ci.f_deleted = 0
                )
                """);
        appendIndustryFilter(query, form.getIndustryKey());
        LocalDateTime now = currentTime();
        query.ge(TbHotspotItem::getLastSeenTime, now.minusDays(HOTSPOT_RETENTION_DAYS));
        appendPublishedTimeFilter(query, form.getPublishedStart(), form.getPublishedEnd());
        return query;
    }

    /**
     * 按归一化热点主来源的发布时间筛选时间范围，保证与热点卡展示时间一致。
     *
     * @param query          热点查询条件
     * @param publishedStart 发布时间下限；为空表示不限制下限
     * @param publishedEnd   发布时间上限；为空表示不限制上限
     */
    private void appendPublishedTimeFilter(
            LambdaQueryWrapper<TbHotspotItem> query,
            LocalDateTime publishedStart,
            LocalDateTime publishedEnd
    ) {
        if (publishedStart == null && publishedEnd == null) {
            return;
        }
        query.apply("""
                EXISTS (
                    SELECT 1
                    FROM tb_inspiration_channel_item ci
                    JOIN tb_inspiration_channel c
                      ON c.f_id = ci.f_channel_id
                     AND c.f_hotlist_enabled = true
                     AND c.f_lifecycle_status = 'active'
                     AND c.f_entry_type = 'executable_channel'
                     AND c.f_config_status = 'ready'
                     AND c.f_compliance_status = 'allowed'
                     AND c.f_collect_policy <> 'manual'
                     AND c.f_manual_required = false
                     AND c.f_deleted = 0
                    JOIN tb_inspiration_platform p
                      ON p.f_id = c.f_platform_id
                     AND p.f_lifecycle_status = 'active'
                     AND p.f_deleted = 0
                    WHERE ci.f_id = tb_hotspot_item.f_primary_channel_item_id
                     AND ci.f_deleted = 0
                     AND ci.f_published_time >= COALESCE({0}, '-infinity'::timestamp)
                     AND ci.f_published_time < COALESCE({1}, 'infinity'::timestamp)
                )
                """, publishedStart, publishedEnd);
    }

    private void validatePublishedRange(HotspotListForm form) {
        LocalDateTime start = form.getPublishedStart();
        LocalDateTime end = form.getPublishedEnd();
        if (start != null && end != null && !start.isBefore(end)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "发布时间的开始时间必须早于结束时间");
        }
    }

    private Map<Long, HotspotHeatRankRow> globalHeatById(List<TbHotspotItem> rows) {
        if (itemMapper == null || rows == null || rows.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = rows.stream()
                .map(TbHotspotItem::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        LocalDateTime cutoffTime = currentTime().minusDays(HOTSPOT_RETENTION_DAYS);
        return safeList(itemMapper.listGlobalHeatRanks(ids, cutoffTime)).stream()
                .filter(row -> row != null && row.getHotspotItemId() != null)
                .collect(java.util.stream.Collectors.toMap(
                        HotspotHeatRankRow::getHotspotItemId,
                        row -> row,
                        (left, right) -> left,
                        LinkedHashMap::new
                ));
    }

    private void appendIndustryFilter(LambdaQueryWrapper<TbHotspotItem> query, String industryKey) {
        String key = clean(industryKey);
        if (key.isBlank() || "all".equals(key)) {
            return;
        }
        query.apply("""
                EXISTS (
                    SELECT 1
                    FROM tb_inspiration_industry_relation iii
                    JOIN tb_inspiration_industry ii ON ii.f_id = iii.f_industry_id
                    WHERE iii.f_target_type = 'hotspot_item'
                      AND iii.f_target_id = tb_hotspot_item.f_id
                      AND iii.f_deleted = 0
                      AND (iii.f_match_type = 'manual' OR iii.f_is_primary = true)
                      AND ii.f_classification_scope = 'content'
                      AND ii.f_deleted = 0
                      AND ii.f_industry_key = {0}
                )
                """, key);
    }

    private List<HotspotChannelVO> listChannelFilters() {
        if (channelMapper == null) {
            return List.of();
        }
        List<TbInspirationChannel> channels = channelMapper.selectList(new LambdaQueryWrapper<TbInspirationChannel>()
                .eq(TbInspirationChannel::getHotlistEnabled, true)
                .eq(TbInspirationChannel::getLifecycleStatus, "active")
                .eq(TbInspirationChannel::getEntryType, "executable_channel")
                .eq(TbInspirationChannel::getConfigStatus, "ready")
                .eq(TbInspirationChannel::getComplianceStatus, "allowed")
                .ne(TbInspirationChannel::getCollectPolicy, "manual")
                .eq(TbInspirationChannel::getManualRequired, false)
                .orderByAsc(TbInspirationChannel::getSortWeight)
                .orderByAsc(TbInspirationChannel::getChannelKey));
        Map<Long, TbInspirationPlatform> platforms = activePlatformsById(channels);
        return (channels == null ? List.<TbInspirationChannel>of() : channels).stream()
                .filter(channel -> "active".equals(clean(channel.getLifecycleStatus())))
                .filter(channel -> "executable_channel".equals(clean(channel.getEntryType())))
                .filter(channel -> "ready".equals(clean(channel.getConfigStatus())))
                .filter(channel -> "allowed".equals(clean(channel.getComplianceStatus())))
                .filter(channel -> !"manual".equals(clean(channel.getCollectPolicy())))
                .filter(channel -> !Boolean.TRUE.equals(channel.getManualRequired()))
                .filter(channel -> platformMapper == null || platforms.containsKey(channel.getPlatformId()))
                .map(channel -> {
                    TbInspirationPlatform platform = platforms.get(channel.getPlatformId());
                    String platformKey = platform == null ? "" : clean(platform.getPlatformKey());
                    String platformName = platform == null ? platformKey : clean(platform.getPlatformName());
                    return HotspotChannelVO.builder()
                        .channelId(channel.getId())
                        .platformId(channel.getPlatformId())
                        .key(channel.getChannelKey())
                        .label(sourceLabel(channel, platformName))
                        .platformKey(platformKey)
                        .platformName(platformName)
                        .platformLogoUrl(platformLogoUrl(platform))
                        .region(firstNotBlank(
                                channel.getRegionOverride(),
                                platform == null ? "" : platform.getDefaultRegion()
                        ))
                        .language(firstNotBlank(
                                channel.getLanguageOverride(),
                                platform == null ? "" : platform.getDefaultLanguage()
                        ))
                        .contentType("")
                        .defaultIndustry("")
                        .collectMode(channel.getCollectMode())
                        .status(channel.getLifecycleStatus())
                        .primaryHotlist(Boolean.TRUE.equals(channel.getPrimaryHotlist()))
                        .enabled("active".equals(clean(channel.getLifecycleStatus())))
                        .count(0L)
                        .build();
                })
                .toList();
    }

    private GlobalSourceContext globalSourceContext(List<TbHotspotItem> rows) {
        if (channelItemMapper == null || rows == null || rows.isEmpty()) {
            return new GlobalSourceContext(Map.of(), ChannelContext.empty());
        }
        List<Long> ids = rows.stream()
                .flatMap(item -> sourceChannelItemIds(item).stream())
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return new GlobalSourceContext(Map.of(), ChannelContext.empty());
        }
        List<TbInspirationChannelItem> sourceItems = safeList(channelItemMapper.selectList(
                new LambdaQueryWrapper<TbInspirationChannelItem>()
                        .in(TbInspirationChannelItem::getId, ids)
        ));
        ChannelContext context = channelContext(sourceItems);
        Map<Long, TbInspirationChannelItem> sourceItemsById = new HashMap<>();
        sourceItems.stream()
                .filter(item -> isHotlistChannel(item, context))
                .forEach(row -> sourceItemsById.put(row.getId(), row));
        Map<Long, TbInspirationChannelItem> result = new LinkedHashMap<>();
        rows.forEach(item -> {
            List<TbInspirationChannelItem> candidates = sourceChannelItemIds(item).stream()
                    .map(sourceItemsById::get)
                    .filter(candidate -> candidate != null)
                    .toList();
            TbInspirationChannelItem representative = representativeChannelItem(item, candidates);
            if (representative != null) {
                result.put(item.getId(), representative);
            }
        });
        return new GlobalSourceContext(result, context);
    }

    private List<TbInspirationChannelItem> channelItemsForItem(TbHotspotItem item) {
        if (channelItemMapper == null || item == null) {
            return List.of();
        }
        List<Long> ids = sourceChannelItemIds(item);
        if (ids.isEmpty()) {
            return List.of();
        }
        return safeList(channelItemMapper.selectList(new LambdaQueryWrapper<TbInspirationChannelItem>()
                .in(TbInspirationChannelItem::getId, ids)
                .orderByAsc(TbInspirationChannelItem::getCurrentRankNo)
                .orderByDesc(TbInspirationChannelItem::getLastSeenTime)));
    }

    private List<Long> sourceChannelItemIds(TbHotspotItem item) {
        if (item == null) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>(JsonPayloads.parseTextArray(
                        JsonPayloads.blankDefault(item.getSourceChannelItemIdsJson(), "[]")
                )
                .stream()
                .map(this::longValue)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList());
        Long primaryChannelItemId = item.getPrimaryChannelItemId();
        if (primaryChannelItemId != null
                && primaryChannelItemId > 0
                && !ids.contains(primaryChannelItemId)) {
            ids.add(primaryChannelItemId);
        }
        return List.copyOf(ids);
    }

    private TbInspirationChannelItem representativeChannelItem(
            TbHotspotItem item,
            List<TbInspirationChannelItem> candidates
    ) {
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        List<TbInspirationChannelItem> currentCandidates = candidates.stream()
                .filter(this::isCurrentHotlistItem)
                .toList();
        TbInspirationChannelItem currentRepresentative = currentCandidates.stream()
                .filter(candidate -> item != null
                        && item.getPrimaryChannelItemId() != null
                        && item.getPrimaryChannelItemId().equals(candidate.getId())
                        && CHANNEL_ITEM_ACTIVE.equals(clean(candidate.getPresenceStatus()))
                        && candidate.getCurrentRankNo() != null
                        && candidate.getCurrentRankNo() > 0)
                .findFirst()
                .orElseGet(() -> currentCandidates.stream().min(CURRENT_SOURCE_ORDER).orElse(null));
        if (currentRepresentative != null) {
            return currentRepresentative;
        }
        return candidates.stream()
                .filter(candidate -> item != null
                        && item.getPrimaryChannelItemId() != null
                        && item.getPrimaryChannelItemId().equals(candidate.getId()))
                .findFirst()
                .orElseGet(() -> candidates.stream().min(CURRENT_SOURCE_ORDER).orElse(null));
    }

    private boolean isCurrentHotlistItem(TbInspirationChannelItem item) {
        if (item == null) {
            return false;
        }
        String presenceStatus = clean(item.getPresenceStatus());
        if (CHANNEL_ITEM_ACTIVE.equals(presenceStatus)) {
            return item.getCurrentRankNo() != null && item.getCurrentRankNo() > 0;
        }
        BigDecimal heatScore = item.getHeatScore();
        return (CHANNEL_ITEM_OFF_BOARD.equals(presenceStatus) || CHANNEL_ITEM_STALE.equals(presenceStatus))
                && heatScore != null
                && heatScore.compareTo(BigDecimal.ZERO) > 0;
    }

    private ChannelContext channelContext(List<TbInspirationChannelItem> channelItems) {
        if (channelMapper == null || channelItems == null || channelItems.isEmpty()) {
            return ChannelContext.empty();
        }
        List<Long> channelIds = channelItems.stream()
                .map(TbInspirationChannelItem::getChannelId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (channelIds.isEmpty()) {
            return ChannelContext.empty();
        }
        Map<Long, TbInspirationChannel> channels = new HashMap<>();
        List<TbInspirationChannel> channelRows = safeList(channelMapper.selectList(
                new LambdaQueryWrapper<TbInspirationChannel>().in(TbInspirationChannel::getId, channelIds)
        ));
        channelRows.forEach(channel -> channels.put(channel.getId(), channel));
        return new ChannelContext(channels, platformsById(channelRows));
    }

    private List<HotspotDetailIndustryVO> detailIndustries(Long itemId) {
        if (itemId == null) {
            return List.of();
        }
        return industriesByHotspotIds(List.of(itemId)).getOrDefault(itemId, List.of());
    }

    private Map<Long, List<HotspotDetailIndustryVO>> industriesByHotspotIds(List<Long> hotspotItemIds) {
        return industriesByContentTargetIds("hotspot_item", hotspotItemIds);
    }

    private Map<Long, List<HotspotDetailIndustryVO>> industriesByChannelItemIds(List<Long> channelItemIds) {
        return industriesByContentTargetIds("channel_item", channelItemIds);
    }

    private Map<Long, List<HotspotDetailIndustryVO>> industriesByContentTargetIds(
            String targetType,
            List<Long> targetItemIds
    ) {
        if (itemIndustryMapper == null || industryMapper == null || targetItemIds == null) {
            return Map.of();
        }
        List<Long> targetIds = targetItemIds.stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (targetIds.isEmpty()) {
            return Map.of();
        }
        List<TbInspirationIndustryRelation> rows = safeList(itemIndustryMapper.selectList(
                new LambdaQueryWrapper<TbInspirationIndustryRelation>()
                .eq(TbInspirationIndustryRelation::getTargetType, targetType)
                .in(TbInspirationIndustryRelation::getTargetId, targetIds)
                .and(wrapper -> wrapper
                        .eq(TbInspirationIndustryRelation::getMatchType, "manual")
                        .or()
                        .eq(TbInspirationIndustryRelation::getPrimary, true))
                .orderByAsc(TbInspirationIndustryRelation::getTargetId)
                .orderByDesc(TbInspirationIndustryRelation::getPrimary)
                .orderByDesc(TbInspirationIndustryRelation::getConfidence)
        ));
        Map<Long, TbInspirationIndustry> industries = industriesById(rows);
        Map<Long, List<HotspotDetailIndustryVO>> result = new HashMap<>();
        rows.forEach(row -> {
            TbInspirationIndustry industry = industries.get(row.getIndustryId());
            if (industry == null || clean(industry.getIndustryKey()).isBlank()) {
                return;
            }
            result.computeIfAbsent(row.getTargetId(), ignored -> new ArrayList<>())
                    .add(HotspotDetailIndustryVO.builder()
                        .key(industry == null ? "" : clean(industry.getIndustryKey()))
                        .label(industry == null ? "" : clean(industry.getIndustryName()))
                        .confidence(doubleValue(row.getConfidence()))
                        .evidence(clean(row.getEvidenceJson()))
                        .classifierVersion(clean(row.getClassifierVersion()))
                        .classifiedBy(clean(row.getMatchType()))
                        .manualCorrected("manual".equals(clean(row.getMatchType())))
                        .build());
        });
        return result;
    }

    private Map<Long, TbInspirationIndustry> industriesById(List<TbInspirationIndustryRelation> rows) {
        if (industryMapper == null || rows == null || rows.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = rows.stream()
                .map(TbInspirationIndustryRelation::getIndustryId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, TbInspirationIndustry> result = new HashMap<>();
        safeList(industryMapper.selectList(new LambdaQueryWrapper<TbInspirationIndustry>()
                .in(TbInspirationIndustry::getId, ids)
                .eq(TbInspirationIndustry::getClassificationScope, "content")
                .eq(TbInspirationIndustry::getVisible, true)
                .eq(TbInspirationIndustry::getLifecycleStatus, "active")))
                .forEach(industry -> result.put(industry.getId(), industry));
        return result;
    }

    private List<HotspotDetailChannelOccurrenceVO> toChannelOccurrences(List<TbInspirationChannelItem> rows, ChannelContext context) {
        Map<String, TbInspirationChannelItem> representativeByChannel = new LinkedHashMap<>();
        for (TbInspirationChannelItem row : rows == null ? List.<TbInspirationChannelItem>of() : rows) {
            if (row == null) {
                continue;
            }
            String occurrenceKey = channelOccurrenceKey(row, context);
            TbInspirationChannelItem current = representativeByChannel.get(occurrenceKey);
            if (current == null || CURRENT_SOURCE_ORDER.compare(row, current) < 0) {
                representativeByChannel.put(occurrenceKey, row);
            }
        }
        return representativeByChannel.values().stream()
                .map(row -> {
                    TbInspirationChannel channel = context.channels().get(row.getChannelId());
                    TbInspirationPlatform platform = platform(channel, context);
                    String channelKey = channel == null ? "" : clean(channel.getChannelKey());
                    String channelName = firstNotBlank(channel == null ? "" : channel.getChannelName(), channelKey);
                    String channelItemKey = row.getChannelItemKey();
                    String channelUrl = firstNotBlank(row.getSourceUrl(), row.getCanonicalUrl());
                    String platformKey = platform == null ? "" : clean(platform.getPlatformKey());
                    String platformName = platform == null ? platformKey : clean(platform.getPlatformName());
                    String contentStatus = sourceContentStatus(row, channel);
                    return HotspotDetailChannelOccurrenceVO.builder()
                            .id(row.getId())
                            .channelId(row.getChannelId())
                            .channelKey(channelKey)
                            .channelName(channelName)
                            .platformKey(platformKey)
                            .platformName(platformName)
                            .platformLogoUrl(platformLogoUrl(platform))
                            .channelItemKey(channelItemKey)
                            .externalId(row.getExternalId())
                            .channelUrl(channelUrl)
                            .contentAvailable("ready".equals(contentStatus))
                            .contentStatus(contentStatus)
                            .latestRank(row.getCurrentRankNo())
                            .latestRawHotValue(doubleValue(row.getCurrentRawHeatValue()))
                            .heatScore(doubleValue(row.getHeatScore()))
                            .firstSeenAt(formatTime(row.getFirstSeenTime()))
                            .lastSeenAt(formatTime(row.getLastSeenTime()))
                            .build();
                })
                .toList();
    }

    private String sourceContentStatus(
            TbInspirationChannelItem row,
            TbInspirationChannel channel
    ) {
        var metadata = JsonPayloads.parseJson(clean(row.getMetaJson()).isBlank() ? "{}" : row.getMetaJson());
        String status = metadata == null
                ? ""
                : clean(JsonPayloads.textField(metadata.path("contentEvidence"), "status"));
        String pageUrl = firstNotBlank(row.getCanonicalUrl(), row.getSourceUrl());
        var media = mediaCodec.withEntryPlaybackCandidate(
                mediaCodec.decode(row.getMediaJson(), pageUrl, row.getCoverSourceUrl()),
                channel == null ? "" : channel.getRecommendedInspirationType(),
                pageUrl,
                row.getCoverSourceUrl()
        );
        boolean mediaReadable = OriginalContentReadabilityPolicy.hasReadableMedia(
                media,
                row.getCoverSourceUrl(),
                channel == null ? "" : channel.getRecommendedInspirationType()
        );
        if (channel != null && InspirationContentFacadePolicy.usesFeedContent(
                channel.getSourceKind(),
                channel.getCollectMode()
        )) {
            boolean feedAvailable = InspirationContentFacadePolicy.hasFeedText(
                    row.getContentBody(),
                    row.getContentStorageKey(),
                    row.getTitle(),
                    row.getSummary()
            ) || mediaReadable;
            return InspirationContentFacadePolicy.feedUserStatus(status, feedAvailable);
        }
        boolean bodyReadable = OriginalContentReadabilityPolicy.hasReadableContent(
                row.getContentBody(),
                row.getContentStorageKey(),
                row.getTitle(),
                row.getSummary(),
                row.getAuthor(),
                row.getMetaJson()
        );
        boolean summaryReadable = OriginalContentReadabilityPolicy.hasReadableSocialText(
                channel == null ? "" : channel.getRecommendedInspirationType(),
                row.getSummary(),
                row.getTitle(),
                row.getAuthor()
        );
        boolean trustedInlineContent = mediaReadable || summaryReadable;
        return OriginalContentReadabilityPolicy.userStatus(
                status,
                bodyReadable || trustedInlineContent,
                trustedInlineContent
        );
    }

    private String channelOccurrenceKey(TbInspirationChannelItem row, ChannelContext context) {
        if (row.getChannelId() != null && row.getChannelId() > 0) {
            return "channel:" + row.getChannelId();
        }
        TbInspirationChannel channel = context.channels().get(row.getChannelId());
        String channelKey = clean(channel == null ? "" : channel.getChannelKey());
        return channelKey.isBlank() ? "item:" + row.getId() : "channel-key:" + channelKey;
    }

    private HotspotItemVO toHotspotItemVO(TbHotspotItem item, TbInspirationChannelItem channelItem, ChannelContext context) {
        TbInspirationChannel channel = channelItem == null ? null : context.channels().get(channelItem.getChannelId());
        TbInspirationPlatform platform = platform(channel, context);
        String channelKey = channel == null ? "" : clean(channel.getChannelKey());
        String channelName = firstNotBlank(channel == null ? "" : channel.getChannelName(), channelKey);
        String platformKey = platform == null ? "" : clean(platform.getPlatformKey());
        String platformName = platform == null ? platformKey : clean(platform.getPlatformName());
        String clickUrl = channelItem == null ? "" : firstNotBlank(channelItem.getCanonicalUrl(), channelItem.getSourceUrl());
        Double heatScore = doubleValue(item.getHeatScore());
        String rawHeatText = channelItem == null ? "" : clean(channelItem.getCurrentRawHeatText());
        Double rawHeatValue = channelItem == null ? null : doubleValue(channelItem.getCurrentRawHeatValue());
        return HotspotItemVO.builder()
                .id(item.getId())
                .channelItemId(channelItem == null ? null : channelItem.getId())
                .hotspotKey(firstNotBlank(item.getHotspotKey(), item.getItemFingerprint(), "item:" + item.getId()))
                .channelItemKey(channelItem == null ? "" : channelItem.getChannelItemKey())
                .keyVersion(DEFAULT_KEY_VERSION)
                .title(item.getTitle())
                .translatedTitle(item.getTitle())
                .displayTitle(item.getTitle())
                .summary(item.getSummary())
                .source(channelName)
                .platformKey(platformKey)
                .platformName(platformName)
                .platformLogoUrl(platformLogoUrl(platform))
                .channelKey(channelKey)
                .channelName(channelName)
                .sourceHost("")
                .url(clickUrl)
                .clickUrl(clickUrl)
                .mobileUrl(clickUrl)
                .imageUrl(coverUrl(channelItem))
                .tags(List.of())
                .fitLabel("")
                .rawHeatText(rawHeatText)
                .rawHeatValue(rawHeatValue)
                .rankNo(channelItem == null ? null : channelItem.getCurrentRankNo())
                .heatScore(heatScore)
                .sourceWeight(1D)
                .heatConfidence(1D)
                .heatReason("observation")
                .heatVersion(DEFAULT_HEAT_VERSION)
                .platformChannels(platformChannels(
                        channelItem,
                        channel,
                        platformKey,
                        platformName,
                        platformLogoUrl(platform),
                        channelName
                ))
                .heatEvidence(heatEvidence(channelItem))
                .timeEvidence(timeEvidence(channelItem, item))
                .coverEvidence(coverEvidence(channelItem))
                .fieldCoverage(null)
                .cacheStatus(HotspotCacheStatusEnum.FALLBACK.getValue())
                .partial(false)
                .trendStatus(HotspotTrendStatusEnum.normalizeOrDefault(item.getTrendStatus(), HotspotTrendStatusEnum.UNKNOWN.getValue()))
                .channelCoverageCount(item.getChannelCoverageCount())
                .timeLabel(formatTime(firstTime(channelItem == null ? null : channelItem.getPublishedTime(), item.getLastSeenTime())))
                .publishedAt(formatTime(channelItem == null ? null : channelItem.getPublishedTime()))
                .firstSeenAt(formatTime(item.getFirstSeenTime()))
                .lastSeenAt(formatTime(item.getLastSeenTime()))
                .build();
    }

    private List<HotspotItemVO.PlatformChannel> platformChannels(
            TbInspirationChannelItem channelItem,
            TbInspirationChannel channel,
            String platformKey,
            String platformName,
            String platformLogoUrl,
            String channelName
    ) {
        if (channelItem == null) {
            return List.of();
        }
        String channelKey = channel == null ? "" : clean(channel.getChannelKey());
        return List.of(HotspotItemVO.PlatformChannel.builder()
                .platformKey(platformKey)
                .platformName(platformName)
                .platformLogoUrl(platformLogoUrl)
                .channelKey(channelKey)
                .channelName(channelName)
                .boardKey(channel == null ? "" : clean(channel.getChannelKey()))
                .rankNo(channelItem.getCurrentRankNo())
                .rawHeatText(channelItem.getCurrentRawHeatText())
                .rawHeatValue(doubleValue(channelItem.getCurrentRawHeatValue()))
                .metricType("")
                .metricJson(clean(channelItem.getMetricJson()))
                .publishedAt(formatTime(channelItem.getPublishedTime()))
                .coverUrl(coverUrl(channelItem))
                .heatReason("channel_item")
                .build());
    }

    private HotspotItemVO.HeatEvidence heatEvidence(TbInspirationChannelItem channelItem) {
        return HotspotItemVO.HeatEvidence.builder()
                .rankNo(channelItem == null ? null : channelItem.getCurrentRankNo())
                .rawHeatText(channelItem == null ? "" : channelItem.getCurrentRawHeatText())
                .rawHeatValue(channelItem == null ? null : doubleValue(channelItem.getCurrentRawHeatValue()))
                .metricJson(channelItem == null ? "" : clean(channelItem.getMetricJson()))
                .sourceWeight(1D)
                .heatConfidence(1D)
                .heatReason("channel_item")
                .heatVersion(DEFAULT_HEAT_VERSION)
                .build();
    }

    private HotspotItemVO.TimeEvidence timeEvidence(TbInspirationChannelItem channelItem, TbHotspotItem item) {
        String publishedAt = formatTime(channelItem == null ? null : channelItem.getPublishedTime());
        String capturedAt = formatTime(item == null ? null : item.getLastSeenTime());
        return HotspotItemVO.TimeEvidence.builder()
                .displayTime(firstNotBlank(publishedAt, capturedAt))
                .displaySource(publishedAt.isBlank() ? "lastSeenAt" : "publishedAt")
                .publishedAt(publishedAt)
                .observedAt(capturedAt)
                .capturedAt(capturedAt)
                .build();
    }

    private HotspotItemVO.CoverEvidence coverEvidence(TbInspirationChannelItem channelItem) {
        String coverUrl = coverUrl(channelItem);
        return HotspotItemVO.CoverEvidence.builder()
                .coverUrl(coverUrl)
                .coverSource("channel_item")
                .coverConfidence(coverUrl.isBlank() ? 0D : 0.8D)
                .coverFallbackReason("")
                .build();
    }

    private HotspotListVO emptyList(int limit, int offset, HotspotListForm form, List<HotspotChannelVO> channels) {
        return HotspotListVO.builder()
                .ok(true)
                .items(List.of())
                .channels(channels)
                .hotspotInventory(HotspotInventoryVO.builder().currentCount(0L).filling(false).source(sourceFilter(form)).targetCount(limit).build())
                .pagination(HotspotPaginationVO.builder().limit(limit).offset(offset).total(0).nextOffset(offset).hasMore(false).build())
                .cacheStatus(HotspotCacheStatusEnum.EMPTY.getValue())
                .partial(false)
                .failedChannels(List.of())
                .refreshRecommended(true)
                .rateLimited(false)
                .channelHealthSummary(Map.of("channelCount", channels == null ? 0 : channels.size(), "itemCount", 0))
                .build();
    }

    private String sortAndPageSql(int limit, int offset) {
        int safeLimit = Math.max(1, Math.min(limit, MAX_LIMIT));
        int safeOffset = Math.max(0, offset);
        return "ORDER BY f_heat_score DESC NULLS LAST, f_last_seen_time DESC NULLS LAST, f_id DESC"
                + " limit " + safeLimit
                + " offset " + safeOffset;
    }

    /**
     * 统一搜索关键词的全角半角、兼容字符和空白，保证缓存、SQL 和前端展示使用同一语义。
     */
    private String normalizeSearchKeyword(String keyword) {
        String normalized = Normalizer.normalize(clean(keyword), Normalizer.Form.NFKC);
        return normalized.replaceAll("\\s+", " ").trim();
    }

    private String sourceFilter(HotspotListForm form) {
        if (form == null) {
            return "all";
        }
        if (positiveId(form.getChannelId()) != null) {
            return "channel:" + form.getChannelId();
        }
        if (positiveId(form.getPlatformId()) != null) {
            return "platform:" + form.getPlatformId();
        }
        return firstNotBlank(form.getChannelKey(), form.getPlatformKey(), "all");
    }

    private String latestSeen(List<TbHotspotItem> rows) {
        return (rows == null ? List.<TbHotspotItem>of() : rows).stream()
                .map(TbHotspotItem::getLastSeenTime)
                .filter(Objects::nonNull)
                .max(LocalDateTime::compareTo)
                .map(HotspotUtcTimeCodec::format)
                .orElse("");
    }

    private Map<Long, TbInspirationPlatform> platformsById(List<TbInspirationChannel> channels) {
        if (platformMapper == null || channels == null || channels.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = channels.stream()
                .map(TbInspirationChannel::getPlatformId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, TbInspirationPlatform> result = new HashMap<>();
        safeList(platformMapper.selectList(new LambdaQueryWrapper<TbInspirationPlatform>()
                .in(TbInspirationPlatform::getId, ids)))
                .forEach(platform -> result.put(platform.getId(), platform));
        return result;
    }

    private Map<Long, TbInspirationPlatform> activePlatformsById(List<TbInspirationChannel> channels) {
        if (platformMapper == null || channels == null || channels.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = channels.stream()
                .map(TbInspirationChannel::getPlatformId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, TbInspirationPlatform> result = new HashMap<>();
        safeList(platformMapper.selectList(new LambdaQueryWrapper<TbInspirationPlatform>()
                .in(TbInspirationPlatform::getId, ids)
                .eq(TbInspirationPlatform::getLifecycleStatus, "active")))
                .stream()
                .filter(platform -> "active".equals(clean(platform.getLifecycleStatus())))
                .forEach(platform -> result.put(platform.getId(), platform));
        return result;
    }

    private boolean isHotlistChannel(
            TbInspirationChannelItem channelItem,
            ChannelContext context
    ) {
        if (channelItem == null || context == null) {
            return false;
        }
        TbInspirationChannel channel = context.channels().get(channelItem.getChannelId());
        return channel != null && Boolean.TRUE.equals(channel.getHotlistEnabled());
    }
    private TbInspirationPlatform platform(TbInspirationChannel channel, ChannelContext context) {
        return channel == null ? null : context.platforms().get(channel.getPlatformId());
    }

    private String platformLogoUrl(TbInspirationPlatform platform) {
        if (platform == null) {
            return "";
        }
        if (assetUrlService == null) {
            return firstNotBlank(platform.getLogoSourceUrl(), platform.getLogoStorageKey());
        }
        return assetUrlService.resolve(platform.getLogoSourceUrl(), platform.getLogoStorageKey());
    }

    private String coverUrl(TbInspirationChannelItem channelItem) {
        return channelItem == null ? "" : firstNotBlank(channelItem.getCoverSourceUrl(), channelItem.getCoverStorageKey());
    }

    private String sourceLabel(TbInspirationChannel channel, String platformName) {
        String platform = clean(platformName);
        String name = clean(channel == null ? "" : channel.getChannelName());
        if (platform.isBlank()) {
            return name;
        }
        if (name.isBlank() || platform.equals(name)) {
            return platform;
        }
        return platform + " · " + name;
    }

    private LocalDateTime firstTime(LocalDateTime... values) {
        if (values == null) {
            return null;
        }
        for (LocalDateTime value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private <T> List<T> safeList(List<T> rows) {
        return rows == null ? List.of() : rows;
    }

    private int clamp(Integer value, int fallback, int max) {
        int safeValue = value == null ? fallback : value;
        return Math.max(1, Math.min(safeValue, max));
    }

    private Long positiveId(Long value) {
        return value != null && value > 0 ? value : null;
    }

    private String normalizedFilterKey(String value) {
        String key = clean(value);
        return "all".equalsIgnoreCase(key) ? "" : key;
    }

    private Long longValue(String value) {
        try {
            String text = clean(value);
            return text.isBlank() ? null : Long.parseLong(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private long safeLong(Long value) {
        return value == null ? 0L : value;
    }

    private Double doubleValue(BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }

    private String formatTime(LocalDateTime value) {
        return HotspotUtcTimeCodec.format(value);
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

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }

    private LocalDateTime currentTime() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private record ChannelContext(
            Map<Long, TbInspirationChannel> channels,
            Map<Long, TbInspirationPlatform> platforms
    ) {
        private static ChannelContext empty() {
            return new ChannelContext(Map.of(), Map.of());
        }
    }

    private record GlobalSourceContext(
            Map<Long, TbInspirationChannelItem> representatives,
            ChannelContext channelContext
    ) {
    }
}
