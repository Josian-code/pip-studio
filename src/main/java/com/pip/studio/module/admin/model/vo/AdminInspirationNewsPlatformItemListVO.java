package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 灵感管理资讯选题平台热点数据列表响应。
 */
@Value
@Builder
@Schema(name = "AdminInspirationNewsPlatformItemListVO", description = "灵感管理资讯选题平台热点数据列表响应")
public class AdminInspirationNewsPlatformItemListVO {

    @Schema(description = "热点数据列表")
    List<AdminInspirationNewsPlatformItemVO> items;

    @Schema(description = "总数")
    Long total;

    @Schema(description = "页大小")
    Integer limit;

    @Schema(description = "偏移量")
    Integer offset;
}
