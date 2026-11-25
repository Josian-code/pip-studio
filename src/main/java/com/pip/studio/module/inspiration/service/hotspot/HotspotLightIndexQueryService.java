package com.pip.studio.module.inspiration.service.hotspot;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotCacheStatusEnum;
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
import com.pip.studio.module.inspiration.model.vo.HotspotDetailVO;
import com.pip.studio.module.inspiration.model.vo.HotspotInventoryVO;
import com.pip.studio.module.inspiration.model.vo.HotspotItemVO;
import com.pip.studio.module.inspiration.model.vo.HotspotListVO;
import com.pip.studio.module.inspiration.model.vo.HotspotPaginationVO;
import com.pip.studio.module.inspiration.service.ops.HotspotUtcTimeCodec;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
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
    private final HotspotReadModelAssembler readModelAssembler;
    private final Clock clock;

    public HotspotLightIndexQueryService(
            TbHotspotItemMapper itemMapper,
            TbInspirationIndustryRelationMapper itemIndustryMapper,
            TbInspirationChannelMapper channelMapper,
            TbInspirationChannelItemMapper channelItemMapper,
            TbInspirationIndustryMapper industryMapper,
            TbInspirationPlatformMapper platformMapper,
            HotspotReadModelAssembler readModelAssembler,
            Clock clock
    ) {
        this.itemMapper = itemMapper;
        this.itemIndustryMapper = itemIndustryMapper;
        this.channelMapper = channelMapper;
        this.channelItemMapper = channelItemMapper;
        this.industryMapper = industryMapper;
        this.platformMapper = platformMapper;
        this.readModelAssembler = readModelAssembler;
        this.clock = clock == null ? Clock.systemUTC() : clock;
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
            String industryKey = normalizedFilterKey(safeForm.getIndustryKey());
            total = safeLong(itemMapper.countGlobalHotspots(
                    industryKey,
                    safeForm.getPublishedStart(),
                    safeForm.getPublishedEnd(),
                    cutoffTime
            ));
            rows = itemMapper.listGlobalHotspots(
                    industryKey,
                    safeForm.getPublishedStart(),
                    safeForm.getPublishedEnd(),
                    cutoffTime,
                    limit,
                    offset
            );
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
        boolean pageOrderIsGlobalHeatRank = pageOrderIsGlobalHeatRank(safeForm);
        Map<Long, HotspotHeatRankRow> globalHeatById = pageOrderIsGlobalHeatRank
                ? Map.of()
                : globalHeatById(rows);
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
            items.add(readModelAssembler.toHotspotItem(
                            item,
                            sourceContext.representatives().get(item.getId()),
                            sourceContext.channelContext()
                    )
                    .toBuilder()
                    .sourceLabels(sourceContext.sourceLabels().getOrDefault(item.getId(), List.of()))
                    .heatRankNo(pageOrderIsGlobalHeatRank || globalHeat == null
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

    private boolean pageOrderIsGlobalHeatRank(HotspotListForm form) {
        if (form == null) {
            return true;
        }
        String industryKey = normalizedFilterKey(form.getIndustryKey());
        return clean(form.getKeyword()).isBlank()
                && (industryKey.isBlank() || "all".equals(industryKey))
                && form.getPublishedStart() == null
                && form.getPublishedEnd() == null;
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
        HotspotReadContext channelContext = channelContext(channelItemsById.values().stream().toList());
        List<HotspotItemVO> items = new ArrayList<>(channelRows.size());
        for (int index = 0; index < channelRows.size(); index++) {
            HotspotChannelItemRow row = channelRows.get(index);
            HotspotItemVO item = readModelAssembler.toChannelHotspotItem(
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
        List<TbInspirationChannelItem> channelItems = channelItemsForItem(item);
        HotspotReadContext sourceContext = channelContext(channelItems);
        channelItems = channelItems.stream()
                .filter(channelItem -> isHotlistChannel(channelItem, sourceContext))
                .toList();
        HotspotReadContext channelContext = sourceContext;
        TbInspirationChannelItem primary = representativeChannelItem(item, channelItems);
        List<HotspotDetailIndustryVO> industries = detailIndustries(itemId);
        return HotspotDetailVO.of(
                readModelAssembler.toHotspotItem(item, primary, channelContext)
                        .toBuilder()
                        .industries(industries)
                        .build(),
                industries,
                readModelAssembler.toChannelOccurrences(channelItems, channelContext, CURRENT_SOURCE_ORDER)
        );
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
        Map<Long, TbInspirationPlatform> platforms = visiblePlatformsById(channels);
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
                        .label(readModelAssembler.sourceLabel(channel, platformName))
                        .platformKey(platformKey)
                        .platformName(platformName)
                        .platformLogoUrl(readModelAssembler.platformLogoUrl(platform))
                        .region(clean(channel.getRegionOverride()))
                        .language(clean(channel.getLanguageOverride()))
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
            return new GlobalSourceContext(Map.of(), Map.of(), HotspotReadContext.empty());
        }
        List<Long> ids = rows.stream()
                .flatMap(item -> sourceChannelItemIds(item).stream())
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return new GlobalSourceContext(Map.of(), Map.of(), HotspotReadContext.empty());
        }
        List<TbInspirationChannelItem> sourceItems = safeList(channelItemMapper.selectList(
                new LambdaQueryWrapper<TbInspirationChannelItem>()
                        .in(TbInspirationChannelItem::getId, ids)
        ));
        HotspotReadContext context = channelContext(sourceItems);
        Map<Long, TbInspirationChannelItem> sourceItemsById = new HashMap<>();
        sourceItems.stream()
                .filter(item -> isHotlistChannel(item, context))
                .forEach(row -> sourceItemsById.put(row.getId(), row));
        Map<Long, TbInspirationChannelItem> result = new LinkedHashMap<>();
        Map<Long, List<String>> sourceLabels = new HashMap<>();
        rows.forEach(item -> {
            List<TbInspirationChannelItem> candidates = sourceChannelItemIds(item).stream()
                    .map(sourceItemsById::get)
                    .filter(candidate -> candidate != null)
                    .toList();
            TbInspirationChannelItem representative = representativeChannelItem(item, candidates);
            sourceLabels.put(item.getId(), candidates.stream()
                    .map(TbInspirationChannelItem::getChannelId)
                    .distinct()
                    .map(context.channels()::get)
                    .map(channel -> {
                        TbInspirationPlatform platform = context.platforms().get(channel.getPlatformId());
                        return readModelAssembler.sourceLabel(channel, platform == null ? "" :
                                JsonPayloads.blankDefault(platform.getPlatformName(), platform.getPlatformKey()));
                    })
                    .filter(label -> !label.isBlank())
                    .toList());
            if (representative != null) {
                result.put(item.getId(), representative);
            }
        });
        return new GlobalSourceContext(result, sourceLabels, context);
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

    private HotspotReadContext channelContext(List<TbInspirationChannelItem> channelItems) {
        if (channelMapper == null || channelItems == null || channelItems.isEmpty()) {
            return HotspotReadContext.empty();
        }
        List<Long> channelIds = channelItems.stream()
                .map(TbInspirationChannelItem::getChannelId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (channelIds.isEmpty()) {
            return HotspotReadContext.empty();
        }
        Map<Long, TbInspirationChannel> channels = new HashMap<>();
        List<TbInspirationChannel> channelRows = safeList(channelMapper.selectList(
                new LambdaQueryWrapper<TbInspirationChannel>().in(TbInspirationChannel::getId, channelIds)
        ));
        channelRows.forEach(channel -> channels.put(channel.getId(), channel));
        return new HotspotReadContext(channels, platformsById(channelRows));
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

    private Map<Long, TbInspirationPlatform> visiblePlatformsById(List<TbInspirationChannel> channels) {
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
                .eq(TbInspirationPlatform::getCatalogVisible, true)))
                .stream()
                .filter(platform -> Boolean.TRUE.equals(platform.getCatalogVisible()))
                .forEach(platform -> result.put(platform.getId(), platform));
        return result;
    }

    private boolean isHotlistChannel(
            TbInspirationChannelItem channelItem,
            HotspotReadContext context
    ) {
        if (channelItem == null || context == null) {
            return false;
        }
        TbInspirationChannel channel = context.channels().get(channelItem.getChannelId());
        return channel != null && Boolean.TRUE.equals(channel.getHotlistEnabled());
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

    private record GlobalSourceContext(
            Map<Long, TbInspirationChannelItem> representatives,
            Map<Long, List<String>> sourceLabels,
            HotspotReadContext channelContext
    ) {
    }
}
