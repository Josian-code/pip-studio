package com.pip.studio.module.agent.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * Agent 回合事实表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_agent_turn")
@Schema(name = "TbAgentTurn", description = "Agent 回合事实表")
public class TbAgentTurn extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "Agent 会话 ID")
    @TableField("f_agent_session_id")
    private Long agentSessionId;

    @Schema(description = "来源助手轮次 ID")
    @TableField("f_source_turn_id")
    private Long sourceTurnId;

    @Schema(description = "用户 ID")
    @TableField("f_user_id")
    private Long userId;

    @Schema(description = "会话内回合序号")
    @TableField("f_turn_seq")
    private Long turnSeq;

    @Schema(description = "用户消息")
    @TableField("f_user_message")
    private String userMessage;

    @Schema(description = "Agent 计划 JSON")
    @TableField("f_plan_json")
    private String planJson;

    @Schema(description = "助手文本")
    @TableField("f_assistant_text")
    private String assistantText;

    @Schema(description = "助手卡片 JSON")
    @TableField("f_cards_json")
    private String cardsJson;

    @Schema(description = "回合状态")
    @TableField("f_status")
    private String status;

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
