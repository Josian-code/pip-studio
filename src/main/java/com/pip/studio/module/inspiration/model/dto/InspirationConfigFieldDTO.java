package com.pip.studio.module.inspiration.model.dto;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;

/** 系统策略字段定义，前后台共用类型、边界和默认值。 */
public record InspirationConfigFieldDTO(
        @Schema(description = "配置字段路径，以点分隔") String path,
        @Schema(description = "表单分组") String group,
        @Schema(description = "字段名称，含单位") String label,
        @Schema(description = "面向运营的用途、调整影响和生效边界") String description,
        @Schema(description = "integer、boolean 或 integerList") String type,
        @Schema(description = "运行时默认值") JsonNode defaultValue,
        @Schema(description = "整数或数组元素下限") int min,
        @Schema(description = "整数或数组元素上限") int max
) {
}
