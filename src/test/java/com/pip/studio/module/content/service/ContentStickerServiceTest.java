package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.model.vo.StickerPostPlanResultVO;
import com.pip.studio.module.material.service.MediaStorageService;
import com.pip.studio.module.ai.model.dto.ModelProfileSnapshot;
import com.pip.studio.module.operation.service.OperatingBriefService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.ai.service.ImageModelRuntimeService;
import com.pip.studio.module.ai.service.TextModelRuntimeService;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContentStickerServiceTest {

    @Mock
    private PlatformAccountService platformAccountService;

    @Mock
    private UserService userService;

    @Mock
    private ImageModelRuntimeService imageModelRuntimeService;

    @Mock
    private TextModelRuntimeService textModelRuntimeService;

    @Mock
    private ContentService contentApplicationService;

    @Mock
    private OperatingBriefService operatingBriefApplicationService;

    @Mock
    private WorkspaceService workspaceApplicationService;

    @Mock
    private CommandService commandApplicationService;

    @Mock
    private BillingService billingApplicationService;

    @Mock
    private MediaStorageService mediaStorageApplicationService;

    @Test
    void planStickerPostRecordsModelUsageAfterPersistingContentItem() throws Exception {
        TbUser user = user();
        PlatformAccountShellDTO account = account();
        Long workspaceId = 100L;
        CommandRefDTO command = command();
        TbContentItem contentItem = contentItem();
        ModelProfileSnapshot modelProfile = new ModelProfileSnapshot("", "", "openai", "", "gpt-4.1", "", "");

        when(workspaceApplicationService.ensureDefaultWorkspaceId(user.getId(), user.getName())).thenReturn(workspaceId);
        when(commandApplicationService.createCommandRef(any(WorkspaceRequestContext.class), any(CommandCreateForm.class))).thenReturn(command);
        UserRefDTO userRef = userRef(user);
        when(textModelRuntimeService.ready(userRef, TextModelRuntimeService.ROLE_STRATEGY)).thenReturn(true);
        when(textModelRuntimeService.invokeText(
                eq(userRef(user)),
                eq(TextModelRuntimeService.ROLE_STRATEGY),
                anyString(),
                anyString(),
                anyDouble(),
                anyInt(),
                anyInt()
        )).thenReturn("""
                {
                  "title": "增长贴图",
                  "communication_goal": "讲清楚增长动作",
                  "reader_takeaway": "看完能落地",
                  "images": [
                    {
                      "role": "cover",
                      "content_goal": "提出问题",
                      "image_copy": "增长不是玄学",
                      "layout": "headline",
                      "prompt": "clean poster"
                    }
                  ],
                  "caption": "收藏这组增长动作 #增长"
                }
                """);
        when(contentApplicationService.saveStickerPostPlan(eq(userRef(user)), eq(account), any(JsonNode.class), any(JsonNode.class))).thenReturn(contentItem);
        when(textModelRuntimeService.resolveProfile(userRef, TextModelRuntimeService.ROLE_STRATEGY)).thenReturn(modelProfile);

        ContentStickerService.StickerPostResult<StickerPostPlanResultVO> result = service().planStickerPostForAccount(userRef, account, new ContentStickerService.StickerPlanRequest(
                "custom",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "增长贴图",
                null,
                null,
                null,
                null,
                "1280:1707",
                null,
                null,
                1,
                null,
                null,
                null,
                null,
                null,
                9007199254740993L,
                9007199254740995L,
                9007199254740997L,
                null
        ));

        assertThat(result.success()).isTrue();
        assertThat(result.payload().getOk()).isTrue();
        assertThat(result.payload().getCommandId()).isEqualTo(command.commandId());
        assertThat(result.payload().getContentItemId()).isEqualTo(contentItem.getId());
        assertThat(result.payload().getPlan().get("usedModel").asBoolean()).isTrue();

        ArgumentCaptor<CommandCreateForm> commandCaptor = ArgumentCaptor.forClass(CommandCreateForm.class);
        verify(commandApplicationService).createCommandRef(any(WorkspaceRequestContext.class), commandCaptor.capture());
        CommandCreateForm commandRequest = commandCaptor.getValue();
        assertThat(commandRequest.getCommandType()).isEqualTo("content.generate_sticker_post");
        assertThat(commandRequest.getRiskLevel()).isEqualTo("normal");
        assertThat(commandRequest.getRequestJson()).contains("\"sourceType\":\"custom\"");
        JsonNode frozenInput = new ObjectMapper().readTree(commandRequest.getRequestJson()).path("stickerPlanInput");
        assertThat(frozenInput.path("imageCount").asInt()).isEqualTo(1);
        assertThat(frozenInput.path("imageTitle").asText()).isEqualTo("增长贴图");
        assertThat(frozenInput.has("commandId")).isFalse();
        assertThat(frozenInput.path("contentItemId").isIntegralNumber()).isTrue();
        assertThat(frozenInput.path("contentItemId").longValue()).isEqualTo(9007199254740993L);
        assertThat(frozenInput.path("publishPackageId").longValue()).isEqualTo(9007199254740995L);
        assertThat(frozenInput.path("sourceContentItemId").longValue()).isEqualTo(9007199254740997L);
        ArgumentCaptor<JsonNode> claimInputCaptor = ArgumentCaptor.forClass(JsonNode.class);
        verify(commandApplicationService).claimLegacyStickerPlan(any(WorkspaceRequestContext.class),
                eq(command.commandId()), eq(account.getId()), claimInputCaptor.capture());
        assertThat(claimInputCaptor.getValue()).isEqualTo(frozenInput);

        ArgumentCaptor<JsonNode> savedPayloadCaptor = ArgumentCaptor.forClass(JsonNode.class);
        ArgumentCaptor<JsonNode> savedPlanCaptor = ArgumentCaptor.forClass(JsonNode.class);
        verify(contentApplicationService).saveStickerPostPlan(eq(userRef(user)), eq(account), savedPayloadCaptor.capture(), savedPlanCaptor.capture());
        assertThat(savedPayloadCaptor.getValue().path("commandId").asLong()).isEqualTo(command.commandId());
        assertThat(savedPlanCaptor.getValue().path("images")).hasSize(1);

        ArgumentCaptor<WorkspaceRequestContext> usageContextCaptor = ArgumentCaptor.forClass(WorkspaceRequestContext.class);
        ArgumentCaptor<JsonNode> usagePayloadCaptor = ArgumentCaptor.forClass(JsonNode.class);
        verify(billingApplicationService).recordActualUsage(
                usageContextCaptor.capture(),
                eq(command.commandId()),
                eq(0L),
                eq("model"),
                eq("stickerPostPlanning"),
                eq("openai"),
                eq("gpt-4.1"),
                eq("modelCall"),
                eq(units("1")),
                eq(units("1")),
                eq(units("1")),
                eq("sticker.plan"),
                usagePayloadCaptor.capture(),
                eq("")
        );
        WorkspaceRequestContext usageContext = usageContextCaptor.getValue();
        assertThat(usageContext.getWorkspaceId()).isEqualTo(workspaceId);
        assertThat(usageContext.getOperatorUserId()).isEqualTo(user.getId());
        assertThat(usageContext.getActivePlatformAccountId()).isEqualTo(account.getId());
        assertThat(usageContext.getRequestSource()).isEqualTo("content.sticker.plan");

        JsonNode usagePayload = usagePayloadCaptor.getValue();
        assertThat(usagePayload.path("contentItemId").asLong()).isEqualTo(contentItem.getId());
        assertThat(usagePayload.path("sourceType").asText()).isEqualTo("custom");
        assertThat(usagePayload.path("imageCount").asInt()).isEqualTo(1);
        assertThat(usagePayload.path("usedModel").asBoolean()).isTrue();
        assertThat(usagePayload.path("estimateBasis").asText()).isEqualTo("stickerPlanModelCall");
        assertThat(usagePayload.path("rawTextChars").asInt()).isGreaterThan(0);
        assertThat(usagePayload.path("planChars").asInt()).isGreaterThan(0);
    }

    @Test
    void oldCommandFromAnotherOperatorCannotBeReusedForStickerPlanning() {
        assertRejectedOriginalCommand(8L, 200L, "content.generate_sticker_post");
    }

    @Test
    void oldCommandOfAnotherActionCannotBeReusedForStickerPlanning() {
        assertRejectedOriginalCommand(9L, 200L, "content.generate_media");
    }

    @Test
    void oldCommandBoundToAnotherAccountCannotBeReusedForStickerPlanning() {
        assertRejectedOriginalCommand(9L, 201L, "content.generate_sticker_post");
    }

    @Test
    void completedStickerPlanReturnsOriginalResultWithoutCallingModelOrSavingAgain() throws Exception {
        TbUser user = user();
        when(workspaceApplicationService.ensureDefaultWorkspaceId(user.getId(), user.getName())).thenReturn(100L);
        when(commandApplicationService.requireCommandRef(100L, 900L)).thenReturn(command());
        JsonNode saved = new ObjectMapper().readTree("""
                {"ok":true,"plan":{"title":"原规划","usedModel":true},"contentItemId":801,"commandId":900}
                """);
        when(commandApplicationService.claimLegacyStickerPlan(any(WorkspaceRequestContext.class),
                eq(900L), eq(200L), any(JsonNode.class))).thenReturn(saved);
        var request = new ContentStickerService.StickerPlanRequest(
                "custom", null, null, null, null, null, null, null, "原规划", null,
                null, null, null, "1280:1707", null, null, 1, null, null,
                null, null, 900L, null, null, 801L, null);

        var result = service().planStickerPostForAccount(userRef(user), account(), request);
        assertThat(result.payload().getContentItemId()).isEqualTo(801L);
        assertThat(result.payload().getPlan().path("title").asText()).isEqualTo("原规划");
        verifyNoInteractions(textModelRuntimeService, contentApplicationService, billingApplicationService);
    }

    @Test
    void invalidSourceArticleStopsPlanningBeforeModelOrContentWrite() {
        TbUser user = user();
        Long sourceId = 801L;
        doThrow(new BusinessException(Code.CONTENT_ITEM_NOT_FOUND)).when(contentApplicationService)
                .validateStickerSourceArticle(userRef(user), account(), sourceId);
        var request = new ContentStickerService.StickerPlanRequest(
                "custom", null, null, null, null, null, null, null, "派生贴图", null,
                null, null, null, "1280:1707", null, null, 1, null, null,
                null, null, null, null, null, sourceId, null);

        assertThatThrownBy(() -> service().planStickerPostForAccount(userRef(user), account(), request))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.CONTENT_ITEM_NOT_FOUND.getCode());
        verifyNoInteractions(textModelRuntimeService, billingApplicationService);
        verifyNoInteractions(commandApplicationService);
        verify(contentApplicationService, never()).saveStickerPostPlan(any(), any(), any(), any());
    }

    @Test
    void unfinishedOriginalPlanWithInvalidSourceDoesNotCallModel() {
        TbUser user = user();
        Long sourceId = 801L;
        when(workspaceApplicationService.ensureDefaultWorkspaceId(user.getId(), user.getName())).thenReturn(100L);
        when(commandApplicationService.requireCommandRef(100L, 900L)).thenReturn(command());
        doThrow(new BusinessException(Code.CONTENT_ITEM_NOT_FOUND)).when(contentApplicationService)
                .validateStickerSourceArticle(userRef(user), account(), sourceId);
        var request = new ContentStickerService.StickerPlanRequest(
                "custom", null, null, null, null, null, null, null, "派生贴图", null,
                null, null, null, "1280:1707", null, null, 1, null, null,
                null, null, 900L, null, null, sourceId, null);

        assertThatThrownBy(() -> service().planStickerPostForAccount(userRef(user), account(), request))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.CONTENT_ITEM_NOT_FOUND.getCode());
        verify(commandApplicationService).claimLegacyStickerPlan(any(WorkspaceRequestContext.class),
                eq(900L), eq(200L), any(JsonNode.class));
        verifyNoInteractions(textModelRuntimeService, billingApplicationService);
        verify(contentApplicationService, never()).saveStickerPostPlan(any(), any(), any(), any());
    }

    @Test
    void accountFromAnotherWorkspaceCannotCreateStickerPlanCommand() {
        TbUser user = user();
        when(workspaceApplicationService.ensureDefaultWorkspaceId(user.getId(), user.getName())).thenReturn(100L);
        PlatformAccountShellDTO foreign = PlatformAccountShellDTO.builder().id(200L).workspaceId(999L).build();

        assertThatThrownBy(() -> service().planStickerPostForAccount(
                userRef(user), foreign, ContentStickerService.StickerPlanRequest.empty()))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
        verifyNoInteractions(commandApplicationService, contentApplicationService, textModelRuntimeService,
                billingApplicationService, operatingBriefApplicationService);
    }

    @Test
    void revokedContentWriteStopsStickerPlanBeforeCommandOrModel() {
        TbUser user = user();
        when(workspaceApplicationService.ensureDefaultWorkspaceId(user.getId(), user.getName())).thenReturn(100L);
        doThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN)).when(workspaceApplicationService)
                .requirePermission(100L, user.getId(), WorkspacePermissionEnum.CONTENT_WRITE);

        assertThatThrownBy(() -> service().planStickerPostForAccount(
                userRef(user), account(), ContentStickerService.StickerPlanRequest.empty()))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
        verifyNoInteractions(commandApplicationService, contentApplicationService, textModelRuntimeService,
                billingApplicationService, operatingBriefApplicationService);
    }

    @Test
    void revokedContentWriteStopsCopyAndImageBeforeCallingModels() {
        TbUser user = user();
        when(platformAccountService.activeShell(user.getId())).thenReturn(account());
        when(workspaceApplicationService.ensureDefaultWorkspaceId(user.getId(), user.getName())).thenReturn(100L);
        doThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN)).when(workspaceApplicationService)
                .requirePermission(100L, user.getId(), WorkspacePermissionEnum.CONTENT_WRITE);

        assertThatThrownBy(() -> service().regenerateStickerCopy(userRef(user),
                new com.pip.studio.module.content.model.form.StickerPostCopyRegenerateForm()))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
        assertThatThrownBy(() -> service().generateStickerImageForAccount(userRef(user), account(),
                ContentStickerService.StickerImageRequest.of("封面", "1280:1707")))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
        verifyNoInteractions(commandApplicationService, contentApplicationService,
                textModelRuntimeService, imageModelRuntimeService, billingApplicationService);
    }

    @Test
    void savingPlanFailureDoesNotSaveFallbackOrCompleteCommand() {
        TbUser user = user();
        when(workspaceApplicationService.ensureDefaultWorkspaceId(user.getId(), user.getName())).thenReturn(100L);
        when(commandApplicationService.createCommandRef(any(WorkspaceRequestContext.class), any(CommandCreateForm.class)))
                .thenReturn(command());
        when(contentApplicationService.saveStickerPostPlan(any(), any(), any(), any()))
                .thenThrow(new BusinessException(Code.STICKER_PLAN_FAILED));

        assertThatThrownBy(() -> service().planStickerPostForAccount(userRef(user), account(),
                ContentStickerService.StickerPlanRequest.empty()))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.STICKER_PLAN_FAILED.getCode());
        verify(contentApplicationService).saveStickerPostPlan(any(), any(), any(), any());
        verify(commandApplicationService, never()).completeLegacyStickerPlan(any(), any(), any(), any());
        verifyNoInteractions(billingApplicationService);
    }

    private void assertRejectedOriginalCommand(Long operatorId, Long accountId, String type) {
        TbUser user = user();
        when(workspaceApplicationService.ensureDefaultWorkspaceId(user.getId(), user.getName())).thenReturn(100L);
        CommandRefDTO original = command();
        when(commandApplicationService.requireCommandRef(100L, original.commandId())).thenReturn(new CommandRefDTO(
                original.commandId(), 100L, operatorId, accountId, type, original.commandSource(),
                original.idempotencyKey(), original.status(), original.requiresConfirmation(), original.riskLevel(),
                original.confirmedTime(), original.requestJson(), original.operatingBriefSnapshotId(),
                original.policySnapshotJson(), original.quotaReservationId(), original.resultJson(),
                original.errorCode(), original.errorMessage(), original.traceId(), original.createTime(),
                original.updateTime(), original.metaJson()));
        var request = new ContentStickerService.StickerPlanRequest(
                "custom", null, null, null, null, null, null, null, "旧贴图", null,
                null, null, null, "1280:1707", null, null, 1, null, null, null,
                null, original.commandId(), null, null, null, null);

        assertThatThrownBy(() -> service().planStickerPostForAccount(userRef(user), account(), request))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_NOT_FOUND.getCode());
        verifyNoInteractions(textModelRuntimeService, contentApplicationService, billingApplicationService);
    }

    private ContentStickerService service() {
        return new ContentStickerService(
                platformAccountService,
                userService,
                null,
                imageModelRuntimeService,
                textModelRuntimeService,
                contentApplicationService,
                operatingBriefApplicationService,
                workspaceApplicationService,
                commandApplicationService,
                billingApplicationService,
                mediaStorageApplicationService,
                null
        );
    }

    private TbUser user() {
        TbUser user = new TbUser();
        user.setId(9L);
        user.setName("owner");
        return user;
    }

    private UserRefDTO userRef(TbUser user) {
        return new UserRefDTO(
                user.getId(),
                user.getName() == null ? "" : user.getName(),
                user.getRole() == null ? "" : user.getRole()
        );
    }

    private PlatformAccountShellDTO account() {
        return PlatformAccountShellDTO.builder()
                .id(200L)
                .platformKey("wechat_mp")
                .platformLabel("微信公众号")
                .name("增长研究所")
                .active(true)
                .topics(List.of("AI", "增长"))
                .audience("运营负责人")
                .writingPersona("冷静的增长顾问")
                .styleProfile("案例先行，结论明确")
                .tone("克制、直接")
                .stickerDefaultImageCount(1)
                .stickerDefaultRatio("1280:1707")
                .stickerDefaultCaptionWords(120)
                .stickerNotes("每张图只表达一个核心结论")
                .build();
    }

    private CommandRefDTO command() {
        return new CommandRefDTO(
                900L,
                100L,
                9L,
                200L,
                "content.generate_sticker_post",
                "web",
                "",
                "approved",
                false,
                "normal",
                null,
                "{}",
                null,
                "{}",
                0L,
                "{}",
                "",
                "",
                "trace-command",
                null,
                null,
                "{}"
        );
    }

    private TbContentItem contentItem() {
        TbContentItem contentItem = new TbContentItem();
        contentItem.setId(700L);
        contentItem.setWorkspaceId(100L);
        contentItem.setPlatformAccountId(200L);
        contentItem.setContentType("stickerPost");
        contentItem.setTitle("增长贴图");
        return contentItem;
    }

    private static BigDecimal units(String value) {
        return new BigDecimal(value).setScale(6);
    }
}
