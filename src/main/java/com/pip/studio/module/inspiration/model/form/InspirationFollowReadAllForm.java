package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 标记订阅频道全部已读请求。
 */
@Data
@Schema(name = "InspirationFollowReadAllForm", description = "标记订阅频道全部已读请求")
public class InspirationFollowReadAllForm {

    @Schema(description = "订阅频道 ID；不传时标记当前用户的全部订阅频道")
    private Long channelId;
}
