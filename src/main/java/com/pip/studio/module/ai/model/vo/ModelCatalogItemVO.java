package com.pip.studio.module.ai.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 可选模型列表项。
 */
@Value
@Builder
@Schema(name = "ModelCatalogItemVO", description = "可选模型列表项")
public class ModelCatalogItemVO {

    @Schema(description = "模型 ID")
    String id;

    @Schema(description = "模型归属方")
    String ownedBy;
}
