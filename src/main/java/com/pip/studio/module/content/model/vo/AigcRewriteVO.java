package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * AIGC 改写响应。
 */
@Value
@Builder
@Schema(name = "AigcRewriteVO", description = "AIGC 改写响应")
public class AigcRewriteVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "提示文案")
    String message;

    @Schema(description = "文章信息")
    AigcArticleVO article;

    @Schema(description = "质量检测结果")
    AigcQualityVO quality;

    @Schema(description = "草稿审阅结果")
    AigcRewriteReviewVO draftReview;

    @Schema(description = "审阅结果")
    AigcRewriteReviewVO review;

    @Schema(description = "是否需要最终质量检测")
    Boolean needsFinalQualityCheck;

    @Schema(description = "质量检测是否刷新中")
    Boolean qualityRefreshPending;

    @Schema(description = "Command ID")
    Long commandId;

    @Schema(description = "预览文档")
    String previewDoc;

    @Schema(description = "当前账号")
    AigcArticleAccountVO account;

    @Schema(description = "文章任务")
    List<AigcArticleTaskVO> articleTasks;

    @Schema(description = "系统模板")
    List<AigcTemplateSourceVO> systemTemplates;

    @Schema(description = "已学习模板")
    List<AigcTemplateSourceVO> learnedTemplates;
}
