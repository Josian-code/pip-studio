package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 旧文章审阅入口；大整数 ID 以字符串返回，避免浏览器数字精度损失。 */
@Schema(name = "LegacyContentReviewRefVO", description = "已核实的历史内容资产定位")
public record LegacyContentReviewRefVO(
        @Schema(description = "原历史内容资产 ID，不是文章 ID") String contentItemId) {
}
