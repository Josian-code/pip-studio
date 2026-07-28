package com.pip.studio.module.execution.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * Command 确认表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_command_confirmation")
@Schema(name = "TbCommandConfirmation", description = "Command 确认表")
public class TbCommandConfirmation extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "Command ID")
    @TableField("f_command_id")
    private Long commandId;

    @Schema(description = "确认类型")
    @TableField("f_confirmation_type")
    private String confirmationType;

    @Schema(description = "确认状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "提示 JSON")
    @TableField("f_prompt_json")
    private String promptJson;

    @Schema(description = "决策 JSON")
    @TableField("f_decision_json")
    private String decisionJson;

    @Schema(description = "确认用户 ID")
    @TableField("f_confirm_user_id")
    private Long confirmUserId;

    @Schema(description = "确认时间")
    @TableField("f_confirm_time")
    private LocalDateTime confirmTime;

    @Schema(description = "记录状态")
    @TableField("f_record_status")
    private String recordStatus;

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
