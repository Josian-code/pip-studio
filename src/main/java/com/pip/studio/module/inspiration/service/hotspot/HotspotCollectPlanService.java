package com.pip.studio.module.inspiration.service.hotspot;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.enums.HotspotCollectModeEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 热点采集计划服务。
 *
 * <p>负责把渠道目录事实转换为可执行采集计划：选择全量或热榜渠道、领取到期渠道、
 * 判断渠道是否可采集，并生成外部采集所需的标准渠道上下文。该服务不创建 Job、
 * 不获取分布式锁，也不执行外部请求或持久化。</p>
 */
@Service
public class HotspotCollectPlanService {

    private static final int DEFAULT_HOTLIST_SOURCE_TOP_N = 30;
    private static final int DEFAULT_CHANNEL_REFRESH_INTERVAL_SECONDS = 1800;
    private static final int SCHEDULER_CLAIM_LEASE_SECONDS = 120;
    private static final String STATUS_ACTIVE = "active";
    private static final String STATUS_RESTRICTED = "restricted";
    private static final String STATUS_PAUSED = "paused";
    private static final String ENTRY_EXECUTABLE_CHANNEL = "executable_channel";
    private static final String CONFIG_STATUS_READY = "ready";
    private static final String COMPLIANCE_ALLOWED = "allowed";

    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationCollectRecordMapper collectRecordMapper;
    private final HotspotSourceFetchService sourceFetchService;
    private final HotspotBuiltinAdapterService builtinAdapterService;
    private final TbInspirationUserFollowMapper followMapper;

    public HotspotCollectPlanService(
            TbInspirationChannelMapper channelMapper,
            TbInspirationCollectRecordMapper collectRecordMapper,
            HotspotSourceFetchService sourceFetchService,
            HotspotBuiltinAdapterService builtinAdapterService,
            TbInspirationUserFollowMapper followMapper
    ) {
        this.channelMapper = channelMapper;
        this.collectRecordMapper = collectRecordMapper;
        this.sourceFetchService = sourceFetchService;
        this.builtinAdapterService = builtinAdapterService;
        this.followMapper = followMapper;
    }

    List<TbInspirationChannel> collectableChannels() {
        return globalRefreshPlanChannels().stream()
                .filter(this::isCollectableChannel)
                .toList();
    }

    List<TbInspirationChannel> globalRefreshPlanChannels() {
        return channelMapper.selectList(new LambdaQueryWrapper<TbInspirationChannel>()
                        .in(TbInspirationChannel::getLifecycleStatus, List.of(STATUS_ACTIVE, STATUS_RESTRICTED, STATUS_PAUSED))
                        .orderByAsc(TbInspirationChannel::getPriority)
                        .orderByAsc(TbInspirationChannel::getSortWeight)
                        .orderByAsc(TbInspirationChannel::getChannelKey))
                .stream()
                .filter(channel -> !channelKey(channel).isBlank())
                .toList();
    }

    List<TbInspirationChannel> manualHotlistRefreshPlanChannels() {
        return globalRefreshPlanChannels().stream()
                .filter(channel -> "system".equals(clean(channel.getSourceScope())))
                .filter(channel -> Boolean.TRUE.equals(channel.getHotlistEnabled()))
                .toList();
    }

    List<TbInspirationChannel> scheduledRefreshPlanChannels(
            LocalDateTime now,
            LocalDateTime reservedUntil,
            int limit
    ) {
        if (channelMapper == null) {
            return List.of();
        }
        int safeLimit = Math.max(1, limit);
        LocalDateTime referenceTime = now == null ? utcNow() : now;
        LocalDateTime claimUntil = reservedUntil == null
                ? referenceTime.plusSeconds(SCHEDULER_CLAIM_LEASE_SECONDS)
                : reservedUntil;
        RefreshClaimQuota quota = refreshClaimQuota(safeLimit);
        List<Long> channelIds = channelMapper.claimDueChannelIds(
                referenceTime,
                claimUntil,
                safeLimit,
                quota.coreHotlistLimit(),
                quota.hotlistLimit(),
                quota.subscriptionLimit(),
                quota.activationLimit()
        );
        if (channelIds == null || channelIds.isEmpty()) {
            return List.of();
        }
        List<TbInspirationChannel> rows = channelMapper.selectBatchIds(channelIds);
        Map<Long, TbInspirationChannel> rowsById = (rows == null ? List.<TbInspirationChannel>of() : rows)
                .stream()
                .filter(channel -> channel != null && channel.getId() != null)
                .collect(Collectors.toMap(
                        TbInspirationChannel::getId,
                        channel -> channel,
                        (left, right) -> left
                ));
        return channelIds.stream()
                .map(rowsById::get)
                .filter(Objects::nonNull)
                .filter(channel -> !channelKey(channel).isBlank())
                .toList();
    }

    RefreshClaimQuota refreshClaimQuota(int limit) {
        int safeLimit = Math.max(1, limit);
        int coreHotlistLimit = Math.max(1, safeLimit * 35 / 100);
        int hotlistLimit = safeLimit * 25 / 100;
        int subscriptionLimit = safeLimit * 30 / 100;
        int assigned = coreHotlistLimit + hotlistLimit + subscriptionLimit;
        int activationLimit = Math.max(0, safeLimit - assigned);
        return new RefreshClaimQuota(
                coreHotlistLimit,
                hotlistLimit,
                subscriptionLimit,
                activationLimit
        );
    }

    int countCooldownChannels(List<TbInspirationChannel> channels, LocalDateTime now) {
        if (channels == null || channels.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (TbInspirationChannel channel : channels) {
            if (isCollectableChannel(channel) && !channelDueForRefresh(channel, now)) {
                count++;
            }
        }
        return count;
    }

    int countNonCollectableChannels(List<TbInspirationChannel> channels) {
        if (channels == null || channels.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (TbInspirationChannel channel : channels) {
            if (!isCollectableChannel(channel)) {
                count++;
            }
        }
        return count;
    }

    int countDegradedChannels(List<TbInspirationChannel> channels) {
        if (channels == null || channels.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (TbInspirationChannel channel : channels) {
            if (STATUS_RESTRICTED.equals(clean(channel == null ? "" : channel.getLifecycleStatus()))) {
                count++;
            }
        }
        return count;
    }

    boolean channelDueForRefresh(TbInspirationChannel channel, LocalDateTime now) {
        if (channel == null || Boolean.TRUE.equals(channel.getManualRequired())) {
            return false;
        }
        LocalDateTime referenceTime = now == null ? utcNow() : now;
        if (channel.getNextCollectTime() != null) {
            return !channel.getNextCollectTime().isAfter(referenceTime);
        }
        TbInspirationCollectRecord latest = latestCollectRecord(channel);
        if (latest == null) {
            return true;
        }
        LocalDateTime lastRecordTime = latest.getFinishedTime() == null
                ? latest.getStartedTime()
                : latest.getFinishedTime();
        if (lastRecordTime == null) {
            return true;
        }
        return !lastRecordTime.plusSeconds(channelRefreshIntervalSeconds(channel)).isAfter(referenceTime);
    }

    boolean isScheduledCollectableChannel(TbInspirationChannel channel) {
        return isCollectableChannel(channel)
                && !"manual".equals(clean(channel.getCollectPolicy()));
    }

    boolean isCollectableChannel(TbInspirationChannel channel) {
        return isCollectableChannel(channel, false);
    }

    /** 显式手动采集不要求已有订阅；自动调度和重试仍保持按订阅采集的约束。 */
    boolean isCollectableChannel(TbInspirationChannel channel, boolean manualRefresh) {
        if (channel == null) {
            return false;
        }
        String lifecycleStatus = clean(channel.getLifecycleStatus());
        if (!STATUS_ACTIVE.equals(lifecycleStatus)) {
            return false;
        }
        if (!ENTRY_EXECUTABLE_CHANNEL.equals(clean(channel.getEntryType()))
                || !CONFIG_STATUS_READY.equals(clean(channel.getConfigStatus()))
                || Boolean.TRUE.equals(channel.getManualRequired())
                || !COMPLIANCE_ALLOWED.equals(clean(channel.getComplianceStatus()))) {
            return false;
        }
        if (!manualRefresh && "on_follow".equals(clean(channel.getCollectPolicy())) && !hasActiveSubscription(channel)) {
            return false;
        }
        String collectMode = HotspotCollectModeEnum.normalize(channel.getCollectMode());
        if (HotspotCollectModeEnum.isAdapterValue(collectMode)) {
            return hasDedicatedAdapter(channel) && hasExecutableChannelConfig(channel);
        }
        if (!List.of("rss", "json", "html").contains(collectMode)) {
            return false;
        }
        return hasExecutableChannelConfig(channel);
    }

    boolean isRecoveryCandidate(TbInspirationChannel channel) {
        if (channel == null
                || !ENTRY_EXECUTABLE_CHANNEL.equals(clean(channel.getEntryType()))
                || !CONFIG_STATUS_READY.equals(clean(channel.getConfigStatus()))
                || !COMPLIANCE_ALLOWED.equals(clean(channel.getComplianceStatus()))) {
            return false;
        }
        String lifecycleStatus = clean(channel.getLifecycleStatus());
        if (!STATUS_ACTIVE.equals(lifecycleStatus)
                && !(STATUS_RESTRICTED.equals(lifecycleStatus)
                && Boolean.TRUE.equals(channel.getManualRequired()))) {
            return false;
        }
        String collectMode = HotspotCollectModeEnum.normalize(channel.getCollectMode());
        if (HotspotCollectModeEnum.isAdapterValue(collectMode)) {
            return hasDedicatedAdapter(channel) && hasExecutableChannelConfig(channel);
        }
        return List.of("rss", "json", "html").contains(collectMode)
                && hasExecutableChannelConfig(channel);
    }

    boolean hasActiveSubscription(TbInspirationChannel channel) {
        if (channel == null || channel.getId() == null) {
            return false;
        }
        if (followMapper == null) {
            return true;
        }
        Long count = followMapper.countActiveSubscriptionWorkspaces(channel.getId());
        return count != null && count > 0L;
    }

    String nonCollectableChannelReason(TbInspirationChannel channel) {
        if (channel == null) {
            return "渠道不存在";
        }
        String lifecycleStatus = clean(channel.getLifecycleStatus());
        if (!STATUS_ACTIVE.equals(lifecycleStatus)) {
            return lifecycleStatus.isBlank() ? "渠道未启用" : "渠道生命周期状态为 " + lifecycleStatus;
        }
        if (!ENTRY_EXECUTABLE_CHANNEL.equals(clean(channel.getEntryType()))) {
            return "渠道目录类型不是 executable_channel";
        }
        if (!CONFIG_STATUS_READY.equals(clean(channel.getConfigStatus()))) {
            return "渠道配置状态不是 ready";
        }
        if (Boolean.TRUE.equals(channel.getManualRequired())) {
            return "渠道需要人工介入";
        }
        String complianceStatus = clean(channel.getComplianceStatus());
        if (!COMPLIANCE_ALLOWED.equals(complianceStatus)) {
            return "渠道合规状态为 " + defaultText(complianceStatus, "review");
        }
        String collectMode = HotspotCollectModeEnum.normalize(channel.getCollectMode());
        if (HotspotCollectModeEnum.isAdapterValue(collectMode)) {
            String adapterCode = clean(channel.getAdapterCode());
            if (adapterCode.isBlank()) {
                return "adapter 模式缺少 adapterCode，不能进入采集队列";
            }
            if (!hasDedicatedAdapter(channel)) {
                return "adapter 模式 " + adapterCode + " 尚未接入内置适配器，当前不走通用 HTTP 抓取";
            }
            if (!hasExecutableChannelConfig(channel)) {
                return "adapter 模式 " + adapterCode + " 缺少可执行采集配置";
            }
            return "adapter 模式 " + adapterCode + " 当前不能进入采集队列";
        }
        if (!List.of("rss", "json", "html").contains(collectMode)) {
            return collectMode.isBlank() ? "渠道未配置采集模式" : "渠道采集模式不支持：" + collectMode;
        }
        if (!hasExecutableChannelConfig(channel)) {
            return "渠道缺少可执行采集配置";
        }
        return "当前渠道不能进入采集队列";
    }

    boolean hasExecutableChannelConfig(TbInspirationChannel channel) {
        if (channel == null) {
            return false;
        }
        HotspotFetchChannelDTO fetchChannel = fetchChannel(channel);
        if (HotspotCollectModeEnum.isAdapterValue(channel.getCollectMode())) {
            return builtinAdapterService != null
                    && builtinAdapterService.hasExecutableConfig(channel.getAdapterCode(), fetchChannel);
        }
        return sourceFetchService != null && sourceFetchService.hasExecutableConfig(fetchChannel);
    }

    boolean hasDedicatedAdapter(TbInspirationChannel channel) {
        return channel != null
                && builtinAdapterService != null
                && builtinAdapterService.supports(channel.getAdapterCode());
    }

    HotspotFetchChannelDTO fetchChannel(TbInspirationChannel channel) {
        JsonNode config = JsonPayloads.parseJson(channel == null ? "" : channel.getConfigJson());
        JsonNode requestConfig = requestConfig(config);
        var runtimeRequestConfig = JsonPayloads.objectNode();
        if (requestConfig != null && requestConfig.isObject()) {
            requestConfig.fields().forEachRemaining(entry -> runtimeRequestConfig.set(entry.getKey(), entry.getValue()));
        }
        runtimeRequestConfig.set(
                "fetchCheckpoint",
                JsonPayloads.parseJson(channel == null ? "" : channel.getFetchCheckpointJson())
        );
        return new HotspotFetchChannelDTO(
                channelKey(channel),
                channelLabel(channel),
                channel == null ? "" : clean(channel.getCollectMode()),
                channel == null ? "" : clean(channel.getHomeUrl()),
                JsonPayloads.toJsonString(runtimeRequestConfig),
                textConfig(config, "platformKey"),
                textConfig(config, "boardKey"),
                defaultText(
                        textConfig(config, "collectionMode"),
                        channel != null && Boolean.TRUE.equals(channel.getHotlistEnabled())
                                ? HotspotFetchedItem.COLLECTION_MODE_HOT_LIST
                                : "subscription"
                ),
                textConfig(config, "timeWindow"),
                defaultText(channel == null ? "" : channel.getRegionOverride(), textConfig(config, "region", "channelOverrides")),
                defaultText(channel == null ? "" : channel.getLanguageOverride(), textConfig(config, "language", "channelOverrides")),
                textConfig(config, "mediaType"),
                channelSourceTopN(channel),
                defaultText(channel == null ? "" : channel.getTimezoneOverride(), textConfig(config, "sourceTimezone")),
                channel == null ? null : channel.getId(),
                channel == null ? "custom" : clean(channel.getSourceKind()),
                channel != null && Boolean.TRUE.equals(channel.getHotlistEnabled()),
                channel != null && Boolean.TRUE.equals(channel.getSubscriptionEnabled()),
                channel != null && Boolean.TRUE.equals(channel.getHotlistEnabled()) ? "hotlist" : ""
        );
    }

    private int channelRefreshIntervalSeconds(TbInspirationChannel channel) {
        Integer configured = channel == null ? null : channel.getRefreshIntervalSeconds();
        return configured == null || configured <= 0
                ? DEFAULT_CHANNEL_REFRESH_INTERVAL_SECONDS
                : configured;
    }

    private int channelSourceTopN(TbInspirationChannel channel) {
        int configured = intConfig(
                channel,
                "sourceTopN",
                intConfig(channel, "topN", DEFAULT_HOTLIST_SOURCE_TOP_N)
        );
        return Math.max(1, configured);
    }

    private TbInspirationCollectRecord latestCollectRecord(TbInspirationChannel channel) {
        if (collectRecordMapper == null || channel == null) {
            return null;
        }
        if (channel.getLastCollectRecordId() != null) {
            TbInspirationCollectRecord latest = collectRecordMapper.selectById(channel.getLastCollectRecordId());
            if (latest != null) {
                return latest;
            }
        }
        if (channel.getId() == null) {
            return null;
        }
        return collectRecordMapper.selectOne(new LambdaQueryWrapper<TbInspirationCollectRecord>()
                .eq(TbInspirationCollectRecord::getChannelId, channel.getId())
                .orderByDesc(TbInspirationCollectRecord::getStartedTime)
                .orderByDesc(TbInspirationCollectRecord::getId)
                .last("limit 1"));
    }

    private String channelLabel(TbInspirationChannel channel) {
        String name = clean(channel == null ? "" : channel.getChannelName());
        return name.isBlank() ? channelKey(channel) : name;
    }

    private String channelKey(TbInspirationChannel channel) {
        return clean(channel == null ? "" : channel.getChannelKey());
    }

    private int intConfig(TbInspirationChannel channel, String field, int fallback) {
        JsonNode config = JsonPayloads.parseJson(channel == null ? "" : channel.getConfigJson());
        JsonNode node = config.path(field);
        if (node.isNumber()) {
            return node.asInt(fallback);
        }
        try {
            String text = clean(node.asText(""));
            return text.isBlank() ? fallback : Integer.parseInt(text);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private JsonNode requestConfig(JsonNode config) {
        JsonNode requestConfig = config == null ? null : config.get("requestConfig");
        return requestConfig == null || !requestConfig.isObject() ? config : requestConfig;
    }

    private String textConfig(JsonNode config, String field) {
        return textConfig(config, field, "");
    }

    private String textConfig(JsonNode config, String field, String nestedObject) {
        if (config == null || field == null) {
            return "";
        }
        String direct = clean(config.path(field).asText(""));
        if (!direct.isBlank() || nestedObject == null || nestedObject.isBlank()) {
            return direct;
        }
        return clean(config.path(nestedObject).path(field).asText(""));
    }

    private String defaultText(String value, String fallback) {
        String text = clean(value);
        return text.isBlank() ? clean(fallback) : text;
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    record RefreshClaimQuota(
            int coreHotlistLimit,
            int hotlistLimit,
            int subscriptionLimit,
            int activationLimit
    ) {
    }
}
