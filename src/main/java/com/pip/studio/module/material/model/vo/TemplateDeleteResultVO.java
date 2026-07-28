package com.pip.studio.module.material.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 模板删除结果响应。
 */
@Value
@Builder
@Schema(name = "TemplateDeleteResultVO", description = "模板删除结果响应")
public class TemplateDeleteResultVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "提示文案")
    String message;

    @Schema(description = "是否已删除")
    Boolean deleted;

    @Schema(description = "刷新后的模板库")
    TemplateLibraryVO library;
}
