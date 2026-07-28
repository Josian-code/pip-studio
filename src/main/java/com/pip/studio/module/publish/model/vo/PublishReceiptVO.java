package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 发布回执响应。
 */
@Value
@Builder
@Schema(name = "PublishReceiptVO", description = "发布回执响应")
public class PublishReceiptVO {

    @Schema(description = "发布回执 ID")
    Long publishReceiptId;

    @Schema(description = "发布包 ID")
    Long publishPackageId;

    @Schema(description = "发布尝试 ID")
    Long publishAttemptId;

    @Schema(description = "平台标识")
    String platformKey;

    @Schema(description = "回执类型")
    String receiptType;

    @Schema(description = "外部引用 ID")
    String externalRefId;

    @Schema(description = "外部 URL")
    String externalUrl;

    @Schema(description = "回执状态")
    String status;

    @Schema(description = "回执 JSON")
    String receiptJson;

    @Schema(description = "收到回执时间")
    LocalDateTime receivedTime;
}
