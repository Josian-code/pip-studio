package com.pip.studio.module.inspiration.model.form.admin;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import lombok.Data;

/** 当前系统策略完整分组保存，不接受版本号或任意作用域。 */
@Data
public class InspirationAdminConfigSaveForm {
    @NotBlank
    @Schema(description = "系统策略类型")
    private String configType;
    @NotNull
    @Min(0)
    @Schema(description = "读取时的档案 ID；默认策略为 0，仅用于并发校验")
    private Long expectedProfileId;
    @NotNull
    @Schema(description = "该策略全部可编辑字段，严格按服务端字段定义提交")
    private JsonNode values;
}
