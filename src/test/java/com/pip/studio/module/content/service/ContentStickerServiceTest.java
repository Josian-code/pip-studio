package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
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
    void planStickerPostRecordsModelUsageAfterPersistingContentItem() {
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
                null,
                null,
                null,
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
