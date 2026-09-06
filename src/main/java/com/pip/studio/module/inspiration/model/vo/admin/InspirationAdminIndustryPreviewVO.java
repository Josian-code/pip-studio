package com.pip.studio.module.inspiration.model.vo.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 试分类结论及命中依据，不返回研发枚举和算法内部标识。 */
public record InspirationAdminIndustryPreviewVO(
        @Schema(description = "当前自动分类开关") boolean automaticEnabled,
        @Schema(description = "当前最低规则分，0 至 100") int minimumScore,
        @Schema(description = "此次样例实际会归入的行业；不会写入时为空") String selectedIndustry,
        @Schema(description = "未采用或采用结果的运营说明") String message,
        @Schema(description = "按实际采用顺序排列的匹配依据") List<Match> matches
) {
    public record Match(
            @Schema(description = "行业名称") String name,
            @Schema(description = "规则分，非准确率") int score,
            @Schema(description = "命中词") List<String> keywords
    ) { }
}
