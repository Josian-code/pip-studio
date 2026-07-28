package com.pip.studio.module.tool.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.tool.entity.TbToolExecution;
import com.pip.studio.module.tool.mapper.TbToolExecutionMapper;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ToolExecutionServiceTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Mock
    private TbToolExecutionMapper toolExecutionMapper;

    @Mock
    private AuditLogService auditLogService;

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        if (TableInfoHelper.getTableInfo(TbToolExecution.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbToolExecution.class);
        }
    }

    @Test
    void startExecutionPersistsWorkspaceScopedToolExecutionFact() {
        ObjectNode input = OBJECT_MAPPER.createObjectNode();
        input.put("commandType", "content.generate_sticker_post");
        when(toolExecutionMapper.insert(any(TbToolExecution.class))).thenAnswer(invocation -> {
            TbToolExecution execution = invocation.getArgument(0);
            execution.setId(701L);
            return 1;
        });

        Long executionId = service().startExecution(new ToolExecutionService.ToolExecutionStartRecord(
                100L,
                601L,
                602L,
                9L,
                800L,
                null,
                "creation",
                "content.generate_sticker_post",
                input,
                "trace-command"
        ));

        ArgumentCaptor<TbToolExecution> insertCaptor = ArgumentCaptor.forClass(TbToolExecution.class);
        verify(toolExecutionMapper).insert(insertCaptor.capture());
        TbToolExecution inserted = insertCaptor.getValue();
        assertThat(executionId).isEqualTo(701L);
        assertThat(inserted.getWorkspaceId()).isEqualTo(100L);
        assertThat(inserted.getAgentSessionId()).isEqualTo(601L);
        assertThat(inserted.getAgentTurnId()).isEqualTo(602L);
        assertThat(inserted.getCommandId()).isEqualTo(800L);
        assertThat(inserted.getJobId()).isNull();
        assertThat(inserted.getToolKey()).isEqualTo("creation");
        assertThat(inserted.getToolDefinitionKey()).isEqualTo("content.generate_sticker_post");
        assertThat(inserted.getInputJson()).isEqualTo("{\"commandType\":\"content.generate_sticker_post\"}");
        assertThat(inserted.getOutputJson()).isEqualTo("{}");
        assertThat(inserted.getObservationJson()).isEqualTo("{}");
        assertThat(inserted.getStatus()).isEqualTo("running");
        assertThat(inserted.getTraceId()).isEqualTo("trace-command");
        assertThat(inserted.getCreateUserId()).isEqualTo(9L);
        assertThat(inserted.getUpdateUserId()).isEqualTo(9L);

        ArgumentCaptor<WorkspaceRequestContext> contextCaptor = ArgumentCaptor.forClass(WorkspaceRequestContext.class);
        ArgumentCaptor<ObjectNode> auditSummaryCaptor = ArgumentCaptor.forClass(ObjectNode.class);
        verify(auditLogService).recordWorkspaceExecutionAction(
                contextCaptor.capture(),
                org.mockito.ArgumentMatchers.eq("toolExecution"),
                org.mockito.ArgumentMatchers.eq(701L),
                org.mockito.ArgumentMatchers.eq("tool.execution.start"),
                org.mockito.ArgumentMatchers.eq(""),
                org.mockito.ArgumentMatchers.eq("running"),
                auditSummaryCaptor.capture(),
                org.mockito.ArgumentMatchers.eq(800L),
                org.mockito.ArgumentMatchers.isNull()
        );
        assertThat(contextCaptor.getValue().getWorkspaceId()).isEqualTo(100L);
        assertThat(contextCaptor.getValue().getOperatorUserId()).isEqualTo(9L);
        assertThat(contextCaptor.getValue().getRequestSource()).isEqualTo("agent");
        assertThat(auditSummaryCaptor.getValue().path("toolKey").asText()).isEqualTo("creation");
        assertThat(auditSummaryCaptor.getValue().path("commandId").asLong()).isEqualTo(800L);
    }

    @Test
    void completeExecutionUpdatesOutputObservationAndStatus() {
        TbToolExecution stored = new TbToolExecution();
        stored.setId(701L);
        stored.setWorkspaceId(100L);
        stored.setCommandId(800L);
        stored.setJobId(900L);
        stored.setToolKey("creation");
        stored.setToolDefinitionKey("content.generate_sticker_post");
        stored.setStatus("running");
        stored.setTraceId("trace-command");
        stored.setCreateUserId(9L);
        when(toolExecutionMapper.selectById(701L)).thenReturn(stored);

        service().completeExecution(
                701L,
                OBJECT_MAPPER.createObjectNode().put("commandId", 800L),
                OBJECT_MAPPER.createObjectNode().put("status", "queued"),
                "completed",
                ""
        );

        ArgumentCaptor<TbToolExecution> updateCaptor = ArgumentCaptor.forClass(TbToolExecution.class);
        verify(toolExecutionMapper).updateById(updateCaptor.capture());
        TbToolExecution completed = updateCaptor.getValue();
        assertThat(completed.getOutputJson()).isEqualTo("{\"commandId\":800}");
        assertThat(completed.getObservationJson()).isEqualTo("{\"status\":\"queued\"}");
        assertThat(completed.getStatus()).isEqualTo("completed");
        assertThat(completed.getErrorMessage()).isEqualTo("");
        assertThat(completed.getUpdateUserId()).isEqualTo(9L);

        ArgumentCaptor<ObjectNode> auditSummaryCaptor = ArgumentCaptor.forClass(ObjectNode.class);
        verify(auditLogService).recordWorkspaceExecutionAction(
                any(WorkspaceRequestContext.class),
                org.mockito.ArgumentMatchers.eq("toolExecution"),
                org.mockito.ArgumentMatchers.eq(701L),
                org.mockito.ArgumentMatchers.eq("tool.execution.complete"),
                org.mockito.ArgumentMatchers.eq("running"),
                org.mockito.ArgumentMatchers.eq("completed"),
                auditSummaryCaptor.capture(),
                org.mockito.ArgumentMatchers.eq(800L),
                org.mockito.ArgumentMatchers.eq(900L)
        );
        assertThat(auditSummaryCaptor.getValue().path("status").asText()).isEqualTo("completed");
        assertThat(auditSummaryCaptor.getValue().path("hasError").asBoolean()).isFalse();
    }

    private ToolExecutionService service() {
        return new ToolExecutionService(toolExecutionMapper, auditLogService);
    }
}
