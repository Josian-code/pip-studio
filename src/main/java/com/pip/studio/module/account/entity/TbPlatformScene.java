package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 平台 publishConfig.scenes 的持久化投影；规则仍引用原场景 ID/键及独立配置版本。
 * 复用 MyBatis-Plus ID/CAS 基础字段，实际读取和集合写入由 Mapper XML 明确实现。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_social_platform")
public class TbPlatformScene extends BaseEntity {
    @TableField("f_platform_key") @Schema(description = "真实平台标识")
    private String platformKey;
    @TableField("f_scene_key") @Schema(description = "场景稳定标识，全局唯一")
    private String sceneKey;
    @TableField("f_name") @Schema(description = "场景中文名称")
    private String name;
    @TableField("f_content_type") @Schema(description = "成品形式 article/image/video/audio，与来源形式独立")
    private String contentType;
    @TableField("f_presentation_subtype") @Schema(description = "表现子型，可为空")
    private String presentationSubtype;
    @TableField("f_delivery_mode") @Schema(description = "交付通道 serverApi/clientHandoff/export")
    private String deliveryMode;
    @TableField("f_delivery_action") @Schema(description = "交付动作 saveDraft/submit/handoff/export")
    private String deliveryAction;
    @TableField("f_current_rule_bundle_id") @Schema(description = "生效规则版本 ID，草稿不可直接占用")
    private Long currentRuleBundleId;
    @TableField("f_canary_rule_bundle_id") @Schema(description = "灰度规则版本 ID，仅指定受众可用")
    private Long canaryRuleBundleId;
    @TableField("f_next_version_no") @Schema(description = "下一个业务版本号，持有场景行锁时分配")
    private Integer nextVersionNo;
    @TableField("f_disabled") @Schema(description = "新规则治理链路是否关闭")
    private Boolean disabled;
    @TableField("f_emergency_disabled") @Schema(description = "是否被管理员显式紧急停用，包括旧草稿链路")
    private Boolean emergencyDisabled;
    @TableField("f_create_user_id") @Schema(description = "创建管理员")
    private Long createUserId;
    @TableField("f_update_user_id") @Schema(description = "更新管理员")
    private Long updateUserId;
}
