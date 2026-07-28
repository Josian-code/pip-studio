package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 平台账号发布偏好表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_publish_preference")
@Schema(name = "TbPublishPreference", description = "平台账号发布偏好表")
public class TbPublishPreference extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "平台账号 ID")
    @TableField("f_platform_account_id")
    private Long platformAccountId;

    @Schema(description = "发布模式")
    @TableField("f_publish_mode")
    private String publishMode;

    @Schema(description = "发布频率规则")
    @TableField("f_frequency_rule")
    private String frequencyRule;

    @Schema(description = "是否启用自动发布")
    @TableField("f_auto_publish_enabled")
    private Boolean autoPublishEnabled;

    @Schema(description = "是否需要确认")
    @TableField("f_require_confirmation")
    private Boolean requireConfirmation;

    @Schema(description = "风险规则 JSON")
    @TableField("f_risk_rule_json")
    private String riskRuleJson;

    @Schema(description = "发布时间窗口 JSON")
    @TableField("f_time_window_json")
    private String timeWindowJson;

    @Schema(description = "记录状态")
    @TableField(exist = false)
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
