package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 系统通用配置响应。
 */
@Value
@Builder
@Schema(name = "SystemConfigVO", description = "系统通用配置响应")
public class SystemConfigVO {

    @Schema(description = "系统配置 ID；默认配置尚未落库时为空")
    Long id;

    @Schema(description = "前端通用界面配置 JSON 对象")
    String config;
}
