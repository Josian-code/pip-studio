package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 灵感管理资讯选题基础配置版本。
 */
@Value
@Builder
@Schema(name = "AdminInspirationNewsConfigProfileVO", description = "灵感管理资讯选题基础配置版本")
public class AdminInspirationNewsConfigProfileVO {

    @Schema(description = "配置版本 ID")
    Long profileId;

    @Schema(description = "配置类型")
    String configType;

    @Schema(description = "配置版本号")
    String configVersion;

    @Schema(description = "配置状态：draft、published、archived")
    String status;

    @Schema(description = "配置标题")
    String title;

    @Schema(description = "配置摘要")
    String summary;

    @Schema(description = "配置 JSON")
    String configJson;

    @Schema(description = "影响预览 JSON")
    String impactPreviewJson;

    @Schema(description = "变更原因")
    String changeReason;

    @Schema(description = "发布时间")
    LocalDateTime publishedTime;

    @Schema(description = "归档时间")
    LocalDateTime archivedTime;

    @Schema(description = "最近操作用户 ID")
    Long operatorUserId;

    @Schema(description = "创建时间")
    LocalDateTime createTime;

    @Schema(description = "更新时间")
    LocalDateTime updateTime;
}
