package com.pip.studio.module.operation.service;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.operation.entity.TbOperatingBriefSnapshot;
import com.pip.studio.module.operation.model.dto.OperatingBriefSnapshotRefDTO;
import com.pip.studio.module.content.service.ContentGenerationService;
import com.pip.studio.module.content.service.ArticleRewriteCasebookService;
import com.pip.studio.module.content.service.ContentStickerService;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.workspace.entity.TbWorkspace;
import com.pip.studio.module.workspace.model.dto.WorkspaceShellDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OperatingBriefGenerationPromptTest {

    @Test
    void articleGenerationPayloadFeedsBriefIntoPlanTraceAndPromptBlock() throws Exception {
        TbUser user = user();
        UserRefDTO userRef = userRef(user);
        PlatformAccountShellDTO account = platformAccount();
        TbOperatingBriefSnapshot snapshot = snapshot(301L);
        OperatingBriefSnapshotRefDTO snapshotRef = snapshotRef(snapshot);
        OperatingBriefService operatingBriefApplicationService = mock(OperatingBriefService.class);
        WorkspaceService workspaceApplicationService = mock(WorkspaceService.class);
        when(workspaceApplicationService.ensureDefaultWorkspaceShell(user.getId(), user.getName())).thenReturn(workspaceShell());
        when(operatingBriefApplicationService.createSnapshotRefForContext(any(WorkspaceRequestContext.class), eq("article.generate:500"))).thenReturn(snapshotRef);
        when(operatingBriefApplicationService.briefPromptText(snapshotRef, 1800)).thenReturn(briefPrompt(snapshot.getId()));
        ContentGenerationService service = articleService(
                operatingBriefApplicationService,
                workspaceApplicationService
        );
        Class<?> payloadType = contentPayloadType();

        ObjectNode payload = contentPayloadObject();
        payload.put("custom_title", "AI 增长复盘");
        payload.put("word_count_range", "1200-1600");
        ObjectNode attachedPayload = invoke(
                service,
                "attachOperatingBrief",
                new Class<?>[]{UserRefDTO.class, PlatformAccountShellDTO.class, payloadType, String.class},
                userRef,
                account,
                payload,
                "article.generate:500"
        );
        ObjectNode plan = invoke(
                service,
                "fallbackContentPlan",
                new Class<?>[]{PlatformAccountShellDTO.class, String.class, payloadType},
                account,
                "custom",
                attachedPayload
        );
        String promptBlock = invoke(
                service,
                "operatingBriefPromptBlock",
                new Class<?>[]{payloadType, int.class},
                attachedPayload,
                1600
        );
        ObjectNode trace = invoke(
                service,
                "promptPackTrace",
                new Class<?>[]{String.class, String.class, payloadType, String.class, String.class, String.class, String.class},
                "html",
                "custom",
                attachedPayload,
                "system",
                "user",
                "source",
                "draft"
        );

        assertThat(attachedPayload.get("operatingBriefSnapshotId").asLong()).isEqualTo(snapshot.getId());
        assertThat(attachedPayload.get("operating_brief_snapshot_id").asLong()).isEqualTo(snapshot.getId());
        assertThat(attachedPayload.get("operatingBrief").get("accountName").asText()).isEqualTo(account.getName());
        assertThat(plan.get("operatingBriefSnapshotId").asText()).isEqualTo(String.valueOf(snapshot.getId()));
        assertThat(promptBlock).contains("OperatingBriefSnapshotId：301");
        assertThat(trace.get("operatingBriefSnapshotId").asText()).isEqualTo(String.valueOf(snapshot.getId()));
        assertThat(trace.get("operatingBriefAccountName").asText()).isEqualTo(account.getName());
        assertThat(trace.get("operatingBriefSource").asText()).isEqualTo(OperatingBriefService.SOURCE_TYPE_PLATFORM_ACCOUNT);
    }

    @Test
    void stickerPlanPayloadFeedsBriefIntoAccountPrompt() throws Exception {
        TbUser user = user();
        PlatformAccountShellDTO account = platformAccount();
        TbOperatingBriefSnapshot snapshot = snapshot(302L);
        OperatingBriefSnapshotRefDTO snapshotRef = snapshotRef(snapshot);
        OperatingBriefService operatingBriefApplicationService = mock(OperatingBriefService.class);
        WorkspaceService workspaceApplicationService = mock(WorkspaceService.class);
        when(workspaceApplicationService.ensureDefaultWorkspaceId(user.getId(), user.getName())).thenReturn(100L);
        when(operatingBriefApplicationService.createSnapshotRefForContext(any(WorkspaceRequestContext.class), eq("sticker.plan"))).thenReturn(snapshotRef);
        when(operatingBriefApplicationService.briefPromptText(snapshotRef, 1600)).thenReturn(briefPrompt(snapshot.getId()));
        ContentStickerService service = stickerService(operatingBriefApplicationService, workspaceApplicationService);
        Class<?> payloadType = contentPayloadType();

        ObjectNode payload = contentPayloadObject();
        payload.put("source_type", "hotspot");
        ObjectNode attachedPayload = invoke(
                service,
                "attachOperatingBrief",
                new Class<?>[]{UserRefDTO.class, PlatformAccountShellDTO.class, payloadType, String.class},
                userRef(user),
                account,
                payload,
                "sticker.plan"
        );
        ObjectNode defaults = contentPayloadObject();
        defaults.put("ratio", "1280:1707");
        defaults.put("notes", "每张图只表达一个核心结论");
        ObjectNode accountPrompt = invoke(
                service,
                "accountPromptPayload",
                new Class<?>[]{PlatformAccountShellDTO.class, payloadType, payloadType},
                account,
                defaults,
                attachedPayload
        );

        assertThat(attachedPayload.get("operatingBriefSnapshotId").asLong()).isEqualTo(snapshot.getId());
        assertThat(attachedPayload.get("operating_brief_snapshot_id").asLong()).isEqualTo(snapshot.getId());
        assertThat(attachedPayload.get("operatingBrief").get("accountName").asText()).isEqualTo(account.getName());
        assertThat(accountPrompt.get("operatingBriefSnapshotId").asLong()).isEqualTo(snapshot.getId());
        assertThat(accountPrompt.get("OperatingBrief").asText()).contains("OperatingBriefSnapshotId：302");
    }

    private ContentGenerationService articleService(
            OperatingBriefService operatingBriefApplicationService,
            WorkspaceService workspaceApplicationService
    ) {
        return new ContentGenerationService(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new ArticleRewriteCasebookService(),
                null,
                null,
                null,
                null,
                null,
                null,
                operatingBriefApplicationService,
                null,
                workspaceApplicationService,
                null,
                null
        );
    }

    private OperatingBriefSnapshotRefDTO snapshotRef(TbOperatingBriefSnapshot snapshot) {
        return new OperatingBriefSnapshotRefDTO(
                snapshot.getId(),
                snapshot.getWorkspaceId(),
                snapshot.getPlatformAccountId(),
                snapshot.getSourceType(),
                snapshot.getSourceRefId(),
                snapshot.getAccountName(),
                snapshot.getBriefJson(),
                snapshot.getSourceHash(),
                snapshot.getSnapshotReason(),
                snapshot.getStatus(),
                snapshot.getTraceId(),
                snapshot.getCreateTime(),
                snapshot.getUpdateTime()
        );
    }

    private ContentStickerService stickerService(OperatingBriefService operatingBriefApplicationService, WorkspaceService workspaceApplicationService) {
        return new ContentStickerService(
                null,
                null,
                null,
                null,
                null,
                null,
                operatingBriefApplicationService,
                workspaceApplicationService,
                null,
                null,
                null,
                null
        );
    }

    @SuppressWarnings("unchecked")
    private <T> T invoke(Object target, String methodName, Class<?>[] parameterTypes, Object... args) throws Exception {
        Method method = target.getClass().getDeclaredMethod(methodName, parameterTypes);
        method.setAccessible(true);
        return (T) method.invoke(target, args);
    }

    private Class<?> contentPayloadType() throws Exception {
        return Class.forName("com.pip.studio.module.content.service.PayloadObject");
    }

    private ObjectNode contentPayloadObject() throws Exception {
        Constructor<?> constructor = contentPayloadType().getDeclaredConstructor();
        constructor.setAccessible(true);
        return (ObjectNode) constructor.newInstance();
    }

    private TbUser user() {
        TbUser user = new TbUser();
        user.setId(9L);
        user.setName("owner");
        return user;
    }

    private UserRefDTO userRef(TbUser user) {
        return new UserRefDTO(user.getId(), user.getName(), "user", true);
    }

    private PlatformAccountShellDTO platformAccount() {
        return PlatformAccountShellDTO.builder()
                .id(200L)
                .platformKey("wechat_mp")
                .platformLabel("微信公众号")
                .name("增长研究所")
                .topics(List.of("AI", "增长"))
                .audience("创业者和运营负责人")
                .writingPersona("冷静的增长顾问")
                .styleProfile("案例先行，结论明确")
                .tone("克制、直接")
                .active(true)
                .build();
    }

    private TbWorkspace workspace() {
        TbWorkspace workspace = new TbWorkspace();
        workspace.setId(100L);
        return workspace;
    }

    private WorkspaceShellDTO workspaceShell() {
        return new WorkspaceShellDTO(100L, "owner 的工作空间", "active", "Asia/Shanghai");
    }

    private TbOperatingBriefSnapshot snapshot(Long snapshotId) {
        TbOperatingBriefSnapshot snapshot = new TbOperatingBriefSnapshot();
        snapshot.setId(snapshotId);
        snapshot.setWorkspaceId(100L);
        snapshot.setPlatformAccountId(200L);
        snapshot.setBriefJson("""
                {"accountName":"增长研究所","source":"platformAccount","topics":["AI","增长"]}
                """);
        return snapshot;
    }

    private String briefPrompt(Long snapshotId) {
        return "OperatingBriefSnapshotId：" + snapshotId + "\n账号名：增长研究所\n主题方向：[\"AI\",\"增长\"]";
    }
}
