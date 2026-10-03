package com.pip.studio.module.account.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SpecVersion;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformRuleCompilationDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 规则结构与本地字段 Schema 校验。JSON Schema 语义复用 networknt；
 * 此处只限制产品允许的配置语言及资源预算，不实现第二套条件表达式引擎。
 */
@Service
public class PlatformRuleValidationService {
    /** 本版持久化规则格式版本，升级需显式迁移。 */
    public static final int SCHEMA_VERSION = 1;
    /** 含受控协议绑定的新规则版本；不自动迁移固定平台旧规则。 */
    public static final int PROTOCOL_SCHEMA_VERSION = 2;
    /** 规则内协议引用的独立契约版本。 */
    private static final int BINDING_SCHEMA_VERSION = 1;
    /** 完整规则规范 JSON 最大体量，单位字节。 */
    private static final int MAX_RULE_BYTES = 128 * 1024;
    /** 单份字段 Schema 最大嵌套深度。 */
    private static final int MAX_DEPTH = 12;
    /** 单份字段 Schema 最大节点数。 */
    private static final int MAX_NODES = 2048;
    /** 单份规则的字段、媒体角色和 scope 数量上限。 */
    private static final int MAX_ENTRIES = 64;
    /** 有限键名，不接受 URL、路径或表达式。 */
    private static final Pattern KEY = Pattern.compile("[a-zA-Z][a-zA-Z0-9_.-]{0,127}");
    /** 授权 scope 是标识，不作为 URL 解析。 */
    private static final Pattern SCOPE = Pattern.compile("[a-zA-Z][a-zA-Z0-9_.:-]{0,127}");
    /** 明确媒体类型，不接受通配 MIME。 */
    private static final Pattern MIME = Pattern.compile("[a-z0-9][a-z0-9.+-]*/[a-z0-9][a-z0-9.+-]*");
    /** 允许的无引用、无正则、无脚本字段 Schema 子集。 */
    private static final Set<String> KEYWORDS = Set.of(
            "$schema", "type", "properties", "required", "additionalProperties",
            "items", "enum", "const", "minLength", "maxLength", "minItems", "maxItems",
            "minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum",
            "minProperties", "maxProperties", "allOf", "anyOf", "oneOf", "not",
            "if", "then", "else", "dependentRequired", "title", "description",
            "dictionaryKey", "x-dictionaryKey");
    /** 单 Schema 子节点关键字。 */
    private static final Set<String> CHILD_SCHEMAS = Set.of("items", "not", "if", "then", "else");
    /** 数组 Schema 子节点关键字。 */
    private static final Set<String> SCHEMA_ARRAYS = Set.of("allOf", "anyOf", "oneOf");
    /** 唯一允许的标准方言；由依赖内置资源解析，不抓取管理员提供的地址。 */
    private static final String DIALECT = "https://json-schema.org/draft/2020-12/schema";
    /** 本地固定的字段校验工厂，不注册自定义执行关键字。 */
    private static final JsonSchemaFactory FACTORY = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
    /** networknt 自带的元 Schema，校验 required/type 等关键字值是否合法。 */
    private static final JsonSchema META_SCHEMA = FACTORY.getSchema(SchemaLocation.of(DIALECT));
    /** 有序 Map 序列化保证 PostgreSQL jsonb 改变对象键顺序后摘要仍一致。 */
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);

    /**
     * 校验规格并生成规范 JSON 与 SHA-256；不访问第三方，不修改验证/发布状态。
     *
     * @param spec 不含账号、秘密和执行脚本的规则规格
     * @return 校验通过的独立快照；非法配置抛出稳定业务错误
     */
    public PlatformRuleCompilationDTO compile(PlatformRuleSpecDTO spec) {
        require(spec != null && (spec.schemaVersion() == SCHEMA_VERSION
                || spec.schemaVersion() == PROTOCOL_SCHEMA_VERSION), "不支持的规则结构版本");
        if (spec.schemaVersion() == SCHEMA_VERSION) {
            require(spec.protocolBinding() == null, "固定平台规则不能包含协议绑定");
        } else {
            var binding = spec.protocolBinding();
            require(binding != null && binding.schemaVersion() == BINDING_SCHEMA_VERSION
                    && binding.protocolContractVersion() > 0, "协议绑定缺失或版本无效");
            requireKey(binding.protocolKey());
            requireKey(binding.endpointProfileKey());
            if (binding.applicationKey() != null) requireKey(binding.applicationKey());
        }
        requireKey(spec.adapterKey());
        requireKey(spec.connectionStrategyKey());
        requireKey(spec.stylePolicyKey());
        require(spec.minAdapterVersion() > 0 && spec.maxAdapterVersion() >= spec.minAdapterVersion()
                && spec.stylePolicyVersion() > 0, "适配器或样式版本范围无效");
        requireList(spec.requiredScopes());
        Set<String> scopes = new HashSet<>();
        for (String scope : spec.requiredScopes()) {
            require(scope != null && SCOPE.matcher(scope).matches() && scopes.add(scope), "授权范围无效或重复");
        }
        JsonNode schema = spec.fieldsSchema();
        require(schema != null && schema.isObject() && schema.path("type").asText().equals("object")
                && schema.path("properties").isObject()
                && schema.path("additionalProperties").isBoolean()
                && !schema.path("additionalProperties").booleanValue(), "字段根结构必须是禁止额外字段的对象");
        boundedTree(schema, 0, new int[]{0});
        checkSchemaLanguage(schema);
        // 字典标识是本产品受控 annotation，不参与 JSON Schema 元语言校验。
        require(META_SCHEMA.validate(stripProductAnnotations(schema)).isEmpty(),
                "字段 Schema 关键字或值无效");
        checkFieldReferences(schema, Set.of());
        requireList(spec.fields());
        Set<String> fields = new HashSet<>();
        for (PlatformRuleSpecDTO.FieldDTO field : spec.fields()) {
            require(field != null, "字段不能为空");
            requireKey(field.key());
            require(fields.add(field.key()) && schema.path("properties").has(field.key()), "字段重复或未在 Schema 声明");
            require(field.source() != null && field.label() != null
                    && !field.label().isBlank() && field.label().length() <= MAX_ENTRIES, "字段名称或来源无效");
        }
        require(fields.size() == schema.path("properties").size(), "所有根字段必须有展示与来源定义");
        requireList(spec.mediaRules());
        Set<String> roles = new HashSet<>();
        for (PlatformRuleSpecDTO.MediaRuleDTO media : spec.mediaRules()) {
            require(media != null, "媒体规则不能为空");
            requireKey(media.role());
            require(roles.add(media.role()), "媒体角色重复");
            requireList(media.mimeTypes());
            require(!media.mimeTypes().isEmpty() && new HashSet<>(media.mimeTypes()).size() == media.mimeTypes().size(),
                    "媒体类型缺失或重复");
            for (String mime : media.mimeTypes()) {
                require(mime != null && MIME.matcher(mime).matches(), "媒体 MIME 无效");
            }
            require(media.minCount() >= 0 && media.maxCount() >= media.minCount() && media.maxCount() > 0,
                    "媒体数量范围无效");
            require(media.maxBytes() == null || media.maxBytes() > 0, "媒体字节限制无效");
            requireDimension(media.minWidthPx(), media.maxWidthPx());
            requireDimension(media.minHeightPx(), media.maxHeightPx());
        }
        try {
            FACTORY.getSchema(stripProductAnnotations(schema)).initializeValidators();
            Map<?, ?> normalized = MAPPER.convertValue(spec, Map.class);
            String json = MAPPER.writeValueAsString(normalized);
            require(json.getBytes(StandardCharsets.UTF_8).length <= MAX_RULE_BYTES, "规则体量超出限制");
            return new PlatformRuleCompilationDTO(json, DigestUtil.sha256Hex(json),
                    MAPPER.readValue(json, PlatformRuleSpecDTO.class));
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID, "规则无法规范化或编译");
        }
    }

    /**
     * 校验数据库中的规则快照；不容忍 jsonb 损坏或未知结构静默降级。
     *
     * @param json 已保存的规则 JSON
     * @return 与键顺序无关的规范快照
     */
    public PlatformRuleCompilationDTO read(String json) {
        require(json != null && json.length() <= MAX_RULE_BYTES, "规则为空或超出限制");
        try {
            var tree = MAPPER.readTree(json);
            require(tree.path("schemaVersion").asInt() != SCHEMA_VERSION || !tree.has("protocolBinding"),
                    "规则 v1 必须省略协议绑定字段");
            return compile(MAPPER.readValue(json, PlatformRuleSpecDTO.class));
        } catch (JsonProcessingException e) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID, "规则 JSON 无效");
        }
    }

    /**
     * 在无副作用准备阶段验证发布字段；返回是否符合规则，不把成品原文写入错误或日志。
     *
     * @param spec 已配置的规则
     * @param fields 待验证的平台字段对象
     * @return 结构及字段条件均满足时为 true
     */
    public boolean acceptsFields(PlatformRuleSpecDTO spec, JsonNode fields) {
        PlatformRuleCompilationDTO compiled = compile(spec);
        return fields != null && fields.isObject()
                && FACTORY.getSchema(stripProductAnnotations(compiled.spec().fieldsSchema()))
                .validate(fields).isEmpty();
    }

    private void checkSchemaLanguage(JsonNode schema) {
        require(schema.isBoolean() || schema.isObject(), "Schema 子节点必须为对象或布尔值");
        if (schema.isBoolean()) {
            return;
        }
        schema.fields().forEachRemaining(entry -> {
            String key = entry.getKey();
            JsonNode value = entry.getValue();
            require(KEYWORDS.contains(key), "字段 Schema 包含不支持的关键字");
            if ("$schema".equals(key)) {
                require(value.isTextual() && DIALECT.equals(value.textValue()), "只允许本地支持的 Schema 方言");
            } else if ("dictionaryKey".equals(key) || "x-dictionaryKey".equals(key)) {
                require(value.isTextual() && KEY.matcher(value.textValue()).matches(),
                        "动态字典标识无效");
            } else if ("properties".equals(key)) {
                require(value.isObject() && value.size() <= MAX_ENTRIES, "properties 必须为有限字段对象");
                value.fields().forEachRemaining(property -> {
                    requireKey(property.getKey());
                    checkSchemaLanguage(property.getValue());
                });
            } else if (CHILD_SCHEMAS.contains(key)) {
                checkSchemaLanguage(value);
            } else if (SCHEMA_ARRAYS.contains(key)) {
                require(value.isArray() && !value.isEmpty() && value.size() <= MAX_ENTRIES, "条件组合必须为有限非空数组");
                value.forEach(this::checkSchemaLanguage);
            } else if ("additionalProperties".equals(key)) {
                require(value.isBoolean(), "额外字段策略只允许布尔值");
            }
        });
    }

    private void boundedTree(JsonNode node, int depth, int[] count) {
        require(depth <= MAX_DEPTH && ++count[0] <= MAX_NODES, "字段 Schema 超出深度或节点预算");
        require(!node.isTextual() || node.textValue().length() <= MAX_RULE_BYTES, "字段 Schema 文本过长");
        node.forEach(child -> boundedTree(child, depth + 1, count));
    }

    /**
     * Removes product annotations only from schema positions. A property named
     * "dictionaryKey" is valid user data and must not be removed from enum or
     * constant payloads.
     */
    private JsonNode stripProductAnnotations(JsonNode node) {
        JsonNode copy = node.deepCopy();
        stripSchemaAnnotations(copy);
        return copy;
    }

    private void stripSchemaAnnotations(JsonNode node) {
        if (node == null || !node.isObject()) return;
        ObjectNode object = (ObjectNode) node;
        object.remove(List.of("dictionaryKey", "x-dictionaryKey"));
        JsonNode properties = object.get("properties");
        if (properties != null && properties.isObject()) {
            properties.fields().forEachRemaining(entry -> stripSchemaAnnotations(entry.getValue()));
        }
        for (String key : CHILD_SCHEMAS) {
            stripSchemaAnnotations(object.get(key));
        }
        for (String key : SCHEMA_ARRAYS) {
            JsonNode branches = object.get(key);
            if (branches != null && branches.isArray()) {
                branches.forEach(this::stripSchemaAnnotations);
            }
        }
    }

    /** 条件分支沿用所在对象的字段集合，嵌套字段/数组项进入新的对象作用域。 */
    private void checkFieldReferences(JsonNode schema, Set<String> inheritedFields) {
        if (!schema.isObject()) {
            return;
        }
        Set<String> available = new HashSet<>(inheritedFields);
        schema.path("properties").fieldNames().forEachRemaining(available::add);
        schema.path("required").forEach(field ->
                require(available.contains(field.asText()), "必填条件引用了未声明字段"));
        schema.path("dependentRequired").fields().forEachRemaining(entry -> {
            require(available.contains(entry.getKey()), "字段依赖引用了未声明字段");
            entry.getValue().forEach(field ->
                    require(available.contains(field.asText()), "字段依赖目标未声明"));
        });
        schema.path("properties").forEach(child -> checkFieldReferences(child, Set.of()));
        if (schema.has("items")) {
            checkFieldReferences(schema.get("items"), Set.of());
        }
        for (String keyword : List.of("not", "if", "then", "else")) {
            if (schema.has(keyword)) {
                checkFieldReferences(schema.get(keyword), available);
            }
        }
        for (String keyword : SCHEMA_ARRAYS) {
            schema.path(keyword).forEach(child -> checkFieldReferences(child, available));
        }
        for (String suffix : List.of("Length", "Items", "Properties")) {
            JsonNode min = schema.get("min" + suffix), max = schema.get("max" + suffix);
            require(min == null || max == null || min.decimalValue().compareTo(max.decimalValue()) <= 0,
                    "字段数量或长度范围矛盾");
        }
        if (schema.has("minimum") && schema.has("maximum")) {
            require(schema.get("minimum").decimalValue().compareTo(schema.get("maximum").decimalValue()) <= 0,
                    "字段数值范围矛盾");
        }
    }

    private void requireDimension(Integer min, Integer max) {
        require((min == null || min > 0) && (max == null || max > 0)
                && (min == null || max == null || min <= max), "像素范围无效");
    }

    private void requireList(List<?> values) {
        require(values != null && values.size() <= MAX_ENTRIES, "规则集合为空或数量超限");
    }

    private void requireKey(String key) {
        require(key != null && KEY.matcher(key).matches(), "规则标识无效");
    }

    private void require(boolean valid, String message) {
        if (!valid) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID, message);
        }
    }
}
