package com.pip.studio.module.inspiration.service.content;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.enums.HotspotCollectModeEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotFeedContentPolicy;
import com.pip.studio.module.external.hotspot.HotspotTextSanitizer;

/**
 * 统一内容门面策略：RSS 直接使用 Feed 内容，其他采集模式只在正文提取和清洗后进入同一详情结构。
 */
public final class InspirationContentFacadePolicy {

    private InspirationContentFacadePolicy() {
    }

    /**
     * 判断渠道是否直接使用 Feed 内容。
     *
     * @param sourceKind 渠道来源类型
     * @param collectMode 渠道采集模式
     * @return 是否直接使用 Feed 标题、摘要、正文和媒体
     */
    public static boolean usesFeedContent(String sourceKind, String collectMode) {
        return HotspotCollectModeEnum.isRssValue(sourceKind)
                || HotspotCollectModeEnum.isRssValue(collectMode);
    }

    /**
     * 判断 Feed 是否提供正文或摘要文本。Feed 内容不依赖网页抽取证据状态。
     *
     * @param contentBody Feed 正文
     * @param contentStorageKey Feed 正文对象存储 key
     * @param title 标题
     * @param summary Feed 摘要或描述
     * @return 是否存在可供上层展示的 Feed 文本
     */
    public static boolean hasFeedText(
            String contentBody,
            String contentStorageKey,
            String title,
            String summary
    ) {
        return hasFeedBody(contentBody, contentStorageKey, title)
                || hasFeedSummary(summary, title);
    }

    /**
     * 判断 Feed 是否提供正文。
     */
    public static boolean hasFeedBody(String contentBody, String contentStorageKey, String title) {
        return hasFeedBody(contentBody, contentStorageKey, title, "", "{}");
    }

    /**
     * 判断 Feed 正文；摘要、热度指标和旧版整页壳不能因为落在 content_body 就直接展示。
     */
    public static boolean hasFeedBody(
            String contentBody,
            String contentStorageKey,
            String title,
            String summary,
            String metaJson
    ) {
        if (!clean(contentStorageKey).isBlank()) {
            return "ready".equalsIgnoreCase(evidenceText(metaJson, "status"));
        }
        String body = HotspotTextSanitizer.sanitizeOriginalBody(
                contentBody,
                "html",
                "",
                title,
                summary,
                "",
                ""
        ).body();
        if (body.isBlank()) {
            return false;
        }
        boolean allowSummaryEquivalent = "feed-content".equalsIgnoreCase(evidenceText(metaJson, "source"))
                || HotspotFeedContentPolicy.isTrustedSource(evidenceText(metaJson, "contentSource"))
                || HotspotFeedContentPolicy.isStructuredBody(contentBody);
        return HotspotTextSanitizer.hasMeaningfulBody(
                body,
                title,
                summary,
                "",
                allowSummaryEquivalent
        );
    }

    /**
     * 判断 Feed 是否提供可展示的摘要或描述。
     */
    public static boolean hasFeedSummary(String summary, String title) {
        return HotspotTextSanitizer.hasMeaningfulText(summary, title);
    }

    /**
     * Feed 内容状态只反映是否已有内容；历史网页抽取失败不能覆盖 Feed 正文。
     */
    public static String feedUserStatus(String internalStatus, boolean available) {
        if (available) {
            return OriginalContentReadabilityPolicy.USER_STATUS_READY;
        }
        return OriginalContentReadabilityPolicy.USER_STATUS_FETCHING.equals(clean(internalStatus))
                ? OriginalContentReadabilityPolicy.USER_STATUS_FETCHING
                : OriginalContentReadabilityPolicy.USER_STATUS_UNAVAILABLE;
    }

    /**
     * 返回统一内容门面的 Feed 内容来源。
     */
    public static String feedContentSource(
            boolean bodyAvailable,
            boolean summaryAvailable,
            boolean mediaAvailable
    ) {
        if (bodyAvailable) {
            return "feed-content";
        }
        if (summaryAvailable) {
            return "feed-summary";
        }
        return mediaAvailable ? "feed-media" : "";
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private static String evidenceText(String metaJson, String field) {
        JsonNode root = JsonPayloads.parseJson(clean(metaJson).isBlank() ? "{}" : metaJson);
        if (root == null || !root.isObject()) {
            return "";
        }
        JsonNode evidence = root.get("contentEvidence");
        return evidence == null ? "" : clean(JsonPayloads.textField(evidence, field));
    }
}
