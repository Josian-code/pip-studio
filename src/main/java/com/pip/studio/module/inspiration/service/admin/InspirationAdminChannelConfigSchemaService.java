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
        String safeSourceKind = firstNotBlank(channel == null ? "" : channel.getSourceKind(), sourceKind, "rss");
        String safeCollectMode = firstNotBlank(channel == null ? "" : channel.getCollectMode(), collectMode, safeSourceKind);
        String safeEntryType = firstNotBlank(channel == null ? "" : channel.getEntryType(), entryType, "executable_channel");
        JsonNode config = JsonPayloads.parseJson(channel == null ? "{}" : channel.getConfigJson());
        if (config == null || !config.isObject()) {
            config = JsonPayloads.objectNode();
        }

        List<FieldDefinition> definitions = definitions(safeCollectMode, safeEntryType, channel == null ? "" : channel.getAdapterCode());
        if (channel != null && "executable_channel".equals(safeEntryType)
                && !Boolean.TRUE.equals(channel.getHotlistEnabled())) {
            definitions = definitions.stream().filter(field -> !Set.of(
                    "rankingOrder", "snapshotMode", "minimumSnapshotItemCount", "allowEmptySnapshot").contains(field.key())).toList();
        }
        Set<String> visibleKeys = new LinkedHashSet<>();
        List<InspirationAdminChannelConfigFieldVO> fields = new ArrayList<>();
        for (FieldDefinition definition : definitions) {
            visibleKeys.add(definition.key());
            JsonNode value = config.get(definition.key());
            boolean writeOnly = writeOnly(definition);
            fields.add(InspirationAdminChannelConfigFieldVO.builder()
                    .fieldKey(definition.key())
                    .label(definition.label())
                    .inputType(definition.inputType())
                    .description(definition.description())
                    .placeholder(definition.placeholder())
                    .required(definition.required())
                    .configured(value != null && !value.isNull())
                    .writeOnly(writeOnly)
                    .value(writeOnly ? null : "json".equals(definition.inputType()) ? value : scalarValue(value))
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
                .sourceUrlSummary(InspirationAdminCatalogQueryService.sanitizeUrl(channel == null ? "" : channel.getSourceUrl()))
                .credentialStatus(credentialStatus(channel))
                .templateChannelId(channel == null ? null : channel.getTemplateChannelId())
                .templateVersion(channel == null ? null : channel.getTemplateVersion())
                .creatorUserId(channel == null ? null : channel.getCreatorUserId())
                .asOfTime(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))
                .build();
    }

    /**
     * 将结构化表单补丁合并到现有配置；补丁只能修改当前采集模式允许的顶层字段。
     */
    public String mergePatch(String currentJson, String patchJson, String collectMode, String entryType) {
        return mergePatch(currentJson, patchJson, collectMode, entryType, "");
    }

    public String mergePatch(String currentJson, String patchJson, String collectMode, String entryType, String adapterCode) {
        if (patchJson == null || clean(patchJson).isBlank()) {
            return normalizeObject(currentJson);
        }
        JsonNode patch = JsonPayloads.parseJson(patchJson);
        if (patch == null || !patch.isObject()) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "结构化采集配置补丁必须是 JSON 对象");
        }
        Map<String, FieldDefinition> allowed = new LinkedHashMap<>();
        definitions(collectMode, entryType, adapterCode).forEach(field -> allowed.put(field.key(), field));
        ObjectNode merged = (ObjectNode) JsonPayloads.parseJson(normalizeObject(currentJson));
        patch.fields().forEachRemaining(entry -> {
            if (!allowed.containsKey(entry.getKey())) {
                throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "不允许修改采集配置字段：" + entry.getKey());
            }
            JsonNode value = entry.getValue();
            if (value == null || value.isNull()) {
                merged.remove(entry.getKey());
                return;
            }
            FieldDefinition definition = allowed.get(entry.getKey());
            if (!value.isValueNode() && !"json".equals(definition.inputType())) {
                throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "采集配置字段必须是字符串、数字或布尔值：" + entry.getKey());
            }
            if ("select".equals(definition.inputType()) && !definition.options().contains(value.asText())) {
                throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "无效的采集配置选项：" + entry.getKey());
            }
            if ("json".equals(definition.inputType()) && !value.isContainerNode()) {
                throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "配置必须是 JSON 对象或数组：" + entry.getKey());
            }
            if ("boolean".equals(definition.inputType()) && !value.isBoolean()
                    || "number".equals(definition.inputType()) && (!value.isNumber() || value.asDouble() < 0)) {
                throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "配置值类型或范围错误：" + entry.getKey());
            }
            merged.set(entry.getKey(), value);
        });
        return configGuard.validateRawConfigJson(JsonPayloads.toJsonString(merged));
    }

    public String validateConfig(String configJson) {
        return configGuard.validateRawConfigJson(normalizeObject(configJson));
    }

    /** 按现有表单字段产生配置差异；请求参数和未登记扩展仅报告修改，不回显原值。 */
    public List<com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminFieldChangeVO> configChanges(
            String beforeJson, String afterJson, String collectMode, String entryType, String adapterCode) {
        JsonNode before = JsonPayloads.parseJson(normalizeObject(beforeJson));
        JsonNode after = JsonPayloads.parseJson(normalizeObject(afterJson));
        Map<String, FieldDefinition> fields = new LinkedHashMap<>();
        definitions(collectMode, entryType, adapterCode).forEach(field -> fields.put(field.key(), field));
        Set<String> keys = new java.util.TreeSet<>();
        before.fieldNames().forEachRemaining(keys::add);
        after.fieldNames().forEachRemaining(keys::add);
        List<com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminFieldChangeVO> changes = new ArrayList<>();
        for (String key : keys) {
            if (java.util.Objects.equals(before.get(key), after.get(key))) continue;
            FieldDefinition field = fields.get(key);
            boolean redacted = field == null || writeOnly(field) || "json".equals(field.inputType());
            changes.add(com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminFieldChangeVO.builder()
                    .fieldCode("config." + key).fieldName(field == null ? key : field.label())
                    .beforeValue(configChangeValue(before.get(key), redacted))
                    .afterValue(configChangeValue(after.get(key), redacted)).highRisk(true).build());
        }
        return changes;
    }

    private String configChangeValue(JsonNode value, boolean redacted) {
        if (value == null || value.isNull()) return "未配置";
        if (redacted) return "已配置（不回显）";
        String text = value.asText();
        return text.startsWith("http://") || text.startsWith("https://")
                ? InspirationAdminCatalogQueryService.sanitizeUrl(text) : text;
    }

    private boolean writeOnly(FieldDefinition field) {
        return Set.of("headers", "queryParams", "body", "formBody", "sources", "httpSequence",
                "preflight", "itemDetailRequest", "feedUrlTemplate", "routeTemplate", "referer").contains(field.key());
    }

    private List<FieldDefinition> definitions(String collectMode, String entryType, String adapterCode) {
        Map<String, FieldDefinition> fields = new LinkedHashMap<>();
        if (!"executable_channel".equals(clean(entryType))) {
            add(fields, "requiresInstantiation", "需要填写参数", "boolean", false, "模板本身不采集内容", "");
            add(fields, "route", "路由", "text", false, "", "");
            add(fields, "routeTemplate", "路由模板", "text", false, "只影响新实例，已有实例保持原参数和版本", "");
            return List.copyOf(fields.values());
        }
        add(fields, "sourceName", "来源名称", "text", false, "用于采集证据和来源展示", "例如：微博热搜");
        add(fields, "sourceTimezone", "来源时区", "text", false, "解析上游时间时使用的 IANA 时区", "例如：Asia/Shanghai");
        add(fields, "rankingOrder", "排名依据", "select", false, "按 Feed 条目顺序形成排名", "", List.of("feed_order"));
        add(fields, "snapshotMode", "快照模式", "select", false, "完整榜单快照", "", List.of("full"));
        add(fields, "minimumSnapshotItemCount", "最小快照条目数", "number", false, "避免不完整响应造成误下榜", "");
        add(fields, "allowEmptySnapshot", "允许空快照", "boolean", false, "上游明确返回合法空榜时允许保存空快照", "");
        add(fields, "maxResponseBytes", "响应大小上限", "number", false, "单次 Feed 响应允许的最大字节数", "例如：5242880");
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
