package com.pip.studio.module.inspiration.model.vo;

import com.pip.studio.module.inspiration.model.dto.CreationHotspotSuggestionDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 已选账号的热点建议；只返回可用于选择的公开摘要和无损身份。 */
public record CreationHotspotSuggestionVO(
        @Schema(description = "公开热点 ID，十进制字符串") String hotspotItemId,
        @Schema(description = "热点标题") String title,
        @Schema(description = "热点来源平台或渠道") String source,
        @Schema(description = "账号方向匹配理由，不代表事实或版权审查") String reason) {
    /** 内部摘要转 HTTP 契约，数据库 Long 不交给 JS Number 往返。 */
    public static CreationHotspotSuggestionVO from(CreationHotspotSuggestionDTO value) {
        return new CreationHotspotSuggestionVO(String.valueOf(value.hotspotItemId()), value.title(),
                value.source(), value.reason());
    }
}
