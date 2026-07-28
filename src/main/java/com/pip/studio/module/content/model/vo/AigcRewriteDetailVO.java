package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 改写块统计。
 */
@Value
@Builder
@Schema(name = "AigcRewriteDetailVO", description = "AIGC 改写块统计")
public class AigcRewriteDetailVO {

    @Schema(description = "已改写块数")
    Integer rewrittenCount;

    @Schema(description = "总块数")
    Integer totalCount;
}
