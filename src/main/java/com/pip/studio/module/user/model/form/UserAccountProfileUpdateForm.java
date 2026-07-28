package com.pip.studio.module.user.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 我的账户资料更新请求。
 */
@Data
@Schema(name = "UserAccountProfileUpdateForm", description = "我的账户资料更新请求")
public class UserAccountProfileUpdateForm {

    @Schema(description = "昵称，空值表示不修改")
    private String nickname;

    @Schema(description = "头像地址，空值表示不修改")
    private String avatarUrl;

    @Schema(description = "手机号，空值表示不修改")
    private String phone;

    @Schema(description = "邮箱，空值表示不修改")
    private String email;

    @Schema(description = "个人简介，空值表示不修改")
    private String intro;

    @Schema(description = "新密码 MD5 摘要，空值表示不修改")
    private String password;
}
