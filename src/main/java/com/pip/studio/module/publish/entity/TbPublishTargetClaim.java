package com.pip.studio.module.publish.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 跨批次平台占用；普通占用随最终确认写入，历史效果占用随受控核对写入。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_publish_target_claim")
public class TbPublishTargetClaim extends BaseEntity {
    @TableField("f_workspace_id") @Schema(description = "所属空间")
    private Long workspaceId;
    @TableField("f_distribution_identity") @Schema(description = "内容分发身份")
    private Long distributionIdentity;
    @TableField("f_platform_key") @Schema(description = "真实平台身份，不以场景拆分占用")
    private String platformKey;
    @TableField("f_platform_account_id") @Schema(description = "占用账号")
    private Long platformAccountId;
    @TableField("f_identity_version") @Schema(description = "占用时确认的账号身份版本")
    private Integer identityVersion;
    @TableField("f_owner_plan_target_id") @Schema(description = "本次占用所属目标，不因重试批次覆盖")
    private Long ownerPlanTargetId;
    @TableField("f_legacy_resolution_id") @Schema(description = "历史效果核对来源；非空时不伪造新目标或历史账号身份版本")
    private Long legacyResolutionId;
    @TableField("f_status") @Schema(description = "reserved/effectRecorded/unknown/released")
    private String status;
    @TableField("f_claim_version") @Schema(description = "占用代次，释放及再占用递增，旧 worker 不可沿用")
    private Long claimVersion;
    @TableField("f_evidence_receipt_id") @Schema(description = "外部效果或受控释放的回执证据，可空")
    private Long evidenceReceiptId;
    @TableField("f_create_user_id") @Schema(description = "初次占用操作者")
    private Long createUserId;
    @TableField("f_update_user_id") @Schema(description = "最近状态更新操作者")
    private Long updateUserId;
}
