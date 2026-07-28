package com.pip.studio.module.admin.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 管理后台热点渠道恢复采集请求。
 */
@Data
@Schema(name = "AdminHotspotChannelRecoveryForm", description = "管理后台热点渠道恢复采集请求")
public class AdminHotspotChannelRecoveryForm {

    @NotBlank
    @Schema(description = "渠道 key", requiredMode = Schema.RequiredMode.REQUIRED)
    private String channelKey;
}
