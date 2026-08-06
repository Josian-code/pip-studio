package com.pip.studio.module.inspiration.service.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 将文本模型响应解析为可直接保存到 Redis session 的热点拓展选题。
 */
final class HotspotExpansionResultParser {

    private static final int MIN_ANGLE_COUNT = 6;
    private static final int MAX_TITLE_LENGTH = 120;
    private static final int MAX_TEXT_LENGTH = 300;
    private static final int MAX_ARRAY_ITEM_LENGTH = 180;
    private static final int MAX_OUTLINE_COUNT = 8;
    private static final int MAX_REFERENCE_LINK_COUNT = 8;
    private static final int MAX_RISK_COUNT = 8;

    List<HotspotExpansionSessionService.ExpansionSessionItemPayload> parse(
            String reply,
            TbHotspotItem item,
            String targetPlatformKey,
            String contentForm,
            int angleCount,
            String primaryUrl
    ) {
        JsonNode root = parseObject(reply);
        JsonNode items = root.get("items");
        if (items == null || !items.isArray() || items.size() < MIN_ANGLE_COUNT) {
            throw new BusinessException(Code.TEXT_MODEL_NO_CONTENT);
        }
        List<HotspotExpansionSessionService.ExpansionSessionItemPayload> result = new ArrayList<>();
        for (JsonNode node : items) {
            if (!node.isObject()) {
                continue;
            }
            HotspotExpansionSessionService.ExpansionSessionItemPayload parsed = parseItem(
                    node,
                    item,
                    targetPlatformKey,
                    contentForm,
                    primaryUrl,
                    result.size()
            );
            if (parsed != null) {
                result.add(parsed);
            }
            if (result.size() >= angleCount) {
                break;
            }
        }
        if (result.size() < MIN_ANGLE_COUNT) {
            throw new BusinessException(Code.TEXT_MODEL_NO_CONTENT);
        }
        return result;
    }

    private HotspotExpansionSessionService.ExpansionSessionItemPayload parseItem(
            JsonNode node,
            TbHotspotItem item,
            String targetPlatformKey,
            String contentForm,
            String primaryUrl,
            int index
    ) {
        String topicTitle = limit(firstNotBlank(
                text(node, "topicTitle"),
                text(node, "topic_title"),
                item == null ? "" : item.getTitle()
        ), MAX_TITLE_LENGTH);
        if (topicTitle.isBlank()) {
            return null;
        }
        List<String> outline = cleanArray(firstTextArray(node, "outline", "outlines"), MAX_OUTLINE_COUNT);
        List<String> referenceLinks = cleanArray(firstTextArray(
                node, "referenceLinks", "reference_links", "references"
        ), MAX_REFERENCE_LINK_COUNT);
        String sourceUrl = clean(primaryUrl);
        if (referenceLinks.isEmpty() && !sourceUrl.isBlank()) {
            referenceLinks = List.of(sourceUrl);
        }
        List<String> riskTips = cleanArray(firstTextArray(
                node, "riskTips", "risk_tips", "risks"
        ), MAX_RISK_COUNT);
        return new HotspotExpansionSessionService.ExpansionSessionItemPayload(
                (long) index + 1L,
                topicTitle,
                limit(firstNotBlank(text(node, "angleType"), text(node, "angle_type"), "analysis"), 40),
                limit(firstNotBlank(
                        text(node, "recommendedPlatformKey"),
                        text(node, "recommended_platform_key"),
                        targetPlatformKey
                ), 64),
                limit(firstNotBlank(text(node, "contentForm"), text(node, "content_form"), contentForm), 40),
                limit(firstNotBlank(text(node, "targetAudience"), text(node, "target_audience")), MAX_TEXT_LENGTH),
                limit(firstNotBlank(text(node, "coreViewpoint"), text(node, "core_viewpoint")), MAX_TEXT_LENGTH),
                outline,
                referenceLinks,
                riskTips,
                100 - index
        );
    }

    private JsonNode parseObject(String reply) {
        String text = clean(reply);
        int objectStart = text.indexOf('{');
        int objectEnd = text.lastIndexOf('}');
        if (objectStart >= 0 && objectEnd > objectStart) {
            text = text.substring(objectStart, objectEnd + 1);
        }
        JsonNode root = JsonPayloads.parseJson(text);
        if (root == null || !root.isObject()) {
            throw new BusinessException(Code.TEXT_MODEL_NO_CONTENT);
        }
        return root;
    }

    private List<String> firstTextArray(JsonNode node, String... fields) {
        for (String field : fields) {
            List<String> values = textArray(node == null ? null : node.get(field));
            if (!values.isEmpty()) {
                return values;
            }
        }
        return List.of();
    }

    private List<String> textArray(JsonNode value) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            return List.of();
        }
        if (!value.isArray()) {
            String text = JsonPayloads.nodeText(value);
            return text.isBlank() ? List.of() : List.of(text);
        }
        List<String> result = new ArrayList<>();
        for (JsonNode node : value) {
            String text = JsonPayloads.nodeText(node);
            if (!text.isBlank()) {
                result.add(text);
            }
        }
        return result;
    }

    private List<String> cleanArray(List<String> values, int maxCount) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (String value : values == null ? List.<String>of() : values) {
            String text = limit(value, MAX_ARRAY_ITEM_LENGTH);
            if (!text.isBlank()) {
                result.add(text);
            }
            if (result.size() >= maxCount) {
                break;
            }
        }
        return new ArrayList<>(result);
    }

    private String text(JsonNode node, String field) {
        return JsonPayloads.textField(node, field);
    }

    private String limit(String value, int maxLength) {
        String text = clean(value);
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }

    private String firstNotBlank(Object... values) {
        for (Object value : values == null ? new Object[0] : values) {
            String text = JsonPayloads.text(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
