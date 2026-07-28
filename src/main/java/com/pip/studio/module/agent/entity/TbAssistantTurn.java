package com.pip.studio.module.agent.entity;

import com.pip.studio.common.entity.BaseEntity;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 助手对话轮次表实体，保存用户消息、助手回复和卡片结果。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_assistant_turn")
@Schema(name = "TbAssistantTurn", description = "助手对话轮次表")
public class TbAssistantTurn extends BaseEntity {

    @Schema(description = "所属用户 ID")
    @TableField("f_user_id")
    private Long userId;

    @Schema(description = "用户消息内容")
    @TableField("f_user_message")
    private String userMessage;

    @Schema(description = "助手回复文本")
    @TableField("f_assistant_text")
    private String assistantText;

    @Schema(description = "助手卡片 JSON")
    @TableField("f_cards_json")
    private String cardsJson;

    @Schema(description = "对话轮次状态")
    @TableField("f_status")
    private String status;
}
