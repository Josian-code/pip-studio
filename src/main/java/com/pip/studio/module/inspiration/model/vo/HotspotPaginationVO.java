package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 热点列表分页。
 */
@Value
@Builder
@Schema(name = "HotspotPaginationVO", description = "热点列表分页")
public class HotspotPaginationVO {

    @Schema(description = "每页数量")
    Integer limit;

    @Schema(description = "起始偏移")
    Integer offset;

    @Schema(description = "总数")
    Integer total;

    @Schema(description = "下一页偏移")
    Integer nextOffset;

    @Schema(description = "是否还有更多")
    Boolean hasMore;
}
