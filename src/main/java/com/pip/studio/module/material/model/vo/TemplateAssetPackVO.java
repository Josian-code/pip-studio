package com.pip.studio.module.material.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 模板资产包响应。
 */
@Value
@Builder
@Schema(name = "TemplateAssetPackVO", description = "模板资产包响应")
public class TemplateAssetPackVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "模板资产包")
    JsonNode pack;
}
