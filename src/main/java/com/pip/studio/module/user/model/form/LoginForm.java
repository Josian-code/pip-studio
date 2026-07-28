package com.pip.studio.module.user.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 登录请求参数。
 */
@Data
@Schema(name = "LoginForm", description = "登录请求")
public class LoginForm {

    @NotBlank
    @Schema(description = "账号名，可为用户名或邮箱", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @NotBlank
    @Schema(description = "密码 MD5 摘要", requiredMode = Schema.RequiredMode.REQUIRED)
    private String password;

    @Schema(description = "角色，用于管理员自助注册拦截")
    private String role;
}
