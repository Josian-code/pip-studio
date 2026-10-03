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

    /**
     * 当前版本是否允许以该文档创建中立作品工作区。
     * Codec 可以先为未来媒体格式保留结构契约，但不能因此声明已有生产能力。
     */
    default boolean supportsCreationWorkspace() {
        return false;
    }
}
