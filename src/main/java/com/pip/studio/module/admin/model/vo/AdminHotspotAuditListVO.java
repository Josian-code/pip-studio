package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 管理后台热点审计列表响应。
 */
@Value
@Builder
@Schema(name = "AdminHotspotAuditListVO", description = "管理后台热点审计列表响应")
public class AdminHotspotAuditListVO {

    @Schema(description = "审计明细列表")
    List<AdminHotspotAuditVO> items;

    @Schema(description = "总数")
    Long total;

    @Schema(description = "页大小")
    Integer limit;

    @Schema(description = "偏移量")
    Integer offset;
}
