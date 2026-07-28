package com.pip.studio.module.operation.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 工作台提醒中心响应。
 */
@Value
@Builder
@Schema(name = "DashboardAlertsVO", description = "工作台提醒中心响应")
public class DashboardAlertsVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "提醒条目")
    JsonNode items;

    @Schema(description = "提醒数量")
    Integer count;

    @Schema(description = "当前用户")
    JsonNode user;

    @Schema(description = "当前账号")
    JsonNode account;
}
