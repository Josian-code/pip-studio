package com.pip.studio.module.inspiration.model.vo.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 内容行业目录与词库当前事实。 */
public record InspirationAdminIndustryVO(
        @Schema(description = "行业 ID") Long industryId,
        @Schema(description = "保存并发标识") Long version,
        @Schema(description = "行业名称") String name,
        @Schema(description = "行业说明") String description,
        @Schema(description = "是否启用行业") boolean enabled,
        @Schema(description = "是否在前台显示") boolean visible,
        @Schema(description = "是否为保留的兜底行业") boolean fallback,
        @Schema(description = "前台排序，越小越靠前") int sortOrder,
        @Schema(description = "同分匹配优先级，越大越优先") int matchPriority,
        @Schema(description = "包含关键词") List<String> keywords,
        @Schema(description = "排除关键词") List<String> excludedKeywords,
        @Schema(description = "不能独立触发匹配的歧义词") List<String> ambiguousKeywords
) { }
