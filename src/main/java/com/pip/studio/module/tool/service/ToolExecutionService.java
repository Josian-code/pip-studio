package com.pip.studio.module.tool.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.tool.entity.TbToolExecution;
import com.pip.studio.module.tool.mapper.TbToolExecutionMapper;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 工具执行事实记录服务。
 */
@Service
@RequiredArgsConstructor
public class ToolExecutionService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final JsonNodeFactory JSON_NODE_FACTORY = JsonNodeFactory.instance;

    private final TbToolExecutionMapper toolExecutionMapper;
    private final AuditLogService auditLogService;

    /**
     * 记录工具执行开始。
     *
     * @param record 工具执行开始记录
     * @return 工具执行 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public Long startExecution(ToolExecutionStartRecord record) {
        if (record == null || record.workspaceId() == null || blank(record.toolKey()).isBlank()) {
            return null;
        }
        TbToolExecution execution = new TbToolExecution();
        execution.setWorkspaceId(record.workspaceId());
        execution.setAgentSessionId(record.agentSessionId());
        execution.setAgentTurnId(record.agentTurnId());
        execution.setCommandId(record.commandId());
        execution.setJobId(record.jobId());
        execution.setToolKey(blank(record.toolKey()));
        execution.setToolDefinitionKey(blankDefault(record.toolDefinitionKey(), record.toolKey()));
        execution.setInputJson(toObjectJson(record.input()));
        execution.setOutputJson("{}");
        execution.setObservationJson("{}");
        execution.setStatus("running");
        execution.setErrorMessage("");
        execution.setTraceId(blankDefault(record.traceId(), ""));
        execution.setMetaJson("{}");
        execution.setCreateUserId(operatorUserId(record));
        execution.setUpdateUserId(operatorUserId(record));
        toolExecutionMapper.insert(execution);
        recordToolAudit(auditContext(record), execution, "", "running", "tool.execution.start");
        return execution.getId();
    }

    /**
     * 完成工具执行事实。
     *
     * @param toolExecutionId 工具执行 ID
     * @param output          工具输出
     * @param observation     工具观察
     * @param status          执行状态
     * @param errorMessage    错误信息
     */
    @Transactional(rollbackFor = Exception.class)
    public void completeExecution(Long toolExecutionId, JsonNode output, JsonNode observation, String status, String errorMessage) {
        if (toolExecutionId == null) {
            return;
        }
        TbToolExecution execution = toolExecutionMapper.selectById(toolExecutionId);
        if (execution == null) {
            return;
        }
        String beforeStatus = blankDefault(execution.getStatus(), "");
        execution.setOutputJson(toObjectJson(output));
        execution.setObservationJson(toObjectJson(observation));
        execution.setStatus(blankDefault(status, "completed"));
        execution.setErrorMessage(blankDefault(errorMessage, ""));
        execution.setUpdateUserId(execution.getCreateUserId());
        execution.setUpdateTime(LocalDateTime.now());
        toolExecutionMapper.updateById(execution);
        recordToolAudit(
                auditContext(execution),
                execution,
                beforeStatus,
                execution.getStatus(),
                "tool.execution.complete"
        );
    }

    private WorkspaceRequestContext auditContext(ToolExecutionStartRecord record) {
        return WorkspaceRequestContext.builder()
                .workspaceId(record.workspaceId())
                .operatorUserId(operatorUserId(record))
                .requestSource(record.agentSessionId() == null ? "system" : "agent")
                .traceId(blankDefault(record.traceId(), ""))
                .build();
    }

    private WorkspaceRequestContext auditContext(TbToolExecution execution) {
        return WorkspaceRequestContext.builder()
                .workspaceId(execution.getWorkspaceId())
                .operatorUserId(execution.getUpdateUserId() == null ? execution.getCreateUserId() : execution.getUpdateUserId())
                .requestSource(execution.getAgentSessionId() == null ? "system" : "agent")
                .traceId(blankDefault(execution.getTraceId(), ""))
                .build();
    }

    private void recordToolAudit(WorkspaceRequestContext context, TbToolExecution execution, String beforeStatus, String afterStatus, String action) {
        if (execution == null || execution.getWorkspaceId() == null) {
            return;
        }
        ObjectNode summary = JSON_NODE_FACTORY.objectNode();
        summary.put("toolExecutionId", execution.getId());
        summary.put("toolKey", blankDefault(execution.getToolKey(), ""));
        summary.put("toolDefinitionKey", blankDefault(execution.getToolDefinitionKey(), ""));
        putIfPresent(summary, "agentSessionId", execution.getAgentSessionId());
        putIfPresent(summary, "agentTurnId", execution.getAgentTurnId());
        putIfPresent(summary, "commandId", execution.getCommandId());
        putIfPresent(summary, "jobId", execution.getJobId());
        summary.put("status", blankDefault(afterStatus, ""));
        summary.put("hasError", !blankDefault(execution.getErrorMessage(), "").isBlank());
        auditLogService.recordWorkspaceExecutionAction(
                context,
                "toolExecution",
                execution.getId(),
                action,
                beforeStatus,
                afterStatus,
                summary,
                execution.getCommandId(),
                execution.getJobId()
        );
    }

    private void putIfPresent(ObjectNode summary, String key, Long value) {
        if (summary != null && key != null && value != null) {
            summary.put(key, value);
        }
    }

    private Long operatorUserId(ToolExecutionStartRecord record) {
        return record.operatorUserId() == null ? 0L : record.operatorUserId();
    }

    private String toObjectJson(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode() || !value.isObject()) {
            return "{}";
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(value);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private String blankDefault(String value, String defaultValue) {
        String text = blank(value);
        return text.isBlank() ? blank(defaultValue) : text;
    }

    private String blank(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * 工具执行开始记录。
     */
    public record ToolExecutionStartRecord(
            Long workspaceId,
            Long agentSessionId,
            Long agentTurnId,
            Long operatorUserId,
            Long commandId,
            Long jobId,
            String toolKey,
            String toolDefinitionKey,
            JsonNode input,
            String traceId
    ) {
    }
}
