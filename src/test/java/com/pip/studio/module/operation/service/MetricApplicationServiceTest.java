package com.pip.studio.module.operation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.operation.model.form.AttributionLinkCreateForm;
import com.pip.studio.module.operation.model.form.MetricSourceCreateForm;
import com.pip.studio.module.operation.model.dto.OperationViralPreferenceSnapshotDTO;
import com.pip.studio.module.operation.entity.TbAttributionLink;
import com.pip.studio.module.operation.mapper.TbAttributionLinkMapper;
import com.pip.studio.module.operation.entity.TbMetricSource;
import com.pip.studio.module.operation.mapper.TbMetricSourceMapper;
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
class MetricApplicationServiceTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Mock
    private TbMetricSourceMapper metricSourceMapper;

    @Mock
    private TbAttributionLinkMapper attributionLinkMapper;

    @Mock
    private ContentService contentApplicationService;

    @Mock
    private OperationPlanningService operationPlanningApplicationService;

    @Mock
    private PublishReferenceService publishReferenceService;

    @Mock
    private WorkspaceService workspaceApplicationService;

    @Test
    void createsManualMetricSourceWithExplicitTopicIdea() {
        WorkspaceRequestContext context = context();
        Long contentItemId = 700L;
        Long topicIdeaId = 300L;
        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(operationPlanningApplicationService.resolveTopicIdeaId(context.getWorkspaceId(), topicIdeaId, contentItemId)).thenReturn(topicIdeaId);

        MetricSourceCreateForm request = new MetricSourceCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setContentItemId(contentItemId);
        request.setTopicIdeaId(topicIdeaId);
        request.setSourceType(MetricService.SOURCE_TYPE_MANUAL);
        request.setMetricJson("{\"read\":1200}");

        TbMetricSource result = service().createMetricSource(context, request);

        ArgumentCaptor<TbMetricSource> captor = ArgumentCaptor.forClass(TbMetricSource.class);
        org.mockito.Mockito.verify(metricSourceMapper).insert(captor.capture());
        TbMetricSource metricSource = captor.getValue();
        assertThat(result).isSameAs(metricSource);
        assertThat(metricSource.getContentItemId()).isEqualTo(contentItemId);
        assertThat(metricSource.getTopicIdeaId()).isEqualTo(topicIdeaId);
        assertThat(metricSource.getSourceType()).isEqualTo("manual");
        assertThat(metricSource.getTrustLevel()).isEqualTo("manual");
        assertThat(metricSource.getVerificationStatus()).isEqualTo("pending");
    }

    @Test
    void publishAttemptMetricSourceInfersArticleTopicFromStickerRelation() throws Exception {
        WorkspaceRequestContext context = context();
        PublishPackageRefDTO publishPackage = new PublishPackageRefDTO(900L, context.getWorkspaceId(), 800L, context.getActivePlatformAccountId());
        PublishAttemptRefDTO publishAttempt = new PublishAttemptRefDTO(901L, context.getWorkspaceId(), 900L, "succeeded", "createDraft", "media-id", "trace-publish");
        Long articleTopicId = 300L;

        when(metricSourceMapper.selectOne(any())).thenReturn(null);
        when(operationPlanningApplicationService.resolveTopicIdeaId(context.getWorkspaceId(), null, publishPackage.contentItemId())).thenReturn(articleTopicId);

        TbMetricSource result = service().recordPublishAttemptMetricSource(context, publishPackage, publishAttempt);

        ArgumentCaptor<TbMetricSource> captor = ArgumentCaptor.forClass(TbMetricSource.class);
        org.mockito.Mockito.verify(metricSourceMapper).insert(captor.capture());
        TbMetricSource metricSource = captor.getValue();
        assertThat(result).isSameAs(metricSource);
        assertThat(metricSource.getContentItemId()).isEqualTo(publishPackage.contentItemId());
        assertThat(metricSource.getTopicIdeaId()).isEqualTo(articleTopicId);
        assertThat(metricSource.getSourceType()).isEqualTo("platformApi");
        assertThat(metricSource.getTrustLevel()).isEqualTo("verified");
        assertThat(metricSource.getVerificationStatus()).isEqualTo("verified");
        JsonNode metricJson = json(metricSource.getMetricJson());
        assertThat(metricJson.path("publishStatus").asText()).isEqualTo("succeeded");
        assertThat(metricJson.path("actionType").asText()).isEqualTo("createDraft");
        assertThat(metricJson.path("externalRefId").asText()).isEqualTo("media-id");
        assertThat(metricJson.path("engagementMetricsAvailable").asBoolean()).isFalse();
        JsonNode evidenceJson = json(metricSource.getEvidenceJson());
        assertThat(evidenceJson.path("evidenceType").asText()).isEqualTo("publishAttempt");
        assertThat(evidenceJson.path("publishAttemptId").asLong()).isEqualTo(publishAttempt.publishAttemptId());
        assertThat(evidenceJson.path("publishPackageId").asLong()).isEqualTo(publishPackage.publishPackageId());
        assertThat(evidenceJson.path("note").asText()).contains("不代表阅读");
        assertThat(json(metricSource.getMetaJson()).path("source").asText()).isEqualTo("publishAttempt");
    }

    @Test
    void createsAttributionLinkWithExplicitTopicIdea() {
        WorkspaceRequestContext context = context();
        Long contentItemId = 700L;
        Long topicIdeaId = 300L;
        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(operationPlanningApplicationService.resolveTopicIdeaId(context.getWorkspaceId(), topicIdeaId, null)).thenReturn(topicIdeaId);

        AttributionLinkCreateForm request = new AttributionLinkCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setContentItemId(contentItemId);
        request.setTopicIdeaId(topicIdeaId);
        request.setLinkType("qrCode");
        request.setTouchpointType("articleQr");
        request.setConversionGoal("communityJoin");
        request.setTrackingCode("qr-202606");

        TbAttributionLink result = service().createAttributionLink(context, request);

        ArgumentCaptor<TbAttributionLink> captor = ArgumentCaptor.forClass(TbAttributionLink.class);
        org.mockito.Mockito.verify(attributionLinkMapper).insert(captor.capture());
        TbAttributionLink link = captor.getValue();
        assertThat(result).isSameAs(link);
        assertThat(link.getContentItemId()).isEqualTo(contentItemId);
        assertThat(link.getTopicIdeaId()).isEqualTo(topicIdeaId);
        assertThat(link.getLinkType()).isEqualTo("qrCode");
        assertThat(link.getTouchpointType()).isEqualTo("articleQr");
        assertThat(link.getConversionGoal()).isEqualTo("communityJoin");
        assertThat(link.getTrackingCode()).isEqualTo("qr-202606");
        assertThat(link.getStatus()).isEqualTo("active");
    }

    @Test
    void attributionLinkInheritsTopicIdeaFromMetricSource() {
        WorkspaceRequestContext context = context();
        TbMetricSource metricSource = new TbMetricSource();
        metricSource.setId(600L);
        metricSource.setWorkspaceId(context.getWorkspaceId());
        metricSource.setContentItemId(700L);
        metricSource.setTopicIdeaId(300L);
        metricSource.setPublishPackageId(900L);
        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(metricSourceMapper.selectOne(any())).thenReturn(metricSource);

        AttributionLinkCreateForm request = new AttributionLinkCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setMetricSourceId(metricSource.getId());
        request.setConversionGoal("consult");

        TbAttributionLink result = service().createAttributionLink(context, request);

        ArgumentCaptor<TbAttributionLink> captor = ArgumentCaptor.forClass(TbAttributionLink.class);
        org.mockito.Mockito.verify(attributionLinkMapper).insert(captor.capture());
        TbAttributionLink link = captor.getValue();
        assertThat(result).isSameAs(link);
        assertThat(link.getContentItemId()).isEqualTo(metricSource.getContentItemId());
        assertThat(link.getTopicIdeaId()).isEqualTo(metricSource.getTopicIdeaId());
        assertThat(link.getPublishPackageId()).isEqualTo(metricSource.getPublishPackageId());
        assertThat(link.getMetricSourceId()).isEqualTo(metricSource.getId());
        assertThat(link.getConversionGoal()).isEqualTo("consult");
    }

    @Test
    void viralPreferenceSnapshotSummarizesHighPerformanceMetricSources() {
        TbMetricSource viralRead = metricSource(501L, MetricService.SOURCE_TYPE_MANUAL, "publish", "{\"readCount\":16000,\"likeCount\":1200}");
        viralRead.setEvidenceJson("{\"title\":\"AI Agent 实战教程\",\"platform\":\"wechat\"}");
        TbMetricSource viralShare = metricSource(502L, MetricService.SOURCE_TYPE_PLATFORM_API, "publish", "{\"shareCount\":360,\"commentCount\":120}");
        viralShare.setEvidenceJson("{\"title\":\"热点追踪复盘\",\"platform\":\"xiaohongshu\"}");
        TbMetricSource ordinary = metricSource(503L, MetricService.SOURCE_TYPE_MANUAL, "publish", "{\"readCount\":300,\"likeCount\":12}");
        ordinary.setEvidenceJson("{\"title\":\"普通内容\"}");
        when(metricSourceMapper.selectList(any())).thenReturn(List.of(viralRead, viralShare, ordinary));

        OperationViralPreferenceSnapshotDTO snapshot = service().viralPreferenceSnapshot(100L, 200L, 5);

        assertThat(snapshot.getWorkspaceId()).isEqualTo(100L);
        assertThat(snapshot.getAccountId()).isEqualTo(200L);
        assertThat(snapshot.getSampleCount()).isEqualTo(2);
        assertThat(snapshot.getSourceTypePreferences()).extracting("value", "count")
                .contains(org.assertj.core.groups.Tuple.tuple("manual", 1));
        assertThat(snapshot.getMetricSignalPreferences()).extracting("value", "count")
                .contains(
                        org.assertj.core.groups.Tuple.tuple("readCount", 1),
                        org.assertj.core.groups.Tuple.tuple("shareCount", 1)
                );
        assertThat(snapshot.getRecentViralSamples()).extracting("metricSourceId")
                .containsExactly(501L, 502L);
        assertThat(snapshot.getRecentViralSamples().getFirst().getEvidenceJson()).contains("AI Agent 实战教程");
    }

    private MetricService service() {
        return new MetricService(
                metricSourceMapper,
                attributionLinkMapper,
                contentApplicationService,
                operationPlanningApplicationService,
                publishReferenceService,
                workspaceApplicationService
        );
    }

    private JsonNode json(String value) throws Exception {
        return OBJECT_MAPPER.readTree(value);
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

    private TbMetricSource metricSource(Long id, String sourceType, String metricScope, String metricJson) {
        TbMetricSource metricSource = new TbMetricSource();
        metricSource.setId(id);
        metricSource.setWorkspaceId(100L);
        metricSource.setPlatformAccountId(200L);
        metricSource.setContentItemId(700L + id);
        metricSource.setTopicIdeaId(300L + id);
        metricSource.setSourceType(sourceType);
        metricSource.setTrustLevel("verified");
        metricSource.setVerificationStatus("verified");
        metricSource.setMetricScope(metricScope);
        metricSource.setMetricJson(metricJson);
        metricSource.setEvidenceJson("{}");
        metricSource.setStatus("recorded");
        return metricSource;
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
