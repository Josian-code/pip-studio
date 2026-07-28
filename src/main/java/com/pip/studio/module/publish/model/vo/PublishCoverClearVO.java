package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 发布封面清空响应。
 */
@Value
@Builder
@Schema(name = "PublishCoverClearVO", description = "发布封面清空响应")
public class PublishCoverClearVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "提示文案")
    String message;

    @Schema(description = "封面访问地址")
    String coverUrl;
}
