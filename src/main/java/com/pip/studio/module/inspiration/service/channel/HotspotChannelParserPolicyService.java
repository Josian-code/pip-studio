package com.pip.studio.module.inspiration.service.channel;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelParserPolicyDTO;
import com.pip.studio.module.inspiration.service.identity.HotspotIdentityService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Set;

/**
 * 热点渠道 Feed 解析策略服务，负责结构化更新渠道配置并保留其他采集参数。
 */
@Service
@RequiredArgsConstructor
public class HotspotChannelParserPolicyService {

    private static final String ENGINE_ROME = "rome";
    private static final String ENGINE_FEEDPARSER = "feedparser";
    private static final String ENGINE_LEGACY = "legacy-dom";
    private static final String ENGINE_NONE = "none";
    private static final Set<String> PRIMARY_ENGINES = Set.of(
            ENGINE_ROME,
            ENGINE_FEEDPARSER,
            ENGINE_LEGACY
    );
    private static final Set<String> OPTIONAL_ENGINES = Set.of(
            ENGINE_ROME,
            ENGINE_FEEDPARSER,
            ENGINE_LEGACY,
            ENGINE_NONE
    );

    private final TbInspirationChannelMapper channelMapper;
    private final HotspotChannelConfigGuard channelConfigGuard;
    private final HotspotIdentityService identityService;

    /**
     * 更新一个 RSS 渠道的主解析、失败回退和影子解析策略。
     *
     * @param channelId     渠道 ID
     * @param primaryEngine 主解析器
     * @param fallbackEngine 失败回退解析器或 none
     * @param shadowEngine  影子解析器或 none
     * @param operatorUserId 操作者用户 ID
     * @return 更新后的解析策略
     */
    @Transactional(rollbackFor = Exception.class)
    public HotspotChannelParserPolicyDTO updatePolicy(
            Long channelId,
            String primaryEngine,
            String fallbackEngine,
            String shadowEngine,
            Long operatorUserId
    ) {
        TbInspirationChannel channel = requireFeedChannel(channelId);
        String primary = requireEngine(primaryEngine, PRIMARY_ENGINES, "主解析器");
        String fallback = requireEngine(fallbackEngine, OPTIONAL_ENGINES, "失败回退解析器");
        String shadow = requireEngine(shadowEngine, OPTIONAL_ENGINES, "影子解析器");
        if (primary.equals(fallback)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "失败回退解析器不能与主解析器相同。");
        }
        if (primary.equals(shadow)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "影子解析器不能与主解析器相同。");
        }

        ObjectNode config = parseConfig(channel.getConfigJson());
        ObjectNode policy = JsonPayloads.objectNode();
        policy.put("primary", primary);
        policy.put("fallback", fallback);
        policy.put("shadow", shadow);
        config.set("feedParserPolicy", policy);

        String normalizedConfig = channelConfigGuard.validateRawConfigJson(JsonPayloads.toJsonString(config));
        channel.setConfigJson(normalizedConfig);
        channel.setConfigHash(identityService.sha256(normalizedConfig));
        channel.setOperatorUserId(operatorUserId);
        channel.setRefreshTime(System.currentTimeMillis());
        channel.setUpdateTime(LocalDateTime.now());
        if (channelMapper.updateById(channel) != 1) {
            throw new BusinessException(Code.DB_EXCEPTION, "渠道解析策略更新失败，请刷新后重试。");
        }
        return toDTO(channel, primary, fallback, shadow);
    }

    /**
     * 把一个 RSS 渠道回退到 ROME 单引擎策略。
     *
     * @param channelId      渠道 ID
     * @param operatorUserId 操作者用户 ID
     * @return 回退后的解析策略
     */
    @Transactional(rollbackFor = Exception.class)
    public HotspotChannelParserPolicyDTO rollbackToRome(Long channelId, Long operatorUserId) {
        return updatePolicy(channelId, ENGINE_ROME, ENGINE_NONE, ENGINE_NONE, operatorUserId);
    }

    private TbInspirationChannel requireFeedChannel(Long channelId) {
        if (channelId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "渠道 ID 不能为空。");
        }
        TbInspirationChannel channel = channelMapper.selectById(channelId);
        if (channel == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND, "热点渠道不存在。");
        }
        if (!"rss".equals(normalize(channel.getCollectMode()))) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "只有 RSS/Feed 渠道可以配置 Feed 解析策略。");
        }
        return channel;
    }

    private ObjectNode parseConfig(String configJson) {
        JsonNode config = JsonPayloads.parseJson(configJson);
        if (config == null || !config.isObject()) {
            throw new BusinessException(Code.REQUEST_BODY_INVALID, "渠道采集配置必须是 JSON 对象。");
        }
        return ((ObjectNode) config).deepCopy();
    }

    private String requireEngine(String value, Set<String> allowed, String fieldName) {
        String engine = normalize(value);
        if (!allowed.contains(engine)) {
            throw new BusinessException(
                    Code.PARAM_VERIFY_FAILED,
                    fieldName + "仅支持 rome、feedparser、legacy-dom"
                            + (allowed.contains(ENGINE_NONE) ? "、none。" : "。")
            );
        }
        return engine;
    }

    private HotspotChannelParserPolicyDTO toDTO(
            TbInspirationChannel channel,
            String primary,
            String fallback,
            String shadow
    ) {
        return HotspotChannelParserPolicyDTO.builder()
                .channelId(channel.getId())
                .channelKey(JsonPayloads.text(channel.getChannelKey()))
                .channelName(JsonPayloads.text(channel.getChannelName()))
                .collectMode(JsonPayloads.text(channel.getCollectMode()))
                .primaryEngine(primary)
                .fallbackEngine(fallback)
                .shadowEngine(shadow)
                .configJson(JsonPayloads.blankDefault(channel.getConfigJson(), "{}"))
                .operatorUserId(channel.getOperatorUserId())
                .updateTime(channel.getUpdateTime())
                .build();
    }

    private String normalize(String value) {
        return JsonPayloads.text(value).toLowerCase(Locale.ROOT);
    }
}
