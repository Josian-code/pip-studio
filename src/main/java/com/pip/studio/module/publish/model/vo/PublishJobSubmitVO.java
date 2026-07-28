package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 发布任务提交响应。
 */
@Value
@Builder
@Schema(name = "PublishJobSubmitVO", description = "发布任务提交响应")
public class PublishJobSubmitVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "提示文案")
    String message;

    @Schema(description = "任务 ID")
    Long taskId;

    @Schema(description = "发布包 ID")
    Long publishPackageId;
}
