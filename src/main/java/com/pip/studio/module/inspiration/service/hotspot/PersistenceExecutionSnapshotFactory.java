package com.pip.studio.module.inspiration.service.hotspot;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.enums.HotspotCollectModeEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationConfigProfile;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbInspirationConfigProfileMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 生成采集批次执行快照。
 *
 * <p>快照属于持久化审计事实：记录渠道、平台和当时采用的已发布策略，
 * 同时脱敏令牌、Cookie、密码等配置。它不参与采集、归一化或查询排序。</p>
 */
@Component
public class PersistenceExecutionSnapshotFactory {

    private static final String PROFILE_STATUS_PUBLISHED = "published";
    private static final String PROFILE_SCOPE_GLOBAL = "global";
    private static final Set<String> EXECUTION_PROFILE_TYPES = Set.of(
            "collection", "dedup", "heat", "industry", "quality", "retention", "subscription"
    );
    private static final Set<String> SENSITIVE_CONFIG_KEYS = Set.of(
            "authorization", "cookie", "cookies", "password", "secret", "token",
            "access_token", "refresh_token", "api_key", "apikey"
    );

    private final TbInspirationConfigProfileMapper configProfileMapper;
    private final TbInspirationPlatformMapper platformMapper;
    private final HotspotIdentityService identityService;

    public PersistenceExecutionSnapshotFactory(
            TbInspirationConfigProfileMapper configProfileMapper,
            TbInspirationPlatformMapper platformMapper,
            HotspotIdentityService identityService
    ) {
        this.configProfileMapper = configProfileMapper;
        this.platformMapper = platformMapper;
        this.identityService = identityService;
    }

    public String create(TbInspirationChannel channel) {
        if (channel == null) {
            return JsonPayloads.toJsonString(JsonPayloads.objectNode());
        }
        ObjectNode root = JsonPayloads.objectNode();
        ObjectNode channelSnapshot = root.putObject("channel");
        channelSnapshot.put("channelId", channel.getId());
        channelSnapshot.put("channelKey", clean(channel.getChannelKey()));
        channelSnapshot.put("sourceKind", clean(channel.getSourceKind()));
        channelSnapshot.put("hotlistEnabled", Boolean.TRUE.equals(channel.getHotlistEnabled()));
        channelSnapshot.put("subscriptionEnabled", Boolean.TRUE.equals(channel.getSubscriptionEnabled()));
        channelSnapshot.put("collectMode", collectMode(channel));
        channelSnapshot.put("adapterCode", adapterCode(channel));
        channelSnapshot.put("authMode", defaultText(channel.getAuthMode(), "none"));
        channelSnapshot.put(
                "configSchemaVersion",
                defaultText(channel.getConfigSchemaVersion(), "inspiration-channel-v1")
        );
        channelSnapshot.put("configHash", configHash(channel));
        channelSnapshot.set("config", redact(JsonPayloads.parseJson(channel.getConfigJson())));

        ObjectNode platformSnapshot = root.putObject("platform");
        TbInspirationPlatform platform = channel.getPlatformId() == null || platformMapper == null
                ? null
                : platformMapper.selectById(channel.getPlatformId());
        platformSnapshot.put("platformId", channel.getPlatformId());
        platformSnapshot.put("platformKey", platform == null ? "" : clean(platform.getPlatformKey()));
        platformSnapshot.put("platformName", platform == null ? "" : clean(platform.getPlatformName()));
        platformSnapshot.put(
                "heatWeight",
                platform == null || platform.getHeatWeight() == null
                        ? BigDecimal.ONE
                        : platform.getHeatWeight()
        );

        ObjectNode profiles = root.putObject("profiles");
        if (configProfileMapper != null) {
            List<TbInspirationConfigProfile> published = safeList(configProfileMapper.selectList(
                    new LambdaQueryWrapper<TbInspirationConfigProfile>()
                            .in(TbInspirationConfigProfile::getConfigType, EXECUTION_PROFILE_TYPES)
                            .eq(TbInspirationConfigProfile::getScopeType, PROFILE_SCOPE_GLOBAL)
                            .eq(TbInspirationConfigProfile::getScopeKey, PROFILE_SCOPE_GLOBAL)
                            .eq(TbInspirationConfigProfile::getStatus, PROFILE_STATUS_PUBLISHED)
                            .orderByAsc(TbInspirationConfigProfile::getConfigType)
                            .orderByDesc(TbInspirationConfigProfile::getPublishedTime)
            ));
            Map<String, TbInspirationConfigProfile> latest = new LinkedHashMap<>();
            for (TbInspirationConfigProfile profile : published) {
                if (profile != null) {
                    latest.putIfAbsent(profile.getConfigType(), profile);
                }
            }
            latest.forEach((type, profile) -> {
                ObjectNode node = profiles.putObject(type);
                node.put("id", profile.getId());
                node.put("version", clean(profile.getConfigVersion()));
                node.put("schemaVersion", clean(profile.getSchemaVersion()));
                node.put("hash", clean(profile.getConfigHash()));
                node.set("config", redact(JsonPayloads.parseJson(profile.getConfigJson())));
            });
        }
        return JsonPayloads.toJsonString(root);
    }

    private JsonNode redact(JsonNode source) {
        if (source == null || source.isNull() || source.isMissingNode()) {
            return JsonPayloads.objectNode();
        }
        JsonNode copy = source.deepCopy();
        redactNode(copy);
        return copy;
    }

    private void redactNode(JsonNode node) {
        if (node == null) {
            return;
        }
        if (node.isObject()) {
            ObjectNode object = (ObjectNode) node;
            List<String> fields = new ArrayList<>();
            object.fieldNames().forEachRemaining(fields::add);
            for (String field : fields) {
                JsonNode value = object.get(field);
                if (SENSITIVE_CONFIG_KEYS.contains(field.toLowerCase(Locale.ROOT))) {
                    object.put(field, "***");
                } else {
                    redactNode(value);
                }
            }
        } else if (node.isArray()) {
            node.forEach(this::redactNode);
        }
    }

    private String collectMode(TbInspirationChannel channel) {
        String mode = HotspotCollectModeEnum.normalize(channel == null ? "" : channel.getCollectMode());
        return HotspotCollectModeEnum.isAllowedValue(mode)
                ? mode
                : HotspotCollectModeEnum.JSON.getValue();
    }

    private String adapterCode(TbInspirationChannel channel) {
        String code = clean(channel == null ? "" : channel.getAdapterCode());
        if (!code.isBlank()) {
            return code;
        }
        return switch (collectMode(channel)) {
            case "rss" -> "generic_rss";
            case "html" -> "generic_html";
            case "adapter" -> "generic_adapter";
            default -> "generic_json";
        };
    }

    private String configHash(TbInspirationChannel channel) {
        String configured = clean(channel == null ? "" : channel.getConfigHash());
        if (configured.length() == 64) {
            return configured;
        }
        String config = channel == null ? "{}" : jsonObject(channel.getConfigJson());
        return identityService == null ? "" : identityService.sha256(config);
    }

    private String jsonObject(String value) {
        JsonNode node = JsonPayloads.parseJson(value);
        return node != null && node.isObject() ? JsonPayloads.toJsonString(node) : "{}";
    }

    private List<TbInspirationConfigProfile> safeList(List<TbInspirationConfigProfile> values) {
        return values == null ? List.of() : values;
    }

    private String defaultText(String value, String fallback) {
        String text = clean(value);
        return text.isBlank() ? fallback : text;
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
