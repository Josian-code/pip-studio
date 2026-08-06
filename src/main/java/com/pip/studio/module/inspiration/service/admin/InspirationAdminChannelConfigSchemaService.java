package com.pip.studio.module.inspiration.service.admin;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelConfigFieldVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelConfigSchemaVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotChannelConfigGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 后台渠道结构化配置目录和补丁合并服务。
 */
@Service
@RequiredArgsConstructor
public class InspirationAdminChannelConfigSchemaService {

    private static final String DEFAULT_SCHEMA_VERSION = "inspiration-channel-v1";

    private final TbInspirationChannelMapper channelMapper;
    private final HotspotChannelConfigGuard configGuard;

    private Clock clock = Clock.systemUTC();

    public InspirationAdminChannelConfigSchemaVO schema(
            Long channelId,
            String sourceKind,
            String collectMode,
            String entryType
    ) {
        TbInspirationChannel channel = channelId == null ? null : requireChannel(channelId);
        String safeSourceKind = firstNotBlank(sourceKind, channel == null ? "" : channel.getSourceKind(), "rss");
        String safeCollectMode = firstNotBlank(collectMode, channel == null ? "" : channel.getCollectMode(), safeSourceKind);
        String safeEntryType = firstNotBlank(entryType, channel == null ? "" : channel.getEntryType(), "executable_channel");
        JsonNode config = JsonPayloads.parseJson(channel == null ? "{}" : channel.getConfigJson());
        if (config == null || !config.isObject()) {
            config = JsonPayloads.objectNode();
        }

        List<FieldDefinition> definitions = definitions(safeCollectMode, safeEntryType);
        Set<String> visibleKeys = new LinkedHashSet<>();
        List<InspirationAdminChannelConfigFieldVO> fields = new ArrayList<>();
        for (FieldDefinition definition : definitions) {
            visibleKeys.add(definition.key());
            JsonNode value = config.get(definition.key());
            fields.add(InspirationAdminChannelConfigFieldVO.builder()
                    .fieldKey(definition.key())
                    .label(definition.label())
                    .inputType(definition.inputType())
                    .description(definition.description())
                    .placeholder(definition.placeholder())
                    .required(definition.required())
                    .value(scalarValue(value))
                    .options(definition.options())
                    .build());
        }
        List<String> advancedKeys = new ArrayList<>();
        config.fieldNames().forEachRemaining(key -> {
            if (!visibleKeys.contains(key)) {
                advancedKeys.add(key);
            }
        });
        advancedKeys.sort(String::compareTo);

        return InspirationAdminChannelConfigSchemaVO.builder()
                .channelId(channel == null ? null : channel.getId())
                .schemaVersion(firstNotBlank(channel == null ? "" : channel.getConfigSchemaVersion(), DEFAULT_SCHEMA_VERSION))
                .sourceKind(safeSourceKind)
                .collectMode(safeCollectMode)
                .entryType(safeEntryType)
                .fields(fields)
                .configuredFieldCount(config.size())
                .advancedFieldKeys(advancedKeys)
                .templateSchema(templateSchema(channel))
                .sourceUrlConfigured(channel != null && !clean(channel.getSourceUrl()).isBlank())
                .credentialStatus(credentialStatus(channel))
                .asOfTime(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))
                .build();
    }

    /**
     * 将结构化表单补丁合并到现有配置；补丁只能修改当前采集模式允许的顶层字段。
     */
    public String mergePatch(String currentJson, String patchJson, String collectMode, String entryType) {
        if (patchJson == null || clean(patchJson).isBlank()) {
            return normalizeObject(currentJson);
        }
        JsonNode patch = JsonPayloads.parseJson(patchJson);
        if (patch == null || !patch.isObject()) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "结构化采集配置补丁必须是 JSON 对象");
        }
        Set<String> allowed = new LinkedHashSet<>();
        definitions(collectMode, entryType).forEach(field -> allowed.add(field.key()));
        ObjectNode merged = (ObjectNode) JsonPayloads.parseJson(normalizeObject(currentJson));
        patch.fields().forEachRemaining(entry -> {
            if (!allowed.contains(entry.getKey())) {
                throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "不允许修改采集配置字段：" + entry.getKey());
            }
            JsonNode value = entry.getValue();
            if (value == null || value.isNull()) {
                merged.remove(entry.getKey());
                return;
            }
            if (!value.isValueNode()) {
                throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "采集配置字段必须是字符串、数字或布尔值：" + entry.getKey());
            }
            merged.set(entry.getKey(), value);
        });
        return configGuard.validateRawConfigJson(JsonPayloads.toJsonString(merged));
    }

    private List<FieldDefinition> definitions(String collectMode, String entryType) {
        Map<String, FieldDefinition> fields = new LinkedHashMap<>();
        add(fields, "sourceName", "来源名称", "text", false, "用于采集证据和来源展示", "例如：微博热搜");
        add(fields, "sourceTimezone", "来源时区", "text", false, "解析上游时间时使用的 IANA 时区", "例如：Asia/Shanghai");
        add(fields, "sourceTopN", "单次条目上限", "number", false, "限制单次采集进入解析链路的条目数", "例如：50");

        String mode = clean(collectMode).toLowerCase();
        if ("json".equals(mode)) {
            add(fields, "method", "请求方式", "select", false, "JSON API 的 HTTP 请求方式", "", List.of("GET", "POST"));
            add(fields, "itemsPath", "条目路径", "text", true, "响应 JSON 中的条目数组路径", "例如：data.list");
            add(fields, "titlePath", "标题路径", "text", true, "单条记录中的标题字段路径", "例如：title");
            add(fields, "urlPath", "原文路径", "text", false, "单条记录中的原文地址字段路径", "例如：url");
            add(fields, "rankPath", "排名路径", "text", false, "单条记录中的原始排名字段路径", "例如：rank");
            add(fields, "rawHeatTextPath", "原始热度路径", "text", false, "阅读、点赞或热度文本字段路径", "例如：hot");
            add(fields, "summaryPath", "摘要路径", "text", false, "摘要字段路径", "例如：summary");
            add(fields, "imagePath", "封面路径", "text", false, "图片或封面字段路径", "例如：cover");
            add(fields, "publishedAtPath", "发布时间路径", "text", false, "发布时间字段路径", "例如：publishedAt");
            add(fields, "authorPath", "作者路径", "text", false, "作者字段路径", "例如：author");
        } else if ("html".equals(mode)) {
            add(fields, "itemSelector", "条目选择器", "text", true, "定位每条榜单或内容记录的 CSS 选择器", "例如：.ranking-list > li");
            add(fields, "titleSelector", "标题选择器", "text", true, "相对条目节点提取标题", "例如：.title");
            add(fields, "urlSelector", "链接选择器", "text", false, "相对条目节点定位链接", "例如：a");
            add(fields, "urlAttribute", "链接属性", "text", false, "链接所在属性名", "默认 href");
            add(fields, "summarySelector", "摘要选择器", "text", false, "摘要节点选择器", "例如：.summary");
            add(fields, "imageSelector", "封面选择器", "text", false, "图片节点选择器", "例如：img");
            add(fields, "rankSelector", "排名选择器", "text", false, "原始排名节点选择器", "例如：.rank");
            add(fields, "rawHeatTextSelector", "原始热度选择器", "text", false, "阅读、点赞或热度节点选择器", "例如：.hot");
            add(fields, "publishedAtSelector", "发布时间选择器", "text", false, "发布时间节点选择器", "例如：time");
            add(fields, "authorSelector", "作者选择器", "text", false, "作者节点选择器", "例如：.author");
        } else if ("adapter".equals(mode)) {
            add(fields, "boardKey", "榜单 Key", "text", false, "Adapter 内部用于区分榜单或频道的稳定 Key", "例如：hot-search");
            add(fields, "timeWindow", "时间窗口", "text", false, "Adapter 支持的时间窗口", "例如：day");
            add(fields, "region", "区域", "text", false, "Adapter 请求使用的区域", "例如：cn");
            add(fields, "language", "语言", "text", false, "Adapter 请求使用的语言", "例如：zh-CN");
            add(fields, "mediaType", "媒体类型", "text", false, "Adapter 内容类型提示", "例如：video");
            add(fields, "allowEmptySnapshot", "允许空快照", "boolean", false, "上游明确返回合法空榜时允许保存空快照", "");
        } else {
            add(fields, "feedKind", "Feed 类型", "select", false, "RSS/Atom 解析提示", "", List.of("rss", "atom", "json_feed"));
            add(fields, "rankingOrder", "排名方向", "select", false, "榜单排名方向", "", List.of("asc", "desc"));
            add(fields, "snapshotMode", "快照模式", "select", false, "Feed 是否按榜单快照解释", "", List.of("ranking", "stream"));
            add(fields, "allowEmptySnapshot", "允许空快照", "boolean", false, "上游明确返回合法空榜时允许保存空快照", "");
            add(fields, "maxResponseBytes", "响应大小上限", "number", false, "单次 Feed 响应允许的最大字节数", "例如：5242880");
        }

        if (!"executable_channel".equals(clean(entryType))) {
            add(fields, "route", "路由模板", "text", true, "实例化时使用的 RSSHub 或 Bridge 路由", "例如：/bilibili/user/dynamic/:uid");
            add(fields, "providerType", "Provider 类型", "select", true, "路由由哪个受控 Provider 执行", "", List.of("rsshub", "rss-bridge", "direct"));
            add(fields, "requiresInstantiation", "需要实例化", "boolean", true, "模板本身不可采集，用户填写参数后生成实例", "");
        }
        return List.copyOf(fields.values());
    }

    private void add(Map<String, FieldDefinition> fields, String key, String label, String inputType,
                     boolean required, String description, String placeholder) {
        add(fields, key, label, inputType, required, description, placeholder, List.of());
    }

    private void add(Map<String, FieldDefinition> fields, String key, String label, String inputType,
                     boolean required, String description, String placeholder, List<String> options) {
        fields.put(key, new FieldDefinition(key, label, inputType, required, description, placeholder, options));
    }

    private TbInspirationChannel requireChannel(Long channelId) {
        TbInspirationChannel channel = channelMapper.selectOne(Wrappers.<TbInspirationChannel>lambdaQuery()
                .eq(TbInspirationChannel::getId, channelId)
                .eq(TbInspirationChannel::getDeleted, 0)
                .last("LIMIT 1"));
        if (channel == null) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        return channel;
    }

    private String normalizeObject(String value) {
        JsonNode node = JsonPayloads.parseJson(clean(value).isBlank() ? "{}" : value);
        if (node == null || !node.isObject()) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "采集配置必须是 JSON 对象");
        }
        return JsonPayloads.toJsonString(node);
    }

    private Object templateSchema(TbInspirationChannel channel) {
        JsonNode schema = JsonPayloads.parseJson(channel == null ? "{}" : channel.getTemplateSchemaJson());
        return schema != null && schema.isObject() ? schema : JsonPayloads.objectNode();
    }

    private Object scalarValue(JsonNode value) {
        if (value == null || value.isNull() || !value.isValueNode()) {
            return null;
        }
        if (value.isBoolean()) return value.asBoolean();
        if (value.isIntegralNumber()) return value.asLong();
        if (value.isFloatingPointNumber()) return value.asDouble();
        return value.asText();
    }

    private String credentialStatus(TbInspirationChannel channel) {
        if (channel == null || "none".equalsIgnoreCase(clean(channel.getAuthMode()))) return "not_required";
        return clean(channel.getCredentialProfileKey()).isBlank()
                || "none".equalsIgnoreCase(clean(channel.getCredentialProfileKey()))
                ? "missing"
                : "configured_redacted";
    }

    private String firstNotBlank(String... values) {
        for (String value : values) {
            if (!clean(value).isBlank()) return clean(value);
        }
        return "";
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }

    private record FieldDefinition(
            String key,
            String label,
            String inputType,
            boolean required,
            String description,
            String placeholder,
            List<String> options
    ) {
    }
}
