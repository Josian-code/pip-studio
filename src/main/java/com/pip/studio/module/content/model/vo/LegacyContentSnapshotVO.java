package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.LegacyContentSnapshotDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 只返回转换所需正文；不返回原 Prompt、平台回执载荷或账号凭据，不主动解析媒体链接。 */
public record LegacyContentSnapshotVO(
        String workspaceId, String contentItemId, String contentBodyId, Integer versionNo,
        String contentType, String contentFormat, String sourceHash, String title, String summary,
        String markdown,
        @Schema(description = "不可信历史 HTML，只能解析转换，禁止直接 v-html") String html,
        String caption, String tagsJson, List<LegacyImageVO> images,
        @Schema(description = "待安全转换的历史正文，原图只有位置标记，不可直接渲染") String conversionHtml,
        @Schema(description = "独立原封面及归档资格，不占正文插图位置") LegacyImageVO cover) {
    /** 原图位置和归档资格，不返回旧对象路径或 Prompt。 */
    public record LegacyImageVO(int position, String assetId, String sourceHash, String fileName, String issue) {
    }
    /** 显式转换字符串 ID，避免浏览器整数精度丢失。 */
    public static LegacyContentSnapshotVO from(LegacyContentSnapshotDTO value) {
        return new LegacyContentSnapshotVO(value.workspaceId().toString(), value.contentItemId().toString(),
                value.contentBodyId().toString(), value.versionNo(), value.contentType().getValue(),
                value.contentFormat(), value.sourceHash(), value.title(), value.summary(), value.markdown(),
                value.html(), value.caption(), value.tagsJson(), value.images().stream().map(image ->
                new LegacyImageVO(image.position(), image.assetId() == null ? null : image.assetId().toString(),
                        image.sourceHash(), image.fileName(), image.issue())).toList(), value.conversionHtml(),
                value.cover() == null ? null : new LegacyImageVO(0,
                        value.cover().assetId() == null ? null : value.cover().assetId().toString(),
                        value.cover().sourceHash(), value.cover().fileName(), value.cover().issue()));
    }
}
