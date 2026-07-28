package com.pip.studio.module.content.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 文章发布记录响应。
 */
@Value
@Builder
@Schema(name = "ArticleRecordsVO", description = "文章发布记录响应")
public class ArticleRecordsVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "会话摘要")
    JsonNode session;

    @Schema(description = "当前账号")
    JsonNode account;

    @Schema(description = "文章发布记录")
    List<ArticleWorkspaceItemVO> records;

    @Schema(description = "贴图发布记录")
    List<ArticleWorkspaceItemVO> stickerRecords;

    @Schema(description = "提示文案")
    String message;

    @Schema(description = "是否已删除")
    Boolean deleted;

    @Schema(description = "删除数量")
    Integer deletedCount;
}
