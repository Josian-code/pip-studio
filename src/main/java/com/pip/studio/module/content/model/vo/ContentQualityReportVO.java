package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.ContentQualityReportDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** 原工作稿定位和有界提示；前端不能将其当作写回或发布资格。 */
public record ContentQualityReportVO(
        @Schema(description = "空间 ID，十进制字符串") String workspaceId,
        @Schema(description = "作品 ID，十进制字符串") String contentItemId,
        @Schema(description = "工作正文 ID，十进制字符串") String contentBodyId,
        @Schema(description = "作品头 CAS，十进制字符串") String itemVersion,
        @Schema(description = "正文 CAS，十进制字符串") String bodyVersion,
        @Schema(description = "原样正文摘要") String bodyHash,
        @Schema(description = "本次分析文字长度") int analyzedCharacters,
        @Schema(description = "是否只检查了前段文字") boolean truncated,
        @Schema(description = "本地规则提示；不是 AI 判断或事实审核") List<Finding> findings) {
    public record Finding(String issue, String action) {
    }

    /** 显式投影，不向浏览器返回完整正文或旧公众号评分。 */
    public static ContentQualityReportVO from(ContentQualityReportDTO value) {
        return new ContentQualityReportVO(value.workspaceId().toString(), value.contentItemId().toString(),
                value.contentBodyId().toString(), value.itemVersion().toString(), value.bodyVersion().toString(),
                value.bodyHash(), value.analyzedCharacters(), value.truncated(),
                value.findings().stream().map(item -> new Finding(item.issue(), item.action())).toList());
    }
}
