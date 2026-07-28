package com.pip.studio.module.agent.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.account.model.dto.PlatformAccountPublishCredentialDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.agent.entity.TbAssistantTurn;
import com.pip.studio.module.agent.mapper.TbAssistantTurnMapper;
import com.pip.studio.module.agent.model.dto.AssistantExecutionPayload;
import com.pip.studio.module.agent.model.vo.AssistantClearVO;
import com.pip.studio.module.ai.service.TextModelRuntimeService;
import com.pip.studio.module.content.model.dto.ArticleWorkspaceRowDTO;
import com.pip.studio.module.content.model.vo.ArticleDraftQuotaVO;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.operation.service.ArticleWorkspaceService;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserReferenceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.model.dto.WorkspaceShellDTO;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AssistantServiceTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Mock
    private TbAssistantTurnMapper assistantTurnMapper;

    @Mock
    private UserReferenceService userReferenceService;

    @Mock
    private PlatformAccountService platformAccountService;

    @Mock
    private ContentService contentApplicationService;

    @Mock
    private ArticleWorkspaceService articleWorkspaceService;

    @Mock
    private JobService jobApplicationService;

    @Mock
    private TextModelRuntimeService textModelRuntimeService;

    @Mock
    private WorkspaceService workspaceApplicationService;

    @Mock
    private CommandService commandApplicationService;

    @Mock
    private AgentService agentApplicationService;

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        if (TableInfoHelper.getTableInfo(TbAssistantTurn.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbAssistantTurn.class);
        }
    }

    @Test
    void creationStickerToolCreatesCommandAndBindsAgentToolCall() {
        UserRefDTO user = user();
        PlatformAccountShellDTO account = accountShell();
        WorkspaceShellDTO workspace = workspace();
        CommandRefDTO command = command();

        stubAssistantRun(user, workspace, account, "帮我做一张增长飞轮贴图", """
                {"function":"creation","arguments":{"query":"做一张增长飞轮贴图"},"reason":"用户要生成贴图","confidence":0.98}
                """, command, true);

        List<ObjectNode> events = service().runAssistantEvents(user, payload("帮我做一张增长飞轮贴图"));

        ArgumentCaptor<CommandCreateForm> commandCaptor = ArgumentCaptor.forClass(CommandCreateForm.class);
        verify(commandApplicationService).createCommandRef(any(), commandCaptor.capture());
        CommandCreateForm request = commandCaptor.getValue();
        assertThat(request.getCommandType()).isEqualTo("content.generate_sticker_post");
        assertThat(request.getCommandSource()).isEqualTo("assistant");
        assertThat(readObject(request.getRequestJson()).path("assistantIntent").asText()).isEqualTo("creation");
        assertThat(readObject(request.getMetaJson()).path("agentToolDefinition").asText()).isEqualTo("content.generate_sticker_post");

        verify(agentApplicationService).startToolCall(
                any(),
                eq("creation"),
                eq("content.generate_sticker_post"),
                any(JsonNode.class),
                eq(command.commandId()),
                eq(command.traceId())
        );
        verify(agentApplicationService).completeToolCall(eq(603L), any(JsonNode.class), any(JsonNode.class), eq("completed"), eq(""));

        ObjectNode card = firstCard(events);
        assertThat(card.path("commandId").asLong()).isEqualTo(command.commandId());
        assertThat(card.path("commandType").asText()).isEqualTo("content.generate_sticker_post");
        assertThat(card.path("commandStatus").asText()).isEqualTo("approved");
        assertThat(card.path("items").toString()).contains("\"commandId\":" + command.commandId());
    }

    @Test
    void pendingPublishToolCreatesPublishPrepareCommandAndBindsAgentToolCall() {
        CommandRefDTO command = command("publish.prepare_package");

        List<ObjectNode> events = runAssistantToolScenario(
                "帮我看一下待发布内容",
                """
                        {"function":"pending_publish","arguments":{"limit":1},"reason":"用户要看待发布内容","confidence":0.92}
                        """,
                command
        );

        ArgumentCaptor<CommandCreateForm> commandCaptor = ArgumentCaptor.forClass(CommandCreateForm.class);
        verify(commandApplicationService).createCommandRef(any(), commandCaptor.capture());
        CommandCreateForm request = commandCaptor.getValue();
        ObjectNode requestJson = readObject(request.getRequestJson());
        ObjectNode metaJson = readObject(request.getMetaJson());
        assertThat(request.getCommandType()).isEqualTo("publish.prepare_package");
        assertThat(request.getCommandSource()).isEqualTo("assistant");
        assertThat(requestJson.path("assistantIntent").asText()).isEqualTo("pending_publish");
        assertThat(metaJson.path("agentToolDefinition").asText()).isEqualTo("publish.prepare_package");

        verify(agentApplicationService).startToolCall(
                any(),
                eq("pending_publish"),
                eq("publish.prepare_package"),
                any(JsonNode.class),
                eq(command.commandId()),
                eq(command.traceId())
        );
        ObjectNode card = firstCard(events);
        assertThat(card.path("commandId").asLong()).isEqualTo(command.commandId());
        assertThat(card.path("commandType").asText()).isEqualTo("publish.prepare_package");
    }

    @Test
    void accountStatusToolCreatesTaskStatusCommandAndBindsAgentToolCall() {
        CommandRefDTO command = command("task.get_status");

        List<ObjectNode> events = runAssistantToolScenario(
                "检查一下账号和任务状态",
                """
                        {"function":"account_status","arguments":{"query":"账号和任务状态"},"reason":"用户要检查账号状态","confidence":0.95}
                        """,
                command
        );

        ArgumentCaptor<CommandCreateForm> commandCaptor = ArgumentCaptor.forClass(CommandCreateForm.class);
        verify(commandApplicationService).createCommandRef(any(), commandCaptor.capture());
        CommandCreateForm request = commandCaptor.getValue();
        ObjectNode requestJson = readObject(request.getRequestJson());
        ObjectNode metaJson = readObject(request.getMetaJson());
        assertThat(request.getCommandType()).isEqualTo("task.get_status");
        assertThat(request.getCommandSource()).isEqualTo("assistant");
        assertThat(requestJson.path("assistantIntent").asText()).isEqualTo("account_status");
        assertThat(metaJson.path("agentToolDefinition").asText()).isEqualTo("task.get_status");

        verify(agentApplicationService).startToolCall(
                any(),
                eq("account_status"),
                eq("task.get_status"),
                any(JsonNode.class),
                eq(command.commandId()),
                eq(command.traceId())
        );
        ObjectNode card = firstCard(events);
        assertThat(card.path("commandId").asLong()).isEqualTo(command.commandId());
        assertThat(card.path("commandType").asText()).isEqualTo("task.get_status");
    }

    @Test
    void clearHistoryCreatesAgentCommandBeforeDeletingTurns() {
        UserRefDTO user = user();
        PlatformAccountShellDTO account = accountShell();
        WorkspaceShellDTO workspace = workspace();
        CommandRefDTO command = command("agent.clear_history");

        when(platformAccountService.activeShell(user.userId())).thenReturn(account);
        when(workspaceApplicationService.ensureDefaultWorkspaceShell(user.userId(), user.name())).thenReturn(workspace);
        when(workspaceApplicationService.activeMemberRole(workspace.id(), user.userId(), "")).thenReturn("owner");
        when(commandApplicationService.createCommandRef(any(), any(CommandCreateForm.class))).thenReturn(command);
        when(assistantTurnMapper.delete(any())).thenReturn(3);

        AssistantClearVO result = service().clearPayload(user);

        ArgumentCaptor<WorkspaceRequestContext> contextCaptor = ArgumentCaptor.forClass(WorkspaceRequestContext.class);
        ArgumentCaptor<CommandCreateForm> commandCaptor = ArgumentCaptor.forClass(CommandCreateForm.class);
        verify(commandApplicationService).createCommandRef(contextCaptor.capture(), commandCaptor.capture());
        verify(assistantTurnMapper).delete(any());

        WorkspaceRequestContext context = contextCaptor.getValue();
        CommandCreateForm request = commandCaptor.getValue();
        ObjectNode requestJson = readObject(request.getRequestJson());
        ObjectNode metaJson = readObject(request.getMetaJson());
        assertThat(context.getWorkspaceId()).isEqualTo(workspace.id());
        assertThat(context.getOperatorUserId()).isEqualTo(user.userId());
        assertThat(context.getRequestSource()).isEqualTo("web");
        assertThat(request.getCommandType()).isEqualTo("agent.clear_history");
        assertThat(request.getCommandSource()).isEqualTo("web");
        assertThat(request.getRiskLevel()).isEqualTo("normal");
        assertThat(request.getRequiresConfirmation()).isFalse();
        assertThat(requestJson.path("action").asText()).isEqualTo("clearHistory");
        assertThat(requestJson.path("target").asText()).isEqualTo("assistantHistory");
        assertThat(metaJson.path("commandEntry").asText()).isEqualTo("/agent/assistant/clear");
        assertThat(result.getDeleted()).isEqualTo(3);
        assertThat(result.getCommandId()).isEqualTo(command.commandId());
        assertThat(result.getCommandStatus()).isEqualTo("approved");
    }

    @Test
    void chatIntentCreatesAgentChatCommandWithoutChangingStreamOutput() {
        UserRefDTO user = user();
        PlatformAccountShellDTO account = accountShell();
        WorkspaceShellDTO workspace = workspace();
        CommandRefDTO command = command("agent.chat");

        stubAssistantRun(user, workspace, account, "解释一下内容运营", """
                {"function":"chat","arguments":{"query":"解释一下内容运营"},"reason":"普通咨询","confidence":0.86}
                """, command, false);
        org.mockito.Mockito.doAnswer(invocation -> {
            Consumer<String> consumer = invocation.getArgument(7);
            consumer.accept("内容运营是持续理解用户并交付内容价值。");
            return null;
        }).when(textModelRuntimeService).streamText(
                eq(user),
                anyString(),
                anyString(),
                anyString(),
                anyDouble(),
                anyInt(),
                anyInt(),
                any()
        );

        List<ObjectNode> events = service().runAssistantEvents(user, payload("解释一下内容运营"));

        ArgumentCaptor<CommandCreateForm> commandCaptor = ArgumentCaptor.forClass(CommandCreateForm.class);
        verify(commandApplicationService).createCommandRef(any(), commandCaptor.capture());
        verify(agentApplicationService, never()).startToolCall(any(), anyString(), anyString(), any(JsonNode.class), any(), any());
        assertThat(commandCaptor.getValue().getCommandType()).isEqualTo("agent.chat");
        assertThat(commandCaptor.getValue().getCommandSource()).isEqualTo("assistant");
        assertThat(readObject(commandCaptor.getValue().getRequestJson()).path("assistantIntent").asText()).isEqualTo("chat");
        String streamedText = String.join("", events.stream()
                .filter(event -> "delta".equals(event.path("type").asText()))
                .map(event -> event.path("text").asText())
                .toList());
        assertThat(streamedText).isEqualTo("内容运营是持续理解用户并交付内容价值。");
    }

    private List<ObjectNode> runAssistantToolScenario(String message, String plannerJson, CommandRefDTO command) {
        UserRefDTO user = user();
        PlatformAccountShellDTO account = accountShell();
        WorkspaceShellDTO workspace = workspace();

        stubAssistantRun(user, workspace, account, message, plannerJson, command, true);

        return service().runAssistantEvents(user, payload(message));
    }

    private void stubAssistantRun(
            UserRefDTO user,
            WorkspaceShellDTO workspace,
            PlatformAccountShellDTO account,
            String message,
            String plannerJson,
            CommandRefDTO command,
            boolean toolCall
    ) {
        AtomicReference<TbAssistantTurn> savedTurn = new AtomicReference<>();
        when(assistantTurnMapper.insert(any(TbAssistantTurn.class))).thenAnswer(invocation -> {
            TbAssistantTurn turn = invocation.getArgument(0);
            turn.setId(501L);
            savedTurn.set(turn);
            return 1;
        });
        when(assistantTurnMapper.selectOne(any())).thenAnswer(invocation -> savedTurn.get());
        when(workspaceApplicationService.ensureDefaultWorkspaceShell(user.userId(), user.name())).thenReturn(workspace);
        when(platformAccountService.activeShell(user.userId())).thenReturn(account);
        when(platformAccountService.shellList(user.userId())).thenReturn(List.of(account));
        when(platformAccountService.wechatPublishCredential(user.userId(), account)).thenReturn(publishCredential(account));
        when(contentApplicationService.listWorkspaceResultRows(workspace.id(), null, 8, 0)).thenReturn(List.of());
        when(articleWorkspaceService.listDrafts(user.userId(), null, 6)).thenReturn(List.of());
        when(articleWorkspaceService.draftQuotaStatus(user.userId())).thenReturn(draftQuota());
        when(jobApplicationService.listWorkspaceTaskRows(workspace.id(), null, 8)).thenReturn(List.of());
        when(textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_STRATEGY)).thenReturn(true);
        when(textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_EXECUTOR)).thenReturn(true);
        when(textModelRuntimeService.invokeText(
                eq(user),
                eq(TextModelRuntimeService.ROLE_STRATEGY),
                anyString(),
                anyString(),
                anyDouble(),
                anyInt(),
                anyInt()
        )).thenReturn(plannerJson);
        when(workspaceApplicationService.activeMemberRole(workspace.id(), user.userId(), "")).thenReturn("owner");
        when(commandApplicationService.createCommandRef(any(), any(CommandCreateForm.class))).thenReturn(command);
        when(agentApplicationService.startAssistantTurn(user.userId(), user.name(), 501L, message))
                .thenReturn(new AgentService.AgentTurnRecord(workspace.id(), 601L, 602L, user.userId(), "agent-trace-1"));
        if (toolCall) {
            when(agentApplicationService.startToolCall(any(), anyString(), anyString(), any(JsonNode.class), eq(command.commandId()), eq(command.traceId())))
                    .thenReturn(603L);
        }
        lenient().when(contentApplicationService.listWorkspaceResultRows(workspace.id(), null, 20, 0))
                .thenReturn(List.of());
        lenient().when(contentApplicationService.listWorkspaceResultRows(workspace.id(), null, 1, 0))
                .thenReturn(List.of(articleRow()));
    }

    private AssistantExecutionPayload payload(String message) {
        return new AssistantExecutionPayload(message, List.of());
    }

    private AssistantService service() {
        return new AssistantService(
                assistantTurnMapper,
                userReferenceService,
                platformAccountService,
                contentApplicationService,
                articleWorkspaceService,
                jobApplicationService,
                textModelRuntimeService,
                workspaceApplicationService,
                commandApplicationService,
                agentApplicationService
        );
    }

    private ObjectNode firstCard(List<ObjectNode> events) {
        List<ObjectNode> cards = new ArrayList<>();
        for (ObjectNode event : events) {
            if ("card".equals(event.path("type").asText()) && event.path("card").isObject()) {
                cards.add((ObjectNode) event.path("card"));
            }
        }
        assertThat(cards).isNotEmpty();
        return cards.get(0);
    }

    private ObjectNode readObject(String raw) {
        try {
            JsonNode node = OBJECT_MAPPER.readTree(raw);
            return node != null && node.isObject() ? (ObjectNode) node : OBJECT_MAPPER.createObjectNode();
        } catch (Exception ex) {
            return OBJECT_MAPPER.createObjectNode();
        }
    }

    private UserRefDTO user() {
        return new UserRefDTO(9L, "owner", "owner", true);
    }

    private PlatformAccountShellDTO accountShell() {
        return PlatformAccountShellDTO.builder()
                .id(200L)
                .platformKey("wechat_mp")
                .name("公众号")
                .topics(List.of("增长"))
                .wechatAppId("wx-demo")
                .wechatSecret("***")
                .build();
    }

    private PlatformAccountPublishCredentialDTO publishCredential(PlatformAccountShellDTO account) {
        return PlatformAccountPublishCredentialDTO.builder()
                .platformAccountId(account.getId())
                .platformKey(account.getPlatformKey())
                .accountName(account.getName())
                .wechatAppId("wx-demo")
                .wechatSecret("secret-demo")
                .wechatAuthor("作者")
                .build();
    }

    private ArticleDraftQuotaVO draftQuota() {
        return ArticleDraftQuotaVO.builder()
                .unlimited(true)
                .openDrafts(0L)
                .pendingGenerations(0L)
                .used(0L)
                .build();
    }

    private ArticleWorkspaceRowDTO articleRow() {
        return ArticleWorkspaceRowDTO.builder()
                .id(301L)
                .accountId(200L)
                .title("增长飞轮")
                .status("ready")
                .statusLabel("可继续处理")
                .updatedAt("2026-06-16 10:00:00")
                .summary("摘要")
                .build();
    }

    private WorkspaceShellDTO workspace() {
        return new WorkspaceShellDTO(100L, "默认工作空间", "active", "Asia/Shanghai");
    }

    private CommandRefDTO command() {
        return command("content.generate_sticker_post");
    }

    private CommandRefDTO command(String commandType) {
        return new CommandRefDTO(
                701L,
                100L,
                9L,
                200L,
                commandType,
                "assistant",
                "assistant-test",
                "approved",
                false,
                "normal",
                null,
                "{}",
                null,
                "{}",
                null,
                "{}",
                "",
                "",
                "command-trace-1",
                null,
                null,
                "{}"
        );
    }
}
