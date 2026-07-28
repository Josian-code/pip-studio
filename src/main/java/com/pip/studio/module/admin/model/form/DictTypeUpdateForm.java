package com.pip.studio.module.admin.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改字典类型请求。
 */
@Data
@Schema(name = "DictTypeUpdateForm", description = "修改字典类型请求")
public class DictTypeUpdateForm {

    @NotNull
    @Schema(description = "字典类型 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long dictTypeId;

    @NotBlank
    @Size(max = 64)
    @Schema(description = "字典类型名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String dictTypeName;

    @NotBlank
    @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_]{1,63}$")
    @Schema(description = "字典类型英文编码", requiredMode = Schema.RequiredMode.REQUIRED)
    private String dictTypeEnName;

    @Size(max = 255)
    @Schema(description = "字典类型说明")
    private String dictTypeDesc;
}
