package com.pip.studio.module.material.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.springframework.web.multipart.MultipartFile;

/**
 * 模板文件导入请求。
 */
@Data
@Schema(name = "TemplateImportFileForm", description = "模板文件导入请求")
public class TemplateImportFileForm {

    @NotNull
    @Schema(description = "模板文件", requiredMode = Schema.RequiredMode.REQUIRED)
    private MultipartFile templateFile;

    @Schema(description = "模板名称")
    private String templateName;

    @Schema(description = "模板分类")
    private String category = "用户上传";
}
