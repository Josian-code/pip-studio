package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Data;

/** 使用当前词库与可选未保存草稿试分类，不修改内容或目录。 */
@Data
public class InspirationAdminIndustryPreviewForm {
    @Schema(description = "样例标题，最多 500 字")
    @NotBlank @Size(max = 500)
    private String title;
    @Schema(description = "可选样例摘要，最多 5000 字")
    @NotNull @Size(max = 5000)
    private String summary = "";
    @Schema(description = "当前行业未保存草稿，仅对本次试分类生效")
    @Valid
    private InspirationAdminIndustrySaveForm draft;
}
