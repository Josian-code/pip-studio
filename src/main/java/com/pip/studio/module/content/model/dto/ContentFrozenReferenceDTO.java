package com.pip.studio.module.content.model.dto;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;

/** 内容 Owner 校验后的冻结引用，不含正文或授权，不证明跨作品精确重复检测完成。 */
public record ContentFrozenReferenceDTO(
        @Schema(description = "所属空间") Long workspaceId,
        @Schema(description = "原作品") Long contentItemId,
        @Schema(description = "精确冻结正文") Long contentBodyId,
        @Schema(description = "正文原样摘要") String bodyHash,
        @Schema(description = "作品分发身份，普通编辑和复制继承") Long distributionIdentity,
        @Schema(description = "冻结正文的输出形式") CreationContentTypeEnum contentType,
        @Schema(description = "冻结正文表现子型，可空") String presentationSubtype) {
}
