package com.pip.studio.module.content.service.document;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import org.springframework.stereotype.Component;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 精确文档注册；未知形式、Schema 或子型不能降级到图文。 */
@Component
public class ContentDocumentCodecRegistry {
    private final Map<Key, ContentDocumentCodec> codecs;

    public ContentDocumentCodecRegistry(List<ContentDocumentCodec> implementations) {
        var registered = new HashMap<Key, ContentDocumentCodec>();
        for (var codec : implementations) {
            if (codec.contentType() == null || codec.schemaVersions().isEmpty()
                    || codec.presentationSubtype() == null || codec.contentFormat() == null) {
                throw new IllegalStateException("Invalid content document codec declaration");
            }
            for (Integer version : codec.schemaVersions()) {
                if (version == null || version <= 0
                        || registered.putIfAbsent(new Key(codec.contentType(), version), codec) != null) {
                    throw new IllegalStateException("Duplicate or invalid content document codec registration");
                }
            }
        }
        this.codecs = Map.copyOf(registered);
    }

    /** 只选择已注册组合；空子型仅表示该形式默认，不改写原文档。 */
    public ContentDocumentCodec resolve(ContentDocumentDTO document) {
        var codec = document == null ? null : codecs.get(new Key(document.contentType(), document.schemaVersion()));
        if (codec == null || document.presentationSubtype() != null
                && !Objects.equals(codec.presentationSubtype(), document.presentationSubtype())) {
            throw new BusinessException(Code.CREATIVE_GENERATION_UNSUPPORTED);
        }
        return codec;
    }

    private record Key(CreationContentTypeEnum type, Integer schemaVersion) { }
}
