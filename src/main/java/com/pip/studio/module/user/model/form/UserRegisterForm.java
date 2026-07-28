package com.pip.studio.module.user.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 本地账号注册请求参数。
 */
@Data
@Schema(name = "UserRegisterForm", description = "本地账号注册请求")
public class UserRegisterForm {

    @NotBlank
    @Schema(description = "账号名，可为用户名或邮箱", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @NotBlank
    @Schema(description = "登录密码 MD5 摘要", requiredMode = Schema.RequiredMode.REQUIRED)
    private String password;
}
