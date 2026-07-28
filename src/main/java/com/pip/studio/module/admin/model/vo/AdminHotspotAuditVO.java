package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 管理后台热点审计明细。
 */
@Value
@Builder
@Schema(name = "AdminHotspotAuditVO", description = "管理后台热点审计明细")
public class AdminHotspotAuditVO {

    @Schema(description = "Command ID")
    Long commandId;

    @Schema(description = "工作空间 ID")
    Long workspaceId;

    @Schema(description = "操作者用户 ID")
    Long operatorUserId;

    @Schema(description = "Command 类型")
    String commandType;

    @Schema(description = "动作展示名称")
    String actionLabel;

    @Schema(description = "Command 来源")
    String commandSource;

    @Schema(description = "幂等键")
    String idempotencyKey;

    @Schema(description = "Command 状态")
    String status;

    @Schema(description = "风险等级")
    String riskLevel;

    @Schema(description = "是否需要确认")
    Boolean requiresConfirmation;

    @Schema(description = "确认时间")
    LocalDateTime confirmedTime;

    @Schema(description = "当前平台账号 ID")
    Long activePlatformAccountId;

    @Schema(description = "运营上下文快照 ID")
    Long operatingBriefSnapshotId;

    @Schema(description = "额度预占 ID")
    Long quotaReservationId;

    @Schema(description = "目标字段")
    String target;

    @Schema(description = "目标值")
    String targetValue;

    @Schema(description = "请求摘要")
    String requestSummary;

    @Schema(description = "完整请求 JSON")
    String requestJson;

    @Schema(description = "结果 JSON")
    String resultJson;

    @Schema(description = "策略快照 JSON")
    String policySnapshotJson;

    @Schema(description = "扩展元数据 JSON")
    String metaJson;

    @Schema(description = "入口路径")
    String commandEntry;

    @Schema(description = "错误码")
    String errorCode;

    @Schema(description = "错误信息")
    String errorMessage;

    @Schema(description = "Trace ID")
    String traceId;

    @Schema(description = "创建时间")
    LocalDateTime createTime;

    @Schema(description = "更新时间")
    LocalDateTime updateTime;
}
