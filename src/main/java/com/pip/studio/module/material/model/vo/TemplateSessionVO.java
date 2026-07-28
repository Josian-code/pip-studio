package com.pip.studio.module.material.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 模板页会话摘要。
 */
@Value
@Builder
@Schema(name = "TemplateSessionVO", description = "模板页会话摘要")
public class TemplateSessionVO {

    @Schema(description = "用户摘要")
    TemplateSessionUserVO user;
}
