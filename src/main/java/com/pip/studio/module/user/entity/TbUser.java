package com.pip.studio.module.user.entity;

import com.pip.studio.common.entity.BaseEntity;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户表实体，承载登录身份和历史初始化兼容字段。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_user")
@Schema(name = "TbUser", description = "用户表")
public class TbUser extends BaseEntity {

    @Schema(description = "用户名")
    @TableField("f_name")
    private String name;

    @Schema(description = "用户昵称")
    @TableField("f_nickname")
    private String nickname;

    @Schema(description = "登录密码 MD5 摘要密文")
    @TableField("f_password_text")
    private String passwordText;

    @Schema(description = "微信 OpenID 或本地密码登录标识")
    @TableField("f_wx_openid")
    private String wxOpenid;

    @Schema(description = "用户角色")
    @TableField("f_role")
    private String role;

    @Schema(description = "用户状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "头像地址")
    @TableField("f_avatar_url")
    private String avatarUrl;

    @Schema(description = "手机号")
    @TableField("f_phone")
    private String phone;

    @Schema(description = "邮箱")
    @TableField("f_email")
    private String email;

    @Schema(description = "个人简介")
    @TableField("f_intro")
    private String intro;

    @Schema(description = "订阅级别名称")
    @TableField("f_subscription_name")
    private String subscriptionName;

    @Schema(description = "订阅到期日期")
    @TableField("f_subscription_expires_at")
    private String subscriptionExpiresAt;

    @Schema(description = "微信昵称")
    @TableField("f_wechat_name")
    private String wechatName;

    @Schema(description = "QQ OpenID")
    @TableField("f_qq_openid")
    private String qqOpenid;

    @Schema(description = "QQ 昵称")
    @TableField("f_qq_name")
    private String qqName;

    @Schema(description = "历史初始化完成状态")
    @TableField("f_onboarding_completed")
    private Boolean onboardingCompleted;

    @Schema(description = "历史初始化步骤")
    @TableField("f_onboarding_step")
    private Integer onboardingStep;

    @Schema(description = "历史初始化草稿 JSON")
    @TableField("f_onboarding_draft_json")
    private String onboardingDraftJson;
}
