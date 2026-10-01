package com.pip.studio.module.account.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 查无回执不是原请求失败证明，前端必须保留原请求键。 */
public record PlatformConfigImportLookupVO(
        @Schema(description = "原请求 ID") String requestId,
        @Schema(description = "本次是否读取到已提交回执；false 可能仍在执行") boolean committed,
        @Schema(description = "原提交回执，尚未看到提交时为空") PlatformConfigImportResultVO result
) {}
