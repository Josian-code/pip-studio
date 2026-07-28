package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 管理后台热点渠道响应。
 */
@Value
@Builder
@Schema(name = "AdminChannelVO", description = "管理后台热点渠道响应")
public class AdminChannelVO {

    @Schema(description = "渠道 ID")
    Long id;

    @Schema(description = "渠道名称")
    String name;

    @Schema(description = "来源 key")
    String sourceKey;

    @Schema(description = "是否启用")
    Boolean enabled;

    @Schema(description = "权重")
    Integer weight;

    @Schema(description = "描述")
    String description;
}
