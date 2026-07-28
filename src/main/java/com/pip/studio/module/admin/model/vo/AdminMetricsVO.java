package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 管理后台指标响应。
 */
@Value
@Builder
@Schema(name = "AdminMetricsVO", description = "管理后台指标响应")
public class AdminMetricsVO {

    @Schema(description = "用户数")
    Integer users;

    @Schema(description = "公众号账号数")
    Integer accounts;

    @Schema(description = "最近任务数")
    Integer tasks;
}
