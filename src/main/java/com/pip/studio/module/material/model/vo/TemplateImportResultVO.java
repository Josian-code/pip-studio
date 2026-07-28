package com.pip.studio.module.material.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 模板导入或重建结果响应。
 */
@Value
@Builder
@Schema(name = "TemplateImportResultVO", description = "模板导入或重建结果响应")
public class TemplateImportResultVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "提示文案")
    String message;

    @Schema(description = "刷新后的模板库")
    TemplateLibraryVO library;

    @Schema(description = "模板资产 manifest")
    JsonNode manifest;

    @Schema(description = "模板资产包")
    JsonNode pack;

    @Schema(description = "模板资产包列表")
    JsonNode packs;
}
