package com.pip.studio.module.billing.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Command 额度预占表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_quota_reservation")
@Schema(name = "TbQuotaReservation", description = "Command 额度预占表")
public class TbQuotaReservation extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "Command ID")
    @TableField("f_command_id")
    private Long commandId;

    @Schema(description = "钱包 ID")
    @TableField("f_wallet_id")
    private Long walletId;

    @Schema(description = "预占类型")
    @TableField("f_reservation_type")
    private String reservationType;

    @Schema(description = "预估额度")
    @TableField("f_estimated_units")
    private BigDecimal estimatedUnits;

    @Schema(description = "预占额度")
    @TableField("f_reserved_units")
    private BigDecimal reservedUnits;

    @Schema(description = "新创作预算已分配给未结算步骤的额度；旧记录为零")
    @TableField("f_allocated_units")
    private BigDecimal allocatedUnits;

    @Schema(description = "新创作预算累计已结算额度；旧记录为零")
    @TableField("f_consumed_units")
    private BigDecimal consumedUnits;

    @Schema(description = "新创作预算确认的输入/模型/价格策略摘要；旧记录可空")
    @TableField("f_scope_hash")
    private String scopeHash;

    @Schema(description = "是否免预占")
    @TableField("f_exempted")
    private Boolean exempted;

    @Schema(description = "免预占原因")
    @TableField("f_exemption_reason")
    private String exemptionReason;

    @Schema(description = "预占状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "释放时间")
    @TableField("f_released_time")
    private LocalDateTime releasedTime;

    @Schema(description = "结算时间")
    @TableField("f_consumed_time")
    private LocalDateTime consumedTime;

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
