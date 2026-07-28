package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 管理后台热点行业人工修正响应。
 */
@Value
@Builder
@Schema(name = "AdminHotspotIndustryCorrectionVO", description = "管理后台热点行业人工修正响应")
public class AdminHotspotIndustryCorrectionVO {

    @Schema(description = "操作提示")
    String message;

    @Schema(description = "热点条目 ID")
    Long itemId;

    @Schema(description = "修正后的行业列表")
    List<Industry> industries;

    @Schema(description = "Command ID")
    Long commandId;

    @Schema(description = "Command 状态")
    String commandStatus;

    @Schema(description = "链路追踪 ID")
    String traceId;

    /**
     * 热点行业修正结果。
     */
    @Value
    @Builder
    @Schema(name = "AdminHotspotIndustryCorrectionIndustryVO", description = "热点行业修正结果")
    public static class Industry {

        @Schema(description = "行业 key")
        String key;

        @Schema(description = "行业名称")
        String label;

        @Schema(description = "置信度")
        Double confidence;

        @Schema(description = "分类证据")
        String evidence;

        @Schema(description = "分类器版本")
        String classifierVersion;

        @Schema(description = "分类来源")
        String classifiedBy;

        @Schema(description = "是否人工修正")
        Boolean manualCorrected;
    }
}
