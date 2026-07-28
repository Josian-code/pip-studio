package com.pip.studio.module.billing.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 工作空间额度钱包表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_quota_wallet")
@Schema(name = "TbQuotaWallet", description = "工作空间额度钱包表")
public class TbQuotaWallet extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "钱包类型")
    @TableField("f_wallet_type")
    private String walletType;

    @Schema(description = "币种或额度单位")
    @TableField("f_currency")
    private String currency;

    @Schema(description = "可用额度")
    @TableField("f_balance_units")
    private BigDecimal balanceUnits;

    @Schema(description = "已预占额度")
    @TableField("f_reserved_units")
    private BigDecimal reservedUnits;

    @Schema(description = "已消耗额度")
    @TableField("f_consumed_units")
    private BigDecimal consumedUnits;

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
