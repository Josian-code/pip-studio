package com.pip.studio.module.material.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 从真实图片字节解码得到的首帧信息，不是客户端声明或完整动画证明。 */
public record MaterialImageInspectionDTO(
        @Schema(description = "实际 MIME：JPEG、PNG 或 GIF") String contentType,
        @Schema(description = "与解码格式对应的小写文件后缀，不带点") String suffix,
        @Schema(description = "实际首帧宽度，单位像素") int width,
        @Schema(description = "实际首帧高度，单位像素") int height) {
}
