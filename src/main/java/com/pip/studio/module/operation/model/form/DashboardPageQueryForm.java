package com.pip.studio.module.operation.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 工作台分页查询参数。
 */
@Data
@Schema(name = "DashboardPageQueryForm", description = "工作台分页查询参数")
public class DashboardPageQueryForm {

    @Schema(description = "每页数量")
    private Integer limit = 10;

    @Schema(description = "起始偏移")
    private Integer offset = 0;

    @Schema(description = "来源筛选")
    private String source = "";
}
