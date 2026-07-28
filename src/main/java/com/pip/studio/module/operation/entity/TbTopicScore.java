package com.pip.studio.module.operation.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 选题评分表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_topic_score")
@Schema(name = "TbTopicScore", description = "选题评分表")
public class TbTopicScore extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "选题 ID")
    @TableField("f_topic_idea_id")
    private Long topicIdeaId;

    @Schema(description = "评分类型")
    @TableField("f_score_type")
    private String scoreType;

    @Schema(description = "评分值")
    @TableField("f_score_value")
    private BigDecimal scoreValue;

    @Schema(description = "评分 JSON")
    @TableField("f_score_json")
    private String scoreJson;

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
