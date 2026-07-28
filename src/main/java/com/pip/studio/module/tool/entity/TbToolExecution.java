package com.pip.studio.module.tool.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 工具执行事实表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_tool_execution")
@Schema(name = "TbToolExecution", description = "工具执行事实表")
public class TbToolExecution extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "Agent 会话 ID")
    @TableField("f_agent_session_id")
    private Long agentSessionId;

    @Schema(description = "Agent 回合 ID")
    @TableField("f_agent_turn_id")
    private Long agentTurnId;

    @Schema(description = "Command ID")
    @TableField("f_command_id")
    private Long commandId;

    @Schema(description = "Job ID")
    @TableField("f_job_id")
    private Long jobId;

    @Schema(description = "工具 Key")
    @TableField("f_tool_key")
    private String toolKey;

    @Schema(description = "工具定义 Key")
    @TableField("f_tool_definition_key")
    private String toolDefinitionKey;

    @Schema(description = "工具输入 JSON")
    @TableField("f_input_json")
    private String inputJson;

    @Schema(description = "工具输出 JSON")
    @TableField("f_output_json")
    private String outputJson;

    @Schema(description = "工具观察 JSON")
    @TableField("f_observation_json")
    private String observationJson;

    @Schema(description = "工具调用状态")
    @TableField("f_status")
    private String status;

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
