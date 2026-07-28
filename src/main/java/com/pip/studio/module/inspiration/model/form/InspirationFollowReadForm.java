package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 推进订阅频道已读游标请求。
 */
@Data
@Schema(name = "InspirationFollowReadForm", description = "推进订阅频道已读游标请求")
public class InspirationFollowReadForm {

    @Schema(description = "订阅频道 ID")
    private Long channelId;

    @Schema(description = "已读到的渠道条目 ID")
    private Long channelItemId;
}
