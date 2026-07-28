package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jayway.jsonpath.JsonPath;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import org.jsoup.select.Evaluator;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 热点渠道配置编译器。配置只在版本变化时完成 Schema、JsonPath 和 Selector 编译。
 */
@Component
public class HotspotChannelPlanCompiler {

    private static final int MAX_JSON_PATH_COUNT = 64;
    private static final int MAX_SELECTOR_COUNT = 32;
    private static final int MAX_EXPRESSION_LENGTH = 512;
    private static final int MAX_FILTER_COUNT = 2;
    private static final Set<String> JSON_PATH_FIELDS = Set.of(
            "path",
            "itemspath",
            "externalidpath",
            "rankpath",
            "titlepath",
            "urlpath",
            "mobileurlpath",
            "summarypath",
            "contentpath",
            "sourceupdatedatpath",
            "imagepath",
            "authorpath",
            "hotpath",
            "rawheattextpath",
            "publishedatpath",
            "itemspathvaluepath",
            "itemrefpath",
            "excludepath",
            "nextcursorpath",
            "hasmorepath"
    );
    private static final String CHANNEL_CONFIG_SCHEMA = """
            {
              "$schema": "https://json-schema.org/draft/2020-12/schema",
              "type": "object",
              "maxProperties": 160,
              "patternProperties": {
                ".*(?:Path|path|Selector|selector)$": {
                  "type": "string",
                  "maxLength": 512
                },
                ".*(?:Url|URL|url)$": {
                  "type": "string",
                  "maxLength": 4096
                }
              },
              "properties": {
                "headers": {
                  "type": "object",
                  "maxProperties": 32,
                  "additionalProperties": {
                    "type": "string",
                    "maxLength": 2048
                  }
                },
                "metricPaths": {
                  "type": "object",
                  "maxProperties": 32,
                  "additionalProperties": {
                    "type": "string",
                    "maxLength": 512
                  }
                },
                "metricSelectors": {
                  "type": "object",
                  "maxProperties": 32,
                  "additionalProperties": {
                    "type": "string",
                    "maxLength": 512
                  }
                }
              },
              "additionalProperties": true
            }
            """;
    private static final JsonSchema JSON_SCHEMA = JsonSchemaFactory
            .getInstance(SpecVersion.VersionFlag.V202012)
            .getSchema(JsonPayloads.parseJson(CHANNEL_CONFIG_SCHEMA));

    private final Cache<String, CompiledChannelPlan> plans = Caffeine.newBuilder()
            .maximumSize(4096)
            .expireAfterAccess(Duration.ofMinutes(30))
            .build();

    /**
     * 编译外部采集请求的渠道计划。
     */
    public CompiledChannelPlan compile(HotspotFetchChannelDTO channel) {
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
        return compile(
                safeChannel.sourceKey(),
                safeChannel.collectMode(),
                safeChannel.rawConfigJson()
        );
    }

    /**
     * 编译并缓存一个渠道配置版本。
     */
    public CompiledChannelPlan compile(
            String sourceKey,
            String collectMode,
            String rawConfigJson
    ) {
        String normalizedConfig = normalizeConfig(rawConfigJson);
        String configHash = sha256(normalizedConfig);
        String identity = JsonPayloads.blankDefault(sourceKey, "anonymous");
        String cacheKey = identity
                + ":"
                + JsonPayloads.valueOrEmpty(collectMode).strip().toLowerCase(Locale.ROOT)
                + ":"
                + configHash;
        return plans.get(cacheKey, ignored -> compilePlan(
                sourceKey,
                collectMode,
                normalizedConfig,
                configHash
        ));
    }

    /**
     * 保存配置前执行结构和表达式校验，并返回规范 JSON。
     */
    public String validateAndNormalize(String rawConfigJson) {
        String normalized = normalizeConfig(rawConfigJson);
        compile("validation", "", normalized);
        return normalized;
    }

    private CompiledChannelPlan compilePlan(
            String sourceKey,
            String collectMode,
            String normalizedConfig,
            String configHash
    ) {
        JsonNode config = JsonPayloads.parseJson(normalizedConfig);
        Set<ValidationMessage> validationMessages = JSON_SCHEMA.validate(config);
        if (!validationMessages.isEmpty()) {
            String message = validationMessages.stream()
                    .map(ValidationMessage::getMessage)
                    .sorted()
                    .limit(3)
                    .reduce((left, right) -> left + "; " + right)
                    .orElse("渠道配置不符合 JSON Schema");
            throw invalidConfig(message);
        }
        LinkedHashMap<String, String> pathExpressions = new LinkedHashMap<>();
        LinkedHashMap<String, String> selectorExpressions = new LinkedHashMap<>();
        collectExpressions(config, "", "", pathExpressions, selectorExpressions);
        if (pathExpressions.size() > MAX_JSON_PATH_COUNT) {
            throw invalidConfig("JSONPath 数量超过 " + MAX_JSON_PATH_COUNT);
        }
        if (selectorExpressions.size() > MAX_SELECTOR_COUNT) {
            throw invalidConfig("Selector 数量超过 " + MAX_SELECTOR_COUNT);
        }
        LinkedHashMap<String, JsonPath> compiledPaths = new LinkedHashMap<>();
        pathExpressions.forEach((name, expression) -> {
            validateJsonPath(expression);
            for (String candidate : HotspotJsonPathReader.pathCandidates(expression)) {
                if (candidate.contains("{") || candidate.contains("}")) {
                    continue;
                }
                try {
                    compiledPaths.put(name + ":" + candidate, HotspotJsonPathReader.compile(candidate));
                } catch (Exception ex) {
                    throw invalidConfig("JSONPath 语法错误：" + candidate);
                }
            }
        });
        LinkedHashMap<String, Evaluator> compiledSelectors = new LinkedHashMap<>();
        selectorExpressions.forEach((name, expression) -> {
            validateSelector(expression);
            try {
                compiledSelectors.put(name, HotspotSelectorCache.compile(expression));
            } catch (Exception ex) {
                throw invalidConfig("Selector 语法错误：" + expression);
            }
        });
        return new CompiledChannelPlan(
                JsonPayloads.valueOrEmpty(sourceKey).strip(),
                JsonPayloads.valueOrEmpty(collectMode).strip().toLowerCase(Locale.ROOT),
                configHash,
                config,
                Map.copyOf(compiledPaths),
                Map.copyOf(compiledSelectors)
        );
    }

    private void collectExpressions(
            JsonNode node,
            String fieldName,
            String pointer,
            Map<String, String> paths,
            Map<String, String> selectors
    ) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return;
        }
        if (node.isObject()) {
            node.fields().forEachRemaining(entry -> collectExpressions(
                    entry.getValue(),
                    entry.getKey(),
                    pointer + "/" + entry.getKey(),
                    paths,
                    selectors
            ));
            return;
        }
        if (node.isArray()) {
            int index = 0;
            for (JsonNode item : node) {
                collectExpressions(item, fieldName, pointer + "/" + index, paths, selectors);
                index++;
            }
            return;
        }
        if (!node.isTextual()) {
            return;
        }
        String expression = JsonPayloads.valueOrEmpty(node.asText()).strip();
        if (expression.isBlank()) {
            return;
        }
        String lowerField = JsonPayloads.valueOrEmpty(fieldName)
                .replace("_", "")
                .toLowerCase(Locale.ROOT);
        if (JSON_PATH_FIELDS.contains(lowerField) || pointer.toLowerCase(Locale.ROOT).contains("/metricpaths/")) {
            paths.put(pointer, expression);
        }
        if (lowerField.endsWith("selector") || pointer.toLowerCase(Locale.ROOT).contains("/metricselectors/")) {
            selectors.put(pointer, expression);
        }
    }

    private void validateJsonPath(String expression) {
        String text = JsonPayloads.valueOrEmpty(expression).strip();
        if (text.length() > MAX_EXPRESSION_LENGTH) {
            throw invalidConfig("JSONPath 长度超过 " + MAX_EXPRESSION_LENGTH);
        }
        if (text.contains("..")) {
            throw invalidConfig("JSONPath 不允许递归下降操作符");
        }
        if (count(text, "?(") > MAX_FILTER_COUNT) {
            throw invalidConfig("JSONPath 过滤器数量超过 " + MAX_FILTER_COUNT);
        }
        if (text.contains("script:") || text.contains("[(")) {
            throw invalidConfig("JSONPath 不允许脚本表达式");
        }
    }

    private void validateSelector(String expression) {
        String text = JsonPayloads.valueOrEmpty(expression).strip();
        if (text.length() > MAX_EXPRESSION_LENGTH) {
            throw invalidConfig("Selector 长度超过 " + MAX_EXPRESSION_LENGTH);
        }
        long combinators = text.chars()
                .filter(value -> value == '>' || value == '+' || value == '~' || value == ',')
                .count();
        if (combinators > 32) {
            throw invalidConfig("Selector 组合复杂度超过限制");
        }
    }

    private String normalizeConfig(String rawConfigJson) {
        String text = JsonPayloads.valueOrEmpty(rawConfigJson).strip();
        if (text.isBlank()) {
            return "{}";
        }
        JsonNode root;
        try {
            root = JsonPayloads.parseJson(text);
        } catch (Exception ex) {
            throw invalidConfig("渠道配置不是合法 JSON");
        }
        if (root == null || !root.isObject()) {
            throw invalidConfig("渠道配置必须是 JSON 对象");
        }
        return root.toString();
    }

    private int count(String value, String token) {
        int count = 0;
        int cursor = 0;
        while ((cursor = value.indexOf(token, cursor)) >= 0) {
            count++;
            cursor += token.length();
        }
        return count;
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(
                    JsonPayloads.valueOrEmpty(value).getBytes(StandardCharsets.UTF_8)
            ));
        } catch (Exception ex) {
            throw invalidConfig("无法计算渠道配置摘要");
        }
    }

    private BusinessException invalidConfig(String message) {
        return new BusinessException(
                Code.REQUEST_BODY_INVALID,
                "热点渠道配置无效：" + JsonPayloads.valueOrEmpty(message).strip()
        );
    }

    /**
     * 渠道配置的不可变编译结果。
     */
    public record CompiledChannelPlan(
            String sourceKey,
            String collectMode,
            String configHash,
            JsonNode config,
            Map<String, JsonPath> jsonPaths,
            Map<String, Evaluator> selectors
    ) {
    }
}
