package com.pip.studio.module.material.model.dto;

import java.util.List;

/**
 * 正文配图生成结果快照。
 *
 * @param status      当前状态
 * @param planned     规划图片数量
 * @param generated   已生成数量
 * @param failed      失败数量
 * @param items       配图结果项
 * @param message     状态文案
 * @param htmlContent 当前 HTML 正文
 */
public record InlineImageGenerationResult(
        String status,
        int planned,
        int generated,
        int failed,
        List<InlineImageGenerationItem> items,
        String message,
        String htmlContent
) {

    public InlineImageGenerationResult {
        status = stringValue(status);
        items = items == null ? List.of() : List.copyOf(items);
        message = stringValue(message);
        htmlContent = stringValue(htmlContent);
    }

    private static String stringValue(String value) {
        return value == null ? "" : value;
    }
}
