package com.pip.studio.module.admin.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 管理后台热点渠道 Feed 解析策略回退请求。
 */
@Data
@Schema(name = "AdminHotspotParserRollbackForm", description = "管理后台热点渠道 Feed 解析策略回退请求")
public class AdminHotspotParserRollbackForm {

    @NotNull
    @Schema(description = "渠道 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long channelId;
}
