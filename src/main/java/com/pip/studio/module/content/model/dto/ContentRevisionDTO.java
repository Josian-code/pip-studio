package com.pip.studio.module.content.model.dto;

import com.pip.studio.common.enums.ContentRevisionStatusEnum;
import io.swagger.v3.oas.annotations.media.Schema;

/** 一条中立正文事实，不包含平台投影或费用授权。 */
public record ContentRevisionDTO(
        @Schema(description = "作品 ID") Long contentItemId,
        @Schema(description = "正文 ID") Long contentBodyId,
        @Schema(description = "所属空间") Long workspaceId,
        @Schema(description = "作品创建时选定的社交账号 ID；通用创作为空，不代表当前授权") Long creationAccountId,
        @Schema(description = "作品创建时选定的原社交场景；历史与通用创作可空，不代表当前仍可用") String creationSceneKey,
        @Schema(description = "正文业务版本号，不是 CAS") int versionNo,
        @Schema(description = "正文 CAS，冻结后不会变化") Long bodyVersion,
        @Schema(description = "正文生命周期") ContentRevisionStatusEnum status,
        @Schema(description = "完整原样正文摘要") String bodyHash,
        @Schema(description = "原生成输入版本；手工稿可空") Long briefVersionId,
        @Schema(description = "继续编辑/复制的原正文，可空") Long baseBodyId,
        @Schema(description = "首次冻结前作品头 CAS，可空；不是当前头") Long frozenFromItemVersion,
        @Schema(description = "原正文封装，不是已安全渲染的 HTML") ContentDocumentDTO document,
        @Schema(description = "仅原候选包含生成归因；普通工作稿通过 baseBodyId 保留来源") CreativeCandidateProvenanceDTO generation) {
}
