package com.pip.studio.module.inspiration.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 当前可读灵感引用；不包含全文读取成功、采用证明或输出形式白名单。 */
public record InspirationCreationRefDTO(
        @Schema(description = "归一热点 ID，订阅来源为空") Long hotspotItemId,
        @Schema(description = "已校验的渠道条目 ID") Long channelItemId,
        @Schema(description = "来源标题，不是作品标题") String title,
        @Schema(description = "来源类型，不限制目标内容形式") String inspirationType) {
}
