package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 热点个性化拓展选题选择请求。
 */
@Data
@Schema(name = "HotspotExpansionSelectForm", description = "热点个性化拓展选题选择请求")
public class HotspotExpansionSelectForm {

    @Schema(description = "临时发散 session ID，必填")
    private String sessionId;

    @Schema(description = "临时发散 session 选题包 ID，必填")
    private Long sessionItemId;
}
