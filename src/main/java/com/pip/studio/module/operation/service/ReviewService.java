package com.pip.studio.module.operation.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.TextValues;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.operation.entity.TbAttributionLink;
import com.pip.studio.module.operation.entity.TbMetricSource;
import com.pip.studio.module.operation.model.dto.MetricSourceRefDTO;
import com.pip.studio.module.operation.model.dto.OperationReviewPreferenceSnapshotDTO;
import com.pip.studio.module.publish.model.dto.PublishAttemptRefDTO;
import com.pip.studio.module.publish.model.dto.PublishPackageRefDTO;
import com.pip.studio.module.publish.service.PublishReferenceService;
import com.pip.studio.module.operation.model.form.ReviewInsightCreateForm;
import com.pip.studio.module.operation.model.vo.ReviewInsightVO;
import com.pip.studio.module.operation.entity.TbReviewInsight;
import com.pip.studio.module.operation.mapper.TbReviewInsightMapper;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 复盘洞察用例服务。
 */
@Service
@RequiredArgsConstructor
public class ReviewService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final Set<String> CONFIDENCE_LEVELS = Set.of("verified", "manual", "ocr", "estimated");
    /**
     * 复盘偏好默认采样数量。
     */
    private static final int REVIEW_PREFERENCE_DEFAULT_LIMIT = 20;
    /**
     * 复盘偏好最大采样数量。
     */
    private static final int REVIEW_PREFERENCE_MAX_LIMIT = 50;
    /**
     * 复盘偏好单类最大输出数量。
     */
    private static final int REVIEW_PREFERENCE_TOP_LIMIT = 8;
    /**
     * 复盘偏好最近洞察最大输出数量。
     */
    private static final int REVIEW_PREFERENCE_RECENT_LIMIT = 10;
    /**
     * 复盘偏好普通文本最大长度。
     */
    private static final int REVIEW_PREFERENCE_TEXT_MAX_LENGTH = 300;
    /**
     * 复盘偏好 JSON 摘要最大长度。
     */
    private static final int REVIEW_PREFERENCE_JSON_MAX_LENGTH = 800;

    private final TbReviewInsightMapper reviewInsightMapper;
    private final ContentService contentApplicationService;
    private final OperationPlanningService operationPlanningApplicationService;
    private final PublishReferenceService publishReferenceService;
    private final WorkspaceService workspaceApplicationService;
    private final MetricService metricApplicationService;

    @Transactional(rollbackFor = Exception.class)
    public TbReviewInsight createReviewInsight(WorkspaceRequestContext context, ReviewInsightCreateForm request) {
        return recordInsight(context, request, null);
    }

    // 仅由运营工作区完成作品组授权后传入，通用登记接口不能自行指定分组。
    TbReviewInsight recordInsight(WorkspaceRequestContext context, ReviewInsightCreateForm request, Long groupId) {
        requireWorkspaceMember(context);
        PublishPackageRefDTO publishPackage = requirePublishPackage(context.getWorkspaceId(), request.getPublishPackageId());
        PublishAttemptRefDTO publishAttempt = requirePublishAttempt(context.getWorkspaceId(), request.getPublishAttemptId());
        requireContentItem(context.getWorkspaceId(), request.getContentItemId());
        TbMetricSource metricSource = metricApplicationService.requireMetricSource(context.getWorkspaceId(), request.getMetricSourceId());
        TbAttributionLink attributionLink = metricApplicationService.requireAttributionLink(context.getWorkspaceId(), request.getAttributionLinkId());
        Long contentItemId = firstNonNull(
                request.getContentItemId(),
                metricSource == null ? null : metricSource.getContentItemId(),
                attributionLink == null ? null : attributionLink.getContentItemId(),
                publishPackage == null ? null : publishPackage.contentItemId()
        );
        Long topicIdeaId;
        if (request.getTopicIdeaId() != null) {
            topicIdeaId = operationPlanningApplicationService.resolveTopicIdeaId(context.getWorkspaceId(), request.getTopicIdeaId(), null);
        } else {
            topicIdeaId = firstNonNull(
                    metricSource == null ? null : metricSource.getTopicIdeaId(),
                    attributionLink == null ? null : attributionLink.getTopicIdeaId()
            );
            if (topicIdeaId == null) {
                topicIdeaId = operationPlanningApplicationService.resolveTopicIdeaId(context.getWorkspaceId(), null, contentItemId);
            }
        }

        TbReviewInsight insight = new TbReviewInsight();
        insight.setOperationGroupId(groupId);
        insight.setWorkspaceId(context.getWorkspaceId());
        insight.setContentItemId(contentItemId);
        insight.setTopicIdeaId(topicIdeaId);
        insight.setPublishPackageId(firstNonNull(
                request.getPublishPackageId(),
                metricSource == null ? null : metricSource.getPublishPackageId(),
                attributionLink == null ? null : attributionLink.getPublishPackageId(),
                publishPackage == null ? null : publishPackage.publishPackageId()
        ));
        insight.setPublishAttemptId(firstNonNull(request.getPublishAttemptId(), metricSource == null ? null : metricSource.getPublishAttemptId(), publishAttempt == null ? null : publishAttempt.publishAttemptId()));
        insight.setMetricSourceId(request.getMetricSourceId());
        insight.setAttributionLinkId(attributionLink == null ? request.getAttributionLinkId() : attributionLink.getId());
        insight.setReviewType(request.getReviewType().trim());
        insight.setConfidenceLevel(normalizeConfidenceLevel(request.getConfidenceLevel()));
        insight.setInsightText(request.getInsightText().trim());
        insight.setNextActionJson(normalizeJson(request.getNextActionJson(), "nextActionJson"));
        insight.setEvidenceJson(normalizeJson(request.getEvidenceJson(), "evidenceJson"));
        insight.setStatus("recorded");
        insight.setTraceId(blank(context.getTraceId()));
        insight.setMetaJson(normalizeJson(request.getMetaJson(), "metaJson"));
        insight.setCreateUserId(context.getOperatorUserId());
        insight.setUpdateUserId(context.getOperatorUserId());
        reviewInsightMapper.insert(insight);
        return insight;
    }

    @Transactional(rollbackFor = Exception.class)
    public ReviewInsightVO createReviewInsightResponse(WorkspaceRequestContext context, ReviewInsightCreateForm request) {
        return toReviewInsightVO(createReviewInsight(context, request));
    }

    /**
     * 基于发布尝试创建发布后复盘待办。
     *
     * @param context        工作空间上下文
     * @param publishPackage 发布包引用快照
     * @param publishAttempt 发布尝试引用快照
     * @param metricSource   指标来源引用快照
     * @return 复盘洞察记录
     */
    @Transactional(rollbackFor = Exception.class)
    public TbReviewInsight createPublishReviewTodo(WorkspaceRequestContext context, PublishPackageRefDTO publishPackage, PublishAttemptRefDTO publishAttempt, MetricSourceRefDTO metricSource) {
        if (context == null || publishPackage == null || publishAttempt == null || publishAttempt.publishAttemptId() == null) {
            return null;
        }
        TbReviewInsight existing = reviewInsightMapper.selectOne(new LambdaQueryWrapper<TbReviewInsight>()
                .eq(TbReviewInsight::getWorkspaceId, publishAttempt.workspaceId())
                .eq(TbReviewInsight::getPublishAttemptId, publishAttempt.publishAttemptId())
                .eq(TbReviewInsight::getReviewType, "publishReviewTodo")
                .last("limit 1"));
        if (existing != null) {
            return existing;
        }

        ObjectNode nextAction = OBJECT_MAPPER.createObjectNode();
        nextAction.putArray("requiredMetricSources")
                .add("manual")
                .add("ocr")
                .add("shortLink")
                .add("qrCode")
                .add("communityFeedback");
        nextAction.putArray("suggestedMetrics")
                .add("read")
                .add("share")
                .add("comment")
                .add("scan")
                .add("communityJoin")
                .add("consult");
        nextAction.put("nextStep", "recordPostPublishMetrics");

        ObjectNode evidence = OBJECT_MAPPER.createObjectNode();
        evidence.put("publishAttemptId", publishAttempt.publishAttemptId());
        evidence.put("publishPackageId", publishPackage.publishPackageId());
        putNullableLong(evidence, "metricSourceId", metricSource == null ? null : metricSource.metricSourceId());
        evidence.put("confidenceLevel", "manual");
        evidence.put("note", "当前仅有发送尝试记录，不证明内容已公开；需先核对平台结果，再补充阅读、分享、留言、扫码、入群等复盘指标。");
        Long topicIdeaId = metricSource == null ? null : metricSource.topicIdeaId();
        if (topicIdeaId == null) {
            topicIdeaId = operationPlanningApplicationService.resolveTopicIdeaId(publishAttempt.workspaceId(), null, publishPackage.contentItemId());
        }
        if (topicIdeaId != null) {
            evidence.put("topicIdeaId", topicIdeaId);
        }

        TbReviewInsight insight = new TbReviewInsight();
        insight.setWorkspaceId(publishAttempt.workspaceId());
        insight.setContentItemId(publishPackage.contentItemId());
        insight.setTopicIdeaId(topicIdeaId);
        insight.setPublishPackageId(publishPackage.publishPackageId());
        insight.setPublishAttemptId(publishAttempt.publishAttemptId());
        insight.setMetricSourceId(metricSource == null ? null : metricSource.metricSourceId());
        insight.setAttributionLinkId(null);
        insight.setReviewType("publishReviewTodo");
        insight.setConfidenceLevel("manual");
        insight.setInsightText("请先核对平台发送结果；内容公开后，录入或截图识别阅读、分享、留言、扫码、入群等指标，再生成复盘结论。");
        insight.setNextActionJson(nextAction.toString());
        insight.setEvidenceJson(evidence.toString());
        insight.setStatus("pendingMetrics");
        insight.setTraceId(blankDefault(publishAttempt.traceId(), context.getTraceId()));
        insight.setMetaJson("{\"source\":\"publishAttempt\"}");
        insight.setCreateUserId(context.getOperatorUserId());
        insight.setUpdateUserId(context.getOperatorUserId());
        reviewInsightMapper.insert(insight);
        return insight;
    }

    /**
     * 基于发布尝试创建发布后复盘待办，并返回复盘 ID，供跨模块调用避免依赖 operation 实体。
     *
     * @param context        工作空间上下文
     * @param publishPackage 发布包引用快照
     * @param publishAttempt 发布尝试引用快照
     * @param metricSource   指标来源引用快照
     * @return 复盘洞察 ID；入参不足时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public Long createPublishReviewTodoRef(WorkspaceRequestContext context, PublishPackageRefDTO publishPackage, PublishAttemptRefDTO publishAttempt, MetricSourceRefDTO metricSource) {
        TbReviewInsight insight = createPublishReviewTodo(context, publishPackage, publishAttempt, metricSource);
        return insight == null ? null : insight.getId();
    }

    /**
     * 汇总工作空间最近运营复盘偏好，供灵感拓展等跨模块能力读取复盘反馈快照。
     *
     * @param workspaceId 工作空间 ID
     * @param limit       采样数量限制
     * @return 运营复盘偏好快照
     */
    public OperationReviewPreferenceSnapshotDTO reviewPreferenceSnapshot(Long workspaceId, Integer limit) {
        if (workspaceId == null) {
            return emptyReviewPreferenceSnapshot(null);
        }
        int sampleLimit = Math.max(1, Math.min(limit == null ? REVIEW_PREFERENCE_DEFAULT_LIMIT : limit, REVIEW_PREFERENCE_MAX_LIMIT));
        List<TbReviewInsight> rows = reviewInsightMapper.selectList(new LambdaQueryWrapper<TbReviewInsight>()
                .eq(TbReviewInsight::getWorkspaceId, workspaceId)
                .eq(TbReviewInsight::getStatus, "recorded")
                .orderByDesc(TbReviewInsight::getUpdateTime)
                .orderByDesc(TbReviewInsight::getId)
                .last("limit " + sampleLimit));
        List<TbReviewInsight> recordedRows = rows == null ? List.of() : rows.stream()
                .filter(this::recordedReviewInsight)
                .limit(sampleLimit)
                .toList();
        return OperationReviewPreferenceSnapshotDTO.builder()
                .workspaceId(workspaceId)
                .sampleCount(recordedRows.size())
                .reviewTypePreferences(reviewPreferenceCounts(recordedRows, TbReviewInsight::getReviewType))
                .confidencePreferences(reviewPreferenceCounts(recordedRows, TbReviewInsight::getConfidenceLevel))
                .recentInsights(recordedRows.stream()
                        .limit(REVIEW_PREFERENCE_RECENT_LIMIT)
                        .map(this::recentReviewInsight)
                        .toList())
                .build();
    }

    private void requireWorkspaceMember(WorkspaceRequestContext context) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (!workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
    }

    private PublishPackageRefDTO requirePublishPackage(Long workspaceId, Long publishPackageId) {
        return publishReferenceService.requirePublishPackageRef(workspaceId, publishPackageId);
    }

    private PublishAttemptRefDTO requirePublishAttempt(Long workspaceId, Long publishAttemptId) {
        return publishReferenceService.requirePublishAttemptRef(workspaceId, publishAttemptId);
    }

    private ReviewInsightVO toReviewInsightVO(TbReviewInsight insight) {
        return ReviewInsightVO.builder()
                .reviewInsightId(insight.getId())
                .workspaceId(insight.getWorkspaceId())
                .contentItemId(insight.getContentItemId())
                .topicIdeaId(insight.getTopicIdeaId())
                .publishPackageId(insight.getPublishPackageId())
                .publishAttemptId(insight.getPublishAttemptId())
                .metricSourceId(insight.getMetricSourceId())
                .attributionLinkId(insight.getAttributionLinkId())
                .reviewType(insight.getReviewType())
                .confidenceLevel(insight.getConfidenceLevel())
                .insightText(insight.getInsightText())
                .nextActionJson(insight.getNextActionJson())
                .evidenceJson(insight.getEvidenceJson())
                .status(insight.getStatus())
                .traceId(insight.getTraceId())
                .metaJson(insight.getMetaJson())
                .createTime(insight.getCreateTime())
                .updateTime(insight.getUpdateTime())
                .build();
    }

    private void requireContentItem(Long workspaceId, Long contentItemId) {
        if (contentItemId == null) {
            return;
        }
        contentApplicationService.requireContentItemOwnedByWorkspace(workspaceId, contentItemId);
    }

    private String normalizeConfidenceLevel(String confidenceLevel) {
        String value = blankDefault(confidenceLevel, "manual");
        if (CONFIDENCE_LEVELS.contains(value)) {
            return value;
        }
        throw new BusinessException(Code.PARAM_VERIFY_FAILED);
    }

    private String normalizeJson(String value, String fieldName) {
        String text = blankDefault(value, "{}");
        try {
            OBJECT_MAPPER.readTree(text);
            return text;
        } catch (Exception ex) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private OperationReviewPreferenceSnapshotDTO emptyReviewPreferenceSnapshot(Long workspaceId) {
        return OperationReviewPreferenceSnapshotDTO.builder()
                .workspaceId(workspaceId)
                .sampleCount(0)
                .reviewTypePreferences(List.of())
                .confidencePreferences(List.of())
                .recentInsights(List.of())
                .build();
    }

    private boolean recordedReviewInsight(TbReviewInsight insight) {
        return insight != null
                && "recorded".equals(insight.getStatus())
                && !TextValues.trimToEmpty(insight.getInsightText()).isBlank();
    }

    private List<OperationReviewPreferenceSnapshotDTO.PreferenceCount> reviewPreferenceCounts(
            List<TbReviewInsight> rows,
            Function<TbReviewInsight, String> valueReader
    ) {
        LinkedHashMap<String, Integer> counts = new LinkedHashMap<>();
        for (TbReviewInsight row : rows == null ? List.<TbReviewInsight>of() : rows) {
            String value = limitText(valueReader.apply(row), REVIEW_PREFERENCE_TEXT_MAX_LENGTH);
            if (value.isBlank()) {
                continue;
            }
            counts.put(value, counts.getOrDefault(value, 0) + 1);
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(REVIEW_PREFERENCE_TOP_LIMIT)
                .map(entry -> OperationReviewPreferenceSnapshotDTO.PreferenceCount.builder()
                        .value(entry.getKey())
                        .count(entry.getValue())
                        .build())
                .toList();
    }

    private OperationReviewPreferenceSnapshotDTO.RecentReviewInsight recentReviewInsight(TbReviewInsight insight) {
        return OperationReviewPreferenceSnapshotDTO.RecentReviewInsight.builder()
                .reviewInsightId(insight.getId())
                .reviewType(limitText(insight.getReviewType(), REVIEW_PREFERENCE_TEXT_MAX_LENGTH))
                .confidenceLevel(limitText(insight.getConfidenceLevel(), REVIEW_PREFERENCE_TEXT_MAX_LENGTH))
                .insightText(limitText(insight.getInsightText(), REVIEW_PREFERENCE_TEXT_MAX_LENGTH))
                .nextActionJson(limitText(insight.getNextActionJson(), REVIEW_PREFERENCE_JSON_MAX_LENGTH))
                .evidenceJson(limitText(insight.getEvidenceJson(), REVIEW_PREFERENCE_JSON_MAX_LENGTH))
                .build();
    }

    private String limitText(String value, int maxLength) {
        String text = TextValues.trimToEmpty(value);
        if (text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength);
    }

    private void putNullableLong(ObjectNode node, String fieldName, Long value) {
        if (value == null) {
            node.putNull(fieldName);
            return;
        }
        node.put(fieldName, value);
    }

    @SafeVarargs
    private final <T> T firstNonNull(T... values) {
        for (T value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private String blankDefault(String value, String defaultValue) {
        return TextValues.blankDefault(value, defaultValue);
    }

    private String blank(CharSequence value) {
        return TextValues.trimToEmpty(value);
    }
}
