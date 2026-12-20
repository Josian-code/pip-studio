package com.pip.studio.module.user.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 应用 Shell 用户快照。
 */
@Value
@Builder
@Schema(name = "UserShellUserVO", description = "应用 Shell 用户快照")
public class UserShellUserVO {

    @Schema(description = "用户 ID")
    @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING)
    Long id;

    @Schema(description = "用户名")
    String name;

    @Schema(description = "登录用户名")
    String username;

    @Schema(description = "用户昵称")
    String nickname;

    @Schema(description = "用户角色")
    String role;

    @Schema(description = "用户状态")
    String status;

    @Schema(description = "头像地址")
    String avatarUrl;

    @Schema(description = "手机号")
    String phone;

    @Schema(description = "邮箱")
    String email;

    @Schema(description = "个人简介")
    String intro;

    @Schema(description = "订阅级别名称")
    String subscriptionName;

    @Schema(description = "订阅到期日期")
    String subscriptionExpiresAt;

    @Schema(description = "邀请链接")
    String inviteLink;

    @Schema(description = "微信 OpenID")
    String wechatOpenId;

    @Schema(description = "微信昵称")
    String wechatName;

    @Schema(description = "QQ OpenID")
    String qqOpenId;

    @Schema(description = "QQ 昵称")
    String qqName;

}
