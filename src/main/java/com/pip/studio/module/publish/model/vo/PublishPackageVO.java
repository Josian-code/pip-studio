package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 发布包响应。
 */
@Value
@Builder
@Schema(name = "PublishPackageVO", description = "发布包响应")
public class PublishPackageVO {

    @Schema(description = "发布包 ID")
    Long publishPackageId;

    @Schema(description = "工作空间 ID")
    Long workspaceId;

    @Schema(description = "内容资产 ID")
    Long contentItemId;

    @Schema(description = "平台账号 ID")
    Long platformAccountId;

    @Schema(description = "Command ID")
    Long commandId;

    @Schema(description = "Job ID")
    Long jobId;

    @Schema(description = "发布包类型")
    String packageType;

    @Schema(description = "平台标识")
    String platformKey;

    @Schema(description = "内容类型")
    String contentType;

    @Schema(description = "发布包标题")
    String title;

    @Schema(description = "发布包状态")
    String status;

    @Schema(description = "幂等键")
    String idempotencyKey;

    @Schema(description = "发布包 Payload JSON")
    String packageJson;

    @Schema(description = "追踪 ID")
    String traceId;

    @Schema(description = "创建时间")
    LocalDateTime createTime;

    @Schema(description = "更新时间")
    LocalDateTime updateTime;
}
