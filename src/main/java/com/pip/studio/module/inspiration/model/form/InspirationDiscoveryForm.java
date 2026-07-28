package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 系统订阅发现查询参数。
 */
@Data
@Schema(name = "InspirationDiscoveryForm", description = "系统订阅发现查询参数")
public class InspirationDiscoveryForm {

    @Schema(description = "关键词")
    private String keyword = "";

    @Schema(description = "平台订阅类型 key")
    private String subscriptionTypeKey = "";

    @Schema(description = "灵感类型：article、social、image、audio、video")
    private String inspirationType = "";

    @Schema(description = "排序：hot、catalog")
    private String sort = "hot";

    @Schema(description = "平台 ID")
    private Long platformId;

    @Schema(description = "页码，从 1 开始")
    private Integer pageNo = 1;

    @Schema(description = "每页数量，最大 50")
    private Integer pageSize = 30;
}
