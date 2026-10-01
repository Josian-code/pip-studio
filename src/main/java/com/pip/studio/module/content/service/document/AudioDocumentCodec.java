package com.pip.studio.module.content.service.document;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import org.springframework.stereotype.Component;

import java.util.Set;

/** 音频真实成品文档校验；只有文稿没有音频资产时不能冻结。 */
@Component
public class AudioDocumentCodec implements ContentDocumentCodec {
    @Override public CreationContentTypeEnum contentType() { return CreationContentTypeEnum.AUDIO; }
    @Override public Set<Integer> schemaVersions() { return Set.of(6); }
    @Override public String presentationSubtype() { return "audio"; }
    @Override public String contentFormat() { return "neutralAudioJson"; }

    @Override
    public void validate(ContentDocumentDTO document, boolean freezing) {
        if (document.richText() != null || !document.markdown().isEmpty() || !document.media().isEmpty()
                || document.mediaAssets().isEmpty()) {
            throw new com.pip.studio.common.exception.BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        for (var asset : document.mediaAssets()) {
            if (!"audio".equals(asset.contentType()) || asset.durationMillis() <= 0) {
                throw new com.pip.studio.common.exception.BusinessException(Code.CONTENT_REVISION_INVALID);
            }
        }
        if (freezing && document.title().isBlank()) {
            throw new com.pip.studio.common.exception.BusinessException(Code.CONTENT_REVISION_INVALID,
                    "音频成品需要标题");
        }
    }
}
