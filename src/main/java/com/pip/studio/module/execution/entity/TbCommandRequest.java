package com.pip.studio.module.execution.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * Command 统一入口请求表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_command_request")
@Schema(name = "TbCommandRequest", description = "Command 统一入口请求表")
public class TbCommandRequest extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "操作者用户 ID")
    @TableField("f_operator_user_id")
    private Long operatorUserId;

    @Schema(description = "当前平台账号 ID")
    @TableField("f_active_platform_account_id")
    private Long activePlatformAccountId;

    @Schema(description = "Command 类型")
    @TableField("f_command_type")
    private String commandType;

    @Schema(description = "Command 来源")
    @TableField("f_command_source")
    private String commandSource;

    @Schema(description = "幂等键")
    @TableField("f_idempotency_key")
    private String idempotencyKey;

    @Schema(description = "Command 状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "风险等级")
    @TableField("f_risk_level")
    private String riskLevel;

    @Schema(description = "是否需要确认")
    @TableField("f_requires_confirmation")
    private Boolean requiresConfirmation;

    @Schema(description = "确认时间")
    @TableField("f_confirmed_time")
    private LocalDateTime confirmedTime;

    @Schema(description = "请求 JSON")
    @TableField("f_request_json")
    private String requestJson;

    @Schema(description = "运营上下文快照 ID")
    @TableField("f_operating_brief_snapshot_id")
    private Long operatingBriefSnapshotId;

    @Schema(description = "策略快照 JSON")
    @TableField("f_policy_snapshot_json")
    private String policySnapshotJson;

    @Schema(description = "额度预占 ID")
    @TableField("f_quota_reservation_id")
    private Long quotaReservationId;

    @Schema(description = "结果 JSON")
    @TableField("f_result_json")
    private String resultJson;

    @Schema(description = "错误码")
    @TableField("f_error_code")
    private String errorCode;

    @Schema(description = "错误说明")
    @TableField("f_error_message")
    private String errorMessage;

    @Schema(description = "追踪 ID")
    @TableField("f_trace_id")
    private String traceId;

    @Schema(description = "扩展元数据 JSON")
    @TableField("f_meta_json")
    private String metaJson;

    @Schema(description = "创建用户 ID")
    @TableField("f_create_user_id")
    private Long createUserId;

    @Schema(description = "更新用户 ID")
    @TableField("f_update_user_id")
    private Long updateUserId;
}
