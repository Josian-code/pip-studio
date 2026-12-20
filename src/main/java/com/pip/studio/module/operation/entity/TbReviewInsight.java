package com.pip.studio.module.operation.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 复盘洞察表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_review_insight")
@Schema(name = "TbReviewInsight", description = "复盘洞察表")
public class TbReviewInsight extends BaseEntity {

    /** 工作台复盘所属的运营作品组。 */
    @TableField("f_operation_group_id")
    private Long operationGroupId;

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "内容资产 ID")
    @TableField("f_content_item_id")
    private Long contentItemId;

    @Schema(description = "选题 ID")
    @TableField("f_topic_idea_id")
    private Long topicIdeaId;

    @Schema(description = "发布包 ID")
    @TableField("f_publish_package_id")
    private Long publishPackageId;

    @Schema(description = "发布尝试 ID")
    @TableField("f_publish_attempt_id")
    private Long publishAttemptId;

    @Schema(description = "指标来源 ID")
    @TableField("f_metric_source_id")
    private Long metricSourceId;

    @Schema(description = "归因链路 ID")
    @TableField("f_attribution_link_id")
    private Long attributionLinkId;

    @Schema(description = "复盘类型")
    @TableField("f_review_type")
    private String reviewType;

    @Schema(description = "可信度等级")
    @TableField("f_confidence_level")
    private String confidenceLevel;

    @Schema(description = "洞察内容")
    @TableField("f_insight_text")
    private String insightText;

    @Schema(description = "下一步动作 JSON")
    @TableField("f_next_action_json")
    private String nextActionJson;

    @Schema(description = "证据 JSON")
    @TableField("f_evidence_json")
    private String evidenceJson;

    @Schema(description = "复盘状态")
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
