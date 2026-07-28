package com.pip.studio.module.admin.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 管理后台热点失败证据离线回放请求。
 */
@Data
@Schema(name = "AdminHotspotFailureReplayForm", description = "管理后台热点失败证据离线回放请求")
public class AdminHotspotFailureReplayForm {

    @NotNull
    @Schema(description = "包含失败证据的采集记录 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long collectRecordId;

    @Schema(description = "解析器版本，默认 current")
    private String parserVersion;
}
