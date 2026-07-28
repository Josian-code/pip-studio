package com.pip.studio.module.material.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 模板页账号摘要。
 */
@Value
@Builder
@Schema(name = "TemplateAccountVO", description = "模板页账号摘要")
public class TemplateAccountVO {

    @Schema(description = "账号 ID")
    Long id;

    @Schema(description = "账号名称")
    String name;
}
