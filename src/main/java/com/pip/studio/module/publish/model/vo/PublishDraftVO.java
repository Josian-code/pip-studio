package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 平台草稿响应。
 */
@Value
@Builder
@Schema(name = "PublishDraftVO", description = "平台草稿响应")
public class PublishDraftVO {

    @Schema(description = "平台草稿 ID")
    Long publishDraftId;

    @Schema(description = "发布包 ID")
    Long publishPackageId;

    @Schema(description = "发布尝试 ID")
    Long publishAttemptId;

    @Schema(description = "平台标识")
    String platformKey;

    @Schema(description = "草稿类型")
    String draftType;

    @Schema(description = "外部草稿 ID")
    String externalDraftId;

    @Schema(description = "外部媒体 ID")
    String externalMediaId;

    @Schema(description = "草稿标题")
    String title;

    @Schema(description = "草稿状态")
    String status;

    @Schema(description = "草稿 JSON")
    String draftJson;

    @Schema(description = "外部 URL")
    String externalUrl;

    @Schema(description = "提交时间")
    LocalDateTime submittedTime;

    @Schema(description = "过期时间")
    LocalDateTime expireTime;
}
