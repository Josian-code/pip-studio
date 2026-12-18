package com.pip.studio.module.execution.model.dto;

import java.time.LocalDateTime;

/**
 * 跨模块使用的 Command 引用快照。
 *
 * @param commandId                Command ID
 * @param workspaceId              所属工作空间 ID
 * @param operatorUserId           操作者用户 ID
 * @param activePlatformAccountId  当前平台账号 ID
 * @param commandType              Command 类型
 * @param commandSource            Command 来源
 * @param idempotencyKey           幂等键
 * @param status                   Command 状态
 * @param requiresConfirmation     是否需要确认
 * @param riskLevel                风险等级
 * @param confirmedTime            确认时间
 * @param requestJson              请求 JSON
 * @param operatingBriefSnapshotId 运营上下文快照 ID
 * @param policySnapshotJson       策略快照 JSON
 * @param quotaReservationId       额度预占 ID，未预占时统一为 null
 * @param resultJson               结果 JSON
 * @param errorCode                错误码
 * @param errorMessage             错误说明
 * @param traceId                  追踪 ID
 * @param createTime               创建时间
 * @param updateTime               更新时间
 * @param metaJson                 Command 元信息 JSON
 */
public record CommandRefDTO(
        Long commandId,
        Long workspaceId,
        Long operatorUserId,
        Long activePlatformAccountId,
        String commandType,
        String commandSource,
        String idempotencyKey,
        String status,
        Boolean requiresConfirmation,
        String riskLevel,
        LocalDateTime confirmedTime,
        String requestJson,
        Long operatingBriefSnapshotId,
        String policySnapshotJson,
        Long quotaReservationId,
        String resultJson,
        String errorCode,
        String errorMessage,
        String traceId,
        LocalDateTime createTime,
        LocalDateTime updateTime,
        String metaJson
) {
}
