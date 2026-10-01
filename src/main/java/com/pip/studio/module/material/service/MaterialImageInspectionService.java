package com.pip.studio.module.material.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.material.model.dto.MaterialImageInspectionDTO;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Locale;

/** 复用 JDK ImageIO 的有界图片检查；不写文件、不裁切、不转码，不另建图片解析器。 */
@Service
public class MaterialImageInspectionService {
    /** 来源图片与中立创作图片的单文件上限，单位字节。 */
    public static final int MAX_IMAGE_BYTES = 10_000_000;
    /** 首帧解码上限，单位像素；不是动画总帧数或总像素验收。 */
    public static final long MAX_IMAGE_PIXELS = 16_000_000;

    /**
     * 解码图片首帧，检查真实格式与画布体量；保留原始字节，不将检查当成 OCR 或动画校验。
     *
     * @param bytes 已有界读入的 JPEG、PNG 或 GIF 字节
     * @return 首帧 MIME、后缀和尺寸；未知/无效格式拒绝，不静默转换
     */
    public MaterialImageInspectionDTO inspect(byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_IMAGE_BYTES) {
            throw new BusinessException(Code.CREATIVE_SOURCE_LIMIT_EXCEEDED);
        }
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
            }
            var reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                String mime = switch (format) {
                    case "jpeg", "jpg" -> "image/jpeg";
                    case "png" -> "image/png";
                    case "gif" -> "image/gif";
                    default -> throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
                };
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || (long) width * height > MAX_IMAGE_PIXELS) {
                    throw new BusinessException(Code.CREATIVE_SOURCE_LIMIT_EXCEEDED);
                }
                var image = reader.read(0);
                if (image == null || image.getWidth() != width || image.getHeight() != height) {
                    if (image != null) image.flush();
                    throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
                }
                image.flush();
                return new MaterialImageInspectionDTO(mime, "image/jpeg".equals(mime) ? "jpg" : format, width, height);
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException exception) {
            throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
        }
    }
}
