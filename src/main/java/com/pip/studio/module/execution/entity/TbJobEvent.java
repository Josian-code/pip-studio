package com.pip.studio.module.execution.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * Job 执行事件表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_job_event")
@Schema(name = "TbJobEvent", description = "Job 执行事件表")
public class TbJobEvent extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "Command ID")
    @TableField("f_command_id")
    private Long commandId;

    @Schema(description = "Job ID，对应 tb_job.f_id")
    @TableField("f_job_id")
    private Long jobId;

    @Schema(description = "事件序号")
    @TableField("f_event_seq")
    private Long eventSeq;

    @Schema(description = "事件类型")
    @TableField("f_type")
    private String type;

    @Schema(description = "执行阶段")
    @TableField("f_stage")
    private String stage;

    @Schema(description = "事件消息")
    @TableField("f_message")
    private String message;

    @Schema(description = "事件 Payload JSON")
    @TableField("f_payload_json")
    private String payloadJson;

    @Schema(description = "可见性")
    @TableField("f_visibility")
    private String visibility;

    @Schema(description = "追踪 ID")
    @TableField("f_trace_id")
    private String traceId;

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
