package com.pip.studio.module.operation.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.TextValues;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.operation.model.dto.OperationViralPreferenceSnapshotDTO;
import com.pip.studio.module.operation.model.form.AttributionLinkCreateForm;
import com.pip.studio.module.operation.model.form.MetricSourceCreateForm;
import com.pip.studio.module.operation.model.dto.MetricSourceRefDTO;
import com.pip.studio.module.operation.model.vo.AttributionLinkVO;
import com.pip.studio.module.operation.model.vo.MetricSourceVO;
import com.pip.studio.module.operation.entity.TbAttributionLink;
import com.pip.studio.module.operation.mapper.TbAttributionLinkMapper;
import com.pip.studio.module.operation.entity.TbMetricSource;
import com.pip.studio.module.operation.mapper.TbMetricSourceMapper;
import com.pip.studio.module.publish.model.dto.PublishAttemptRefDTO;
import com.pip.studio.module.publish.model.dto.PublishPackageRefDTO;
import com.pip.studio.module.publish.service.PublishReferenceService;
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
 * 指标来源和归因链路用例服务。
 */
@Service
@RequiredArgsConstructor
public class MetricService {

    public static final String SOURCE_TYPE_PLATFORM_API = "platformApi";
    public static final String SOURCE_TYPE_MANUAL = "manual";
    /** 已通过工作台报表预览和账号核对的文件批次，通用登记接口不接收该来源。 */
    static final String SOURCE_TYPE_REPORT = "report";
    public static final String SOURCE_TYPE_OCR = "ocr";
    public static final String SOURCE_TYPE_SHORT_LINK = "shortLink";
    public static final String SOURCE_TYPE_QR_CODE = "qrCode";
    public static final String SOURCE_TYPE_COMMUNITY_FEEDBACK = "communityFeedback";
    public static final String SOURCE_TYPE_ESTIMATED = "estimated";
    /**
     * 爆款偏好默认采样数量。
     */
    private static final int VIRAL_PREFERENCE_DEFAULT_LIMIT = 20;
    /**
     * 爆款偏好最大采样数量。
     */
    private static final int VIRAL_PREFERENCE_MAX_LIMIT = 50;
    /**
     * 爆款偏好单类最大输出数量。
     */
    private static final int VIRAL_PREFERENCE_TOP_LIMIT = 8;
    /**
     * 爆款偏好最近样本最大输出数量。
     */
    private static final int VIRAL_PREFERENCE_RECENT_LIMIT = 10;
    /**
     * 爆款偏好 JSON 摘要最大长度。
     */
    private static final int VIRAL_PREFERENCE_JSON_MAX_LENGTH = 800;
    /**
     * 阅读、播放、浏览类指标进入爆款样本的保守阈值。
     */
    private static final long VIRAL_VIEW_THRESHOLD = 10000L;
    /**
     * 点赞类指标进入爆款样本的保守阈值。
     */
    private static final long VIRAL_LIKE_THRESHOLD = 1000L;
    /**
     * 分享类指标进入爆款样本的保守阈值。
     */
    private static final long VIRAL_SHARE_THRESHOLD = 200L;
    /**
     * 评论类指标进入爆款样本的保守阈值。
     */
    private static final long VIRAL_COMMENT_THRESHOLD = 100L;
    /**
     * 转化类指标进入爆款样本的保守阈值。
     */
    private static final long VIRAL_CONVERSION_THRESHOLD = 50L;

    private static final Set<String> SOURCE_TYPES = Set.of(
            SOURCE_TYPE_PLATFORM_API,
            SOURCE_TYPE_MANUAL,
            SOURCE_TYPE_OCR,
            SOURCE_TYPE_SHORT_LINK,
            SOURCE_TYPE_QR_CODE,
            SOURCE_TYPE_COMMUNITY_FEEDBACK,
            SOURCE_TYPE_ESTIMATED
    );

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final TbMetricSourceMapper metricSourceMapper;
    private final TbAttributionLinkMapper attributionLinkMapper;
    private final ContentService contentApplicationService;
    private final OperationPlanningService operationPlanningApplicationService;
    private final PublishReferenceService publishReferenceService;
    private final WorkspaceService workspaceApplicationService;

    @Transactional(rollbackFor = Exception.class)
    public TbMetricSource createMetricSource(WorkspaceRequestContext context, MetricSourceCreateForm request) {
        requireWorkspaceMember(context);
        PublishPackageRefDTO publishPackage = requirePublishPackage(context.getWorkspaceId(), request.getPublishPackageId());
        requirePublishAttempt(context.getWorkspaceId(), request.getPublishAttemptId());
        requireContentItem(context.getWorkspaceId(), request.getContentItemId());
        String sourceType = normalizeSourceType(request.getSourceType());
        Long contentItemId = firstNonNull(request.getContentItemId(), publishPackage == null ? null : publishPackage.contentItemId());
        Long topicIdeaId = operationPlanningApplicationService.resolveTopicIdeaId(context.getWorkspaceId(), request.getTopicIdeaId(), contentItemId);

        TbMetricSource metricSource = new TbMetricSource();
        metricSource.setWorkspaceId(context.getWorkspaceId());
        metricSource.setContentItemId(contentItemId);
        metricSource.setTopicIdeaId(topicIdeaId);
        metricSource.setPublishPackageId(request.getPublishPackageId());
        metricSource.setPublishAttemptId(request.getPublishAttemptId());
        metricSource.setPlatformAccountId(firstNonNull(request.getPlatformAccountId(), publishPackage == null ? context.getActivePlatformAccountId() : publishPackage.platformAccountId()));
        metricSource.setSourceType(sourceType);
        metricSource.setTrustLevel(blankDefault(request.getTrustLevel(), defaultTrustLevel(sourceType)));
        metricSource.setVerificationStatus(blankDefault(request.getVerificationStatus(), defaultVerificationStatus(sourceType)));
        String scope = blankDefault(request.getMetricScope(), "publish");
        if ("analyticsBatch".equals(scope.trim())) throw new BusinessException(Code.ANALYTICS_INVALID);
        metricSource.setMetricScope(scope);
        metricSource.setMetricJson(normalizeJson(request.getMetricJson(), "metricJson"));
        metricSource.setEvidenceJson(normalizeJson(request.getEvidenceJson(), "evidenceJson"));
        metricSource.setStatus("recorded");
        metricSource.setTraceId(blank(context.getTraceId()));
        metricSource.setMetaJson(normalizeJson(request.getMetaJson(), "metaJson"));
        metricSource.setCreateUserId(context.getOperatorUserId());
        metricSource.setUpdateUserId(context.getOperatorUserId());
        metricSourceMapper.insert(metricSource);
        return metricSource;
    }

    @Transactional(rollbackFor = Exception.class)
    public MetricSourceVO createMetricSourceResponse(WorkspaceRequestContext context, MetricSourceCreateForm request) {
        return toMetricSourceVO(createMetricSource(context, request));
    }

    @Transactional(rollbackFor = Exception.class)
    public TbAttributionLink createAttributionLink(WorkspaceRequestContext context, AttributionLinkCreateForm request) {
        requireWorkspaceMember(context);
        TbMetricSource metricSource = requireMetricSource(context.getWorkspaceId(), request.getMetricSourceId());
        PublishPackageRefDTO publishPackage = requirePublishPackage(context.getWorkspaceId(), request.getPublishPackageId());
        requireContentItem(context.getWorkspaceId(), request.getContentItemId());
        Long contentItemId = firstNonNull(
                request.getContentItemId(),
                metricSource == null ? null : metricSource.getContentItemId(),
                publishPackage == null ? null : publishPackage.contentItemId()
        );
        Long publishPackageId = firstNonNull(request.getPublishPackageId(), metricSource == null ? null : metricSource.getPublishPackageId(), publishPackage == null ? null : publishPackage.publishPackageId());
        Long topicIdeaId;
        if (request.getTopicIdeaId() != null) {
            topicIdeaId = operationPlanningApplicationService.resolveTopicIdeaId(context.getWorkspaceId(), request.getTopicIdeaId(), null);
        } else {
            topicIdeaId = metricSource == null ? null : metricSource.getTopicIdeaId();
            if (topicIdeaId == null) {
                topicIdeaId = operationPlanningApplicationService.resolveTopicIdeaId(context.getWorkspaceId(), null, contentItemId);
            }
        }

        TbAttributionLink link = new TbAttributionLink();
        link.setWorkspaceId(context.getWorkspaceId());
        link.setContentItemId(contentItemId);
        link.setTopicIdeaId(topicIdeaId);
        link.setPublishPackageId(publishPackageId);
        link.setMetricSourceId(request.getMetricSourceId());
        link.setLinkType(blankDefault(request.getLinkType(), "contentTouchpoint"));
        link.setTouchpointType(blankDefault(request.getTouchpointType(), "manual"));
        link.setConversionGoal(request.getConversionGoal().trim());
        link.setTrackingCode(blank(request.getTrackingCode()));
        link.setTargetUrl(blank(request.getTargetUrl()));
        link.setEvidenceJson(normalizeJson(request.getEvidenceJson(), "evidenceJson"));
        link.setStatus("active");
        link.setTraceId(blank(context.getTraceId()));
        link.setMetaJson(normalizeJson(request.getMetaJson(), "metaJson"));
        link.setCreateUserId(context.getOperatorUserId());
        link.setUpdateUserId(context.getOperatorUserId());
        attributionLinkMapper.insert(link);
        return link;
    }

    @Transactional(rollbackFor = Exception.class)
    public AttributionLinkVO createAttributionLinkResponse(WorkspaceRequestContext context, AttributionLinkCreateForm request) {
        return toAttributionLinkVO(createAttributionLink(context, request));
    }

    /**
     * 记录发布尝试对应的指标来源。
     *
     * @param context        工作空间上下文
     * @param publishPackage 发布包引用快照
     * @param publishAttempt 发布尝试引用快照
     * @return 指标来源；入参不足时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public TbMetricSource recordPublishAttemptMetricSource(WorkspaceRequestContext context, PublishPackageRefDTO publishPackage, PublishAttemptRefDTO publishAttempt) {
        if (context == null || publishPackage == null || publishAttempt == null || publishAttempt.publishAttemptId() == null) {
            return null;
        }
        TbMetricSource existing = metricSourceMapper.selectOne(new LambdaQueryWrapper<TbMetricSource>()
                .eq(TbMetricSource::getWorkspaceId, publishAttempt.workspaceId())
                .eq(TbMetricSource::getPublishAttemptId, publishAttempt.publishAttemptId())
                .eq(TbMetricSource::getSourceType, SOURCE_TYPE_PLATFORM_API)
                .last("limit 1"));
        if (existing != null) {
            return existing;
        }
        ObjectNode metricJson = OBJECT_MAPPER.createObjectNode();
        metricJson.put("publishStatus", publishAttempt.status());
        metricJson.put("actionType", publishAttempt.actionType());
        metricJson.put("externalRefId", publishAttempt.externalRefId());
        metricJson.put("engagementMetricsAvailable", false);

        ObjectNode evidenceJson = OBJECT_MAPPER.createObjectNode();
        evidenceJson.put("evidenceType", "publishAttempt");
        evidenceJson.put("publishAttemptId", publishAttempt.publishAttemptId());
        evidenceJson.put("publishPackageId", publishPackage.publishPackageId());
        evidenceJson.put("note", "发布接口回执只证明草稿创建结果，不代表阅读、分享、留言或转化指标。");

        ObjectNode metaJson = OBJECT_MAPPER.createObjectNode();
        metaJson.put("source", "publishAttempt");

        TbMetricSource metricSource = new TbMetricSource();
        metricSource.setWorkspaceId(publishAttempt.workspaceId());
        metricSource.setContentItemId(publishPackage.contentItemId());
        metricSource.setTopicIdeaId(operationPlanningApplicationService.resolveTopicIdeaId(publishAttempt.workspaceId(), null, publishPackage.contentItemId()));
        metricSource.setPublishPackageId(publishPackage.publishPackageId());
        metricSource.setPublishAttemptId(publishAttempt.publishAttemptId());
        metricSource.setPlatformAccountId(publishPackage.platformAccountId());
        metricSource.setSourceType(SOURCE_TYPE_PLATFORM_API);
        metricSource.setTrustLevel("verified");
        metricSource.setVerificationStatus("verified");
        metricSource.setMetricScope("publishAttempt");
        metricSource.setMetricJson(metricJson.toString());
        metricSource.setEvidenceJson(evidenceJson.toString());
        metricSource.setStatus("recorded");
        metricSource.setTraceId(blankDefault(publishAttempt.traceId(), context.getTraceId()));
        metricSource.setMetaJson(metaJson.toString());
        metricSource.setCreateUserId(context.getOperatorUserId());
        metricSource.setUpdateUserId(context.getOperatorUserId());
        metricSourceMapper.insert(metricSource);
        return metricSource;
    }

    /**
     * 记录发布尝试对应的指标来源，并返回跨模块引用快照。
     *
     * @param context        工作空间上下文
     * @param publishPackage 发布包引用快照
     * @param publishAttempt 发布尝试引用快照
     * @return 指标来源引用快照；入参不足时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public MetricSourceRefDTO recordPublishAttemptMetricSourceRef(WorkspaceRequestContext context, PublishPackageRefDTO publishPackage, PublishAttemptRefDTO publishAttempt) {
        return toMetricSourceRef(recordPublishAttemptMetricSource(context, publishPackage, publishAttempt));
    }

    public TbMetricSource requireMetricSource(Long workspaceId, Long metricSourceId) {
        if (metricSourceId == null) {
            return null;
        }
        TbMetricSource metricSource = metricSourceMapper.selectOne(new LambdaQueryWrapper<TbMetricSource>()
                .eq(TbMetricSource::getWorkspaceId, workspaceId)
                .eq(TbMetricSource::getId, metricSourceId)
                .last("limit 1"));
        if (metricSource == null) {
            throw new BusinessException(Code.METRIC_SOURCE_NOT_FOUND);
        }
        return metricSource;
    }

    public TbAttributionLink requireAttributionLink(Long workspaceId, Long attributionLinkId) {
        if (attributionLinkId == null) {
            return null;
        }
        TbAttributionLink link = attributionLinkMapper.selectOne(new LambdaQueryWrapper<TbAttributionLink>()
                .eq(TbAttributionLink::getWorkspaceId, workspaceId)
                .eq(TbAttributionLink::getId, attributionLinkId)
                .last("limit 1"));
        if (link == null) {
            throw new BusinessException(Code.ATTRIBUTION_LINK_NOT_FOUND);
        }
        return link;
    }

    /**
     * 汇总工作空间最近爆款内容表现偏好，供灵感拓展等跨模块能力读取高表现样本。
     *
     * @param workspaceId 工作空间 ID
     * @param accountId   平台账号 ID，为空时不过滤账号
     * @param limit       采样数量限制
     * @return 爆款内容表现偏好快照
     */
    public OperationViralPreferenceSnapshotDTO viralPreferenceSnapshot(Long workspaceId, Long accountId, Integer limit) {
        if (workspaceId == null) {
            return emptyViralPreferenceSnapshot(null, accountId);
        }
        int sampleLimit = Math.max(1, Math.min(limit == null ? VIRAL_PREFERENCE_DEFAULT_LIMIT : limit, VIRAL_PREFERENCE_MAX_LIMIT));
        List<TbMetricSource> rows = metricSourceMapper.selectList(new LambdaQueryWrapper<TbMetricSource>()
                .eq(TbMetricSource::getWorkspaceId, workspaceId)
                .eq(accountId != null, TbMetricSource::getPlatformAccountId, accountId)
                .eq(TbMetricSource::getStatus, "recorded")
                .and(w -> w.isNull(TbMetricSource::getMetricScope).or().ne(TbMetricSource::getMetricScope, "analyticsBatch"))
                .orderByDesc(TbMetricSource::getUpdateTime)
                .orderByDesc(TbMetricSource::getId)
                .last("limit " + sampleLimit));
        List<ViralMetricSample> viralSamples = (rows == null ? List.<TbMetricSource>of() : rows).stream()
                .map(this::toViralMetricSample)
                .filter(sample -> sample.primaryMetricName() != null)
                .limit(sampleLimit)
                .toList();
        return OperationViralPreferenceSnapshotDTO.builder()
                .workspaceId(workspaceId)
                .accountId(accountId)
                .sampleCount(viralSamples.size())
                .sourceTypePreferences(viralPreferenceCounts(viralSamples, sample -> sample.row().getSourceType()))
                .metricSignalPreferences(viralPreferenceCounts(viralSamples, ViralMetricSample::primaryMetricName))
                .recentViralSamples(viralSamples.stream()
                        .limit(VIRAL_PREFERENCE_RECENT_LIMIT)
                        .map(this::recentViralSample)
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

    private MetricSourceVO toMetricSourceVO(TbMetricSource metricSource) {
        return MetricSourceVO.builder()
                .metricSourceId(metricSource.getId())
                .workspaceId(metricSource.getWorkspaceId())
                .contentItemId(metricSource.getContentItemId())
                .topicIdeaId(metricSource.getTopicIdeaId())
                .publishPackageId(metricSource.getPublishPackageId())
                .publishAttemptId(metricSource.getPublishAttemptId())
                .platformAccountId(metricSource.getPlatformAccountId())
                .sourceType(metricSource.getSourceType())
                .trustLevel(metricSource.getTrustLevel())
                .verificationStatus(metricSource.getVerificationStatus())
                .metricScope(metricSource.getMetricScope())
                .metricJson(metricSource.getMetricJson())
                .evidenceJson(metricSource.getEvidenceJson())
                .status(metricSource.getStatus())
                .traceId(metricSource.getTraceId())
                .metaJson(metricSource.getMetaJson())
                .createTime(metricSource.getCreateTime())
                .updateTime(metricSource.getUpdateTime())
                .build();
    }

    private MetricSourceRefDTO toMetricSourceRef(TbMetricSource metricSource) {
        if (metricSource == null || metricSource.getId() == null) {
            return null;
        }
        return new MetricSourceRefDTO(
                metricSource.getId(),
                metricSource.getWorkspaceId(),
                metricSource.getContentItemId(),
                metricSource.getTopicIdeaId(),
                metricSource.getPublishPackageId(),
                metricSource.getPublishAttemptId()
        );
    }

    private AttributionLinkVO toAttributionLinkVO(TbAttributionLink link) {
        return AttributionLinkVO.builder()
                .attributionLinkId(link.getId())
                .workspaceId(link.getWorkspaceId())
                .contentItemId(link.getContentItemId())
                .topicIdeaId(link.getTopicIdeaId())
                .publishPackageId(link.getPublishPackageId())
                .metricSourceId(link.getMetricSourceId())
                .linkType(link.getLinkType())
                .touchpointType(link.getTouchpointType())
                .conversionGoal(link.getConversionGoal())
                .trackingCode(link.getTrackingCode())
                .targetUrl(link.getTargetUrl())
                .evidenceJson(link.getEvidenceJson())
                .status(link.getStatus())
                .traceId(link.getTraceId())
                .metaJson(link.getMetaJson())
                .createTime(link.getCreateTime())
                .updateTime(link.getUpdateTime())
                .build();
    }

    private void requireContentItem(Long workspaceId, Long contentItemId) {
        if (contentItemId == null) {
            return;
        }
        contentApplicationService.requireContentItemOwnedByWorkspace(workspaceId, contentItemId);
    }

    private String normalizeSourceType(String sourceType) {
        String value = blank(sourceType);
        if (SOURCE_TYPES.contains(value)) {
            return value;
        }
        throw new BusinessException(Code.PARAM_VERIFY_FAILED);
    }

    private String defaultTrustLevel(String sourceType) {
        return switch (sourceType) {
            case SOURCE_TYPE_PLATFORM_API -> "verified";
            case SOURCE_TYPE_OCR -> "ocr";
            case SOURCE_TYPE_ESTIMATED -> "estimated";
            default -> "manual";
        };
    }

    private String defaultVerificationStatus(String sourceType) {
        return switch (sourceType) {
            case SOURCE_TYPE_PLATFORM_API -> "verified";
            case SOURCE_TYPE_ESTIMATED -> "estimated";
            default -> "pending";
        };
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

    private OperationViralPreferenceSnapshotDTO emptyViralPreferenceSnapshot(Long workspaceId, Long accountId) {
        return OperationViralPreferenceSnapshotDTO.builder()
                .workspaceId(workspaceId)
                .accountId(accountId)
                .sampleCount(0)
                .sourceTypePreferences(List.of())
                .metricSignalPreferences(List.of())
                .recentViralSamples(List.of())
                .build();
    }

    private ViralMetricSample toViralMetricSample(TbMetricSource row) {
        if (row == null) {
            return new ViralMetricSample(null, null, null);
        }
        MetricSignal signal = strongestViralSignal(parseJson(row.getMetricJson()));
        if (signal == null || signal.value() <= 0) {
            return new ViralMetricSample(row, null, null);
        }
        return new ViralMetricSample(row, signal.name(), signal.value());
    }

    private JsonNode parseJson(String value) {
        try {
            return OBJECT_MAPPER.readTree(blankDefault(value, "{}"));
        } catch (Exception ex) {
            return OBJECT_MAPPER.createObjectNode();
        }
    }

    private MetricSignal strongestViralSignal(JsonNode metric) {
        if (metric == null || !metric.isObject()) {
            return null;
        }
        MetricSignal best = null;
        best = stronger(best, signal(metric, VIRAL_VIEW_THRESHOLD, "readCount", "read", "reads"));
        best = stronger(best, signal(metric, VIRAL_VIEW_THRESHOLD, "viewCount", "views", "view", "playCount", "plays"));
        best = stronger(best, signal(metric, VIRAL_LIKE_THRESHOLD, "likeCount", "likes", "like"));
        best = stronger(best, signal(metric, VIRAL_SHARE_THRESHOLD, "shareCount", "shares", "share"));
        best = stronger(best, signal(metric, VIRAL_COMMENT_THRESHOLD, "commentCount", "comments", "comment"));
        best = stronger(best, signal(metric, VIRAL_CONVERSION_THRESHOLD, "conversionCount", "conversions", "consultCount", "scanCount", "communityJoin"));
        return best;
    }

    private MetricSignal signal(JsonNode metric, long threshold, String... fieldNames) {
        MetricSignal best = null;
        for (String fieldName : fieldNames) {
            long value = metricValue(metric, fieldName);
            if (value >= threshold) {
                best = stronger(best, new MetricSignal(fieldName, value));
            }
        }
        return best;
    }

    private long metricValue(JsonNode metric, String fieldName) {
        JsonNode value = metric.get(fieldName);
        if (value == null || value.isNull()) {
            return 0L;
        }
        if (value.isNumber()) {
            return value.asLong(0L);
        }
        String text = TextValues.trimToEmpty(value.asText());
        if (text.isBlank()) {
            return 0L;
        }
        try {
            return Long.parseLong(text.replace(",", ""));
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    private MetricSignal stronger(MetricSignal current, MetricSignal candidate) {
        if (candidate == null) {
            return current;
        }
        if (current == null || candidate.value() > current.value()) {
            return candidate;
        }
        return current;
    }

    private List<OperationViralPreferenceSnapshotDTO.PreferenceCount> viralPreferenceCounts(
            List<ViralMetricSample> samples,
            Function<ViralMetricSample, String> valueReader
    ) {
        LinkedHashMap<String, Integer> counts = new LinkedHashMap<>();
        for (ViralMetricSample sample : samples == null ? List.<ViralMetricSample>of() : samples) {
            String value = TextValues.trimToEmpty(valueReader.apply(sample));
            if (value.isBlank()) {
                continue;
            }
            counts.put(value, counts.getOrDefault(value, 0) + 1);
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(VIRAL_PREFERENCE_TOP_LIMIT)
                .map(entry -> OperationViralPreferenceSnapshotDTO.PreferenceCount.builder()
                        .value(entry.getKey())
                        .count(entry.getValue())
                        .build())
                .toList();
    }

    private OperationViralPreferenceSnapshotDTO.RecentViralSample recentViralSample(ViralMetricSample sample) {
        TbMetricSource row = sample.row();
        return OperationViralPreferenceSnapshotDTO.RecentViralSample.builder()
                .metricSourceId(row.getId())
                .contentItemId(row.getContentItemId())
                .topicIdeaId(row.getTopicIdeaId())
                .platformAccountId(row.getPlatformAccountId())
                .sourceType(blank(row.getSourceType()))
                .metricScope(blank(row.getMetricScope()))
                .primaryMetricName(sample.primaryMetricName())
                .primaryMetricValue(sample.primaryMetricValue())
                .metricJson(limitText(row.getMetricJson(), VIRAL_PREFERENCE_JSON_MAX_LENGTH))
                .evidenceJson(limitText(row.getEvidenceJson(), VIRAL_PREFERENCE_JSON_MAX_LENGTH))
                .build();
    }

    private String limitText(String value, int maxLength) {
        String text = TextValues.trimToEmpty(value);
        if (text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength);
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

    private record MetricSignal(String name, Long value) {
    }

    private record ViralMetricSample(TbMetricSource row, String primaryMetricName, Long primaryMetricValue) {
    }
}
