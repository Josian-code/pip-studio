package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jayway.jsonpath.Configuration;
import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.Option;
import com.jayway.jsonpath.spi.json.JacksonJsonNodeJsonProvider;
import com.pip.studio.common.util.JsonPayloads;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 热点渠道 JSON 路径读取器，统一 JSON API adapter 的轻量 path 规则。
 */
final class HotspotJsonPathReader {

    private static final Configuration JSON_PATH_CONFIGURATION = Configuration.builder()
            .jsonProvider(new JacksonJsonNodeJsonProvider())
            .options(Option.SUPPRESS_EXCEPTIONS)
            .build();
    private static final Cache<String, JsonPath> COMPILED_PATHS = Caffeine.newBuilder()
            .maximumSize(4096)
            .expireAfterAccess(Duration.ofMinutes(30))
            .build();

    private HotspotJsonPathReader() {
    }

    /**
     * 按候选路径读取第一个存在的 JSON 节点。
     *
     * @param node  根节点
     * @param paths 候选路径，支持 `a|b`、点路径和数组下标
     * @return 命中的节点，未命中返回 null
     */
    public static JsonNode firstNode(JsonNode node, String... paths) {
        if (paths == null) {
            return null;
        }
        for (String path : paths) {
            for (String candidatePath : pathCandidates(path)) {
                JsonNode value = selectPath(node, candidatePath);
                if (value != null && !value.isMissingNode() && !value.isNull()) {
                    return value;
                }
            }
        }
        return null;
    }

    /**
     * 按路径读取 JSON 节点。
     *
     * @param root 根节点
     * @param path 点路径，支持数组下标
     * @return 命中的节点，未命中返回 null
     */
    public static JsonNode selectPath(JsonNode root, String path) {
        if (root == null || root.isMissingNode() || root.isNull()) {
            return null;
        }
        String cleanPath = JsonPayloads.valueOrEmpty(path).strip();
        if (cleanPath.isBlank()) {
            return root;
        }
        JsonNode selected = selectCompiledPath(root, cleanPath);
        if (selected != null && !selected.isMissingNode() && !selected.isNull()) {
            return selected;
        }
        return selectLegacyPath(root, cleanPath);
    }

    static JsonPath compile(String path) {
        String normalized = normalizedJsonPath(path);
        return COMPILED_PATHS.get(normalized, JsonPath::compile);
    }

    private static JsonNode selectCompiledPath(JsonNode root, String path) {
        try {
            Object selected = compile(path).read(root, JSON_PATH_CONFIGURATION);
            return selected instanceof JsonNode node ? node : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String normalizedJsonPath(String path) {
        String cleanPath = JsonPayloads.valueOrEmpty(path).strip();
        if (cleanPath.isBlank()) {
            return "$";
        }
        if (cleanPath.startsWith("$")) {
            return cleanPath;
        }
        return cleanPath.startsWith("[") ? "$" + cleanPath : "$." + cleanPath;
    }

    private static JsonNode selectLegacyPath(JsonNode root, String cleanPath) {
        JsonNode current = root;
        for (String segment : pathSegments(cleanPath)) {
            current = selectPathSegment(current, segment);
            if (current == null || current.isMissingNode() || current.isNull()) {
                return null;
            }
        }
        return current;
    }

    /**
     * 按候选路径读取第一个标量文本。
     *
     * @param node  根节点
     * @param paths 候选路径
     * @return 第一个非空标量文本
     */
    public static String firstText(JsonNode node, String... paths) {
        JsonNode value = firstNode(node, paths);
        return firstScalarText(value);
    }

    /**
     * 读取节点中的第一个标量文本；数组会递归取第一个非空标量，对象返回空。
     *
     * @param value JSON 节点
     * @return 标量文本
     */
    public static String firstScalarText(JsonNode value) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            return "";
        }
        if (value.isArray()) {
            for (JsonNode child : value) {
                String text = firstScalarText(child);
                if (!text.isBlank()) {
                    return text;
                }
            }
            return "";
        }
        if (value.isObject()) {
            return "";
        }
        return JsonPayloads.valueOrEmpty(value.asText()).strip();
    }

    /**
     * 拆分路径候选。空路径代表读取根节点。
     *
     * @param path 原始路径
     * @return 候选路径列表
     */
    public static List<String> pathCandidates(String path) {
        String cleanPath = JsonPayloads.valueOrEmpty(path).strip();
        if (cleanPath.isBlank()) {
            return List.of("");
        }
        if (!cleanPath.contains("|")) {
            return List.of(cleanPath);
        }
        ArrayList<String> candidates = new ArrayList<>();
        for (String candidate : cleanPath.split("\\|")) {
            String cleanCandidate = JsonPayloads.valueOrEmpty(candidate).strip();
            if (!cleanCandidate.isBlank()) {
                candidates.add(cleanCandidate);
            }
        }
        return candidates;
    }

    private static JsonNode selectPathSegment(JsonNode node, String segment) {
        if (node == null) {
            return null;
        }
        String cleanSegment = JsonPayloads.valueOrEmpty(segment).strip();
        if (cleanSegment.isBlank()) {
            return node;
        }
        JsonNode embeddedNode = embeddedJsonNode(node);
        if (embeddedNode != null) {
            node = embeddedNode;
        }
        if (node.isArray() && cleanSegment.matches("\\d+")) {
            return node.path(Integer.parseInt(cleanSegment));
        }
        int bracketIndex = cleanSegment.indexOf('[');
        String fieldName = bracketIndex < 0 ? cleanSegment : cleanSegment.substring(0, bracketIndex);
        JsonNode current = fieldName.isBlank() ? node : node.path(fieldName);
        int cursor = bracketIndex;
        while (cursor >= 0 && cursor < cleanSegment.length()) {
            int end = matchingBracketEnd(cleanSegment, cursor);
            if (end < 0) {
                return null;
            }
            String bracketValue = cleanSegment.substring(cursor + 1, end).strip();
            if (bracketValue.matches("\\d+")) {
                if (current == null || !current.isArray()) {
                    return null;
                }
                current = current.path(Integer.parseInt(bracketValue));
            } else {
                String bracketFieldName = bracketFieldName(bracketValue);
                if (bracketFieldName.isBlank() || current == null || !current.isObject()) {
                    return null;
                }
                current = current.path(bracketFieldName);
            }
            if (current == null || current.isMissingNode() || current.isNull()) {
                return null;
            }
            cursor = cleanSegment.indexOf('[', end + 1);
        }
        return current;
    }

    private static List<String> pathSegments(String path) {
        ArrayList<String> result = new ArrayList<>();
        StringBuilder segment = new StringBuilder();
        int bracketDepth = 0;
        char quote = 0;
        boolean escaped = false;
        for (int index = 0; index < path.length(); index++) {
            char current = path.charAt(index);
            if (quote != 0) {
                segment.append(current);
                if (escaped) {
                    escaped = false;
                } else if (current == '\\') {
                    escaped = true;
                } else if (current == quote) {
                    quote = 0;
                }
                continue;
            }
            if ((current == '\'' || current == '"') && bracketDepth > 0) {
                quote = current;
                segment.append(current);
                continue;
            }
            if (current == '[') {
                bracketDepth++;
                segment.append(current);
                continue;
            }
            if (current == ']') {
                bracketDepth = Math.max(0, bracketDepth - 1);
                segment.append(current);
                continue;
            }
            if (current == '.' && bracketDepth == 0) {
                result.add(segment.toString());
                segment.setLength(0);
                continue;
            }
            segment.append(current);
        }
        if (!segment.isEmpty()) {
            result.add(segment.toString());
        }
        return result;
    }

    private static int matchingBracketEnd(String value, int startIndex) {
        char quote = 0;
        boolean escaped = false;
        for (int index = startIndex + 1; index < value.length(); index++) {
            char current = value.charAt(index);
            if (quote != 0) {
                if (escaped) {
                    escaped = false;
                } else if (current == '\\') {
                    escaped = true;
                } else if (current == quote) {
                    quote = 0;
                }
                continue;
            }
            if (current == '\'' || current == '"') {
                quote = current;
            } else if (current == ']') {
                return index;
            }
        }
        return -1;
    }

    private static String bracketFieldName(String value) {
        String text = JsonPayloads.valueOrEmpty(value).strip();
        if (text.length() < 2) {
            return "";
        }
        if (text.startsWith("\"") && text.endsWith("\"")) {
            JsonNode parsed = JsonPayloads.parseJson(text);
            return parsed == null || !parsed.isTextual() ? "" : parsed.asText();
        }
        if (text.startsWith("'") && text.endsWith("'")) {
            return text.substring(1, text.length() - 1)
                    .replace("\\'", "'")
                    .replace("\\\\", "\\");
        }
        return "";
    }

    private static JsonNode embeddedJsonNode(JsonNode node) {
        if (node == null || !node.isTextual()) {
            return null;
        }
        String text = JsonPayloads.valueOrEmpty(node.asText()).strip();
        if (!(text.startsWith("{") || text.startsWith("["))) {
            return null;
        }
        JsonNode parsed = JsonPayloads.parseJson(text);
        if (parsed == null || parsed.isMissingNode() || parsed.isNull() || parsed.isValueNode()) {
            return null;
        }
        return parsed;
    }
}
