package com.pip.studio.module.operation.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 工作台灵感分页响应。
 */
@Value
@Builder
@Schema(name = "DashboardIdeasPageVO", description = "工作台灵感分页响应")
public class DashboardIdeasPageVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "灵感条目")
    JsonNode items;

    @Schema(description = "热点条目")
    JsonNode hotspots;

    @Schema(description = "灵感条目别名")
    JsonNode ideas;

    @Schema(description = "来源渠道")
    JsonNode channels;

    @Schema(description = "热点库存")
    JsonNode hotspotInventory;

    @Schema(description = "分页信息")
    JsonNode pagination;
}
