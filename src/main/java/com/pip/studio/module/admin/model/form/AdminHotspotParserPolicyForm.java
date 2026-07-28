package com.pip.studio.module.admin.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 管理后台热点渠道 Feed 解析策略更新请求。
 */
@Data
@Schema(name = "AdminHotspotParserPolicyForm", description = "管理后台热点渠道 Feed 解析策略更新请求")
public class AdminHotspotParserPolicyForm {

    @NotNull
    @Schema(description = "渠道 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long channelId;

    @NotBlank
    @Schema(description = "主解析器：rome、feedparser、legacy-dom", requiredMode = Schema.RequiredMode.REQUIRED)
    private String primaryEngine;

    @NotBlank
    @Schema(description = "失败回退解析器：rome、feedparser、legacy-dom、none", requiredMode = Schema.RequiredMode.REQUIRED)
    private String fallbackEngine;

    @NotBlank
    @Schema(description = "影子解析器：rome、feedparser、legacy-dom、none", requiredMode = Schema.RequiredMode.REQUIRED)
    private String shadowEngine;
}
