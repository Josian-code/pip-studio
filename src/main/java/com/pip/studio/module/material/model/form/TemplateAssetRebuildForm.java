package com.pip.studio.module.material.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 模板资产重建请求。
 */
@Data
@Schema(name = "TemplateAssetRebuildForm", description = "模板资产重建请求")
public class TemplateAssetRebuildForm {

    @Schema(description = "模板 key，为空时重建全部")
    private String templateKey;

    @Schema(description = "重建模式")
    private String mode;
}
