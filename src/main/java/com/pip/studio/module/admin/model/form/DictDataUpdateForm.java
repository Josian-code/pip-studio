package com.pip.studio.module.admin.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改字典数据请求。
 */
@Data
@Schema(name = "DictDataUpdateForm", description = "修改字典数据请求")
public class DictDataUpdateForm {

    @NotNull
    @Schema(description = "字典数据 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long dictDataId;

    @NotBlank
    @Size(max = 128)
    @Schema(description = "字典展示名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String dictName;

    @NotNull
    @Schema(description = "字典值", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer dictValue;

    @NotNull
    @Schema(description = "所属字典类型 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long dictTypeId;
}
