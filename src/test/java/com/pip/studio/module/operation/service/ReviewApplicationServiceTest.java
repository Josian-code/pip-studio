package com.pip.studio.module.operation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.operation.entity.TbAttributionLink;
import com.pip.studio.module.operation.model.dto.OperationReviewPreferenceSnapshotDTO;
import com.pip.studio.module.operation.model.dto.MetricSourceRefDTO;
import com.pip.studio.module.operation.model.form.ReviewInsightCreateForm;
import com.pip.studio.module.operation.entity.TbReviewInsight;
import com.pip.studio.module.operation.mapper.TbReviewInsightMapper;
import com.pip.studio.module.publish.model.dto.PublishAttemptRefDTO;
import com.pip.studio.module.publish.model.dto.PublishPackageRefDTO;
import com.pip.studio.module.publish.service.PublishReferenceService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.entity.TbWorkspaceMember;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReviewApplicationServiceTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Mock
    private TbReviewInsightMapper reviewInsightMapper;

    @Mock
    private ContentService contentApplicationService;

    @Mock
    private OperationPlanningService operationPlanningApplicationService;

    @Mock
    private PublishReferenceService publishReferenceService;

    @Mock
    private WorkspaceService workspaceApplicationService;

    @Mock
    private MetricService metricApplicationService;

    @Test
    void createsReviewInsightWithExplicitTopicIdea() {
        WorkspaceRequestContext context = context();
        Long contentItemId = 700L;
        Long topicIdeaId = 300L;
        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(operationPlanningApplicationService.resolveTopicIdeaId(context.getWorkspaceId(), topicIdeaId, null)).thenReturn(topicIdeaId);

        ReviewInsightCreateForm request = new ReviewInsightCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setContentItemId(contentItemId);
        request.setTopicIdeaId(topicIdeaId);
        request.setReviewType("manualReview");
        request.setConfidenceLevel("manual");
        request.setInsightText("阅读数据由人工录入，等待下一轮选题验证。");

        TbReviewInsight result = service().createReviewInsight(context, request);

        ArgumentCaptor<TbReviewInsight> captor = ArgumentCaptor.forClass(TbReviewInsight.class);
        org.mockito.Mockito.verify(reviewInsightMapper).insert(captor.capture());
        TbReviewInsight insight = captor.getValue();
        assertThat(result).isSameAs(insight);
        assertThat(insight.getWorkspaceId()).isEqualTo(context.getWorkspaceId());
        assertThat(insight.getContentItemId()).isEqualTo(contentItemId);
        assertThat(insight.getTopicIdeaId()).isEqualTo(topicIdeaId);
        assertThat(insight.getConfidenceLevel()).isEqualTo("manual");
        assertThat(insight.getStatus()).isEqualTo("recorded");
    }

    @Test
    void publishReviewTodoInfersArticleTopicFromStickerRelation() throws Exception {
        WorkspaceRequestContext context = context();
        PublishPackageRefDTO publishPackage = new PublishPackageRefDTO(900L, context.getWorkspaceId(), 800L, context.getActivePlatformAccountId());
        PublishAttemptRefDTO publishAttempt = new PublishAttemptRefDTO(901L, context.getWorkspaceId(), 900L, "succeeded", "createDraft", "media-id", "trace-publish");
        Long articleTopicId = 300L;
        MetricSourceRefDTO metricSource = new MetricSourceRefDTO(600L, context.getWorkspaceId(), null, null, publishPackage.publishPackageId(), publishAttempt.publishAttemptId());

        when(reviewInsightMapper.selectOne(any())).thenReturn(null);
        when(operationPlanningApplicationService.resolveTopicIdeaId(context.getWorkspaceId(), null, publishPackage.contentItemId())).thenReturn(articleTopicId);

        TbReviewInsight result = service().createPublishReviewTodo(context, publishPackage, publishAttempt, metricSource);

        ArgumentCaptor<TbReviewInsight> captor = ArgumentCaptor.forClass(TbReviewInsight.class);
        org.mockito.Mockito.verify(reviewInsightMapper).insert(captor.capture());
        TbReviewInsight insight = captor.getValue();
        assertThat(result).isSameAs(insight);
        assertThat(insight.getContentItemId()).isEqualTo(publishPackage.contentItemId());
        assertThat(insight.getTopicIdeaId()).isEqualTo(articleTopicId);
        assertThat(insight.getStatus()).isEqualTo("pendingMetrics");
        JsonNode evidence = OBJECT_MAPPER.readTree(insight.getEvidenceJson());
        JsonNode nextAction = OBJECT_MAPPER.readTree(insight.getNextActionJson());
        assertThat(evidence.path("topicIdeaId").asLong()).isEqualTo(articleTopicId);
        assertThat(evidence.path("metricSourceId").asLong()).isEqualTo(metricSource.metricSourceId());
        assertThat(nextAction.path("nextStep").asText()).isEqualTo("recordPostPublishMetrics");
        assertThat(nextAction.path("requiredMetricSources").size()).isEqualTo(5);
    }

    @Test
    void createsReviewInsightWithTopicIdeaFromAttributionLink() {
        WorkspaceRequestContext context = context();
        TbAttributionLink attributionLink = new TbAttributionLink();
        attributionLink.setId(601L);
        attributionLink.setWorkspaceId(context.getWorkspaceId());
        attributionLink.setContentItemId(700L);
        attributionLink.setTopicIdeaId(300L);
        attributionLink.setPublishPackageId(900L);
        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(metricApplicationService.requireAttributionLink(context.getWorkspaceId(), attributionLink.getId())).thenReturn(attributionLink);

        ReviewInsightCreateForm request = new ReviewInsightCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setAttributionLinkId(attributionLink.getId());
        request.setReviewType("attributionReview");
        request.setConfidenceLevel("manual");
        request.setInsightText("二维码入群转化需要继续观察。");

        TbReviewInsight result = service().createReviewInsight(context, request);

        ArgumentCaptor<TbReviewInsight> captor = ArgumentCaptor.forClass(TbReviewInsight.class);
        org.mockito.Mockito.verify(reviewInsightMapper).insert(captor.capture());
        TbReviewInsight insight = captor.getValue();
        assertThat(result).isSameAs(insight);
        assertThat(insight.getContentItemId()).isEqualTo(attributionLink.getContentItemId());
        assertThat(insight.getTopicIdeaId()).isEqualTo(attributionLink.getTopicIdeaId());
        assertThat(insight.getPublishPackageId()).isEqualTo(attributionLink.getPublishPackageId());
        assertThat(insight.getAttributionLinkId()).isEqualTo(attributionLink.getId());
        assertThat(insight.getStatus()).isEqualTo("recorded");
    }

    @Test
    void reviewPreferenceSnapshotSummarizesRecentRecordedInsights() {
        TbReviewInsight first = reviewInsight(401L, "topicPerformance", "verified", "recorded", "AI 工具教程类选题转化更高。");
        first.setNextActionJson("{\"suggestedAngle\":\"tutorial\",\"nextStep\":\"increaseHowToTopics\"}");
        first.setEvidenceJson("{\"readCount\":12000,\"shareCount\":300}");
        TbReviewInsight second = reviewInsight(402L, "topicPerformance", "manual", "recorded", "热点追踪长文收藏更高，适合公众号沉淀。");
        TbReviewInsight pending = reviewInsight(403L, "publishReviewTodo", "manual", "pendingMetrics", "等待补充指标。");
        when(reviewInsightMapper.selectList(any())).thenReturn(List.of(first, second, pending));

        OperationReviewPreferenceSnapshotDTO snapshot = service().reviewPreferenceSnapshot(100L, 5);

        assertThat(snapshot.getWorkspaceId()).isEqualTo(100L);
        assertThat(snapshot.getSampleCount()).isEqualTo(2);
        assertThat(snapshot.getReviewTypePreferences()).extracting("value", "count")
                .contains(org.assertj.core.groups.Tuple.tuple("topicPerformance", 2));
        assertThat(snapshot.getConfidencePreferences()).extracting("value", "count")
                .contains(org.assertj.core.groups.Tuple.tuple("verified", 1));
        assertThat(snapshot.getRecentInsights()).extracting("insightText")
                .containsExactly("AI 工具教程类选题转化更高。", "热点追踪长文收藏更高，适合公众号沉淀。");
        assertThat(snapshot.getRecentInsights().getFirst().getNextActionJson()).contains("increaseHowToTopics");
        assertThat(snapshot.getRecentInsights().getFirst().getEvidenceJson()).contains("readCount");
    }

    private ReviewService service() {
        return new ReviewService(
                reviewInsightMapper,
                contentApplicationService,
                operationPlanningApplicationService,
                publishReferenceService,
                workspaceApplicationService,
                metricApplicationService
        );
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(100L)
                .operatorUserId(9L)
                .memberRole(WorkspaceService.ROLE_OWNER)
                .activePlatformAccountId(200L)
                .requestSource("web")
                .traceId("trace-1")
                .build();
    }

    private TbReviewInsight reviewInsight(Long id, String reviewType, String confidenceLevel, String status, String insightText) {
        TbReviewInsight insight = new TbReviewInsight();
        insight.setId(id);
        insight.setWorkspaceId(100L);
        insight.setReviewType(reviewType);
        insight.setConfidenceLevel(confidenceLevel);
        insight.setStatus(status);
        insight.setInsightText(insightText);
        insight.setNextActionJson("{}");
        insight.setEvidenceJson("{}");
        return insight;
    }

    private TbWorkspaceMember member(WorkspaceRequestContext context) {
        TbWorkspaceMember member = new TbWorkspaceMember();
        member.setWorkspaceId(context.getWorkspaceId());
        member.setUserId(context.getOperatorUserId());
        member.setRole(WorkspaceService.ROLE_OWNER);
        member.setStatus(WorkspaceService.STATUS_ACTIVE);
        return member;
    }
}
