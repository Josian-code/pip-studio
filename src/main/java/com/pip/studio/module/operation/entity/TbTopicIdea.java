package com.pip.studio.module.operation.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 选题池表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_topic_idea")
@Schema(name = "TbTopicIdea", description = "选题池表")
public class TbTopicIdea extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "平台账号 ID")
    @TableField("f_platform_account_id")
    private Long platformAccountId;

    @Schema(description = "增长目标 ID")
    @TableField("f_growth_goal_id")
    private Long growthGoalId;

    @Schema(description = "来源类型")
    @TableField("f_source_type")
    private String sourceType;

    @Schema(description = "来源引用 ID")
    @TableField("f_source_ref_id")
    private Long sourceRefId;

    @Schema(description = "选题类型")
    @TableField("f_topic_type")
    private String topicType;

    @Schema(description = "标题")
    @TableField("f_title")
    private String title;

    @Schema(description = "摘要")
    @TableField("f_summary")
    private String summary;

    @Schema(description = "内容类型")
    @TableField("f_planned_content_type")
    private String plannedContentType;

    @Schema(description = "Command ID")
    @TableField("f_command_id")
    private Long commandId;

    @Schema(description = "内容资产 ID")
    @TableField("f_content_item_id")
    private Long contentItemId;

    @Schema(description = "选题状态")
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
