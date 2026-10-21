package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.enums.HotspotCacheStatusEnum;
import com.pip.studio.common.enums.HotspotTimeRangeEnum;
import com.pip.studio.common.enums.HotspotTrendStatusEnum;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.entity.TbInspirationItemObservation;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotHeatRankRow;
import com.pip.studio.module.inspiration.model.form.HotspotTrendForm;
import com.pip.studio.module.inspiration.model.vo.HotspotTrendSnapshotVO;
import com.pip.studio.module.inspiration.model.vo.HotspotTrendVO;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.inspiration.service.ops.HotspotRedisKeyPolicy;
import com.pip.studio.module.inspiration.service.ops.HotspotUtcTimeCodec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import com.pip.studio.config.redis.RedisConstant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 热点短窗口趋势服务，负责向 Redis 追加趋势点并读取折线数据。
 */
@Service
public class HotspotTrendService {

    // 当前热点热度算法展示版本。
    private static final String DEFAULT_HEAT_VERSION =
            HotspotTrendSnapshotCalculator.HEAT_ALGORITHM_VERSION;
    // 正常命中榜单的观测状态。
    private static final String OBSERVATION_OBSERVED = "observed";
    // 未在本次完整榜单中出现的观测状态。
    private static final String OBSERVATION_OFF_BOARD = "off_board";
    // 已超过权威快照陈旧窗口的观测状态。
    private static final String OBSERVATION_STALE = "stale";
    // 已结束趋势跟踪的观测状态。
    private static final String OBSERVATION_EXPIRED = "expired";
    // 来源明确删除条目的观测状态。
    private static final String OBSERVATION_DELETED = "deleted";
    // 来源明确撤回条目的观测状态。
    private static final String OBSERVATION_RETRACTED = "retracted";
    // 全部平台趋势使用全网统一热度排名。
    private static final String RANK_SCOPE_GLOBAL = "global";
    // 具体平台热榜趋势使用当前渠道范围内的统一热度排名。
    private static final String RANK_SCOPE_CHANNEL = "channel";

    private static final Duration TREND_VIEW_TTL = Duration.ofSeconds(15);

    private final HotspotCacheService cacheService;
    private final HotspotItemIdentityService itemIdentityService;
    private final TbInspirationItemObservationMapper observationMapper;
    private final TbHotspotItemMapper hotspotItemMapper;
    private Clock clock = Clock.systemUTC();

    @Autowired
    public HotspotTrendService(
            HotspotCacheService cacheService,
            HotspotItemIdentityService itemIdentityService,
            TbInspirationItemObservationMapper observationMapper,
            TbHotspotItemMapper hotspotItemMapper
    ) {
        this.cacheService = cacheService;
        this.itemIdentityService = itemIdentityService;
        this.observationMapper = observationMapper;
        this.hotspotItemMapper = hotspotItemMapper;
    }

    public HotspotTrendService(
            HotspotCacheService cacheService,
            HotspotItemIdentityService itemIdentityService,
            TbInspirationItemObservationMapper observationMapper
    ) {
        this(cacheService, itemIdentityService, observationMapper, null);
    }

    public HotspotTrendService(HotspotCacheService cacheService, HotspotItemIdentityService itemIdentityService) {
        this(cacheService, itemIdentityService, null, null);
    }

    /**
     * 注入统一 UTC 时钟，保证趋势点和查询窗口不依赖服务器默认时区。
     *
     * @param clock 系统时钟
     */
    @Autowired(required = false)
    public void setClock(Clock clock) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    /**
     * 追加一个热点趋势点到 6h、24h、7d 三个短窗口。
     *
     * @param input 趋势点输入
     */
    public void appendPoint(TrendPointInput input) {
        if (input == null || isBlank(input.hotspotKey())) {
            return;
        }
        for (String timeRange : HotspotTimeRangeEnum.trendValues()) {
            appendPoint(input, timeRange);
        }
    }

    /**
     * 查询热点短窗口趋势，支持按热点稳定 key 或热点条目 ID 定位 Redis 趋势。
     *
     * @param form 趋势查询参数
     * @return 趋势响应
     */
    public HotspotTrendVO trend(HotspotTrendForm form) {
        HotspotTrendForm safeForm = form == null ? new HotspotTrendForm() : form;
        TbHotspotItem item = itemIdentityService.resolveRequired(
                safeForm.getItemId(),
                safeForm.getHotspotKey(),
                safeForm.getChannelKey(),
                safeForm.getUrl()
        );
        String hotspotKey = firstNotBlank(safeForm.getHotspotKey(), item.getHotspotKey(), item.getItemFingerprint());
        String rankScope = normalizeRankScope(safeForm.getRankScope(), safeForm.getChannelKey());
        String rankChannelKey = RANK_SCOPE_CHANNEL.equals(rankScope) ? clean(safeForm.getChannelKey()) : "";
        return cachedTrend(item, hotspotKey, safeForm.getTimeRange(), rankScope, rankChannelKey);
    }

    /**
     * 查询热点短窗口趋势。
     *
     * @param hotspotKey 热点稳定 key
     * @param timeRange  时间范围，6h/24h/7d
     * @return 趋势响应
     */
    public HotspotTrendVO trend(String hotspotKey, String timeRange) {
        String safeHotspotKey = clean(hotspotKey);
        String safeRange = HotspotTimeRangeEnum.normalizeTrendValue(timeRange);
        if (safeHotspotKey.isBlank()) {
            return emptyTrend(safeHotspotKey, safeRange);
        }
        TbHotspotItem item = itemIdentityService.resolveOptional(null, safeHotspotKey, null, null).orElse(null);
        return cachedTrend(item, safeHotspotKey, safeRange, RANK_SCOPE_GLOBAL, "");
    }

    private HotspotTrendVO cachedTrend(TbHotspotItem item, String hotspotKey, String range,
                                      String rankScope, String channelKey) {
        String safeRange = HotspotTimeRangeEnum.normalizeTrendValue(range);
        if (item == null || item.getId() == null) {
            return RANK_SCOPE_CHANNEL.equals(rankScope) ? emptyTrend(hotspotKey, safeRange, rankScope)
                    : trendFromCache(hotspotKey, safeRange);
        }
        String hash = cacheService.queryHash(Map.of("itemId", item.getId(), "hotspotKey", hotspotKey,
                "range", safeRange, "scope", rankScope, "channel", channelKey));
        // hash 失败不共享不完整的 key。
        if (isBlank(hash)) {
            return buildTrend(item, hotspotKey, safeRange, rankScope, channelKey);
        }
        return cacheService.getOrBuild(RedisConstant.HOTSPOT_TREND_VIEW_CACHE + hash,
                HotspotRedisKeyPolicy.cacheBuildLockKey("trend:" + hash), HotspotTrendVO.class, TREND_VIEW_TTL,
                () -> buildTrend(item, hotspotKey, safeRange, rankScope, channelKey));
    }

    private HotspotTrendVO buildTrend(TbHotspotItem item, String hotspotKey, String range,
                                     String rankScope, String channelKey) {
        HotspotTrendVO dbTrend = trendFromObservation(item, hotspotKey, range, rankScope, channelKey);
        if (Boolean.FALSE.equals(dbTrend.getEmpty())) {
            return dbTrend;
        }
        return RANK_SCOPE_CHANNEL.equals(rankScope)
                ? emptyTrend(hotspotKey, range, rankScope) : trendFromCache(hotspotKey, range);
    }

    private HotspotTrendVO trendFromCache(String hotspotKey, String timeRange) {
        String safeRange = HotspotTimeRangeEnum.normalizeTrendValue(timeRange);
        return cacheService.getJson(key(safeRange, hotspotKey), TrendCachePayload.class)
                .filter(payload -> payload.points() != null && !payload.points().isEmpty())
                .map(payload -> toTrendVO(hotspotKey, safeRange, payload.points()))
                .orElseGet(() -> emptyTrend(hotspotKey, safeRange, RANK_SCOPE_GLOBAL));
    }

    private HotspotTrendVO trendFromObservation(
            TbHotspotItem item,
            String hotspotKey,
            String timeRange,
            String rankScope,
            String channelKey
    ) {
        String safeRange = HotspotTimeRangeEnum.normalizeTrendValue(timeRange);
        String safeRankScope = normalizeRankScope(rankScope, channelKey);
        String safeHotspotKey = firstNotBlank(hotspotKey, item == null ? "" : item.getHotspotKey());
        if (item == null || item.getId() == null) {
            return emptyTrend(safeHotspotKey, safeRange, safeRankScope);
        }
        List<TbInspirationItemObservation> rows = observationMapper == null
                ? List.of()
                : chronologicalRows(observationMapper.listTrendObservations(
                        item.getId(),
                        RANK_SCOPE_CHANNEL.equals(safeRankScope) ? clean(channelKey) : "",
                        trendSinceTime(safeRange),
                        HotspotTimeRangeEnum.trendMaxPoints(safeRange)
                ));
        List<HotspotTrendSnapshotVO> points = observationPoints(rows);
        points = appendCurrentFact(points, rows, item, safeRankScope, channelKey);
        if (points.isEmpty()) {
            return emptyTrend(safeHotspotKey, safeRange, safeRankScope);
        }
        HotspotTrendSnapshotVO latest = points.getLast();
        return HotspotTrendVO.builder()
                .hotspotKey(firstNotBlank(safeHotspotKey, item.getHotspotKey()))
                .timeRange(safeRange)
                .rankScope(safeRankScope)
                .trendStatus(latest.getTrendStatus())
                .surge(Boolean.TRUE.equals(latest.getSurge()))
                .surgeReason(clean(latest.getSurgeReason()))
                .heatVersion(DEFAULT_HEAT_VERSION)
                .cacheStatus(HotspotCacheStatusEnum.FALLBACK.getValue())
                .empty(false)
                .points(points)
                .build();
    }

    private List<TbInspirationItemObservation> chronologicalRows(List<TbInspirationItemObservation> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<TbInspirationItemObservation> chronological = new ArrayList<>(rows);
        Collections.reverse(chronological);
        return chronological;
    }

    private List<HotspotTrendSnapshotVO> observationPoints(List<TbInspirationItemObservation> rows) {
        List<HotspotTrendSnapshotVO> points = new ArrayList<>();
        TbInspirationItemObservation previous = null;
        BigDecimal previousHeat = null;
        Integer previousHeatRankNo = null;
        for (TbInspirationItemObservation row : rows) {
            BigDecimal heatScore = row == null ? null : row.getHeatScore();
            if (heatScore == null) {
                continue;
            }
            BigDecimal heatDeltaValue = previousHeat == null
                    ? BigDecimal.ZERO
                    : heatScore.subtract(previousHeat);
            double heatDelta = heatDeltaValue.doubleValue();
            String lifecycleStatus = normalizeObservationStatus(row.getObservationStatus());
            String trendStatus = switch (lifecycleStatus) {
                case OBSERVATION_EXPIRED, OBSERVATION_DELETED, OBSERVATION_RETRACTED ->
                        HotspotTrendStatusEnum.EXPIRED.getValue();
                default -> previous == null
                        ? HotspotTrendStatusEnum.NEW.getValue()
                        : HotspotTrendStatusEnum.statusByHeatDelta(heatDelta);
            };
            boolean surge = previous != null && HotspotTrendStatusEnum.isSurgeHeatDelta(heatDelta);
            Integer heatRankNo = positiveRank(row.getHeatRankNo());
            int heatRankDelta = rankDelta(previousHeatRankNo, heatRankNo);
            points.add(toPointVO(row, heatScore, heatDelta, heatRankNo, heatRankDelta, trendStatus, surge));
            previous = row;
            previousHeat = heatScore;
            previousHeatRankNo = heatRankNo;
        }
        return List.copyOf(points);
    }

    private void appendPoint(TrendPointInput input, String range) {
        String key = key(range, input.hotspotKey());
        TrendCachePayload payload = cacheService.getJson(key, TrendCachePayload.class)
                .orElse(new TrendCachePayload(List.of()));
        List<TrendCachePoint> points = new ArrayList<>(payload.points() == null ? List.of() : payload.points());
        TrendCachePoint previous = points.isEmpty() ? null : points.getLast();
        points.add(nextPoint(input, previous));
        trim(points, HotspotTimeRangeEnum.trendMaxPoints(range));
        cacheService.setJson(key, new TrendCachePayload(List.copyOf(points)), HotspotTimeRangeEnum.trendTtl(range));
    }

    private TrendCachePoint nextPoint(TrendPointInput input, TrendCachePoint previous) {
        double heatScore = input.heatScore() == null ? 0D : input.heatScore();
        double heatDelta = input.heatDelta() == null
                ? heatScore - (previous == null || previous.heatScore() == null ? heatScore : previous.heatScore())
                : input.heatDelta();
        String trendStatus = HotspotTrendStatusEnum.normalizePersistableOrDefault(
                firstNotBlank(input.trendStatus(), HotspotTrendStatusEnum.statusByHeatDelta(heatDelta)),
                HotspotTrendStatusEnum.STABLE.getValue()
        );
        boolean surge = HotspotTrendStatusEnum.isSurgeHeatDelta(heatDelta);
        String surgeReason = surge ? "heat delta " + compactDouble(heatDelta) + " in short trend window" : "";
        return new TrendCachePoint(
                HotspotUtcTimeCodec.normalize(firstNotBlank(
                        input.capturedAt(),
                        HotspotUtcTimeCodec.format(currentTime())
                )),
                clean(input.channelKey()),
                input.heatRankNo(),
                input.rawHeatValue(),
                heatScore,
                heatDelta,
                input.rankDelta(),
                trendStatus,
                surge,
                surgeReason,
                firstNotBlank(input.heatVersion(), DEFAULT_HEAT_VERSION),
                normalizeObservationStatus(input.observationStatus()),
                clean(input.observationReason()),
                safeMissCount(input.missCount())
        );
    }

    private HotspotTrendVO toTrendVO(String hotspotKey, String timeRange, List<TrendCachePoint> points) {
        TrendCachePoint latest = points.getLast();
        return HotspotTrendVO.builder()
                .hotspotKey(hotspotKey)
                .timeRange(timeRange)
                .rankScope(RANK_SCOPE_GLOBAL)
                .trendStatus(HotspotTrendStatusEnum.normalizeOrDefault(latest.trendStatus(), HotspotTrendStatusEnum.UNKNOWN.getValue()))
                .surge(Boolean.TRUE.equals(latest.surge()))
                .surgeReason(clean(latest.surgeReason()))
                .heatVersion(firstNotBlank(latest.heatVersion(), DEFAULT_HEAT_VERSION))
                .cacheStatus(HotspotCacheStatusEnum.FRESH.getValue())
                .empty(false)
                .points(points.stream().map(this::toPointVO).toList())
                .build();
    }

    private HotspotTrendSnapshotVO toPointVO(TrendCachePoint point) {
        return HotspotTrendSnapshotVO.builder()
                .capturedAt(HotspotUtcTimeCodec.normalize(point.capturedAt()))
                .channelKey(point.channelKey())
                .heatRankNo(point.heatRankNo())
                .rawHeatValue(point.rawHeatValue())
                .heatScore(point.heatScore())
                .heatDelta(point.heatDelta())
                .rankDelta(point.rankDelta())
                .trendStatus(HotspotTrendStatusEnum.normalizeOrDefault(point.trendStatus(), HotspotTrendStatusEnum.UNKNOWN.getValue()))
                .observationStatus(normalizeObservationStatus(point.observationStatus()))
                .observationReason(clean(point.observationReason()))
                .missCount(safeMissCount(point.missCount()))
                .surge(point.surge())
                .surgeReason(point.surgeReason())
                .heatVersion(point.heatVersion())
                .build();
    }

    private HotspotTrendSnapshotVO toPointVO(
            TbInspirationItemObservation observation,
            BigDecimal heatScore,
            double heatDelta,
            Integer heatRankNo,
            int heatRankDelta,
            String trendStatus,
            boolean surge
    ) {
        return HotspotTrendSnapshotVO.builder()
                .capturedAt(HotspotUtcTimeCodec.format(observation.getCapturedTime()))
                .channelKey("")
                .heatRankNo(heatRankNo)
                .rawHeatValue(doubleValue(observation.getRawHeatValue()))
                .rawHeatText(clean(observation.getRawHeatText()))
                .metricJson(clean(observation.getMetricJson()))
                .heatScore(doubleValue(heatScore))
                .heatDelta(heatDelta)
                .rankDelta(heatRankDelta)
                .trendStatus(trendStatus)
                .observationStatus(normalizeObservationStatus(observation.getObservationStatus()))
                .observationReason(clean(observation.getObservationReason()))
                .missCount(safeMissCount(observation.getMissCount()))
                .surge(surge)
                .surgeReason(surge ? "heat delta " + compactDouble(heatDelta) + " between consecutive observations" : "")
                .heatVersion(DEFAULT_HEAT_VERSION)
                .build();
    }

    private HotspotTrendVO emptyTrend(String hotspotKey, String timeRange) {
        return emptyTrend(hotspotKey, timeRange, RANK_SCOPE_GLOBAL);
    }

    private HotspotTrendVO emptyTrend(String hotspotKey, String timeRange, String rankScope) {
        return HotspotTrendVO.builder()
                .hotspotKey(hotspotKey)
                .timeRange(timeRange)
                .rankScope(normalizeRankScope(rankScope, ""))
                .trendStatus(HotspotTrendStatusEnum.UNKNOWN.getValue())
                .surge(false)
                .surgeReason("")
                .heatVersion(DEFAULT_HEAT_VERSION)
                .cacheStatus(HotspotCacheStatusEnum.EMPTY.getValue())
                .empty(true)
                .points(List.of())
                .build();
    }

    private void trim(List<TrendCachePoint> points, int maxPoints) {
        while (points.size() > maxPoints) {
            points.removeFirst();
        }
    }

    private String key(String range, String hotspotKey) {
        return HotspotRedisKeyPolicy.trendKey(range, hotspotKey);
    }

    private String compactDouble(double value) {
        if (Math.rint(value) == value) {
            return String.valueOf((long) value);
        }
        return String.valueOf(value);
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
        return value == null ? "" : value.trim();
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String normalizeObservationStatus(String value) {
        return switch (clean(value)) {
            case OBSERVATION_OFF_BOARD -> OBSERVATION_OFF_BOARD;
            case OBSERVATION_STALE -> OBSERVATION_STALE;
            case OBSERVATION_EXPIRED -> OBSERVATION_EXPIRED;
            case OBSERVATION_DELETED -> OBSERVATION_DELETED;
            case OBSERVATION_RETRACTED -> OBSERVATION_RETRACTED;
            default -> OBSERVATION_OBSERVED;
        };
    }

    private int safeMissCount(Integer value) {
        return Math.max(value == null ? 0 : value, 0);
    }

    private List<HotspotTrendSnapshotVO> appendCurrentFact(
            List<HotspotTrendSnapshotVO> points,
            List<TbInspirationItemObservation> rows,
            TbHotspotItem hotspotItem,
            String rankScope,
            String channelKey
    ) {
        CurrentTrendFact fact = currentTrendFact(hotspotItem, rankScope, channelKey);
        if (fact == null || fact.heatScore() == null) {
            return points == null ? List.of() : points;
        }
        List<HotspotTrendSnapshotVO> result = new ArrayList<>(points == null ? List.of() : points);
        LocalDateTime latestObservationTime = rows == null || rows.isEmpty()
                ? null
                : rows.getLast().getCapturedTime();
        LocalDateTime capturedAt = fact.capturedAt();
        if (latestObservationTime != null && (capturedAt == null || capturedAt.isBefore(latestObservationTime))) {
            capturedAt = latestObservationTime;
        }
        capturedAt = capturedAt == null ? currentTime() : capturedAt;
        String capturedAtText = HotspotUtcTimeCodec.format(capturedAt);
        if (!result.isEmpty() && capturedAtText.equals(result.getLast().getCapturedAt())) {
            result.removeLast();
        }
        HotspotTrendSnapshotVO previous = result.isEmpty() ? null : result.getLast();
        double previousHeat = previous == null || previous.getHeatScore() == null
                ? fact.heatScore().doubleValue()
                : previous.getHeatScore();
        double heatDelta = fact.heatScore().doubleValue() - previousHeat;
        String lifecycle = normalizeObservationStatus(fact.observationStatus());
        String trendStatus = switch (lifecycle) {
            case OBSERVATION_EXPIRED, OBSERVATION_DELETED, OBSERVATION_RETRACTED ->
                    HotspotTrendStatusEnum.EXPIRED.getValue();
            default -> previous == null
                    ? HotspotTrendStatusEnum.NEW.getValue()
                    : HotspotTrendStatusEnum.statusByHeatDelta(heatDelta);
        };
        boolean surge = previous != null && HotspotTrendStatusEnum.isSurgeHeatDelta(heatDelta);
        Integer currentHeatRankNo = positiveRank(fact.heatRankNo());
        int heatRankDelta = rankDelta(
                previous == null ? null : positiveRank(previous.getHeatRankNo()),
                currentHeatRankNo
        );
        result.add(HotspotTrendSnapshotVO.builder()
                .capturedAt(capturedAtText)
                .channelKey(fact.channelKey())
                .heatRankNo(currentHeatRankNo)
                .rawHeatValue(doubleValue(fact.rawHeatValue()))
                .rawHeatText(clean(fact.rawHeatText()))
                .metricJson(clean(fact.metricJson()))
                .heatScore(fact.heatScore().doubleValue())
                .heatDelta(heatDelta)
                .rankDelta(heatRankDelta)
                .trendStatus(trendStatus)
                .observationStatus(lifecycle)
                .observationReason("current_fact")
                .missCount(0)
                .surge(surge)
                .surgeReason(surge ? "heat delta " + compactDouble(heatDelta) + " to current fact" : "")
                .heatVersion(DEFAULT_HEAT_VERSION)
                .build());
        return List.copyOf(result);
    }

    private CurrentTrendFact currentTrendFact(TbHotspotItem hotspotItem, String rankScope, String channelKey) {
        if (hotspotItem == null) {
            return null;
        }
        return new CurrentTrendFact(
                hotspotItem.getHeatScore(),
                latestTime(hotspotItem.getLastSeenTime(), hotspotItem.getHeatScoreTime()),
                clean(channelKey),
                currentHeatRankNo(hotspotItem, rankScope, channelKey),
                null,
                "",
                "",
                hotspotItem.getDisplayStatus()
        );
    }

    private LocalDateTime latestTime(LocalDateTime left, LocalDateTime right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return left.isAfter(right) ? left : right;
    }

    private LocalDateTime trendSinceTime(String range) {
        String safeRange = HotspotTimeRangeEnum.normalizeTrendValue(range);
        LocalDateTime now = currentTime();
        return switch (safeRange) {
            case "6h" -> now.minusHours(6);
            case "7d" -> now.minusDays(7);
            default -> now.minusHours(24);
        };
    }

    private Integer currentHeatRankNo(TbHotspotItem hotspotItem, String rankScope, String channelKey) {
        if (hotspotItemMapper == null || hotspotItem == null || hotspotItem.getId() == null) {
            return null;
        }
        if (RANK_SCOPE_CHANNEL.equals(normalizeRankScope(rankScope, channelKey)) && !clean(channelKey).isBlank()) {
            return positiveRank(hotspotItemMapper.findChannelHeatRankNo(
                    hotspotItem.getId(),
                    clean(channelKey),
                    currentTime().minusDays(7)
            ));
        }
        return hotspotItemMapper.listGlobalHeatRanks(
                        List.of(hotspotItem.getId()),
                        currentTime().minusDays(7)
                ).stream()
                .filter(row -> row != null && hotspotItem.getId().equals(row.getHotspotItemId()))
                .map(HotspotHeatRankRow::getHeatRankNo)
                .map(this::positiveRank)
                .findFirst()
                .orElse(null);
    }

    private String normalizeRankScope(String rankScope, String channelKey) {
        if (RANK_SCOPE_CHANNEL.equals(clean(rankScope)) && !clean(channelKey).isBlank()) {
            return RANK_SCOPE_CHANNEL;
        }
        return RANK_SCOPE_GLOBAL;
    }

    private Integer positiveRank(Integer value) {
        return value == null || value <= 0 ? null : value;
    }

    private int rankDelta(Integer previous, Integer current) {
        return previous == null || current == null ? 0 : previous - current;
    }

    private Double doubleValue(java.math.BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }

    private record CurrentTrendFact(
            BigDecimal heatScore,
            LocalDateTime capturedAt,
            String channelKey,
            Integer heatRankNo,
            BigDecimal rawHeatValue,
            String rawHeatText,
            String metricJson,
            String observationStatus
    ) {
    }

    private LocalDateTime currentTime() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    public record TrendPointInput(
            String hotspotKey,
            String channelKey,
            String capturedAt,
            Integer heatRankNo,
            Double rawHeatValue,
            Double heatScore,
            Double heatDelta,
            Integer rankDelta,
            String trendStatus,
            String heatVersion,
            String observationStatus,
            String observationReason,
            Integer missCount
    ) {
        public TrendPointInput(
                String hotspotKey,
                String channelKey,
                String capturedAt,
                Integer heatRankNo,
                Double rawHeatValue,
                Double heatScore,
                Double heatDelta,
                Integer rankDelta,
                String trendStatus,
                String heatVersion
        ) {
            this(
                    hotspotKey,
                    channelKey,
                    capturedAt,
                    heatRankNo,
                    rawHeatValue,
                    heatScore,
                    heatDelta,
                    rankDelta,
                    trendStatus,
                    heatVersion,
                    OBSERVATION_OBSERVED,
                    "",
                    0
            );
        }
    }

    public record TrendCachePayload(List<TrendCachePoint> points) {
    }

    public record TrendCachePoint(
            String capturedAt,
            String channelKey,
            Integer heatRankNo,
            Double rawHeatValue,
            Double heatScore,
            Double heatDelta,
            Integer rankDelta,
            String trendStatus,
            Boolean surge,
            String surgeReason,
            String heatVersion,
            String observationStatus,
            String observationReason,
            Integer missCount
    ) {
        public TrendCachePoint(
                String capturedAt,
                String channelKey,
                Integer heatRankNo,
                Double rawHeatValue,
                Double heatScore,
                Double heatDelta,
                Integer rankDelta,
                String trendStatus,
                Boolean surge,
                String surgeReason,
                String heatVersion
        ) {
            this(
                    capturedAt,
                    channelKey,
                    heatRankNo,
                    rawHeatValue,
                    heatScore,
                    heatDelta,
                    rankDelta,
                    trendStatus,
                    surge,
                    surgeReason,
                    heatVersion,
                    OBSERVATION_OBSERVED,
                    "",
                    0
            );
        }
    }
}
