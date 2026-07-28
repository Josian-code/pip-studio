package com.pip.studio.module.admin.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 系统通用配置保存请求。
 */
@Data
@Schema(name = "SystemConfigSaveForm", description = "系统通用配置保存请求")
public class SystemConfigSaveForm {

    @NotBlank
    @Schema(description = "前端通用界面配置 JSON 对象", requiredMode = Schema.RequiredMode.REQUIRED)
    private String config;
}
