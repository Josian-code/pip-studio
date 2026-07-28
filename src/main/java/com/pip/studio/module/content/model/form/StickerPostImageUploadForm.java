package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.web.multipart.MultipartFile;

/**
 * 贴图图片上传请求。
 */
@Data
@Schema(name = "StickerPostImageUploadForm", description = "贴图图片上传请求")
public class StickerPostImageUploadForm {

    @Schema(description = "上传图片")
    private MultipartFile image;
}
