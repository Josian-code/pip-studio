package com.pip.studio.module.operation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.operation.mapper.TbContentCalendarSlotMapper;
import com.pip.studio.module.operation.mapper.TbGrowthGoalMapper;
import com.pip.studio.module.operation.entity.TbContentCalendarSlot;
import com.pip.studio.module.operation.entity.TbTopicIdea;
import com.pip.studio.module.operation.mapper.TbTopicIdeaMapper;
import com.pip.studio.module.operation.mapper.TbTopicScoreMapper;
import com.pip.studio.module.operation.model.dto.ScheduledCalendarSlotRecord;
import com.pip.studio.module.operation.model.form.TopicIdeaCommandCreateForm;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.entity.TbWorkspaceMember;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OperationPlanningApplicationServiceTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Mock
    private TbGrowthGoalMapper growthGoalMapper;

    @Mock
    private TbTopicIdeaMapper topicIdeaMapper;

    @Mock
    private TbTopicScoreMapper topicScoreMapper;

    @Mock
    private TbContentCalendarSlotMapper contentCalendarSlotMapper;

    @Mock
    private ContentService contentApplicationService;

    @Mock
    private WorkspaceService workspaceApplicationService;

    @Mock
    private CommandService commandApplicationService;

    @Test
    void recordsHotspotArticleTopicWithContentAndCommandLink() {
        WorkspaceRequestContext context = context();
        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(commandApplicationService.requireCommandRef(context.getWorkspaceId(), 600L)).thenReturn(commandRef(command(context, 600L, "content.generate_article")));
        when(topicIdeaMapper.selectOne(any())).thenReturn(null);

        ObjectNode metaJson = JsonNodeFactory.instance.objectNode();
        metaJson.put("taskId", 500L);
        metaJson.put("source", "hotspotArticleGeneration");

        TbTopicIdea result = service().recordHotspotArticleTopic(
                context,
                300L,
                "热点文章标题",
                "热点摘要",
                600L,
                700L,
                metaJson
        );

        ArgumentCaptor<TbTopicIdea> captor = ArgumentCaptor.forClass(TbTopicIdea.class);
        verify(topicIdeaMapper).insert(captor.capture());
        TbTopicIdea idea = captor.getValue();
        assertThat(result).isSameAs(idea);
        assertThat(idea.getWorkspaceId()).isEqualTo(context.getWorkspaceId());
        assertThat(idea.getPlatformAccountId()).isEqualTo(context.getActivePlatformAccountId());
        assertThat(idea.getSourceType()).isEqualTo("hotspot");
        assertThat(idea.getSourceRefId()).isEqualTo(300L);
        assertThat(idea.getTopicType()).isEqualTo("wechatArticle");
        assertThat(idea.getPlannedContentType()).isEqualTo("article");
        assertThat(idea.getCommandId()).isEqualTo(600L);
        assertThat(idea.getContentItemId()).isEqualTo(700L);
        assertThat(idea.getStatus()).isEqualTo("candidate");
        assertThat(idea.getTraceId()).isEqualTo(context.getTraceId());
        assertThat(idea.getCreateUserId()).isEqualTo(context.getOperatorUserId());
        assertThat(idea.getMetaJson()).contains("\"hotspotArticleGeneration\"");
    }

    @Test
    void reusesExistingHotspotArticleTopic() {
        WorkspaceRequestContext context = context();
        TbTopicIdea existing = new TbTopicIdea();
        existing.setWorkspaceId(context.getWorkspaceId());
        existing.setSourceType("hotspot");
        existing.setSourceRefId(300L);
        existing.setContentItemId(700L);

        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(commandApplicationService.requireCommandRef(context.getWorkspaceId(), 600L)).thenReturn(commandRef(command(context, 600L, "content.generate_article")));
        when(topicIdeaMapper.selectOne(any())).thenReturn(existing);

        TbTopicIdea result = service().recordHotspotArticleTopic(
                context,
                300L,
                "热点文章标题",
                "热点摘要",
                600L,
                700L,
                null
        );

        assertThat(result).isSameAs(existing);
        verify(topicIdeaMapper, never()).insert(any(TbTopicIdea.class));
    }

    @Test
    void resolvesTopicIdeaFromDirectContentItem() {
        WorkspaceRequestContext context = context();
        TbTopicIdea directTopic = topicIdea(300L, 700L, context.getWorkspaceId());
        when(topicIdeaMapper.selectOne(any())).thenReturn(directTopic);

        Long result = service().resolveTopicIdeaId(context.getWorkspaceId(), null, 700L);

        assertThat(result).isEqualTo(directTopic.getId());
    }

    @Test
    void resolvesTopicIdeaFromStickerCompanionSourceArticle() {
        WorkspaceRequestContext context = context();
        TbTopicIdea articleTopic = topicIdea(300L, 700L, context.getWorkspaceId());
        when(topicIdeaMapper.selectOne(any())).thenReturn(null, articleTopic);
        when(contentApplicationService.findArticleStickerCompanionSourceContentItemId(context.getWorkspaceId(), 800L)).thenReturn(700L);

        Long result = service().resolveTopicIdeaId(context.getWorkspaceId(), null, 800L);

        assertThat(result).isEqualTo(articleTopic.getId());
    }

    @Test
    void createsArticleCommandFromHotspotTopicIdea() {
        WorkspaceRequestContext context = context();
        TbTopicIdea idea = topicIdea(context, "article");
        TbCommandRequest command = command(context, 800L, "content.generate_article");
        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(topicIdeaMapper.selectOne(any())).thenReturn(idea);
        when(commandApplicationService.createCommandRef(any(WorkspaceRequestContext.class), any(CommandCreateForm.class))).thenReturn(commandRef(command));

        TopicIdeaCommandCreateForm request = new TopicIdeaCommandCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setTopicIdeaId(idea.getId());
        request.setMetaJson("{\"trigger\":\"test\"}");

        CommandRefDTO result = service().createCommandFromTopicIdea(context, request);

        ArgumentCaptor<WorkspaceRequestContext> contextCaptor = ArgumentCaptor.forClass(WorkspaceRequestContext.class);
        ArgumentCaptor<CommandCreateForm> requestCaptor = ArgumentCaptor.forClass(CommandCreateForm.class);
        verify(commandApplicationService).createCommandRef(contextCaptor.capture(), requestCaptor.capture());
        CommandCreateForm commandRequest = requestCaptor.getValue();
        JsonNode requestJson = parseJson(commandRequest.getRequestJson());
        JsonNode metaJson = parseJson(commandRequest.getMetaJson());
        assertThat(result.commandId()).isEqualTo(command.getId());
        assertThat(result.commandType()).isEqualTo(command.getCommandType());
        assertThat(contextCaptor.getValue().getActivePlatformAccountId()).isEqualTo(idea.getPlatformAccountId());
        assertThat(commandRequest.getCommandType()).isEqualTo("content.generate_article");
        assertThat(commandRequest.getIdempotencyKey()).isEqualTo("topicIdea:" + idea.getId() + ":content.generate_article");
        assertThat(requestJson.path("topicIdeaId").asLong()).isEqualTo(idea.getId());
        assertThat(requestJson.path("hotspotId").asLong()).isEqualTo(idea.getSourceRefId());
        assertThat(requestJson.path("hotspotTitle").asText()).isEqualTo(idea.getTitle());
        assertThat(metaJson.path("source").asText()).isEqualTo("topicIdea");
        assertThat(metaJson.path("trigger").asText()).isEqualTo("test");
        ArgumentCaptor<TbTopicIdea> updateCaptor = ArgumentCaptor.forClass(TbTopicIdea.class);
        verify(topicIdeaMapper).updateById(updateCaptor.capture());
        assertThat(updateCaptor.getValue().getId()).isEqualTo(idea.getId());
        assertThat(updateCaptor.getValue().getCommandId()).isEqualTo(command.getId());
    }

    @Test
    void mapsStickerPostTopicIdeaToStickerCommand() {
        WorkspaceRequestContext context = context();
        TbTopicIdea idea = topicIdea(context, "stickerPost");
        TbCommandRequest command = command(context, 801L, "content.generate_sticker_post");
        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(topicIdeaMapper.selectOne(any())).thenReturn(idea);
        when(commandApplicationService.createCommandRef(any(WorkspaceRequestContext.class), any(CommandCreateForm.class))).thenReturn(commandRef(command));

        TopicIdeaCommandCreateForm request = new TopicIdeaCommandCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setTopicIdeaId(idea.getId());

        service().createCommandFromTopicIdea(context, request);

        ArgumentCaptor<CommandCreateForm> requestCaptor = ArgumentCaptor.forClass(CommandCreateForm.class);
        verify(commandApplicationService).createCommandRef(any(WorkspaceRequestContext.class), requestCaptor.capture());
        assertThat(requestCaptor.getValue().getCommandType()).isEqualTo("content.generate_sticker_post");
    }

    @Test
    void recordsScheduledCalendarSlotFromScheduleCommand() {
        WorkspaceRequestContext context = context();
        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(commandApplicationService.requireCommandRef(context.getWorkspaceId(), 900L)).thenReturn(commandRef(command(context, 900L, "content.generate_article")));
        when(contentCalendarSlotMapper.selectOne(any())).thenReturn(null);

        ObjectNode metaJson = JsonNodeFactory.instance.objectNode();
        metaJson.put("taskType", "scheduled_content_plan");
        TbContentCalendarSlot result = service().recordScheduledCalendarSlot(context, ScheduledCalendarSlotRecord.builder()
                .platformAccountId(context.getActivePlatformAccountId())
                .commandId(900L)
                .taskId(501L)
                .scheduleId(301L)
                .scheduleType("daily_content_plan")
                .scheduleName("每日选题")
                .triggerKey("2026-06-11 08:00")
                .slotDate(LocalDate.of(2026, 6, 11))
                .slotTime("08:00")
                .plannedPublishTime(LocalDateTime.of(2026, 6, 11, 8, 0))
                .contentType("article")
                .metaJson(metaJson)
                .build());

        ArgumentCaptor<TbContentCalendarSlot> captor = ArgumentCaptor.forClass(TbContentCalendarSlot.class);
        verify(contentCalendarSlotMapper).insert(captor.capture());
        TbContentCalendarSlot slot = captor.getValue();
        assertThat(result).isSameAs(slot);
        assertThat(slot.getWorkspaceId()).isEqualTo(context.getWorkspaceId());
        assertThat(slot.getPlatformAccountId()).isEqualTo(context.getActivePlatformAccountId());
        assertThat(slot.getCommandId()).isEqualTo(900L);
        assertThat(slot.getSlotDate()).isEqualTo(LocalDate.of(2026, 6, 11));
        assertThat(slot.getSlotTime()).isEqualTo("08:00");
        assertThat(slot.getContentType()).isEqualTo("article");
        assertThat(slot.getTitle()).isEqualTo("每日选题");
        assertThat(slot.getStatus()).isEqualTo("planned");
        assertThat(slot.getTraceId()).isEqualTo(context.getTraceId());
        assertThat(slot.getCreateUserId()).isEqualTo(context.getOperatorUserId());
        JsonNode meta = parseJson(slot.getMetaJson());
        assertThat(meta.path("source").asText()).isEqualTo("schedule");
        assertThat(meta.path("scheduleId").asLong()).isEqualTo(301L);
        assertThat(meta.path("taskId").asLong()).isEqualTo(501L);
        assertThat(meta.path("taskType").asText()).isEqualTo("scheduled_content_plan");
        assertThat(meta.path("preAuthorizedBySchedule").asBoolean()).isTrue();
    }

    @Test
    void updatesExistingScheduledCalendarSlotForSameCommand() {
        WorkspaceRequestContext context = context();
        TbContentCalendarSlot existing = new TbContentCalendarSlot();
        existing.setId(700L);
        existing.setWorkspaceId(context.getWorkspaceId());
        existing.setCommandId(900L);
        existing.setStatus("planned");
        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(commandApplicationService.requireCommandRef(context.getWorkspaceId(), 900L)).thenReturn(commandRef(command(context, 900L, "content.generate_article")));
        when(contentCalendarSlotMapper.selectOne(any())).thenReturn(existing);

        TbContentCalendarSlot result = service().recordScheduledCalendarSlot(context, ScheduledCalendarSlotRecord.builder()
                .platformAccountId(context.getActivePlatformAccountId())
                .commandId(900L)
                .taskId(502L)
                .scheduleId(301L)
                .scheduleType("daily_sticker_post_plan")
                .scheduleName("")
                .triggerKey("2026-06-11 09:30")
                .slotDate(LocalDate.of(2026, 6, 11))
                .slotTime("09:30")
                .plannedPublishTime(LocalDateTime.of(2026, 6, 11, 9, 30))
                .contentType("stickerPost")
                .build());

        assertThat(result).isSameAs(existing);
        ArgumentCaptor<TbContentCalendarSlot> updateCaptor = ArgumentCaptor.forClass(TbContentCalendarSlot.class);
        verify(contentCalendarSlotMapper).updateById(updateCaptor.capture());
        verify(contentCalendarSlotMapper, never()).insert(any(TbContentCalendarSlot.class));
        TbContentCalendarSlot update = updateCaptor.getValue();
        assertThat(update.getId()).isEqualTo(existing.getId());
        assertThat(update.getContentType()).isEqualTo("stickerPost");
        assertThat(update.getTitle()).isEqualTo("计划公众号贴图");
        assertThat(parseJson(update.getMetaJson()).path("taskId").asLong()).isEqualTo(502L);
    }

    private JsonNode parseJson(String value) {
        try {
            return OBJECT_MAPPER.readTree(value);
        } catch (Exception ex) {
            throw new AssertionError("Expected valid JSON", ex);
        }
    }

    private OperationPlanningService service() {
        return new OperationPlanningService(
                growthGoalMapper,
                topicIdeaMapper,
                topicScoreMapper,
                contentCalendarSlotMapper,
                contentApplicationService,
                workspaceApplicationService,
                commandApplicationService
        );
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(100L)
                .operatorUserId(9L)
                .memberRole(WorkspaceService.ROLE_OWNER)
                .requestSource("hotspotArticleGeneration")
                .activePlatformAccountId(200L)
                .traceId("trace-1")
                .build();
    }

    private TbWorkspaceMember member(WorkspaceRequestContext context) {
        TbWorkspaceMember member = new TbWorkspaceMember();
        member.setWorkspaceId(context.getWorkspaceId());
        member.setUserId(context.getOperatorUserId());
        member.setRole(WorkspaceService.ROLE_OWNER);
        member.setStatus(WorkspaceService.STATUS_ACTIVE);
        return member;
    }

    private TbTopicIdea topicIdea(WorkspaceRequestContext context, String plannedContentType) {
        TbTopicIdea idea = new TbTopicIdea();
        idea.setId(300L);
        idea.setWorkspaceId(context.getWorkspaceId());
        idea.setPlatformAccountId(context.getActivePlatformAccountId());
        idea.setGrowthGoalId(400L);
        idea.setSourceType("hotspot");
        idea.setSourceRefId(500L);
        idea.setTopicType("wechatArticle");
        idea.setTitle("热点选题");
        idea.setSummary("选题摘要");
        idea.setPlannedContentType(plannedContentType);
        idea.setMetaJson("{\"source\":\"test\"}");
        return idea;
    }

    private TbTopicIdea topicIdea(Long topicIdeaId, Long contentItemId, Long workspaceId) {
        TbTopicIdea idea = new TbTopicIdea();
        idea.setId(topicIdeaId);
        idea.setWorkspaceId(workspaceId);
        idea.setContentItemId(contentItemId);
        idea.setSourceType("hotspot");
        idea.setPlannedContentType("article");
        idea.setTitle("热点选题");
        return idea;
    }

    private TbCommandRequest command(WorkspaceRequestContext context, Long commandId, String commandType) {
        TbCommandRequest command = new TbCommandRequest();
        command.setId(commandId);
        command.setWorkspaceId(context.getWorkspaceId());
        command.setOperatorUserId(context.getOperatorUserId());
        command.setActivePlatformAccountId(context.getActivePlatformAccountId());
        command.setCommandType(commandType);
        command.setCommandSource("web");
        command.setStatus("approved");
        command.setRiskLevel("normal");
        command.setRequiresConfirmation(false);
        command.setRequestJson("{}");
        command.setPolicySnapshotJson("{}");
        command.setMetaJson("{}");
        command.setTraceId(context.getTraceId());
        return command;
    }

    private CommandRefDTO commandRef(TbCommandRequest command) {
        return new CommandRefDTO(
                command.getId(),
                command.getWorkspaceId(),
                command.getOperatorUserId(),
                command.getActivePlatformAccountId(),
                command.getCommandType(),
                command.getCommandSource(),
                command.getIdempotencyKey(),
                command.getStatus(),
                command.getRequiresConfirmation(),
                command.getRiskLevel(),
                command.getConfirmedTime(),
                command.getRequestJson(),
                command.getOperatingBriefSnapshotId(),
                command.getPolicySnapshotJson(),
                command.getQuotaReservationId(),
                command.getResultJson(),
                command.getErrorCode(),
                command.getErrorMessage(),
                command.getTraceId(),
                command.getCreateTime(),
                command.getUpdateTime(),
                command.getMetaJson()
        );
    }
}
