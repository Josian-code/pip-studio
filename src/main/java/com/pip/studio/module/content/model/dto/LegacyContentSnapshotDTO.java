package com.pip.studio.module.content.model.dto;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import java.util.List;

/** 历史正文的精确快照；原 HTML 只能作为不可信转换输入，不能直接嵌入页面。 */
public record LegacyContentSnapshotDTO(
        Long workspaceId, Long contentItemId, Long contentBodyId, Integer versionNo,
        CreationContentTypeEnum contentType, String contentFormat, String sourceHash,
        String title, String summary, String markdown, String html, String caption, String tagsJson,
        List<LegacyContentImageDTO> images,
        /** 仅供内容 Owner 留存的原样证据，Controller 不返回该字段。 */
        String sourceEvidenceJson,
        /** 待审阅 HTML，图片只有稳定位置标记，没有源地址；仍须前端安全转换。 */
        String conversionHtml,
        /** 原文章封面独立于正文插图顺序，不返回对象路径。 */
        LegacyContentImageDTO cover) {
}
