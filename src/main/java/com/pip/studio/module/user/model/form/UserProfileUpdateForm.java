package com.pip.studio.module.user.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 用户资料更新请求。
 */
@Data
@Schema(name = "UserProfileUpdateForm", description = "用户资料更新请求")
public class UserProfileUpdateForm {

    @Schema(description = "新密码 MD5 摘要，空值表示不修改")
    private String password;
}
