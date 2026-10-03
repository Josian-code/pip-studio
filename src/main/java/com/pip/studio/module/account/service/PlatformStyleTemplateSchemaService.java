package com.pip.studio.module.account.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 平台样式模板的受限 Schema 校验器。
 *
 * <p>模板只表达允许的内容块，不表达可执行 HTML、CSS、JavaScript 或网络请求。
 * 这样后台可以维护平台差异，同时不会把模板配置变成新的脚本执行入口。</p>
 */
@Service
public class PlatformStyleTemplateSchemaService {
    private static final Set<String> ARTICLE_BLOCKS = Set.of(
            "heading", "paragraph", "quote", "list", "image", "link", "code", "table", "divider");
    private static final Set<String> IMAGE_BLOCKS = Set.of("title", "caption", "image");
    private static final Set<String> SCHEMA_KEYS = Set.of("allowedBlocks", "blockStyles", "externalScripts");
    private static final Set<String> BLOCK_STYLE_KEYS = Set.of(
            "align", "color", "fontSizePx", "fontWeight", "lineHeight", "marginTopPx", "marginBottomPx");
    private static final Set<String> ALIGNMENTS = Set.of("left", "center", "right", "justify");
    private static final Set<String> FONT_WEIGHTS = Set.of("normal", "bold", "600", "700");
    private static final Pattern HEX_COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$");
    private static final int MAX_BLOCKS = 16;
    private static final int MAX_STYLE_BLOCKS = 16;

    private final ObjectMapper objectMapper;

    public PlatformStyleTemplateSchemaService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 校验并规范化后台提交的模板 Schema。
     *
     * @param schemaJson 模板 Schema JSON
     * @param contentType 目标成品形式
     * @return 规范化后的 JSON 文本
     */
    public String normalize(String schemaJson, String contentType) {
        return validate(schemaJson, contentType).toString();
    }

    /**
     * 校验模板并返回允许的内容块集合。
     *
     * @param schemaJson 模板 Schema JSON
     * @param contentType 目标成品形式
     * @return 有序去重后的允许内容块
     */
    public Set<String> allowedBlocks(String schemaJson, String contentType) {
        JsonNode schema = validate(schemaJson, contentType);
        Set<String> result = new HashSet<>();
        schema.path("allowedBlocks").forEach(value -> result.add(value.textValue()));
        return Set.copyOf(result);
    }

    /**
     * 读取已通过校验的内容块样式。返回值只包含白名单 token，不包含可执行 CSS。
     *
     * @param schemaJson 模板 Schema JSON
     * @param contentType 目标成品形式
     * @return 内容块到受控样式 token 的映射
     */
    public Map<String, JsonNode> blockStyles(String schemaJson, String contentType) {
        JsonNode schema = validate(schemaJson, contentType);
        JsonNode styles = schema.path("blockStyles");
        if (!styles.isObject()) return Map.of();
        Map<String, JsonNode> result = new LinkedHashMap<>();
        styles.fields().forEachRemaining(entry -> result.put(entry.getKey(), entry.getValue().deepCopy()));
        return Map.copyOf(result);
    }

    /**
     * 判断当前已部署投影器是否能兑现模板中的样式语义。
     *
     * <p>微信公众号图片草稿协议只接收图片、标题和说明，不接收版式样式；
     * 因此图片模板的 blockStyles 不能被标记为可用，避免后台配置静默失效。</p>
     */
    public boolean supportedByCurrentProjection(String schemaJson, String contentType) {
        validate(schemaJson, contentType);
        return !"image".equals(contentType) || blockStyles(schemaJson, contentType).isEmpty();
    }

    private JsonNode validate(String schemaJson, String contentType) {
        if (schemaJson == null || schemaJson.isBlank()) {
            throw invalid("模板 Schema 不能为空");
        }
        JsonNode schema;
        try {
            schema = objectMapper.readTree(schemaJson);
        } catch (Exception exception) {
            throw invalid("模板 Schema 不是合法 JSON");
        }
        if (schema == null || !schema.isObject()) {
            throw invalid("模板 Schema 必须是 JSON 对象");
        }
        schema.fieldNames().forEachRemaining(key -> {
            if (!SCHEMA_KEYS.contains(key)) {
                throw invalid("模板 Schema 包含不支持的配置项：" + key);
            }
        });
        JsonNode blocks = schema.get("allowedBlocks");
        if (blocks == null || !blocks.isArray() || blocks.isEmpty() || blocks.size() > MAX_BLOCKS) {
            throw invalid("模板必须声明有限的 allowedBlocks");
        }
        Set<String> supported = supportedBlocks(contentType);
        Set<String> seen = new HashSet<>();
        for (JsonNode block : blocks) {
            if (!block.isTextual() || block.asText().isBlank()
                    || !supported.contains(block.asText()) || !seen.add(block.asText())) {
                throw invalid("模板包含重复或不支持的内容块");
            }
        }
        validateBlockStyles(schema.get("blockStyles"), supported);
        JsonNode externalScripts = schema.get("externalScripts");
        if (externalScripts != null && (!externalScripts.isBoolean() || externalScripts.booleanValue())) {
            throw invalid("平台样式模板禁止脚本");
        }
        return schema;
    }

    private void validateBlockStyles(JsonNode styles, Set<String> supported) {
        if (styles == null || styles.isNull()) return;
        if (!styles.isObject() || styles.size() > MAX_STYLE_BLOCKS) {
            throw invalid("blockStyles 必须是有限对象");
        }
        styles.fields().forEachRemaining(entry -> {
            if (!supported.contains(entry.getKey()) || !entry.getValue().isObject()) {
                throw invalid("blockStyles 包含不支持的内容块");
            }
            if (entry.getValue().size() > BLOCK_STYLE_KEYS.size()) {
                throw invalid("blockStyles 包含过多配置项");
            }
            entry.getValue().fieldNames().forEachRemaining(key -> {
                if (!BLOCK_STYLE_KEYS.contains(key)) {
                    throw invalid("blockStyles 包含不支持的样式配置：" + key);
                }
            });
            validateAlignment(entry.getValue().get("align"));
            validateColor(entry.getValue().get("color"));
            validateInteger(entry.getValue().get("fontSizePx"), 10, 48, "fontSizePx");
            validateFontWeight(entry.getValue().get("fontWeight"));
            validateNumber(entry.getValue().get("lineHeight"), 1.0, 2.5, "lineHeight");
            validateInteger(entry.getValue().get("marginTopPx"), 0, 64, "marginTopPx");
            validateInteger(entry.getValue().get("marginBottomPx"), 0, 64, "marginBottomPx");
        });
    }

    private void validateAlignment(JsonNode value) {
        if (value != null && (!value.isTextual() || !ALIGNMENTS.contains(value.asText()))) {
            throw invalid("align 不是受支持的对齐方式");
        }
    }

    private void validateColor(JsonNode value) {
        if (value != null && (!value.isTextual() || !HEX_COLOR.matcher(value.asText()).matches())) {
            throw invalid("color 必须是六位十六进制颜色");
        }
    }

    private void validateFontWeight(JsonNode value) {
        if (value != null && (!value.isTextual() || !FONT_WEIGHTS.contains(value.asText()))) {
            throw invalid("fontWeight 不是受支持的字重");
        }
    }

    private void validateInteger(JsonNode value, int min, int max, String name) {
        if (value != null && (!value.isIntegralNumber() || value.asInt() < min || value.asInt() > max)) {
            throw invalid(name + " 超出受支持范围");
        }
    }

    private void validateNumber(JsonNode value, double min, double max, String name) {
        if (value != null && (!value.isNumber() || value.asDouble() < min || value.asDouble() > max)) {
            throw invalid(name + " 超出受支持范围");
        }
    }

    private Set<String> supportedBlocks(String contentType) {
        if ("article".equals(contentType)) return ARTICLE_BLOCKS;
        if ("image".equals(contentType)) return IMAGE_BLOCKS;
        throw invalid("模板成品形式不受支持");
    }

    private BusinessException invalid(String message) {
        return new BusinessException(Code.PLATFORM_RULE_INVALID, message);
    }
}
