package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 文章草稿额度响应。
 */
@Value
@Builder
@Schema(name = "ArticleDraftQuotaVO", description = "文章草稿额度响应")
public class ArticleDraftQuotaVO {

    @Schema(description = "草稿数量上限，为空表示未设置上限")
    Long limit;

    @Schema(description = "是否不限量")
    Boolean unlimited;

    @Schema(description = "当前打开草稿数")
    Long openDrafts;

    @Schema(description = "待完成生成任务数")
    Long pendingGenerations;

    @Schema(description = "已使用数量")
    Long used;

    @Schema(description = "剩余数量，为空表示不限量")
    Long remaining;
}
