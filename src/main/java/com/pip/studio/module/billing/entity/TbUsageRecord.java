package com.pip.studio.module.billing.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 用量记录表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_usage_record")
@Schema(name = "TbUsageRecord", description = "用量记录表")
public class TbUsageRecord extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "Command ID")
    @TableField("f_command_id")
    private Long commandId;

    @Schema(description = "Job ID")
    @TableField("f_job_id")
    private Long jobId;

    @Schema(description = "用量分类")
    @TableField("f_usage_category")
    private String usageCategory;

    @Schema(description = "用量类型")
    @TableField("f_usage_type")
    private String usageType;

    @Schema(description = "供应商")
    @TableField("f_provider")
    private String provider;

    @Schema(description = "模型名")
    @TableField("f_model_name")
    private String modelName;

    @Schema(description = "计量单位")
    @TableField("f_unit")
    private String unit;

    @Schema(description = "数量")
    @TableField("f_quantity")
    private BigDecimal quantity;

    @Schema(description = "预估成本额度")
    @TableField("f_estimated_cost_units")
    private BigDecimal estimatedCostUnits;

    @Schema(description = "实际成本额度")
    @TableField("f_actual_cost_units")
    private BigDecimal actualCostUnits;

    @Schema(description = "来源")
    @TableField("f_source")
    private String source;

    @Schema(description = "Payload JSON")
    @TableField("f_payload_json")
    private String payloadJson;

    @Schema(description = "Trace ID")
    @TableField("f_trace_id")
    private String traceId;

    @Schema(description = "记录状态")
    @TableField("f_status")
    private String status;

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
