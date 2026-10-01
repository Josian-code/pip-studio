package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.CreativeImageCanvasDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** 本次创作可选画布；冻结及发布准备仍会重新检查当前条件。 */
public record CreativeImageCanvasesVO(
        @Schema(description = "可报价且满足当前场景已知媒体尺寸的画布") List<CanvasVO> options) {
    public static CreativeImageCanvasesVO from(List<CreativeImageCanvasDTO> values) {
        return new CreativeImageCanvasesVO(values.stream()
                .map(value -> new CanvasVO(value.widthPx(), value.heightPx())).toList());
    }

    public record CanvasVO(int widthPx, int heightPx) {
    }
}
