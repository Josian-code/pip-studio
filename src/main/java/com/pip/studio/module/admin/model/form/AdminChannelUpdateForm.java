package com.pip.studio.module.admin.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 管理后台热点渠道更新请求。
 */
@Data
@Schema(name = "AdminChannelUpdateForm", description = "管理后台热点渠道更新请求")
public class AdminChannelUpdateForm {

    @Schema(description = "是否启用")
    private Boolean enabled;

    @Schema(description = "渠道权重")
    private Integer weight;

    @Schema(description = "渠道描述")
    private String description;
}
