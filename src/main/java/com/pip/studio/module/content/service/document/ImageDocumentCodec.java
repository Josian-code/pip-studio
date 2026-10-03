package com.pip.studio.module.content.service.document;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import org.springframework.stereotype.Component;
import java.util.HashMap;
import java.util.Set;

/** 图片组原件的结构校验；不把临时 URL 或规划数据当真实图片。 */
@Component
public class ImageDocumentCodec implements ContentDocumentCodec {
    /** 不可变图片首帧像素上限，与素材 Owner 一致。 */
    private static final long MAX_IMAGE_PIXELS = 16_000_000L;
    @Override public CreationContentTypeEnum contentType() { return CreationContentTypeEnum.IMAGE; }
    @Override public Set<Integer> schemaVersions() { return Set.of(4); }
    @Override public String presentationSubtype() { return "imageGallery"; }
    @Override public String contentFormat() { return "neutralImageJson"; }
    @Override public boolean supportsCreationWorkspace() { return true; }

    @Override
    public void validate(ContentDocumentDTO document, boolean freezing) {
        if (document.richText() != null || !document.markdown().isEmpty()
                || freezing && (document.title().isBlank() || document.media().isEmpty())) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID, "图片成品需要标题和至少一张原图");
        }
        var evidence = new HashMap<Long, ContentDocumentDTO.ImageEvidence>();
        for (var ref : document.media()) {
            if (ref.role() != ContentMediaRoleEnum.GALLERY
                    || (long) ref.image().width() * ref.image().height() > MAX_IMAGE_PIXELS) {
                throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            }
            var previous = evidence.putIfAbsent(ref.assetId(), ref.image());
            if (previous != null && !previous.equals(ref.image())) {
                throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            }
        }
    }
}
