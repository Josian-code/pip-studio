package com.pip.studio.module.content.service.document;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import java.util.Set;

/** 文档形式的结构校验；不负责持久化、素材访问、权限或生成。 */
public interface ContentDocumentCodec {
    CreationContentTypeEnum contentType();
    Set<Integer> schemaVersions();
    String presentationSubtype();
    String contentFormat();

    /** 校验原文档，不转换旧 Schema；冻结时核对该形式的成品条件。 */
    void validate(ContentDocumentDTO document, boolean freezing);
}
