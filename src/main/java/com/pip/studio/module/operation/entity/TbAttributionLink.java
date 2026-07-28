package com.pip.studio.module.operation.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 归因链路表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_attribution_link")
@Schema(name = "TbAttributionLink", description = "归因链路表")
public class TbAttributionLink extends BaseEntity {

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

    @Schema(description = "指标来源 ID")
    @TableField("f_metric_source_id")
    private Long metricSourceId;

    @Schema(description = "链路类型")
    @TableField("f_link_type")
    private String linkType;

    @Schema(description = "触点类型")
    @TableField("f_touchpoint_type")
    private String touchpointType;

    @Schema(description = "转化目标")
    @TableField("f_conversion_goal")
    private String conversionGoal;

    @Schema(description = "追踪码")
    @TableField("f_tracking_code")
    private String trackingCode;

    @Schema(description = "目标 URL")
    @TableField("f_target_url")
    private String targetUrl;

    @Schema(description = "证据 JSON")
    @TableField("f_evidence_json")
    private String evidenceJson;

    @Schema(description = "记录状态")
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
