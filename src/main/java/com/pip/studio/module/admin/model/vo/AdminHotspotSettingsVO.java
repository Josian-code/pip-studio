package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 管理后台热点设置响应。
 */
@Value
@Builder
@Schema(name = "AdminHotspotSettingsVO", description = "管理后台热点设置响应")
public class AdminHotspotSettingsVO {

    @Schema(description = "每批热点数量")
    Integer batchSize;

    @Schema(description = "国内热点数量")
    Integer domesticLimit;

    @Schema(description = "国际热点数量")
    Integer internationalLimit;
}
