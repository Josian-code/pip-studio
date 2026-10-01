package com.pip.studio.module.inspiration.model.vo;

import com.pip.studio.module.inspiration.model.dto.CreationInspirationSuggestionDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 创作工作区的灵感建议，只返回来源摘要和可解释的匹配理由。 */
public record CreationInspirationSuggestionVO(
        @Schema(description = "订阅条目 ID，十进制字符串") String itemId,
        @Schema(description = "订阅频道名称") String channelName,
        @Schema(description = "来源形式，不限制输出形式") String inspirationType,
        @Schema(description = "来源标题") String title,
        @Schema(description = "基于当前账号画像的建议理由") String reason) {
    /** 将内部只读匹配结果转换为无损 ID 的 HTTP 契约。 */
    public static CreationInspirationSuggestionVO from(CreationInspirationSuggestionDTO value) {
        return new CreationInspirationSuggestionVO(String.valueOf(value.itemId()), value.channelName(),
                value.inspirationType(), value.title(), value.reason());
    }
}
