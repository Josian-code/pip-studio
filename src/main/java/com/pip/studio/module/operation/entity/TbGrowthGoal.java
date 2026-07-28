package com.pip.studio.module.operation.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 增长目标表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_growth_goal")
@Schema(name = "TbGrowthGoal", description = "增长目标表")
public class TbGrowthGoal extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "平台账号 ID")
    @TableField("f_platform_account_id")
    private Long platformAccountId;

    @Schema(description = "目标类型")
    @TableField("f_goal_type")
    private String goalType;

    @Schema(description = "目标标题")
    @TableField("f_title")
    private String title;

    @Schema(description = "目标说明")
    @TableField("f_description")
    private String description;

    @Schema(description = "目标指标")
    @TableField("f_target_metric")
    private String targetMetric;

    @Schema(description = "目标值")
    @TableField("f_target_value")
    private BigDecimal targetValue;

    @Schema(description = "当前值")
    @TableField("f_current_value")
    private BigDecimal currentValue;

    @Schema(description = "开始日期")
    @TableField("f_start_date")
    private LocalDate startDate;

    @Schema(description = "结束日期")
    @TableField("f_end_date")
    private LocalDate endDate;

    @Schema(description = "目标状态")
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
