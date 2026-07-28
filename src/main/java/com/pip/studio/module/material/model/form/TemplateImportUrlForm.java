package com.pip.studio.module.material.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 模板链接导入请求。
 */
@Data
@Schema(name = "TemplateImportUrlForm", description = "模板链接导入请求")
public class TemplateImportUrlForm {

    @NotBlank
    @Schema(description = "模板来源链接", requiredMode = Schema.RequiredMode.REQUIRED)
    private String sourceUrl;

    @Schema(description = "模板名称")
    private String templateName;

    @Schema(description = "模板分类")
    private String category = "用户上传";
}
