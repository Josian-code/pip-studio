package com.pip.studio.module.content.model.dto;

/** Command和Job仅保留不可变输入身份，不包含原文、提示词或参考对象Key。 */
public record ContentImageEditReferenceDTO(Long inputId, String inputHash, Long contentItemId,
        Long baseBodyId, Long baseItemVersion, Long baseBodyVersion, String baseBodyHash, String imageInputHash) {
    /** 从经过严格读回的输入派生确认作用域，不重新冻结任何业务值。 */
    public static ContentImageEditReferenceDTO from(ContentImageEditInputSnapshotDTO snapshot) {
        var input = snapshot.input();
        return new ContentImageEditReferenceDTO(snapshot.inputId(), snapshot.inputHash(), input.contentItemId(),
                input.baseBodyId(), input.baseItemVersion(), input.baseBodyVersion(), input.baseBodyHash(), input.imageInputHash());
    }
}
