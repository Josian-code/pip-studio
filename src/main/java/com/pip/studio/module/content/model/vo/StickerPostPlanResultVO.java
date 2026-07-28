package com.pip.studio.module.content.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 贴图规划生成响应。
 */
@Value
@Builder
@Schema(name = "StickerPostPlanResultVO", description = "贴图规划生成响应")
public class StickerPostPlanResultVO {

    Boolean ok;
    JsonNode plan;
    Long commandId;
    Long contentItemId;
    String message;
}
