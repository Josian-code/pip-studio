package com.pip.studio.module.material.model.dto;

/**
 * 单张正文配图生成结果。
 *
 * @param imageId 配图 ID
 * @param status  生成状态
 * @param url     图片地址
 * @param alt     图片 alt
 * @param caption 图注
 * @param message 失败或提示文案
 */
public record InlineImageGenerationItem(
        String imageId,
        String status,
        String url,
        String alt,
        String caption,
        String message
) {

    public InlineImageGenerationItem {
        imageId = stringValue(imageId);
        status = stringValue(status);
        url = stringValue(url);
        alt = stringValue(alt);
        caption = stringValue(caption);
        message = stringValue(message);
    }

    private static String stringValue(String value) {
        return value == null ? "" : value;
    }
}
