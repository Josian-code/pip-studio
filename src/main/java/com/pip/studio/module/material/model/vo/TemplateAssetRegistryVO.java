package com.pip.studio.module.material.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 模板资产注册表摘要。
 */
@Value
@Builder
@Schema(name = "TemplateAssetRegistryVO", description = "模板资产注册表摘要")
public class TemplateAssetRegistryVO {

    @Schema(description = "组件数量")
    Integer componentCount;

    @Schema(description = "样式包数量")
    Integer stylePackCount;
}
