package com.pip.studio.module.material.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 模板页会话用户摘要。
 */
@Value
@Builder
@Schema(name = "TemplateSessionUserVO", description = "模板页会话用户摘要")
public class TemplateSessionUserVO {

    @Schema(description = "用户 ID")
    Long id;

    @Schema(description = "用户名称")
    String name;

    @Schema(description = "用户角色")
    String role;
}
