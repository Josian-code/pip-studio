package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 发布包详情响应。
 */
@Value
@Builder
@Schema(name = "PublishPackageDetailVO", description = "发布包详情响应")
public class PublishPackageDetailVO {

    @Schema(description = "发布包")
    PublishPackageVO publishPackage;

    @Schema(description = "发布尝试")
    List<PublishAttemptVO> attempts;

    @Schema(description = "平台草稿")
    List<PublishDraftVO> drafts;

    @Schema(description = "发布回执")
    List<PublishReceiptVO> receipts;
}
