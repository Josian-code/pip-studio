package com.pip.studio.module.billing.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 用量账本表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_usage_ledger")
@Schema(name = "TbUsageLedger", description = "用量账本表")
public class TbUsageLedger extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "Command ID")
    @TableField("f_command_id")
    private Long commandId;

    @Schema(description = "用量记录 ID")
    @TableField("f_usage_record_id")
    private Long usageRecordId;

    @Schema(description = "额度预占 ID")
    @TableField("f_quota_reservation_id")
    private Long quotaReservationId;

    @Schema(description = "钱包 ID")
    @TableField("f_wallet_id")
    private Long walletId;

    @Schema(description = "账本类型")
    @TableField("f_ledger_type")
    private String ledgerType;

    @Schema(description = "额度变动")
    @TableField("f_amount_units")
    private BigDecimal amountUnits;

    @Schema(description = "变动后可用额度")
    @TableField("f_balance_after_units")
    private BigDecimal balanceAfterUnits;

    @Schema(description = "原因")
    @TableField("f_reason")
    private String reason;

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
