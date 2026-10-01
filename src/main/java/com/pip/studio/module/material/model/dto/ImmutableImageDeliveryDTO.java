package com.pip.studio.module.material.model.dto;

import java.nio.file.Path;

/** 已核对原图片字节的短期交付文件；只在执行器进程内使用，禁止持久化或返回前台。 */
public record ImmutableImageDeliveryDTO(ImmutableImageRefDTO image, Path path) {
}
