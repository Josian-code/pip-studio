package com.pip.studio.module.audit.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 操作审计日志表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_audit_log")
@Schema(name = "TbAuditLog", description = "操作审计日志表")
public class TbAuditLog extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "操作者用户 ID")
    @TableField("f_operator_user_id")
    private Long operatorUserId;

    @Schema(description = "请求来源")
    @TableField("f_request_source")
    private String requestSource;

    @Schema(description = "资源类型")
    @TableField("f_resource_type")
    private String resourceType;

    @Schema(description = "资源 ID")
    @TableField("f_resource_id")
    private Long resourceId;

    @Schema(description = "操作动作")
    @TableField("f_action")
    private String action;

    @Schema(description = "操作前状态")
    @TableField("f_before_status")
    private String beforeStatus;

    @Schema(description = "操作后状态")
    @TableField("f_after_status")
    private String afterStatus;

    @Schema(description = "操作结果")
    @TableField("f_result")
    private String result;

    @Schema(description = "结果代码")
    @TableField("f_code")
    private String code;

    @Schema(description = "Trace ID")
    @TableField("f_trace_id")
    private String traceId;

    @Schema(description = "Command ID")
    @TableField("f_command_id")
    private Long commandId;

    @Schema(description = "Job ID")
    @TableField("f_job_id")
    private Long jobId;

    @Schema(description = "审计摘要 JSON")
    @TableField("f_summary_json")
    private String summaryJson;

    @Schema(description = "记录状态")
    @TableField("f_status")
    private String status;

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
