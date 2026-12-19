package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 设置订阅单条阅读状态请求。
 */
@Data
@Schema(name = "InspirationFollowReadForm", description = "设置订阅单条阅读状态请求")
public class InspirationFollowReadForm {

    @Schema(description = "订阅频道 ID")
    private Long channelId;

    @Schema(description = "渠道条目 ID")
    private Long channelItemId;

    @Schema(description = "传 true 标回未读，默认标为已读")
    private boolean unread;
}
