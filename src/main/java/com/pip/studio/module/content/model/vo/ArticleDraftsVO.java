package com.pip.studio.module.content.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 文章草稿箱响应。
 */
@Value
@Builder
@Schema(name = "ArticleDraftsVO", description = "文章草稿箱响应")
public class ArticleDraftsVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "会话摘要")
    JsonNode session;

    @Schema(description = "当前账号")
    JsonNode account;

    @Schema(description = "文章草稿列表")
    List<ArticleWorkspaceItemVO> drafts;

    @Schema(description = "草稿额度")
    ArticleDraftQuotaVO draftQuota;

    @Schema(description = "提示文案")
    String message;

    @Schema(description = "是否已删除")
    Boolean deleted;

    @Schema(description = "删除数量")
    Integer deletedCount;
}
