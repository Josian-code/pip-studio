package com.pip.studio.module.content.model.form;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 贴图文案重新生成请求。
 */
@Data
@Schema(name = "StickerPostCopyRegenerateForm", description = "贴图文案重新生成请求")
public class StickerPostCopyRegenerateForm {

    @Schema(description = "重新生成目标")
    private String mode = "all";

    @Schema(description = "当前贴图规划")
    private JsonNode plan;
}
