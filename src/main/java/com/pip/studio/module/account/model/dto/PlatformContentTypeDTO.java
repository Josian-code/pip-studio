package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 平台真实场景声明的成品形式；不表示已有适配器、授权或发送资格。 */
public record PlatformContentTypeDTO(
        @Schema(description = "发布目录的稳定平台键") String platformKey,
        @Schema(description = "已登记场景的成品形式") String contentType) {}
