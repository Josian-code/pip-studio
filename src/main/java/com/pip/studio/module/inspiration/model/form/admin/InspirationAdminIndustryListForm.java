package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import lombok.Data;

/** 内容行业目录物理分页。 */
@Data
public class InspirationAdminIndustryListForm {
    @Schema(description = "行业名称搜索，最多 128 字")
    @Size(max = 128)
    private String keyword = "";
    @Schema(description = "启用状态；空表示全部")
    private Boolean enabled;
    @Schema(description = "页码，从 1 开始")
    @NotNull @Min(1)
    private Integer page = 1;
    @Schema(description = "每页条数，1 至 100")
    @NotNull @Min(1) @Max(100)
    private Integer pageSize = 20;
}
