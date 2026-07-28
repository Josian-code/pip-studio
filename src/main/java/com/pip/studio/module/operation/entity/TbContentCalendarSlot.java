package com.pip.studio.module.operation.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 内容日历槽位表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_content_calendar_slot")
@Schema(name = "TbContentCalendarSlot", description = "内容日历槽位表")
public class TbContentCalendarSlot extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "平台账号 ID")
    @TableField("f_platform_account_id")
    private Long platformAccountId;

    @Schema(description = "增长目标 ID")
    @TableField("f_growth_goal_id")
    private Long growthGoalId;

    @Schema(description = "选题 ID")
    @TableField("f_topic_idea_id")
    private Long topicIdeaId;

    @Schema(description = "内容资产 ID")
    @TableField("f_content_item_id")
    private Long contentItemId;

    @Schema(description = "Command ID")
    @TableField("f_command_id")
    private Long commandId;

    @Schema(description = "计划日期")
    @TableField("f_slot_date")
    private LocalDate slotDate;

    @Schema(description = "计划时间")
    @TableField("f_slot_time")
    private String slotTime;

    @Schema(description = "计划发布时间")
    @TableField("f_planned_publish_time")
    private LocalDateTime plannedPublishTime;

    @Schema(description = "内容类型")
    @TableField("f_content_type")
    private String contentType;

    @Schema(description = "标题")
    @TableField("f_title")
    private String title;

    @Schema(description = "槽位状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "Trace ID")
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
