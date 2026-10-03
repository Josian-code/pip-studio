package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/** 规则的资料来源证据，只追加；不是发布成功或审核通过事实。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_platform_evidence")
public class TbPlatformEvidence extends BaseEntity {
    @TableField("f_scene_key") @Schema(description = "所属稳定场景")
    private String sceneKey;
    @TableField("f_rule_bundle_id") @Schema(description = "对应规则 ID，可为空")
    private Long ruleBundleId;
    @TableField("f_rule_hash") @Schema(description = "登记时规则摘要，草稿后续修改不改变本证据")
    private String ruleHash;
    @TableField("f_source_type") @Schema(description = "资料来源类型，不可手填真实联调成功")
    private String sourceType;
    @TableField("f_source_reference") @Schema(description = "无密钥官方地址或仓库相对源码路径，不自动抓取")
    private String sourceReference;
    @TableField("f_observed_at") @Schema(description = "实际查阅时间，UTC")
    private LocalDateTime observedAt;
    @TableField("f_review_due_at") @Schema(description = "建议复查时间，UTC；为空表示没有设置期限")
    private LocalDateTime reviewDueAt;
    @TableField("f_summary") @Schema(description = "查阅范围和结论，不含凭据、账号或用户原文")
    private String summary;
    @TableField("f_conflicts") @Schema(description = "未解决冲突，不得将未知值当作生产约束")
    private String conflicts;
    @TableField("f_create_user_id") @Schema(description = "登记管理员")
    private Long createUserId;
}
