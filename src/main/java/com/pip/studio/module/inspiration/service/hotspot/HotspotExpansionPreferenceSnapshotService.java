package com.pip.studio.module.inspiration.service.hotspot;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.content.model.dto.ContentCreationPreferenceSnapshotDTO;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.operation.model.dto.OperationReviewPreferenceSnapshotDTO;
import com.pip.studio.module.operation.model.dto.OperationViralPreferenceSnapshotDTO;
import com.pip.studio.module.operation.service.MetricService;
import com.pip.studio.module.operation.service.ReviewService;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 组装热点拓展使用的账号画像和历史偏好快照。
 *
 * <p>该服务只读取 account、content 和 operation 模块公开能力并生成稳定 JSON，
 * 不创建拓展任务、不调用模型，也不修改任何业务事实。</p>
 */
@Service
public class HotspotExpansionPreferenceSnapshotService {

    /** 偏好数组中单个文本值的最大长度。 */
    private static final int MAX_ARRAY_ITEM_LENGTH = 180;
    /** 最近内容标题的最大长度。 */
    private static final int MAX_TITLE_LENGTH = 120;
    /** 最近内容、复盘和指标证据的最大长度。 */
    private static final int MAX_TEXT_LENGTH = 300;
    /** 每类偏好快照保留的最近样本数量。 */
    private static final int RECENT_SAMPLE_LIMIT = 10;
    /** 跨模块偏好查询的样本窗口。 */
    private static final int PREFERENCE_QUERY_LIMIT = 20;
    /** 热点拓展偏好快照结构版本。 */
    private static final String PREFERENCE_VERSION = "hotspot-expansion-v2";

    private final ObjectProvider<ContentService> contentServiceProvider;
    private final ObjectProvider<ReviewService> reviewServiceProvider;
    private final ObjectProvider<MetricService> metricServiceProvider;

    public HotspotExpansionPreferenceSnapshotService(
            ObjectProvider<ContentService> contentServiceProvider,
            ObjectProvider<ReviewService> reviewServiceProvider,
            ObjectProvider<MetricService> metricServiceProvider
    ) {
        this.contentServiceProvider = contentServiceProvider;
        this.reviewServiceProvider = reviewServiceProvider;
        this.metricServiceProvider = metricServiceProvider;
    }

    /**
     * 生成目标账号画像快照。
     *
     * @param account           目标平台账号，可为空
     * @param targetPlatformKey 目标平台稳定键
     * @return 账号画像 JSON
     */
    public String personaSnapshot(PlatformAccountShellDTO account, String targetPlatformKey) {
        ObjectNode root = JsonPayloads.objectNode();
        root.put("targetPlatformKey", JsonPayloads.valueOrEmpty(targetPlatformKey));
        if (account == null) {
            return root.toString();
        }
        root.put("accountId", account.getId());
        root.put("accountName", JsonPayloads.valueOrEmpty(account.getName()));
        root.put("platformKey", JsonPayloads.valueOrEmpty(account.getPlatformKey()));
        root.put("platformLabel", JsonPayloads.valueOrEmpty(account.getPlatformLabel()));
        root.set("topics", textArray(account.getTopics()));
        root.put("audience", JsonPayloads.valueOrEmpty(account.getAudience()));
        root.put("styleProfile", JsonPayloads.valueOrEmpty(account.getStyleProfile()));
        root.put("writingPersona", JsonPayloads.valueOrEmpty(account.getWritingPersona()));
        root.put("writingPersonaLabel", JsonPayloads.valueOrEmpty(account.getWritingPersonaLabel()));
        root.put("tone", JsonPayloads.valueOrEmpty(account.getTone()));
        root.put("notes", JsonPayloads.valueOrEmpty(account.getNotes()));
        return root.toString();
    }

    /**
     * 生成热点拓展使用的历史偏好快照。
     *
     * @param context           当前工作空间上下文
     * @param user              当前用户
     * @param targetAccountId   目标账号 ID，可为空
     * @param targetPlatformKey 目标平台稳定键
     * @param angleCount        请求生成的选题数量
     * @return 历史偏好 JSON
     */
    public String preferenceSnapshot(
            WorkspaceRequestContext context,
            UserRefDTO user,
            Long targetAccountId,
            String targetPlatformKey,
            int angleCount
    ) {
        ObjectNode root = JsonPayloads.objectNode();
        root.put("workspaceId", context.getWorkspaceId());
        root.put("userId", user.userId());
        putNullableLong(root, "targetAccountId", targetAccountId);
        root.put("targetPlatformKey", JsonPayloads.valueOrEmpty(targetPlatformKey));
        root.put("angleCount", angleCount);
        root.put("preferenceVersion", PREFERENCE_VERSION);
        root.put("historyExpansionCount", 0);
        root.put("selectedItemCount", 0);
        root.put("historyPreferenceReady", true);
        root.set("angleTypePreferences", arrayNode());
        root.set("contentFormPreferences", arrayNode());
        root.set("platformPreferences", arrayNode());
        root.set("audiencePreferences", arrayNode());
        root.set("recentSelections", arrayNode());
        root.set("contentCreationPreference", contentCreationPreferenceSnapshot(context.getWorkspaceId(), targetAccountId));
        root.set("operationReviewPreference", operationReviewPreferenceSnapshot(context.getWorkspaceId()));
        root.set("viralPerformancePreference", viralPerformancePreferenceSnapshot(context.getWorkspaceId(), targetAccountId));
        return root.toString();
    }

    private ObjectNode contentCreationPreferenceSnapshot(Long workspaceId, Long targetAccountId) {
        ContentService contentService = contentServiceProvider == null ? null : contentServiceProvider.getIfAvailable();
        if (contentService == null) {
            return JsonPayloads.objectNode();
        }
        ContentCreationPreferenceSnapshotDTO snapshot = contentService.contentCreationPreferenceSnapshot(
                workspaceId,
                targetAccountId,
                PREFERENCE_QUERY_LIMIT
        );
        ObjectNode root = JsonPayloads.objectNode();
        if (snapshot == null) {
            return root;
        }
        root.put("sampleCount", snapshot.getSampleCount() == null ? 0 : snapshot.getSampleCount());
        root.set("sourceTypePreferences", contentPreferenceCounts(snapshot.getSourceTypePreferences()));
        root.set("themePreferences", contentPreferenceCounts(snapshot.getThemePreferences()));
        root.set("qualityLabelPreferences", contentPreferenceCounts(snapshot.getQualityLabelPreferences()));
        root.set("recentContents", recentContentPreferenceArray(snapshot.getRecentContents()));
        return root;
    }

    private ArrayNode contentPreferenceCounts(List<ContentCreationPreferenceSnapshotDTO.PreferenceCount> values) {
        ArrayNode result = arrayNode();
        for (ContentCreationPreferenceSnapshotDTO.PreferenceCount value : safeList(values)) {
            if (value == null) {
                continue;
            }
            String text = limit(value.getValue(), MAX_ARRAY_ITEM_LENGTH);
            Integer count = value.getCount();
            if (!text.isBlank() && count != null && count > 0) {
                ObjectNode node = JsonPayloads.objectNode();
                node.put("value", text);
                node.put("count", count);
                result.add(node);
            }
        }
        return result;
    }

    private ArrayNode recentContentPreferenceArray(List<ContentCreationPreferenceSnapshotDTO.RecentContent> values) {
        ArrayNode result = arrayNode();
        int count = 0;
        for (ContentCreationPreferenceSnapshotDTO.RecentContent value : safeList(values)) {
            if (value == null) {
                continue;
            }
            ObjectNode node = JsonPayloads.objectNode();
            putNullableLong(node, "articleId", value.getArticleId());
            node.put("title", limit(value.getTitle(), MAX_TITLE_LENGTH));
            node.put("summary", limit(value.getSummary(), MAX_TEXT_LENGTH));
            node.put("sourceType", limit(value.getSourceType(), 64));
            node.put("themeName", limit(value.getThemeName(), 80));
            node.put("qualityLabel", limit(value.getQualityLabel(), 80));
            result.add(node);
            count++;
            if (count >= RECENT_SAMPLE_LIMIT) {
                break;
            }
        }
        return result;
    }

    private ObjectNode operationReviewPreferenceSnapshot(Long workspaceId) {
        ReviewService reviewService = reviewServiceProvider == null ? null : reviewServiceProvider.getIfAvailable();
        if (reviewService == null) {
            return JsonPayloads.objectNode();
        }
        OperationReviewPreferenceSnapshotDTO snapshot = reviewService.reviewPreferenceSnapshot(
                workspaceId,
                PREFERENCE_QUERY_LIMIT
        );
        ObjectNode root = JsonPayloads.objectNode();
        if (snapshot == null) {
            return root;
        }
        root.put("sampleCount", snapshot.getSampleCount() == null ? 0 : snapshot.getSampleCount());
        root.set("reviewTypePreferences", operationPreferenceCounts(snapshot.getReviewTypePreferences()));
        root.set("confidencePreferences", operationPreferenceCounts(snapshot.getConfidencePreferences()));
        root.set("recentInsights", recentOperationInsightArray(snapshot.getRecentInsights()));
        return root;
    }

    private ArrayNode operationPreferenceCounts(List<OperationReviewPreferenceSnapshotDTO.PreferenceCount> values) {
        ArrayNode result = arrayNode();
        for (OperationReviewPreferenceSnapshotDTO.PreferenceCount value : safeList(values)) {
            if (value == null) {
                continue;
            }
            String text = limit(value.getValue(), MAX_ARRAY_ITEM_LENGTH);
            Integer count = value.getCount();
            if (!text.isBlank() && count != null && count > 0) {
                ObjectNode node = JsonPayloads.objectNode();
                node.put("value", text);
                node.put("count", count);
                result.add(node);
            }
        }
        return result;
    }

    private ArrayNode recentOperationInsightArray(List<OperationReviewPreferenceSnapshotDTO.RecentReviewInsight> values) {
        ArrayNode result = arrayNode();
        int count = 0;
        for (OperationReviewPreferenceSnapshotDTO.RecentReviewInsight value : safeList(values)) {
            if (value == null) {
                continue;
            }
            ObjectNode node = JsonPayloads.objectNode();
            putNullableLong(node, "reviewInsightId", value.getReviewInsightId());
            node.put("reviewType", limit(value.getReviewType(), 80));
            node.put("confidenceLevel", limit(value.getConfidenceLevel(), 80));
            node.put("insightText", limit(value.getInsightText(), MAX_TEXT_LENGTH));
            node.put("nextActionJson", limit(value.getNextActionJson(), MAX_TEXT_LENGTH));
            node.put("evidenceJson", limit(value.getEvidenceJson(), MAX_TEXT_LENGTH));
            result.add(node);
            count++;
            if (count >= RECENT_SAMPLE_LIMIT) {
                break;
            }
        }
        return result;
    }

    private ObjectNode viralPerformancePreferenceSnapshot(Long workspaceId, Long targetAccountId) {
        MetricService metricService = metricServiceProvider == null ? null : metricServiceProvider.getIfAvailable();
        if (metricService == null) {
            return JsonPayloads.objectNode();
        }
        OperationViralPreferenceSnapshotDTO snapshot = metricService.viralPreferenceSnapshot(
                workspaceId,
                targetAccountId,
                PREFERENCE_QUERY_LIMIT
        );
        ObjectNode root = JsonPayloads.objectNode();
        if (snapshot == null) {
            return root;
        }
        root.put("sampleCount", snapshot.getSampleCount() == null ? 0 : snapshot.getSampleCount());
        root.set("sourceTypePreferences", viralPreferenceCounts(snapshot.getSourceTypePreferences()));
        root.set("metricSignalPreferences", viralPreferenceCounts(snapshot.getMetricSignalPreferences()));
        root.set("recentViralSamples", recentViralSampleArray(snapshot.getRecentViralSamples()));
        return root;
    }

    private ArrayNode viralPreferenceCounts(List<OperationViralPreferenceSnapshotDTO.PreferenceCount> values) {
        ArrayNode result = arrayNode();
        for (OperationViralPreferenceSnapshotDTO.PreferenceCount value : safeList(values)) {
            if (value == null) {
                continue;
            }
            String text = limit(value.getValue(), MAX_ARRAY_ITEM_LENGTH);
            Integer count = value.getCount();
            if (!text.isBlank() && count != null && count > 0) {
                ObjectNode node = JsonPayloads.objectNode();
                node.put("value", text);
                node.put("count", count);
                result.add(node);
            }
        }
        return result;
    }

    private ArrayNode recentViralSampleArray(List<OperationViralPreferenceSnapshotDTO.RecentViralSample> values) {
        ArrayNode result = arrayNode();
        int count = 0;
        for (OperationViralPreferenceSnapshotDTO.RecentViralSample value : safeList(values)) {
            if (value == null) {
                continue;
            }
            ObjectNode node = JsonPayloads.objectNode();
            putNullableLong(node, "metricSourceId", value.getMetricSourceId());
            putNullableLong(node, "contentItemId", value.getContentItemId());
            putNullableLong(node, "topicIdeaId", value.getTopicIdeaId());
            putNullableLong(node, "platformAccountId", value.getPlatformAccountId());
            node.put("sourceType", limit(value.getSourceType(), 64));
            node.put("metricScope", limit(value.getMetricScope(), 64));
            node.put("primaryMetricName", limit(value.getPrimaryMetricName(), 80));
            if (value.getPrimaryMetricValue() == null) {
                node.putNull("primaryMetricValue");
            } else {
                node.put("primaryMetricValue", value.getPrimaryMetricValue());
            }
            node.put("metricJson", limit(value.getMetricJson(), MAX_TEXT_LENGTH));
            node.put("evidenceJson", limit(value.getEvidenceJson(), MAX_TEXT_LENGTH));
            result.add(node);
            count++;
            if (count >= RECENT_SAMPLE_LIMIT) {
                break;
            }
        }
        return result;
    }

    private void putNullableLong(ObjectNode node, String fieldName, Long value) {
        if (value == null) {
            node.putNull(fieldName);
            return;
        }
        node.put(fieldName, value);
    }

    private ArrayNode textArray(List<String> values) {
        ArrayNode result = arrayNode();
        for (String value : safeList(values)) {
            String text = clean(value);
            if (!text.isBlank()) {
                result.add(text);
            }
        }
        return result;
    }

    private ArrayNode arrayNode() {
        return JsonNodeFactory.instance.arrayNode();
    }

    private String limit(String value, int maxLength) {
        String text = clean(value);
        if (text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength);
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }
}
