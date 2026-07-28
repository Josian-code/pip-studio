package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 贴图创建页上下文查询参数。
 */
@Data
@Schema(name = "StickerPostContextQueryForm", description = "贴图创建页上下文查询参数")
public class StickerPostContextQueryForm {

    @Schema(description = "预选热点 ID")
    private String hotspotId = "";
}
