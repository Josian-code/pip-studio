package com.pip.studio.module.ai.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 文本模型测试配置摘要。
 */
@Value
@Builder
@Schema(name = "ModelProfileTestVO", description = "文本模型测试配置摘要")
public class ModelProfileTestVO {

    @Schema(description = "模型配置 ID")
    String id;

    @Schema(description = "模型配置名称")
    String name;

    @Schema(description = "模型名称")
    String model;
}
