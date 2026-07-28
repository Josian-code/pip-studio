package com.pip.studio.module.agent.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * Agent 会话事实表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_agent_session")
@Schema(name = "TbAgentSession", description = "Agent 会话事实表")
public class TbAgentSession extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "用户 ID")
    @TableField("f_user_id")
    private Long userId;

    @Schema(description = "Agent 标识")
    @TableField("f_agent_key")
    private String agentKey;

    @Schema(description = "生产 Session Key")
    @TableField("f_session_key")
    private String sessionKey;

    @Schema(description = "会话状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "会话摘要 JSON")
    @TableField("f_summary_json")
    private String summaryJson;

    @Schema(description = "会话状态 JSON")
    @TableField("f_state_json")
    private String stateJson;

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
