package com.pip.studio.module.material.model.dto;

/**
 * 可选图片 OCR 结果。默认实现可以明确返回 unavailable，不得用占位文字冒充识别结果。
 *
 * @param available  是否取得 OCR 结果
 * @param text       实际识别出的文字
 * @param provider   识别提供方
 * @param message    不可用或失败原因
 */
public record MaterialImageOcrResult(boolean available, String text, String provider, String message) {
    public MaterialImageOcrResult {
        text = text == null ? "" : text;
        provider = provider == null ? "" : provider;
        message = message == null ? "" : message;
    }

    public static MaterialImageOcrResult unavailable(String message) {
        return new MaterialImageOcrResult(false, "", "", message);
    }
}
