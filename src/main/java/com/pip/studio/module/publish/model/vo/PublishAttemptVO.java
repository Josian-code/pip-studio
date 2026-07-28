package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 发布尝试响应。
 */
@Value
@Builder
@Schema(name = "PublishAttemptVO", description = "发布尝试响应")
public class PublishAttemptVO {

    @Schema(description = "发布尝试 ID")
    Long publishAttemptId;

    @Schema(description = "发布包 ID")
    Long publishPackageId;

    @Schema(description = "适配器标识")
    String adapterKey;

    @Schema(description = "动作类型")
    String actionType;

    @Schema(description = "尝试状态")
    String status;

    @Schema(description = "失败分类")
    String failureCategory;

    @Schema(description = "错误码")
    String errorCode;

    @Schema(description = "错误说明")
    String errorMessage;

    @Schema(description = "外部引用 ID")
    String externalRefId;

    @Schema(description = "开始时间")
    LocalDateTime startedTime;

    @Schema(description = "完成时间")
    LocalDateTime finishedTime;
}
