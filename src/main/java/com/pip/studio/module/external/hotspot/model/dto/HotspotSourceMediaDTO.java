package com.pip.studio.module.external.hotspot.model.dto;

import com.pip.studio.common.util.JsonPayloads;

/**
 * 来源条目的结构化媒体或附件信息。
 *
 * @param type            媒体类型：image / video / audio / file
 * @param sourceUrl       来源地址
 * @param source          媒体来源或提取方式
 * @param mimeType        MIME 类型
 * @param title           媒体标题
 * @param sizeBytes       文件大小，未知时为 0
 * @param durationSeconds 时长秒数，未知时为 0
 * @param width           宽度，未知时为 0
 * @param height          高度，未知时为 0
 */
public record HotspotSourceMediaDTO(
        String type,
        String sourceUrl,
        String source,
        String mimeType,
        String title,
        long sizeBytes,
        long durationSeconds,
        int width,
        int height
) {

    public HotspotSourceMediaDTO {
        type = JsonPayloads.blankDefault(type, "file");
        sourceUrl = JsonPayloads.valueOrEmpty(sourceUrl);
        source = JsonPayloads.valueOrEmpty(source);
        mimeType = JsonPayloads.valueOrEmpty(mimeType);
        title = JsonPayloads.valueOrEmpty(title);
        sizeBytes = Math.max(0L, sizeBytes);
        durationSeconds = Math.max(0L, durationSeconds);
        width = Math.max(0, width);
        height = Math.max(0, height);
    }
}
