package com.pip.studio.module.content.service.document;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.service.ContentRichTextService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** 图文历史 Markdown 与富文本校验，保持 Schema 1/2/3 和媒体顺序语义。 */
@Component
@RequiredArgsConstructor
public class ArticleDocumentCodec implements ContentDocumentCodec {
    /** 不可变图片首帧像素上限，与素材 Owner 一致。 */
    private static final long MAX_IMAGE_PIXELS = 16_000_000L;
    private final ContentRichTextService richTextService;

    @Override public CreationContentTypeEnum contentType() { return CreationContentTypeEnum.ARTICLE; }
    @Override public Set<Integer> schemaVersions() { return Set.of(1, 2, 3); }
    @Override public String presentationSubtype() { return "richArticle"; }
    @Override public String contentFormat() { return "neutralArticleJson"; }
    @Override public boolean supportsCreationWorkspace() { return true; }

    @Override
    public void validate(ContentDocumentDTO document, boolean freezing) {
        boolean allowImages = Objects.equals(document.schemaVersion(), 3);
        if (!allowImages && !document.media().isEmpty()) {
            throw new BusinessException(Code.CONTENT_REVISION_MEDIA_UNSUPPORTED);
        }
        boolean hasBody;
        if (Objects.equals(document.schemaVersion(), 1)) {
            if (document.richText() != null) throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            hasBody = !document.markdown().isBlank();
        } else {
            if (!document.markdown().isEmpty()) throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            var inspection = richTextService.inspect(document.richText(), allowImages);
            hasBody = inspection.hasBody();
            if (allowImages) validateMedia(document, inspection.imageIds());
        }
        if (freezing && (document.title().isBlank() || !hasBody)) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID, "请补齐标题和正文后冻结版本");
        }
    }

    /** 正文清单按引用顺序排列，末项可为封面；相同资产的证据必须相同。 */
    private void validateMedia(ContentDocumentDTO document, List<Long> imageIds) {
        var media = document.media();
        if (media.size() != imageIds.size() && media.size() != imageIds.size() + 1) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        var evidence = new HashMap<Long, ContentDocumentDTO.ImageEvidence>();
        for (int index = 0; index < media.size(); index++) {
            var ref = media.get(index);
            boolean inline = index < imageIds.size();
            if (ref.role() != (inline ? ContentMediaRoleEnum.INLINE : ContentMediaRoleEnum.COVER)
                    || inline && !Objects.equals(imageIds.get(index), ref.assetId())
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
