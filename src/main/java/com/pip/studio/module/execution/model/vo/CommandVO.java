package com.pip.studio.module.execution.model.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * Command 响应。
 */
@Value
@Builder
@Schema(name = "CommandVO", description = "Command 响应")
public class CommandVO {

    @Schema(description = "Command ID")
    Long commandId;

    @Schema(description = "工作空间 ID")
    Long workspaceId;

    @Schema(description = "操作者用户 ID")
    Long operatorUserId;

    @Schema(description = "当前平台账号 ID")
    Long activePlatformAccountId;

    @Schema(description = "Command 类型")
    String commandType;

    @Schema(description = "Command 来源")
    String commandSource;

    @Schema(description = "幂等键")
    String idempotencyKey;

    @Schema(description = "状态")
    String status;

    @Schema(description = "风险等级")
    String riskLevel;

    @Schema(description = "是否需要确认")
    Boolean requiresConfirmation;

    @Schema(description = "确认时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime confirmedTime;

    @Schema(description = "请求 JSON")
    String requestJson;

    @Schema(description = "运营上下文快照 ID")
    Long operatingBriefSnapshotId;

    @Schema(description = "策略快照 JSON")
    String policySnapshotJson;

    @Schema(description = "额度预占 ID")
    Long quotaReservationId;

    @Schema(description = "结果 JSON")
    String resultJson;

    @Schema(description = "错误码")
    String errorCode;

    @Schema(description = "错误说明")
    String errorMessage;

    @Schema(description = "追踪 ID")
    String traceId;

    @Schema(description = "创建时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime createTime;

    @Schema(description = "更新时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime updateTime;
}
