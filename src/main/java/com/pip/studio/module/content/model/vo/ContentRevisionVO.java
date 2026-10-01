package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.ContentRevisionDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 精确正文版本，不暴露持久化元数据、原 Prompt 或平台凭据。 */
public record ContentRevisionVO(
        @Schema(description = "作品 ID，十进制字符串") String contentItemId,
        @Schema(description = "正文 ID，十进制字符串") String contentBodyId,
        @Schema(description = "空间 ID，十进制字符串") String workspaceId,
        @Schema(description = "作品创建时选定的社交账号 ID，十进制字符串；通用创作为空，不代表当前授权") String creationAccountId,
        @Schema(description = "作品创建时选定的原社交场景；历史与通用创作可空，不代表当前仍可用") String creationSceneKey,
        @Schema(description = "正文业务版本号，integer；不是 CAS") int versionNo,
        @Schema(description = "正文 CAS，十进制字符串") String bodyVersion,
        @Schema(description = "working/frozen/candidate/superseded；不是平台发布状态") String status,
        @Schema(description = "原样完整正文的 SHA-256，不是跨作品重复指纹") String bodyHash,
        @Schema(description = "原生成输入版本 ID，可空；十进制字符串") String briefVersionId,
        @Schema(description = "继续编辑或复制的原正文 ID，可空；十进制字符串") String baseBodyId,
        @Schema(description = "首次冻结前作品头 CAS，可空；不是当前头，十进制字符串") String frozenFromItemVersion,
        @Schema(description = "中立正文，不是可直接发送的平台载荷") ContentDocumentVO document,
        @Schema(description = "仅原生成候选具有归因；其他正文通过 baseBodyId 追溯") CreativeCandidateProvenanceVO generation) {
    /** 显式投影原正文事实，不补当前默认值或改写 Markdown。 */
    public static ContentRevisionVO from(ContentRevisionDTO dto) {
        return new ContentRevisionVO(dto.contentItemId().toString(), dto.contentBodyId().toString(),
                dto.workspaceId().toString(), dto.creationAccountId() == null ? null : dto.creationAccountId().toString(),
                dto.creationSceneKey(),
                dto.versionNo(), dto.bodyVersion().toString(), dto.status().getValue(),
                dto.bodyHash(), dto.briefVersionId() == null ? null : dto.briefVersionId().toString(),
                dto.baseBodyId() == null ? null : dto.baseBodyId().toString(),
                dto.frozenFromItemVersion() == null ? null : dto.frozenFromItemVersion().toString(),
                ContentDocumentVO.from(dto.document()), CreativeCandidateProvenanceVO.from(dto.generation()));
    }
}
