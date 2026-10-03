package com.pip.studio.module.audit.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.entity.TbAuditLog;
import com.pip.studio.module.audit.mapper.TbAuditLogMapper;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 操作审计日志用例服务。
 */
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private static final String REDACTED = "[REDACTED]";
    private static final Set<String> SENSITIVE_FIELD_FRAGMENTS = Set.of(
            "authorization", "cookie", "token", "apikey", "secret", "signature",
            "session", "password", "passwd", "credential"
    );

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
        record(
                context.getWorkspaceId(),
                context.getOperatorUserId(),
                blankDefault(context.getRequestSource(), "web"),
                resourceType,
                resourceId,
                action,
                beforeStatus,
                afterStatus,
                "succeeded",
                "200",
                blankDefault(context.getTraceId(), ""),
                summary,
                commandId,
                jobId,
                "{}"
        );
    }

    /**
     * 记录明确执行结果的空间动作，避免把外部调用失败仅写入摘要却将审计结果标为成功。
     *
     * @param context 已核验的真实空间和操作者上下文
     * @param resourceType 资源类型
     * @param resourceId 资源 ID
     * @param action 审计动作
     * @param beforeStatus 执行前状态
     * @param afterStatus 执行后状态
     * @param result 实际执行结果
     * @param code 稳定结果码，不包含第三方原始错误
     * @param summary 白名单摘要，仍会执行凭据脱敏
     */
    public void recordWorkspaceActionResult(WorkspaceRequestContext context, String resourceType, Long resourceId,
                                           String action, String beforeStatus, String afterStatus,
                                           String result, String code, JsonNode summary) {
        recordWorkspaceExecutionResult(context, resourceType, resourceId, action, beforeStatus, afterStatus,
                result, code, summary, 0L, 0L);
    }

    /**
     * 记录带原 Command/Job 关联的明确空间执行结果，不把模型失败写成审计成功。
     *
     * @param context 实际空间和操作者
     * @param resourceType 业务资源类型
     * @param resourceId 业务资源 ID
     * @param action 固定审计动作
     * @param beforeStatus 原状态
     * @param afterStatus 新状态
     * @param result 真实执行结果
     * @param code 固定系统结果码
     * @param summary 无正文、无秘密的白名单摘要
     * @param commandId 原受控意图 ID
     * @param jobId 原执行任务 ID
     */
    public void recordWorkspaceExecutionResult(WorkspaceRequestContext context, String resourceType, Long resourceId,
            String action, String beforeStatus, String afterStatus, String result, String code, JsonNode summary,
            Long commandId, Long jobId) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null
                || action == null || action.isBlank()) {
            throw new IllegalArgumentException("空间结果审计必须有明确身份和动作");
        }
        record(context.getWorkspaceId(), context.getOperatorUserId(),
                blankDefault(context.getRequestSource(), "web"), resourceType, resourceId, action,
                beforeStatus, afterStatus, blankDefault(result, "failed"), blankDefault(code, "unknown"),
                blankDefault(context.getTraceId(), ""), summary, commandId, jobId, "{}");
    }

    /**
     * 记录系统后台管理动作，支持成功和失败结果。
     *
     * @param operatorUserId 管理员用户 ID
     * @param resourceType   资源类型
     * @param resourceId     资源 ID
     * @param action         操作动作
     * @param beforeStatus   操作前状态
     * @param afterStatus    操作后状态
     * @param result         操作结果
     * @param code           结果码
     * @param summary        脱敏前审计摘要
     */
    public void recordSystemAction(
            Long operatorUserId,
            String resourceType,
            Long resourceId,
            String action,
            String beforeStatus,
            String afterStatus,
            String result,
            String code,
            JsonNode summary
    ) {
        recordSystemExecutionAction(
                operatorUserId,
                resourceType,
                resourceId,
                action,
                beforeStatus,
                afterStatus,
                result,
                code,
                summary,
                0L,
                0L
        );
    }

    /**
     * 在独立事务中记录系统后台失败动作，避免主业务事务回滚时丢失版本冲突、状态拒绝或验证失败证据。
     *
     * @param operatorUserId 管理员用户 ID
     * @param resourceType   资源类型
     * @param resourceId     资源 ID
     * @param action         操作动作
     * @param beforeStatus   操作前状态
     * @param code           失败结果码
     * @param summary        脱敏前失败摘要
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordSystemFailureAction(
            Long operatorUserId,
            String resourceType,
            Long resourceId,
            String action,
            String beforeStatus,
            String code,
            JsonNode summary
    ) {
        recordSystemAction(
                operatorUserId,
                resourceType,
                resourceId,
                action,
                beforeStatus,
                beforeStatus,
                "failed",
                code,
                summary
        );
    }

    /**
     * 记录带 Command / Job 关联的系统后台管理动作。
     *
     * @param operatorUserId 管理员用户 ID
     * @param resourceType   资源类型
     * @param resourceId     资源 ID
     * @param action         操作动作
     * @param beforeStatus   操作前状态
     * @param afterStatus    操作后状态
     * @param result         操作结果
     * @param code           结果码
     * @param summary        脱敏前审计摘要
     * @param commandId      Command ID
     * @param jobId          Job ID
     */
    public void recordSystemExecutionAction(
            Long operatorUserId,
            String resourceType,
            Long resourceId,
            String action,
            String beforeStatus,
            String afterStatus,
            String result,
            String code,
            JsonNode summary,
            Long commandId,
            Long jobId
    ) {
        if (operatorUserId == null || operatorUserId <= 0L) {
            throw new IllegalArgumentException("系统后台审计必须记录真实管理员用户 ID");
        }
        if (action == null || action.isBlank()) {
            throw new IllegalArgumentException("系统后台审计动作不能为空");
        }
        record(
                BasicConstant.SYSTEM_WORKSPACE_ID,
                operatorUserId,
                "system_admin",
                resourceType,
                resourceId,
                action,
                beforeStatus,
                afterStatus,
                blankDefault(result, "failed"),
                blankDefault(code, "unknown"),
                "",
                summary,
                commandId,
                jobId,
                "{\"scope\":\"system_admin\"}"
        );
    }

    /**
     * 记录无人值守系统维护动作。调度任务没有管理员操作者，统一使用系统操作者 ID 0，
     * 并通过 requestSource=system_schedule 与后台人工操作分开。
     *
     * @param resourceType 维护资源类型
     * @param action       维护动作
     * @param result       执行结果
     * @param code         稳定结果码
     * @param summary      脱敏前执行摘要
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordSystemMaintenanceAction(
            String resourceType,
            String action,
            String result,
            String code,
            JsonNode summary
    ) {
        if (action == null || action.isBlank()) {
            throw new IllegalArgumentException("系统维护审计动作不能为空");
        }
        record(
                BasicConstant.SYSTEM_WORKSPACE_ID,
                0L,
                "system_schedule",
                resourceType,
                0L,
                action,
                "scheduled",
                blankDefault(result, "failed"),
                blankDefault(result, "failed"),
                blankDefault(code, "unknown"),
                "",
                summary,
                0L,
                0L,
                "{\"scope\":\"system_schedule\"}"
        );
    }

    private void record(
            Long workspaceId,
            Long operatorUserId,
            String requestSource,
            String resourceType,
            Long resourceId,
            String action,
            String beforeStatus,
            String afterStatus,
            String result,
            String code,
            String traceId,
            JsonNode summary,
            Long commandId,
            Long jobId,
            String metaJson
    ) {
        TbAuditLog auditLog = new TbAuditLog();
        auditLog.setWorkspaceId(workspaceId == null ? 0L : workspaceId);
        auditLog.setOperatorUserId(operatorUserId == null ? 0L : operatorUserId);
        auditLog.setRequestSource(blankDefault(requestSource, "web"));
        auditLog.setResourceType(blankDefault(resourceType, "workspace"));
        auditLog.setResourceId(resourceId == null ? 0L : resourceId);
        auditLog.setAction(action);
        auditLog.setBeforeStatus(beforeStatus);
        auditLog.setAfterStatus(afterStatus);
        auditLog.setResult(blankDefault(result, "failed"));
        auditLog.setCode(blankDefault(code, "unknown"));
        auditLog.setTraceId(blankDefault(traceId, ""));
        auditLog.setCommandId(commandId == null ? 0L : commandId);
        auditLog.setJobId(jobId == null ? 0L : jobId);
        auditLog.setSummaryJson(JsonPayloads.toJsonString(sanitizeSummary(summary)));
        auditLog.setStatus("recorded");
        auditLog.setMetaJson(blankDefault(metaJson, "{}"));
        auditLog.setCreateUserId(auditLog.getOperatorUserId());
        auditLog.setUpdateUserId(auditLog.getOperatorUserId());
        auditLogMapper.insert(auditLog);
    }

    private JsonNode sanitizeSummary(JsonNode summary) {
        JsonNode sanitized = summary == null ? JsonPayloads.objectNode() : summary.deepCopy();
        redact(sanitized);
        return sanitized;
    }

    private void redact(JsonNode node) {
        if (node instanceof ObjectNode objectNode) {
            Iterator<Map.Entry<String, JsonNode>> fields = objectNode.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                if (sensitiveField(field.getKey())) {
                    objectNode.put(field.getKey(), REDACTED);
                } else {
                    redact(field.getValue());
                }
            }
            return;
        }
        if (node instanceof ArrayNode arrayNode) {
            arrayNode.forEach(this::redact);
        }
    }

    private boolean sensitiveField(String name) {
        String normalized = blankDefault(name, "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]", "");
        return SENSITIVE_FIELD_FRAGMENTS.stream().anyMatch(normalized::contains);
    }

    private String blankDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
