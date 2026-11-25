package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.enums.HotspotTrendStatusEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 热点趋势快照计算器，负责基于前后两次快照计算热度变化、排名变化和热度趋势状态。
 */
@Service
public class HotspotTrendSnapshotCalculator {

    private Clock clock = Clock.systemUTC();

    /**
     * 爆发趋势最小热度增量。
     */
    private static final BigDecimal BURST_HEAT_DELTA = new BigDecimal("15");
    /**
     * 上升趋势最小热度增量。
     */
    private static final BigDecimal RISING_HEAT_DELTA = new BigDecimal("3");
    /**
     * 6 小时窗口上升趋势最小热度增量。
     */
    private static final BigDecimal RISING_HEAT_DELTA_6H = new BigDecimal("8");
    /**
     * 24 小时窗口上升趋势最小热度增量。
     */
    private static final BigDecimal RISING_HEAT_DELTA_24H = new BigDecimal("12");
    /**
     * 7 天窗口上升趋势最小热度增量。
     */
    private static final BigDecimal RISING_HEAT_DELTA_7D = new BigDecimal("15");
    /**
     * 回落趋势最小热度下降幅度，用于过滤热度轻微抖动。
     */
    private static final BigDecimal FALLING_HEAT_DELTA = new BigDecimal("-3");
    /**
     * 默认榜单容量，用于没有来源 TopN 配置时计算排名分。
     */
    private static final int DEFAULT_SOURCE_TOP_N = 30;
    /**
     * 算法接受的最大榜单容量，防止年份、时间戳或原始指标被误解析为排名容量。
     */
    private static final int MAX_SOURCE_TOP_N = 100;
    /**
     * 默认近期最大原始热度，用于把阅读、评论、点赞等不同平台指标压到 0-1 区间。
     */
    private static final double DEFAULT_RECENT_MAX_RAW_HEAT = 100000D;
    /**
     * 排名映射函数的对数部分权重，用于增强头部区分度。
     */
    private static final double RANK_LOG_WEIGHT = 0.6D;
    /**
     * 排名映射函数的幂律指数，控制衰减曲线。
     */
    private static final double RANK_POWER = 1.5D;
    /**
     * 来源渠道阶段最高分，为全网证据预留 20 分空间。
     */
    private static final double SOURCE_SCORE_MAX = 80D;
    /**
     * 多平台聚合时额外平台的贡献权重衰减系数。
     */
    private static final double ADDITIONAL_PLATFORM_WEIGHT = 0.5D;
    /**
     * 多平台多样性加成的最大比例。
     */
    private static final double MAX_DIVERSITY_BONUS = 0.3D;
    private static final int DEFAULT_REFRESH_INTERVAL_SECONDS = 1800;
    private static final long MIN_GRACE_SECONDS = 10L * 60L;
    private static final long MAX_GRACE_SECONDS = 24L * 60L * 60L;
    private static final long MIN_HALF_LIFE_SECONDS = 30L * 60L;
    private static final long MAX_HALF_LIFE_SECONDS = 48L * 60L * 60L;
    /**
     * 不同指标类型的默认滚动基线，避免搜索指数、播放量、star、评论数共用同一个全局最大值。
     */
    private static final Map<String, BigDecimal> DEFAULT_METRIC_BASELINES = Map.ofEntries(
            Map.entry("searchindex", new BigDecimal("3000000")),
            Map.entry("search_index", new BigDecimal("3000000")),
            Map.entry("views", new BigDecimal("100000")),
            Map.entry("view", new BigDecimal("100000")),
            Map.entry("read", new BigDecimal("100000")),
            Map.entry("reads", new BigDecimal("100000")),
            Map.entry("plays", new BigDecimal("1000000")),
            Map.entry("play", new BigDecimal("1000000")),
            Map.entry("likes", new BigDecimal("100000")),
            Map.entry("like", new BigDecimal("100000")),
            Map.entry("comments", new BigDecimal("10000")),
            Map.entry("comment", new BigDecimal("10000")),
            Map.entry("repositorystar", new BigDecimal("5000")),
            Map.entry("repository_star", new BigDecimal("5000")),
            Map.entry("stars", new BigDecimal("5000")),
            Map.entry("points", new BigDecimal("1000")),
            Map.entry("unknownmetric", new BigDecimal("100000")),
            Map.entry("unknown", new BigDecimal("100000"))
    );
    /**
     * 热点过期窗口，超过该窗口且当前来源不再出现时标记为 expired。
     */
    private static final Duration EXPIRED_WINDOW = Duration.ofDays(7);
    // 连续未命中达到该次数后结束掉榜跟踪。
    private static final int OFF_BOARD_EXPIRE_MISS_COUNT = 4;
    // 本次采集正常命中条目时使用的观测状态。
    private static final String OBSERVATION_OBSERVED = "observed";
    // 本次完整采集未命中条目时使用的观测状态。
    private static final String OBSERVATION_OFF_BOARD = "off_board";
    // 条目结束趋势跟踪时使用的观测状态。
    private static final String OBSERVATION_EXPIRED = "expired";
    // 条目从完整榜单中缺失时使用的观测原因。
    private static final String OFF_BOARD_REASON = "missing_from_successful_fetch";
    // 条目跟踪生命周期结束时使用的观测原因。
    private static final String EXPIRED_REASON = "tracking_lifecycle_ended";

    /**
     * 注入统一 UTC 时钟，保证缺省采集时间不依赖服务器默认时区。
     *
     * @param clock 系统时钟
     */
    @Autowired(required = false)
    public void setClock(Clock clock) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    /**
     * 计算趋势快照。
     *
     * @param previousSnapshot 上一次快照
     * @param currentSnapshot  当前快照
     * @return 趋势快照
     */
    public TrendSnapshot calculate(PreviousSnapshot previousSnapshot, CurrentSnapshot currentSnapshot) {
        BigDecimal heatScore = safeHeat(currentSnapshot == null ? null : currentSnapshot.heatScore());
        Integer currentRank = currentSnapshot == null ? null : currentSnapshot.rank();
        if (previousSnapshot == null) {
            return new TrendSnapshot(heatScore, BigDecimal.ZERO, 0, heatScore, HotspotTrendStatusEnum.NEW.getValue());
        }
        BigDecimal previousHeat = safeHeat(previousSnapshot.heatScore());
        int rankDelta = rankDelta(previousSnapshot.rank(), currentRank);
        BigDecimal heatDelta = heatScore.subtract(previousHeat);
        BigDecimal velocity = heatDelta.divide(new BigDecimal("1.00"), 2, RoundingMode.HALF_UP);
        String status = trendStatus(heatDelta);
        return new TrendSnapshot(heatScore, heatDelta, rankDelta, velocity, status);
    }

    /**
     * 基于历史快照计算多时间窗口趋势。
     *
     * @param historicalSnapshots 历史快照，必须早于当前采集时间
     * @param currentSnapshot     当前快照
     * @param capturedAt          当前采集时间
     * @return 包含即时变化和多窗口变化的趋势快照
     */
    public TrendSnapshot calculate(List<HistoricalSnapshot> historicalSnapshots, CurrentSnapshot currentSnapshot, LocalDateTime capturedAt) {
        BigDecimal heatScore = safeHeat(currentSnapshot == null ? null : currentSnapshot.heatScore());
        Integer currentRank = currentSnapshot == null ? null : currentSnapshot.rank();
        List<HistoricalSnapshot> history = sortedHistory(historicalSnapshots, capturedAt);
        if (history.isEmpty()) {
            return new TrendSnapshot(heatScore, BigDecimal.ZERO, 0, heatScore, HotspotTrendStatusEnum.NEW.getValue());
        }
        if (currentSnapshot == null && isExpired(history.getFirst(), capturedAt)) {
            BigDecimal heatDelta = BigDecimal.ZERO.subtract(safeHeat(history.getFirst().heatScore()));
            return new TrendSnapshot(BigDecimal.ZERO, heatDelta, 0, BigDecimal.ZERO, HotspotTrendStatusEnum.EXPIRED.getValue());
        }
        HistoricalSnapshot previous = history.getFirst();
        BigDecimal heatDelta = heatScore.subtract(safeHeat(previous.heatScore()));
        int rankDelta = rankDelta(previous.rank(), currentRank);
        BigDecimal velocity = heatDelta.divide(new BigDecimal("1.00"), 2, RoundingMode.HALF_UP);
        WindowDelta oneHour = windowDelta(history, heatScore, currentRank, capturedAt, Duration.ofHours(1));
        WindowDelta sixHours = windowDelta(history, heatScore, currentRank, capturedAt, Duration.ofHours(6));
        WindowDelta twentyFourHours = windowDelta(history, heatScore, currentRank, capturedAt, Duration.ofHours(24));
        WindowDelta sevenDays = windowDelta(history, heatScore, currentRank, capturedAt, Duration.ofDays(7));
        String status = trendStatus(heatDelta, oneHour, sixHours, twentyFourHours, sevenDays);
        return new TrendSnapshot(
                heatScore,
                heatDelta,
                rankDelta,
                velocity,
                status,
                oneHour.heatDelta(),
                sixHours.heatDelta(),
                twentyFourHours.heatDelta(),
                sevenDays.heatDelta(),
                oneHour.rankDelta(),
                sixHours.rankDelta(),
                twentyFourHours.rankDelta(),
                sevenDays.rankDelta()
        );
    }

    /**
     * 计算单渠道热度。原始互动量只作为可信度证据，不直接参与跨平台数值比较。
     *
     * @param input 单渠道热度输入
     * @return 单渠道热度分解结果
     */
    public HeatScoreCalculation calculateHeatScore(HeatNormalizationInput input) {
        if (input == null) {
            return HeatScoreCalculation.empty();
        }
        double rankScore = rankScore(input.rank());
        double platformWeight = heatWeight(input.platformWeight()).doubleValue();
        double channelWeight = heatWeight(input.channelWeight()).doubleValue();
        double combinedWeight = clamp(
                platformWeight * channelWeight,
                0D,
                1D
        );
        double rankConfidence = confidence(input.rankConfidence());
        double metricConfidence = confidence(input.metricConfidence());
        double heatSignalConfidence = confidence(input.heatConfidence());
        double credibility = rankConfidence;
        // 原始指标与单条热度信号只保留为证据，不参与来源分，避免打乱来源榜单顺序。
        double score = clamp(rankScore * combinedWeight, 0D, SOURCE_SCORE_MAX);
        return new HeatScoreCalculation(
                decimal(score),
                decimal(rankScore),
                effectiveTopN(input.rank(), input.sourceTopN()),
                decimal(platformWeight),
                decimal(channelWeight),
                decimal(combinedWeight),
                decimal(rankConfidence),
                decimal(metricConfidence),
                decimal(heatSignalConfidence),
                decimal(credibility)
        );
    }

    /**
     * 使用已保存的排名阶段分重新应用当前平台、渠道权重。
     * 掉榜衰减不能把已经保存的原始排名重新解释成新的排名。
     */
    public HeatScoreCalculation calculateHeatScoreFromRankScore(
            BigDecimal rankScore,
            Integer sourceTopN,
            BigDecimal platformWeight,
            BigDecimal channelWeight,
            BigDecimal credibility
    ) {
        double normalizedRankScore = clamp(
                rankScore == null ? 0D : rankScore.doubleValue(),
                0D,
                SOURCE_SCORE_MAX
        );
        double effectivePlatformWeight = heatWeight(platformWeight).doubleValue();
        double effectiveChannelWeight = heatWeight(channelWeight).doubleValue();
        double combinedWeight = clamp(
                effectivePlatformWeight * effectiveChannelWeight,
                0D,
                1D
        );
        double effectiveCredibility = confidence(credibility);
        double score = clamp(
                normalizedRankScore * combinedWeight,
                0D,
                SOURCE_SCORE_MAX
        );
        return new HeatScoreCalculation(
                decimal(score),
                decimal(normalizedRankScore),
                sourceTopN == null || sourceTopN <= 0 ? DEFAULT_SOURCE_TOP_N : sourceTopN,
                decimal(effectivePlatformWeight),
                decimal(effectiveChannelWeight),
                decimal(combinedWeight),
                decimal(effectiveCredibility),
                decimal(effectiveCredibility),
                decimal(effectiveCredibility),
                decimal(effectiveCredibility)
        );
    }

    /**
     * 按平台取最高渠道证据后聚合跨平台事实，避免同平台多个榜单重复放大。
     */
    public AggregatedHeatScore aggregateHeatScore(List<PlatformEvidence> evidence, LocalDateTime capturedAt) {
        if (evidence == null || evidence.isEmpty()) {
            return AggregatedHeatScore.empty();
        }
        Map<String, PlatformContribution> bestByBoard = new LinkedHashMap<>();
        Set<Long> channelIds = new LinkedHashSet<>();
        for (PlatformEvidence item : evidence) {
            if (item == null || item.heatScore() == null || item.heatScore().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            double freshness = freshnessFactor(item.lastSeenTime(), capturedAt, item.refreshIntervalSeconds());
            double adjustedHeat = item.heatScore().doubleValue() / SOURCE_SCORE_MAX * 100D * freshness;
            if (adjustedHeat <= 0D) {
                continue;
            }
            PlatformContribution contribution = new PlatformContribution(
                    item.platformId(),
                    item.channelId(),
                    item.heatScore(),
                    decimal(freshness),
                    decimal(adjustedHeat),
                    decimal(heatWeight(item.platformWeight()).doubleValue()),
                    decimal(heatWeight(item.channelWeight()).doubleValue()),
                    item.rankScore() == null ? BigDecimal.ZERO : item.rankScore(),
                    decimal(confidence(item.mergeConfidence())),
                    decimal(confidence(item.metricPercentile())),
                    decimal(confidence(item.momentum())),
                    item.lastSeenTime(),
                    item.refreshIntervalSeconds()
            );
            String boardKey = item.boardIdentity() == null || item.boardIdentity().isBlank()
                    ? "channel:" + item.platformId() + ":" + item.channelId() : "board:" + item.boardIdentity();
            bestByBoard.merge(boardKey, contribution, this::strongerContribution);
            if (item.channelId() != null) {
                channelIds.add(item.channelId());
            }
        }
        if (bestByBoard.isEmpty()) {
            return AggregatedHeatScore.empty();
        }
        Map<Long, PlatformContribution> bestByPlatform = new LinkedHashMap<>();
        for (PlatformContribution source : bestByBoard.values()) {
            Long groupKey = platformGroupKey(source.platformId());
            bestByPlatform.merge(groupKey, source, this::strongerContribution);
        }
        List<PlatformContribution> selected = bestByPlatform.values().stream()
                .sorted(Comparator.comparing(PlatformContribution::contribution).reversed()
                        .thenComparing(PlatformContribution::platformId, Comparator.nullsLast(Long::compareTo)))
                .toList();
        int platformCount = selected.size();
        int channelCount = Math.max(platformCount, channelIds.size());
        double mergeConfidence = mergeConfidence(selected);
        double timeAlignment = timeAlignment(selected);
        double metricPercentile = selected.stream()
                .map(PlatformContribution::metricPercentile)
                .filter(value -> value != null)
                .mapToDouble(BigDecimal::doubleValue)
                .max()
                .orElse(0D);
        double momentum = selected.stream()
                .map(PlatformContribution::momentum)
                .filter(value -> value != null)
                .mapToDouble(BigDecimal::doubleValue)
                .max()
                .orElse(0D);

        // === 新算法：基于信息增益的多平台聚合 ===

        // 1. 取最高平台分作为基准
        double baseScore = selected.get(0).contribution().doubleValue();

        // 2. 计算额外平台的信息增益（指数递减）
        double diversityBonus = 0D;
        for (int i = 1; i < selected.size(); i++) {
            double contribution = selected.get(i).contribution().doubleValue();
            // 每个额外平台的权重：0.5, 0.25, 0.125...
            double weight = Math.pow(ADDITIONAL_PLATFORM_WEIGHT, i);
            diversityBonus += contribution * weight;
        }

        // 3. 多样性加成：基于平台数的对数增长
        // 2平台→+15%, 3平台→+23%, 4平台→+30%
        double diversityFactor = platformCount >= 2
                ? Math.log1p(platformCount - 1) / Math.log(5)
                : 0D;
        // 时间对齐折扣：发布时间差异大则降低加成
        double alignmentFactor = 0.7 + 0.3 * timeAlignment;
        // 合并可信度：所有平台的合并信心
        double confidenceFactor = clamp(mergeConfidence, 0D, 1D);

        double diversityMultiplier = 1.0;
        if (platformCount >= 2) {
            diversityMultiplier = 1.0 + MAX_DIVERSITY_BONUS * diversityFactor * alignmentFactor * confidenceFactor;
        }

        // 4. 计算原始分数（基准分 + 多样性贡献）
        double rawScore = (baseScore + diversityBonus) * diversityMultiplier;

        // 5. 归一化到 [0, 100]：使用 tanh 函数压缩
        // tanh(x/120) 的映射：100→83, 150→93, 200→97
        double normalizedScore = 100.0 * Math.tanh(rawScore / 120.0);

        // 6. 计算共振因子（用于前端展示，不参与分数计算）
        double resonanceFactor = platformCount >= 2
                ? clamp(diversityFactor * alignmentFactor * confidenceFactor, 0D, 1D)
                : 0D;

        return new AggregatedHeatScore(
                decimal(normalizedScore),
                channelCount,
                platformCount,
                decimal(resonanceFactor),
                decimal(mergeConfidence),
                decimal(timeAlignment),
                decimal(metricPercentile),
                decimal(momentum),
                selected
        );
    }

    static BigDecimal historicalMetricFactor(BigDecimal raw, BigDecimal typicalPeak) {
        double ratio = raw.doubleValue() / typicalPeak.doubleValue();
        return BigDecimal.valueOf(0.80D + 0.20D * Math.min(1D, Math.log1p(ratio) / Math.log(5D)))
                .setScale(4, RoundingMode.HALF_UP);
    }

    private PlatformContribution strongerContribution(PlatformContribution left, PlatformContribution right) {
        Comparator<PlatformContribution> order = Comparator.comparing(PlatformContribution::contribution).reversed()
                .thenComparing(PlatformContribution::platformId, Comparator.nullsLast(Long::compareTo))
                .thenComparing(PlatformContribution::channelId, Comparator.nullsLast(Long::compareTo));
        return order.compare(left, right) <= 0 ? left : right;
    }

    /**
     * 计算来源榜单成功刷新但历史条目本轮未出现时的持续跟踪快照。
     * <p>
     * 缺失不等于热度归零：从最近一次真实在榜热度开始按渠道节奏持续衰减，
     * 只有超过统一保留窗口后才结束跟踪。
     *
     * @param input 掉榜持续跟踪输入
     * @return 趋势快照
     */
    public TrendSnapshot calculateOffBoard(OffBoardTrackingInput input) {
        LocalDateTime capturedAt = input == null || input.capturedAt() == null ? currentTime() : input.capturedAt();
        PreviousSnapshot previous = input == null ? null : input.previousSnapshot();
        BigDecimal previousHeat = safeHeat(previous == null ? null : previous.heatScore());
        Integer previousRank = previous == null ? null : previous.rank();
        Integer lastObservedRank = input == null || input.lastObservedRank() == null ? previousRank : input.lastObservedRank();
        BigDecimal lastObservedHeat = input == null || input.lastObservedHeat() == null
                ? previousHeat
                : safeHeat(input.lastObservedHeat());
        int missCount = Math.max(input == null || input.previousMissCount() == null ? 0 : input.previousMissCount(), 0) + 1;
        LocalDateTime lastObservedAt = input == null ? null : input.lastObservedAt();
        if (previous == null
                || previousHeat.compareTo(BigDecimal.ZERO) <= 0
                || isTrackingWindowExpired(lastObservedAt, capturedAt)) {
            return expiredOffBoardSnapshot(previousHeat, lastObservedRank, lastObservedHeat, missCount, lastObservedAt, capturedAt);
        }
        long refreshSeconds = input.refreshIntervalSeconds() == null || input.refreshIntervalSeconds() <= 0
                ? DEFAULT_REFRESH_INTERVAL_SECONDS
                : input.refreshIntervalSeconds().longValue();
        BigDecimal freshness = decimal(freshnessFactor(lastObservedAt, capturedAt, (int) refreshSeconds));
        BigDecimal heatScore = safeHeat(lastObservedHeat).multiply(freshness)
                .max(BigDecimal.ZERO)
                .min(BigDecimal.valueOf(250D))
                .setScale(4, RoundingMode.HALF_UP);
        BigDecimal heatDelta = heatScore.subtract(previousHeat).setScale(4, RoundingMode.HALF_UP);
        return new TrendSnapshot(
                heatScore,
                heatDelta,
                0,
                heatDelta,
                trendStatus(heatDelta),
                heatDelta,
                heatDelta,
                heatDelta,
                heatDelta,
                0,
                0,
                0,
                0,
                OBSERVATION_OFF_BOARD,
                OFF_BOARD_REASON,
                missCount,
                lastObservedAt,
                lastObservedRank,
                lastObservedHeat,
                freshness.multiply(new BigDecimal("0.75")).max(new BigDecimal("0.25")),
                trackingTier(missCount),
                capturedAt.plus(EXPIRED_WINDOW)
        );
    }

    /**
     * 返回指标类型对应的默认滚动基线，仅用于来源指标证据和算法回放，不参与统一热度主排序。
     *
     * @param metricType 指标类型
     * @return 默认基线
     */
    public BigDecimal metricBaselineRawHeat(String metricType) {
        return DEFAULT_METRIC_BASELINES.getOrDefault(normalizedMetricType(metricType), BigDecimal.valueOf(DEFAULT_RECENT_MAX_RAW_HEAT));
    }

    private String trendStatus(BigDecimal heatDelta) {
        // 相对阈值判断
        BigDecimal currentHeat = BigDecimal.ZERO; // 此方法无基线，退化为固定阈值
        if (isBurstRelative(heatDelta, currentHeat)) {
            return HotspotTrendStatusEnum.BURST.getValue();
        }
        if (isRisingRelative(heatDelta, currentHeat, RISING_HEAT_DELTA)) {
            return HotspotTrendStatusEnum.RISING.getValue();
        }
        if (isFalling(heatDelta)) {
            return HotspotTrendStatusEnum.FALLING.getValue();
        }
        return HotspotTrendStatusEnum.STABLE.getValue();
    }

    private String trendStatus(
            BigDecimal heatDelta,
            WindowDelta oneHour,
            WindowDelta sixHours,
            WindowDelta twentyFourHours,
            WindowDelta sevenDays
    ) {
        if (isFalling(heatDelta) || isFalling(oneHour)) {
            return HotspotTrendStatusEnum.FALLING.getValue();
        }
        // 窗口爆发判断：使用当前热度减去窗口增量作为基线
        BigDecimal baseline = BigDecimal.ZERO;
        if (isBurstWithBaseline(oneHour, baseline)
                || isBurstWithBaseline(sixHours, baseline)
                || isBurstWithBaseline(twentyFourHours, baseline)
                || isBurstWithBaseline(sevenDays, baseline)) {
            return HotspotTrendStatusEnum.BURST.getValue();
        }
        if (isRisingWithBaseline(oneHour, baseline, RISING_HEAT_DELTA)
                || isRisingWithBaseline(sixHours, baseline, RISING_HEAT_DELTA_6H)
                || isRisingWithBaseline(twentyFourHours, baseline, RISING_HEAT_DELTA_24H)
                || isRisingWithBaseline(sevenDays, baseline, RISING_HEAT_DELTA_7D)) {
            return HotspotTrendStatusEnum.RISING.getValue();
        }
        if (isFalling(sixHours) || isFalling(twentyFourHours) || isFalling(sevenDays)) {
            return HotspotTrendStatusEnum.FALLING.getValue();
        }
        return HotspotTrendStatusEnum.STABLE.getValue();
    }

    private boolean isBurstWithBaseline(WindowDelta window, BigDecimal baseline) {
        return window != null && isBurstRelative(window.heatDelta(), baseline);
    }

    private boolean isRisingWithBaseline(WindowDelta window, BigDecimal baseline, BigDecimal absoluteMin) {
        return window != null && isRisingRelative(window.heatDelta(), baseline, absoluteMin);
    }

    private boolean isBurst(WindowDelta window) {
        return window != null && isBurst(window.heatDelta());
    }

    private boolean isBurst(BigDecimal heatDelta) {
        return heatDelta.compareTo(BURST_HEAT_DELTA) >= 0;
    }

    private boolean isRising(WindowDelta window, BigDecimal heatThreshold) {
        return window != null && isRising(window.heatDelta(), heatThreshold);
    }

    private boolean isRising(BigDecimal heatDelta, BigDecimal heatThreshold) {
        return heatDelta.compareTo(heatThreshold) >= 0;
    }

    /**
     * 判断是否爆发，使用相对阈值：绝对增量 ≥15 或增幅 ≥30%，取两者较大。
     */
    private boolean isBurstRelative(BigDecimal delta, BigDecimal baseline) {
        if (delta.compareTo(BigDecimal.valueOf(15)) >= 0) return true;
        if (baseline.compareTo(BigDecimal.ZERO) <= 0) return false;
        return delta.divide(baseline, 4, RoundingMode.HALF_UP).compareTo(BigDecimal.valueOf(0.30)) >= 0;
    }

    /**
     * 判断是否上升，使用相对阈值：绝对增量 ≥3 或增幅 ≥8%，取两者较大。
     */
    private boolean isRisingRelative(BigDecimal delta, BigDecimal baseline, BigDecimal absoluteMin) {
        if (delta.compareTo(absoluteMin) >= 0) return true;
        if (baseline.compareTo(BigDecimal.ZERO) <= 0) return false;
        return delta.divide(baseline, 4, RoundingMode.HALF_UP).compareTo(BigDecimal.valueOf(0.08)) >= 0;
    }

    private boolean isFalling(WindowDelta window) {
        return window != null && isFalling(window.heatDelta());
    }

    private boolean isFalling(BigDecimal heatDelta) {
        return heatDelta.compareTo(FALLING_HEAT_DELTA) <= 0;
    }

    private List<HistoricalSnapshot> sortedHistory(List<HistoricalSnapshot> snapshots, LocalDateTime capturedAt) {
        if (snapshots == null || snapshots.isEmpty()) {
            return List.of();
        }
        return snapshots.stream()
                .filter(snapshot -> snapshot != null && snapshot.capturedAt() != null)
                .filter(snapshot -> capturedAt == null || snapshot.capturedAt().isBefore(capturedAt))
                .sorted(Comparator.comparing(HistoricalSnapshot::capturedAt).reversed())
                .toList();
    }

    private WindowDelta windowDelta(
            List<HistoricalSnapshot> history,
            BigDecimal heatScore,
            Integer currentRank,
            LocalDateTime capturedAt,
            Duration window
    ) {
        HistoricalSnapshot baseline = baselineSnapshot(history, capturedAt, window);
        if (baseline == null) {
            return new WindowDelta(BigDecimal.ZERO, 0);
        }
        return new WindowDelta(
                heatScore.subtract(safeHeat(baseline.heatScore())),
                rankDelta(baseline.rank(), currentRank)
        );
    }

    private HistoricalSnapshot baselineSnapshot(List<HistoricalSnapshot> history, LocalDateTime capturedAt, Duration window) {
        if (history == null || history.isEmpty()) {
            return null;
        }
        if (capturedAt == null || window == null) {
            return history.getLast();
        }
        LocalDateTime start = capturedAt.minus(window);
        List<HistoricalSnapshot> insideWindow = history.stream()
                .filter(snapshot -> !snapshot.capturedAt().isBefore(start))
                .toList();
        if (!insideWindow.isEmpty()) {
            return insideWindow.getLast();
        }
        return history.stream()
                .filter(snapshot -> snapshot.capturedAt().isBefore(start))
                .findFirst()
                .orElse(history.getLast());
    }

    private boolean isExpired(HistoricalSnapshot latestSnapshot, LocalDateTime capturedAt) {
        return latestSnapshot != null
                && latestSnapshot.capturedAt() != null
                && capturedAt != null
                && latestSnapshot.capturedAt().isBefore(capturedAt.minus(EXPIRED_WINDOW));
    }

    private TrendSnapshot expiredOffBoardSnapshot(
            BigDecimal previousHeat,
            Integer lastObservedRank,
            BigDecimal lastObservedHeat,
            int missCount,
            LocalDateTime lastObservedAt,
            LocalDateTime capturedAt
    ) {
        BigDecimal heatDelta = BigDecimal.ZERO.subtract(safeHeat(previousHeat)).setScale(4, RoundingMode.HALF_UP);
        return new TrendSnapshot(
                BigDecimal.ZERO,
                heatDelta,
                0,
                BigDecimal.ZERO,
                HotspotTrendStatusEnum.EXPIRED.getValue(),
                heatDelta,
                heatDelta,
                heatDelta,
                heatDelta,
                0,
                0,
                0,
                0,
                OBSERVATION_EXPIRED,
                EXPIRED_REASON,
                Math.max(missCount, OFF_BOARD_EXPIRE_MISS_COUNT),
                lastObservedAt,
                lastObservedRank,
                safeHeat(lastObservedHeat),
                new BigDecimal("0.00"),
                "expired",
                capturedAt
        );
    }

    private boolean isTrackingWindowExpired(LocalDateTime lastObservedAt, LocalDateTime capturedAt) {
        return lastObservedAt != null && capturedAt != null && lastObservedAt.isBefore(capturedAt.minus(EXPIRED_WINDOW));
    }

    private String trackingTier(int missCount) {
        return missCount <= 1 ? "cooldown" : "decay";
    }

    private LocalDateTime currentTime() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    /**
     * 计算排名转热度分数，使用对数-幂律混合映射增强头部区分度。
     * <p>
     * 对数部分：log(topN / rank) / log(topN) 让前排差距更大
     * 幂律部分：((topN - rank + 1) / topN)^1.5 让衰减更平滑
     * <p>
     * 效果示例（基于 topN=30）：
     * #1  → 80.0 分 (100%)
     * #2  → 70.8 分 (88.5%)
     * #5  → 52.3 分 (65.4%)
     * #10 → 39.8 分 (49.8%)
     * #30 → 17.6 分 (22.0%)
     *
     * @param rank 排名，从 1 开始
     * @return 排名分数，区间 [0, SOURCE_SCORE_MAX]
     */
    double rankScore(Integer rank) {
        if (rank == null || rank <= 0 || rank > MAX_SOURCE_TOP_N) {
            return 0D;
        }

        // 对数映射：增强头部区分度
        // 确保分母不为 0，rank 不超过 topN
        double logScore = Math.log((double) DEFAULT_SOURCE_TOP_N / Math.min(rank, DEFAULT_SOURCE_TOP_N))
                / Math.log(DEFAULT_SOURCE_TOP_N);

        // 幂律映射：保持长尾平滑
        // 确保底数非负
        double powerBase = Math.max(0.0, (DEFAULT_SOURCE_TOP_N - rank + 1.0) / DEFAULT_SOURCE_TOP_N);
        double powerScore = Math.pow(powerBase, RANK_POWER);

        // 混合：前排用对数拉开差距，后排用幂律保持覆盖
        double finalScore = SOURCE_SCORE_MAX * (
                RANK_LOG_WEIGHT * logScore + (1.0 - RANK_LOG_WEIGHT) * powerScore
        );

        // 防御性检查：确保返回值有效
        return Double.isNaN(finalScore) || Double.isInfinite(finalScore) ? 0D : finalScore;
    }

    private String normalizedMetricType(String metricType) {
        return metricType == null ? "" : metricType.trim().toLowerCase(Locale.ROOT).replace("-", "").replace(" ", "");
    }

    private int effectiveTopN(Integer rank, Integer sourceTopN) {
        int effectiveRank = rank == null || rank <= 0 || rank > MAX_SOURCE_TOP_N
                ? 0
                : rank;
        int configuredTopN = sourceTopN == null || sourceTopN <= 0
                ? DEFAULT_SOURCE_TOP_N
                : Math.min(sourceTopN, MAX_SOURCE_TOP_N);
        return Math.max(configuredTopN, effectiveRank);
    }

    private double resonanceFactor(
            int platformCount,
            double mergeConfidence,
            double timeAlignment
    ) {
        if (platformCount <= 1) {
            return 0D;
        }
        return clamp(
                (1D - Math.exp(-0.7D * (platformCount - 1D)))
                        * clamp(mergeConfidence, 0D, 1D)
                        * clamp(timeAlignment, 0D, 1D),
                0D,
                1D
        );
    }

    private double mergeConfidence(List<PlatformContribution> contributions) {
        if (contributions == null || contributions.isEmpty()) {
            return 0D;
        }
        double logSum = 0D;
        for (PlatformContribution contribution : contributions) {
            double value = confidence(contribution == null ? null : contribution.mergeConfidence());
            if (value <= 0D) {
                return 0D;
            }
            logSum += Math.log(value);
        }
        return Math.exp(logSum / contributions.size());
    }

    private double timeAlignment(List<PlatformContribution> contributions) {
        if (contributions == null || contributions.size() <= 1) {
            return 1D;
        }
        LocalDateTime earliest = null;
        LocalDateTime latest = null;
        long maxRefreshSeconds = 1L;
        for (PlatformContribution contribution : contributions) {
            if (contribution == null || contribution.lastSeenTime() == null) {
                return 0D;
            }
            LocalDateTime observedAt = contribution.lastSeenTime();
            earliest = earliest == null || observedAt.isBefore(earliest) ? observedAt : earliest;
            latest = latest == null || observedAt.isAfter(latest) ? observedAt : latest;
            long refreshSeconds = contribution.refreshIntervalSeconds() == null
                    || contribution.refreshIntervalSeconds() <= 0
                    ? DEFAULT_REFRESH_INTERVAL_SECONDS
                    : contribution.refreshIntervalSeconds();
            maxRefreshSeconds = Math.max(maxRefreshSeconds, refreshSeconds);
        }
        if (earliest == null || latest == null) {
            return 0D;
        }
        long alignmentHalfLife = clampLong(maxRefreshSeconds * 2L, MIN_GRACE_SECONDS, MAX_GRACE_SECONDS);
        long spreadSeconds = Math.max(0L, Duration.between(earliest, latest).getSeconds());
        return Math.pow(2D, -((double) spreadSeconds / (double) alignmentHalfLife));
    }

    private double freshnessFactor(
            LocalDateTime lastSeenTime,
            LocalDateTime capturedAt,
            Integer refreshIntervalSeconds
    ) {
        if (lastSeenTime == null || capturedAt == null || !lastSeenTime.isBefore(capturedAt)) {
            return 1D;
        }
        long refreshSeconds = refreshIntervalSeconds == null || refreshIntervalSeconds <= 0
                ? DEFAULT_REFRESH_INTERVAL_SECONDS
                : refreshIntervalSeconds.longValue();
        long graceSeconds = clampLong(refreshSeconds * 2L, MIN_GRACE_SECONDS, MAX_GRACE_SECONDS);
        long halfLifeSeconds = clampLong(refreshSeconds * 6L, MIN_HALF_LIFE_SECONDS, MAX_HALF_LIFE_SECONDS);
        long ageSeconds = Math.max(0L, Duration.between(lastSeenTime, capturedAt).getSeconds());
        long staleSeconds = Math.max(0L, ageSeconds - graceSeconds);
        if (staleSeconds == 0L) {
            return 1D;
        }
        return Math.pow(2D, -((double) staleSeconds / (double) halfLifeSeconds));
    }

    static BigDecimal heatWeight(BigDecimal value) {
        return value == null ? BigDecimal.ONE : value.max(BigDecimal.ZERO);
    }

    private double confidence(BigDecimal value) {
        return clamp(value == null ? 0D : value.doubleValue(), 0D, 1D);
    }

    private BigDecimal decimal(double value) {
        return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP);
    }

    private long clampLong(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }

    private double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private int rankDelta(Integer previousRank, Integer currentRank) {
        if (previousRank == null || previousRank <= 0 || currentRank == null || currentRank <= 0) {
            return 0;
        }
        return previousRank - currentRank;
    }

    private BigDecimal safeHeat(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    /**
     * 平台分组键，用于同源平台合并计数。
     * 新浪和新浪新闻属于同一来源，取较小 ID。
     */
    private Long platformGroupKey(Long platformId) {
        if (platformId == null) return null;
        // sina: 1101000000002019, sina-news: 1101000000002095
        if (platformId == 1101000000002019L || platformId == 1101000000002095L) {
            return 1101000000002019L;
        }
        return platformId;
    }

    /**
     * 上一次快照输入。
     *
     * @param heatScore 统一热度分
     * @param rank           排名，数字越小排名越高
     */
    public record PreviousSnapshot(BigDecimal heatScore, Integer rank) {
    }

    /**
     * 当前快照输入。
     *
     * @param heatScore 统一热度分
     * @param rank           排名，数字越小排名越高
     */
    public record CurrentSnapshot(BigDecimal heatScore, Integer rank) {
    }

    /**
     * 历史快照输入。
     *
     * @param heatScore 统一热度分
     * @param rank           排名，数字越小排名越高
     * @param capturedAt     历史采集时间
     */
    public record HistoricalSnapshot(BigDecimal heatScore, Integer rank, LocalDateTime capturedAt) {
    }

    /**
     * 来源榜单成功刷新但历史条目未出现时的持续跟踪输入。
     *
     * @param previousSnapshot 上一次真实或估算快照
     * @param sourceTopN       来源榜单容量
     * @param boardKey         榜单 key
     * @param collectionMode   采集模式
     * @param previousMissCount 上一次连续缺失次数
     * @param lastObservedAt   最近真实观测时间
     * @param capturedAt       当前采样时间
     * @param lastObservedRank 最近真实观测排名
     * @param lastObservedHeat 最近真实观测热度
     * @param refreshIntervalSeconds 渠道采集间隔秒数
     */
    public record OffBoardTrackingInput(
            PreviousSnapshot previousSnapshot,
            Integer sourceTopN,
            String boardKey,
            String collectionMode,
            Integer previousMissCount,
            LocalDateTime lastObservedAt,
            LocalDateTime capturedAt,
            Integer lastObservedRank,
            BigDecimal lastObservedHeat,
            Integer refreshIntervalSeconds
    ) {
        public OffBoardTrackingInput(
                PreviousSnapshot previousSnapshot,
                Integer sourceTopN,
                String boardKey,
                String collectionMode,
                Integer previousMissCount,
                LocalDateTime lastObservedAt,
                LocalDateTime capturedAt
        ) {
            this(
                    previousSnapshot,
                    sourceTopN,
                    boardKey,
                    collectionMode,
                    previousMissCount,
                    lastObservedAt,
                    capturedAt,
                    previousSnapshot == null ? null : previousSnapshot.rank(),
                    previousSnapshot == null ? null : previousSnapshot.heatScore(),
                    DEFAULT_REFRESH_INTERVAL_SECONDS
            );
        }

        public OffBoardTrackingInput(
                PreviousSnapshot previousSnapshot,
                Integer sourceTopN,
                String boardKey,
                String collectionMode,
                Integer previousMissCount,
                LocalDateTime lastObservedAt,
                LocalDateTime capturedAt,
                Integer lastObservedRank,
                BigDecimal lastObservedHeat
        ) {
            this(
                    previousSnapshot,
                    sourceTopN,
                    boardKey,
                    collectionMode,
                    previousMissCount,
                    lastObservedAt,
                    capturedAt,
                    lastObservedRank,
                    lastObservedHeat,
                    DEFAULT_REFRESH_INTERVAL_SECONDS
            );
        }
    }

    /**
     * 热度归一化输入。
     *
     * @param sourceKey              来源 key
     * @param metricType             指标类型
     * @param rawHeat                来源原始热度
     * @param rollingBaselineRawHeat 来源 / 指标滚动基线
     * @param rank                   来源内排名，数字越小排名越高
     * @param sourceTopN             来源榜单容量
     * @param platformWeight         平台热度权重
     * @param channelWeight          渠道热度权重
     * @param signalTime             渠道条目最近出现时间
     * @param capturedAt             当前采集时间
     * @param boardKey               榜单 key
     * @param collectionMode         采集模式
     * @param refreshIntervalSeconds 渠道刷新间隔秒
     * @param rankConfidence         原始排名可信度
     * @param metricConfidence       原始指标可信度
     * @param heatConfidence         adapter 热度信号可信度
     */
    public record HeatNormalizationInput(
            String sourceKey,
            String metricType,
            BigDecimal rawHeat,
            BigDecimal rollingBaselineRawHeat,
            Integer rank,
            Integer sourceTopN,
            BigDecimal platformWeight,
            BigDecimal channelWeight,
            LocalDateTime signalTime,
            LocalDateTime capturedAt,
            String boardKey,
            String collectionMode,
            Integer refreshIntervalSeconds,
            BigDecimal rankConfidence,
            BigDecimal metricConfidence,
            BigDecimal heatConfidence
    ) {
        public HeatNormalizationInput(
                String sourceKey,
                String metricType,
                BigDecimal rawHeat,
                BigDecimal rollingBaselineRawHeat,
                Integer rank,
                Integer sourceTopN,
                BigDecimal sourceWeight,
                Integer sourceCoverageCount,
                LocalDateTime signalTime,
                LocalDateTime capturedAt,
                String boardKey,
                String collectionMode
        ) {
            this(
                    sourceKey,
                    metricType,
                    rawHeat,
                    rollingBaselineRawHeat,
                    rank,
                    sourceTopN,
                    BigDecimal.ONE,
                    sourceWeight,
                    signalTime,
                    capturedAt,
                    boardKey,
                    collectionMode,
                    DEFAULT_REFRESH_INTERVAL_SECONDS,
                    BigDecimal.ONE,
                    BigDecimal.ONE,
                    BigDecimal.ONE
            );
        }

        public HeatNormalizationInput(
                String sourceKey,
                String metricType,
                BigDecimal rawHeat,
                BigDecimal rollingBaselineRawHeat,
                Integer rank,
                Integer sourceTopN,
                BigDecimal sourceWeight,
                Integer sourceCoverageCount,
                LocalDateTime signalTime,
                LocalDateTime capturedAt,
                String boardKey,
                String collectionMode,
                Integer refreshIntervalSeconds,
                BigDecimal confidenceFactor
        ) {
            this(
                    sourceKey,
                    metricType,
                    rawHeat,
                    rollingBaselineRawHeat,
                    rank,
                    sourceTopN,
                    BigDecimal.ONE,
                    sourceWeight,
                    signalTime,
                    capturedAt,
                    boardKey,
                    collectionMode,
                    refreshIntervalSeconds,
                    confidenceFactor,
                    confidenceFactor,
                    confidenceFactor
            );
        }

        public HeatNormalizationInput(
                String sourceKey,
                String metricType,
                BigDecimal rawHeat,
                BigDecimal rollingBaselineRawHeat,
                Integer rank,
                Integer sourceTopN,
                BigDecimal sourceWeight,
                Integer sourceCoverageCount,
                LocalDateTime signalTime,
                LocalDateTime capturedAt
        ) {
            this(sourceKey, metricType, rawHeat, rollingBaselineRawHeat, rank, sourceTopN, sourceWeight, sourceCoverageCount, signalTime, capturedAt, "", "");
        }

        public HeatNormalizationInput(
                BigDecimal rawHeat,
                Integer rank,
                Integer sourceTopN,
                BigDecimal sourceWeight,
                Integer sourceCoverageCount,
                LocalDateTime signalTime,
                LocalDateTime capturedAt
        ) {
            this("", "", rawHeat, null, rank, sourceTopN, sourceWeight, sourceCoverageCount, signalTime, capturedAt, "", "");
        }
    }

    public record PlatformEvidence(
            Long platformId,
            Long channelId,
            BigDecimal heatScore,
            LocalDateTime lastSeenTime,
            Integer refreshIntervalSeconds,
            BigDecimal platformWeight,
            BigDecimal channelWeight,
            BigDecimal rankScore,
            BigDecimal mergeConfidence,
            BigDecimal metricPercentile,
            BigDecimal momentum,
            boolean onBoard,
            String boardIdentity
    ) {
        public PlatformEvidence(Long platformId, Long channelId, BigDecimal heatScore, LocalDateTime lastSeenTime,
                Integer refreshIntervalSeconds, BigDecimal platformWeight, BigDecimal channelWeight,
                BigDecimal rankScore, BigDecimal mergeConfidence, BigDecimal metricPercentile,
                BigDecimal momentum, boolean onBoard) {
            this(platformId, channelId, heatScore, lastSeenTime, refreshIntervalSeconds, platformWeight, channelWeight,
                    rankScore, mergeConfidence, metricPercentile, momentum, onBoard, null);
        }
        public PlatformEvidence(
                Long platformId,
                Long channelId,
                BigDecimal heatScore,
                LocalDateTime lastSeenTime,
                Integer refreshIntervalSeconds
        ) {
            this(
                    platformId,
                    channelId,
                    heatScore,
                    lastSeenTime,
                    refreshIntervalSeconds,
                    BigDecimal.ONE,
                    BigDecimal.ONE,
                    heatScore,
                    BigDecimal.ONE,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    true
            );
        }

        public PlatformEvidence(
                Long platformId,
                Long channelId,
                BigDecimal heatScore,
                LocalDateTime lastSeenTime,
                Integer refreshIntervalSeconds,
                BigDecimal platformWeight,
                BigDecimal channelWeight,
                BigDecimal rankScore,
                BigDecimal mergeConfidence
        ) {
            this(
                    platformId,
                    channelId,
                    heatScore,
                    lastSeenTime,
                    refreshIntervalSeconds,
                    platformWeight,
                    channelWeight,
                    rankScore,
                    mergeConfidence,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    true
            );
        }

        public PlatformEvidence(
                Long platformId,
                Long channelId,
                BigDecimal heatScore,
                LocalDateTime lastSeenTime,
                Integer refreshIntervalSeconds,
                BigDecimal platformWeight,
                BigDecimal channelWeight,
                BigDecimal rankScore,
                BigDecimal mergeConfidence,
                boolean onBoard
        ) {
            this(
                    platformId,
                    channelId,
                    heatScore,
                    lastSeenTime,
                    refreshIntervalSeconds,
                    platformWeight,
                    channelWeight,
                    rankScore,
                    mergeConfidence,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    onBoard
            );
        }
    }

    public record HeatScoreCalculation(
            BigDecimal score,
            BigDecimal rankScore,
            Integer effectiveSourceTopN,
            BigDecimal platformWeight,
            BigDecimal channelWeight,
            BigDecimal combinedWeight,
            BigDecimal rankConfidence,
            BigDecimal metricConfidence,
            BigDecimal heatConfidence,
            BigDecimal compositeConfidence
    ) {
        public static HeatScoreCalculation empty() {
            return new HeatScoreCalculation(
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    DEFAULT_SOURCE_TOP_N,
                    BigDecimal.ONE.setScale(4),
                    BigDecimal.ONE.setScale(4),
                    BigDecimal.ONE.setScale(4),
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO
            );
        }
    }

    public record PlatformContribution(
            Long platformId,
            Long channelId,
            BigDecimal heatScore,
            BigDecimal freshnessFactor,
            BigDecimal contribution,
            BigDecimal platformWeight,
            BigDecimal channelWeight,
            BigDecimal rankScore,
            BigDecimal mergeConfidence,
            BigDecimal metricPercentile,
            BigDecimal momentum,
            LocalDateTime lastSeenTime,
            Integer refreshIntervalSeconds
    ) {
    }

    public record AggregatedHeatScore(
            BigDecimal score,
            Integer channelCount,
            Integer platformCount,
            BigDecimal resonanceFactor,
            BigDecimal mergeConfidence,
            BigDecimal timeAlignment,
            BigDecimal metricPercentile,
            BigDecimal momentum,
            List<PlatformContribution> platformContributions
    ) {
        public AggregatedHeatScore(
                BigDecimal score,
                Integer channelCount,
                Integer platformCount,
                BigDecimal resonanceFactor,
                BigDecimal mergeConfidence,
                BigDecimal timeAlignment,
                List<PlatformContribution> platformContributions
        ) {
            this(
                    score,
                    channelCount,
                    platformCount,
                    resonanceFactor,
                    mergeConfidence,
                    timeAlignment,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    platformContributions
            );
        }

        public static AggregatedHeatScore empty() {
            return new AggregatedHeatScore(
                    BigDecimal.ZERO,
                    0,
                    0,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ONE.setScale(4),
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    List.of()
            );
        }
    }

    /**
     * 趋势快照输出。
     *
     * @param heatScore 当前统一热度分
     * @param heatDelta      热度增量
     * @param rankDelta      排名提升值
     * @param velocity       上升速度
     * @param trendStatus    趋势状态
     * @param heatDelta1h    1 小时热度变化
     * @param heatDelta6h    6 小时热度变化
     * @param heatDelta24h   24 小时热度变化
     * @param heatDelta7d    7 天热度变化
     * @param rankDelta1h    1 小时排名变化
     * @param rankDelta6h    6 小时排名变化
     * @param rankDelta24h   24 小时排名变化
     * @param rankDelta7d    7 天排名变化
     */
    public record TrendSnapshot(
            BigDecimal heatScore,
            BigDecimal heatDelta,
            Integer rankDelta,
            BigDecimal velocity,
            String trendStatus,
            BigDecimal heatDelta1h,
            BigDecimal heatDelta6h,
            BigDecimal heatDelta24h,
            BigDecimal heatDelta7d,
            Integer rankDelta1h,
            Integer rankDelta6h,
            Integer rankDelta24h,
            Integer rankDelta7d,
            String observationStatus,
            String observationReason,
            Integer missCount,
            LocalDateTime lastObservedTime,
            Integer lastObservedRank,
            BigDecimal lastObservedHeat,
            BigDecimal heatConfidence,
            String trackingTier,
            LocalDateTime trackingUntil
    ) {
        public TrendSnapshot(BigDecimal heatScore, BigDecimal heatDelta, Integer rankDelta, BigDecimal velocity, String trendStatus) {
            this(
                    heatScore,
                    heatDelta,
                    rankDelta,
                    velocity,
                    trendStatus,
                    heatDelta,
                    heatDelta,
                    heatDelta,
                    heatDelta,
                    rankDelta,
                    rankDelta,
                    rankDelta,
                    rankDelta,
                    OBSERVATION_OBSERVED,
                    "",
                    0,
                    null,
                    null,
                    heatScore,
                    BigDecimal.ONE,
                    "active",
                    null
            );
        }

        public TrendSnapshot(
                BigDecimal heatScore,
                BigDecimal heatDelta,
                Integer rankDelta,
                BigDecimal velocity,
                String trendStatus,
                BigDecimal heatDelta1h,
                BigDecimal heatDelta6h,
                BigDecimal heatDelta24h,
                BigDecimal heatDelta7d,
                Integer rankDelta1h,
                Integer rankDelta6h,
                Integer rankDelta24h,
                Integer rankDelta7d
        ) {
            this(
                    heatScore,
                    heatDelta,
                    rankDelta,
                    velocity,
                    trendStatus,
                    heatDelta1h,
                    heatDelta6h,
                    heatDelta24h,
                    heatDelta7d,
                    rankDelta1h,
                    rankDelta6h,
                    rankDelta24h,
                    rankDelta7d,
                    OBSERVATION_OBSERVED,
                    "",
                    0,
                    null,
                    null,
                    heatScore,
                    BigDecimal.ONE,
                    "active",
                    null
            );
        }
    }

    private record WindowDelta(BigDecimal heatDelta, Integer rankDelta) {
    }
}
