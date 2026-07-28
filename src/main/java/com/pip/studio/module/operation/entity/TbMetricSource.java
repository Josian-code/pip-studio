package com.pip.studio.module.operation.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 指标来源表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_metric_source")
@Schema(name = "TbMetricSource", description = "指标来源表")
public class TbMetricSource extends BaseEntity {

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

    @Schema(description = "平台账号 ID")
    @TableField("f_platform_account_id")
    private Long platformAccountId;

    @Schema(description = "来源类型")
    @TableField("f_source_type")
    private String sourceType;

    @Schema(description = "可信度等级")
    @TableField("f_trust_level")
    private String trustLevel;

    @Schema(description = "校验状态")
    @TableField("f_verification_status")
    private String verificationStatus;

    @Schema(description = "指标范围")
    @TableField("f_metric_scope")
    private String metricScope;

    @Schema(description = "指标 JSON")
    @TableField("f_metric_json")
    private String metricJson;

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
