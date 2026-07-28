package com.pip.studio.module.audit.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.module.audit.entity.TbAuditLog;
import com.pip.studio.module.audit.mapper.TbAuditLogMapper;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 操作审计日志用例服务。
 */
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final TbAuditLogMapper auditLogMapper;

    /**
     * 记录工作空间内业务动作。
     *
     * @param context      工作空间上下文
     * @param resourceType 资源类型
     * @param resourceId   资源 ID
     * @param action       操作动作
     * @param beforeStatus 操作前状态
     * @param afterStatus  操作后状态
     * @param summary      审计摘要
     */
    public void recordWorkspaceAction(
            WorkspaceRequestContext context,
            String resourceType,
            Long resourceId,
            String action,
            String beforeStatus,
            String afterStatus,
            JsonNode summary
    ) {
        recordWorkspaceExecutionAction(context, resourceType, resourceId, action, beforeStatus, afterStatus, summary, 0L, 0L);
    }

    /**
     * 记录带 Command / Job 维度的工作空间业务动作。
     *
     * @param context      工作空间上下文
     * @param resourceType 资源类型
     * @param resourceId   资源 ID
     * @param action       操作动作
     * @param beforeStatus 操作前状态
     * @param afterStatus  操作后状态
     * @param summary      审计摘要
     * @param commandId    Command ID
     * @param jobId        Job ID
     */
    public void recordWorkspaceExecutionAction(
            WorkspaceRequestContext context,
            String resourceType,
            Long resourceId,
            String action,
            String beforeStatus,
            String afterStatus,
            JsonNode summary,
            Long commandId,
            Long jobId
    ) {
        if (context == null || context.getWorkspaceId() == null || action == null || action.isBlank()) {
            return;
        }
        TbAuditLog auditLog = new TbAuditLog();
        auditLog.setWorkspaceId(context.getWorkspaceId());
        auditLog.setOperatorUserId(context.getOperatorUserId() == null ? 0L : context.getOperatorUserId());
        auditLog.setRequestSource(blankDefault(context.getRequestSource(), "web"));
        auditLog.setResourceType(blankDefault(resourceType, "workspace"));
        auditLog.setResourceId(resourceId == null ? 0L : resourceId);
        auditLog.setAction(action);
        auditLog.setBeforeStatus(beforeStatus);
        auditLog.setAfterStatus(afterStatus);
        auditLog.setResult("succeeded");
        auditLog.setCode("200");
        auditLog.setTraceId(blankDefault(context.getTraceId(), ""));
        auditLog.setCommandId(commandId == null ? 0L : commandId);
        auditLog.setJobId(jobId == null ? 0L : jobId);
        auditLog.setSummaryJson(summary == null ? "{}" : summary.toString());
        auditLog.setStatus("recorded");
        auditLog.setMetaJson("{}");
        auditLog.setCreateUserId(auditLog.getOperatorUserId());
        auditLog.setUpdateUserId(auditLog.getOperatorUserId());
        auditLogMapper.insert(auditLog);
    }

    private String blankDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
