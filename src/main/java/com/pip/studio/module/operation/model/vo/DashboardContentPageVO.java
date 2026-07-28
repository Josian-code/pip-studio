package com.pip.studio.module.operation.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 工作台内容分页响应。
 */
@Value
@Builder
@Schema(name = "DashboardContentPageVO", description = "工作台内容分页响应")
public class DashboardContentPageVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "内容条目")
    JsonNode items;

    @Schema(description = "分页信息")
    JsonNode pagination;
}
