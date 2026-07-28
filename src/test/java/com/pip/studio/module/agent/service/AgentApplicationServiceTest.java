package com.pip.studio.module.agent.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.agent.entity.TbAgentSession;
import com.pip.studio.module.agent.mapper.TbAgentSessionMapper;
import com.pip.studio.module.agent.entity.TbAgentTurn;
import com.pip.studio.module.agent.mapper.TbAgentTurnMapper;
import com.pip.studio.module.tool.service.ToolExecutionService;
import com.pip.studio.module.tool.service.ToolExecutionService.ToolExecutionStartRecord;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentApplicationServiceTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Mock
    private TbAgentSessionMapper agentSessionMapper;

    @Mock
    private TbAgentTurnMapper agentTurnMapper;

    @Mock
    private ToolExecutionService toolExecutionService;

    @Mock
    private WorkspaceService workspaceApplicationService;

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        initTableInfo(TbAgentSession.class);
        initTableInfo(TbAgentTurn.class);
    }

    @Test
    void startAssistantTurnCreatesDatabaseSessionAndTurnFacts() {
        Long workspaceId = 100L;
        when(workspaceApplicationService.ensureDefaultWorkspaceId(9L, "owner")).thenReturn(workspaceId);
        when(agentSessionMapper.selectOne(any())).thenReturn(null);
        when(agentSessionMapper.insert(any(TbAgentSession.class))).thenAnswer(invocation -> {
            TbAgentSession session = invocation.getArgument(0);
            session.setId(601L);
            return 1;
        });
        when(agentTurnMapper.selectCount(any())).thenReturn(0L);
        when(agentTurnMapper.insert(any(TbAgentTurn.class))).thenAnswer(invocation -> {
            TbAgentTurn turn = invocation.getArgument(0);
            turn.setId(602L);
            return 1;
        });

        AgentService.AgentTurnRecord record = service().startAssistantTurn(9L, "owner", 501L, "帮我生成一组贴图");

        ArgumentCaptor<TbAgentSession> sessionCaptor = ArgumentCaptor.forClass(TbAgentSession.class);
        ArgumentCaptor<TbAgentTurn> turnCaptor = ArgumentCaptor.forClass(TbAgentTurn.class);
        verify(agentSessionMapper).insert(sessionCaptor.capture());
        verify(agentTurnMapper).insert(turnCaptor.capture());
        TbAgentSession session = sessionCaptor.getValue();
        TbAgentTurn turn = turnCaptor.getValue();

        assertThat(record.workspaceId()).isEqualTo(workspaceId);
        assertThat(record.agentSessionId()).isEqualTo(601L);
        assertThat(record.agentTurnId()).isEqualTo(602L);
        assertThat(record.userId()).isEqualTo(9L);
        assertThat(record.traceId()).isNotBlank();
        assertThat(session.getWorkspaceId()).isEqualTo(workspaceId);
        assertThat(session.getUserId()).isEqualTo(9L);
        assertThat(session.getAgentKey()).isEqualTo("homeAssistant");
        assertThat(session.getSessionKey()).isEqualTo("workspace:100:user:9:agent:homeAssistant");
        assertThat(session.getSummaryJson()).isEqualTo("{}");
        assertThat(session.getStateJson()).isEqualTo("{}");
        assertThat(session.getStatus()).isEqualTo("active");
        assertThat(turn.getWorkspaceId()).isEqualTo(workspaceId);
        assertThat(turn.getAgentSessionId()).isEqualTo(601L);
        assertThat(turn.getSourceTurnId()).isEqualTo(501L);
        assertThat(turn.getTurnSeq()).isEqualTo(1L);
        assertThat(turn.getUserMessage()).isEqualTo("帮我生成一组贴图");
        assertThat(turn.getPlanJson()).isEqualTo("{}");
        assertThat(turn.getCardsJson()).isEqualTo("[]");
        assertThat(turn.getStatus()).isEqualTo("running");
        assertThat(turn.getTraceId()).isEqualTo(record.traceId());
    }

    @Test
    void startAssistantTurnReusesExistingSessionAndAdvancesTurnSequence() {
        Long workspaceId = 100L;
        TbAgentSession existingSession = session(workspaceId, 601L);
        when(workspaceApplicationService.ensureDefaultWorkspaceId(9L, "owner")).thenReturn(workspaceId);
        when(agentSessionMapper.selectOne(any())).thenReturn(existingSession);
        when(agentTurnMapper.selectCount(any())).thenReturn(2L);
        when(agentTurnMapper.insert(any(TbAgentTurn.class))).thenAnswer(invocation -> {
            TbAgentTurn turn = invocation.getArgument(0);
            turn.setId(603L);
            return 1;
        });

        AgentService.AgentTurnRecord record = service().startAssistantTurn(9L, "owner", null, "查一下任务状态");

        ArgumentCaptor<TbAgentTurn> turnCaptor = ArgumentCaptor.forClass(TbAgentTurn.class);
        verify(agentSessionMapper, never()).insert(any(TbAgentSession.class));
        verify(agentTurnMapper).insert(turnCaptor.capture());
        assertThat(record.agentSessionId()).isEqualTo(existingSession.getId());
        assertThat(record.agentTurnId()).isEqualTo(603L);
        assertThat(turnCaptor.getValue().getSourceTurnId()).isEqualTo(0L);
        assertThat(turnCaptor.getValue().getTurnSeq()).isEqualTo(3L);
    }

    @Test
    void recordsPlanAndCompletesAssistantTurnAsDatabaseUpdates() {
        AgentService.AgentTurnRecord record = new AgentService.AgentTurnRecord(100L, 601L, 602L, 9L, "trace-1");
        TbAgentTurn turn = new TbAgentTurn();
        turn.setId(record.agentTurnId());
        turn.setWorkspaceId(record.workspaceId());
        turn.setCreateUserId(record.userId());
        ObjectNode plan = OBJECT_MAPPER.createObjectNode();
        plan.put("intent", "creation");
        ArrayNode cards = OBJECT_MAPPER.createArrayNode();
        cards.add(OBJECT_MAPPER.createObjectNode()
                .put("type", "command")
                .put("commandId", 800L));

        when(agentTurnMapper.selectById(record.agentTurnId())).thenReturn(turn);

        service().recordAssistantPlan(record, plan);
        service().completeAssistantTurn(record, "已创建生成命令", cards, "completed");

        ArgumentCaptor<TbAgentTurn> updateCaptor = ArgumentCaptor.forClass(TbAgentTurn.class);
        verify(agentTurnMapper, org.mockito.Mockito.times(2)).updateById(updateCaptor.capture());
        TbAgentTurn afterPlan = updateCaptor.getAllValues().get(0);
        TbAgentTurn afterComplete = updateCaptor.getAllValues().get(1);
        assertThat(afterPlan.getPlanJson()).isEqualTo("{\"intent\":\"creation\"}");
        assertThat(afterPlan.getUpdateUserId()).isEqualTo(record.userId());
        assertThat(afterComplete.getAssistantText()).isEqualTo("已创建生成命令");
        assertThat(afterComplete.getCardsJson()).contains("\"commandId\":800");
        assertThat(afterComplete.getStatus()).isEqualTo("completed");
    }

    @Test
    void startAndCompleteToolCallDelegatesToToolExecutionService() {
        AgentService.AgentTurnRecord record = new AgentService.AgentTurnRecord(100L, 601L, 602L, 9L, "trace-turn");
        ObjectNode input = OBJECT_MAPPER.createObjectNode();
        input.put("commandType", "content.generate_sticker_post");
        when(toolExecutionService.startExecution(any())).thenReturn(701L);

        Long toolCallId = service().startToolCall(record, "creation", "content.generate_sticker_post", input, 800L, "trace-command");

        ArgumentCaptor<ToolExecutionStartRecord> startCaptor = ArgumentCaptor.forClass(ToolExecutionStartRecord.class);
        verify(toolExecutionService).startExecution(startCaptor.capture());
        ToolExecutionStartRecord inserted = startCaptor.getValue();
        assertThat(toolCallId).isEqualTo(701L);
        assertThat(inserted.workspaceId()).isEqualTo(record.workspaceId());
        assertThat(inserted.agentSessionId()).isEqualTo(record.agentSessionId());
        assertThat(inserted.agentTurnId()).isEqualTo(record.agentTurnId());
        assertThat(inserted.operatorUserId()).isEqualTo(record.userId());
        assertThat(inserted.commandId()).isEqualTo(800L);
        assertThat(inserted.jobId()).isNull();
        assertThat(inserted.toolKey()).isEqualTo("creation");
        assertThat(inserted.toolDefinitionKey()).isEqualTo("content.generate_sticker_post");
        assertThat(inserted.input()).isSameAs(input);
        assertThat(inserted.traceId()).isEqualTo("trace-command");

        service().completeToolCall(
                toolCallId,
                OBJECT_MAPPER.createObjectNode().put("commandId", 800L),
                OBJECT_MAPPER.createObjectNode().put("status", "queued"),
                "completed",
                ""
        );

        verify(toolExecutionService).completeExecution(
                org.mockito.Mockito.eq(toolCallId),
                any(),
                any(),
                org.mockito.Mockito.eq("completed"),
                org.mockito.Mockito.eq("")
        );
    }

    private AgentService service() {
        return new AgentService(
                agentSessionMapper,
                agentTurnMapper,
                toolExecutionService,
                workspaceApplicationService
        );
    }

    private static void initTableInfo(Class<?> entityType) {
        if (TableInfoHelper.getTableInfo(entityType) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), entityType);
        }
    }

    private TbAgentSession session(Long workspaceId, Long sessionId) {
        TbAgentSession session = new TbAgentSession();
        session.setId(sessionId);
        session.setWorkspaceId(workspaceId);
        session.setUserId(9L);
        session.setAgentKey("homeAssistant");
        session.setSessionKey("workspace:" + workspaceId + ":user:9:agent:homeAssistant");
        session.setStatus("active");
        return session;
    }
}
