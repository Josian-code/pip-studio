package com.pip.studio.module.content.service.document;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import org.springframework.stereotype.Component;

import java.util.Set;

/** 视频真实成品文档校验；脚本或分镜没有媒体证据时不能冻结。 */
@Component
public class VideoDocumentCodec implements ContentDocumentCodec {
    @Override public CreationContentTypeEnum contentType() { return CreationContentTypeEnum.VIDEO; }
    @Override public Set<Integer> schemaVersions() { return Set.of(5); }
    @Override public String presentationSubtype() { return "video"; }
    @Override public String contentFormat() { return "neutralVideoJson"; }

    @Override
    public void validate(ContentDocumentDTO document, boolean freezing) {
        if (document.richText() != null || !document.markdown().isEmpty() || !document.media().isEmpty()
                || document.mediaAssets().isEmpty()) {
            throw new com.pip.studio.common.exception.BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        for (var asset : document.mediaAssets()) {
            if (!"video".equals(asset.contentType()) || asset.width() == null || asset.width() <= 0
                    || asset.height() == null || asset.height() <= 0) {
                throw new com.pip.studio.common.exception.BusinessException(Code.CONTENT_REVISION_INVALID);
            }
        }
        if (freezing && document.title().isBlank()) {
            throw new com.pip.studio.common.exception.BusinessException(Code.CONTENT_REVISION_INVALID,
                    "视频成品需要标题");
        }
    }
}
