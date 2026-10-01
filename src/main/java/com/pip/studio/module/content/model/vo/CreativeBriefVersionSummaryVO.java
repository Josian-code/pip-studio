package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.CreativeBriefVersionSummaryDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 只读轻量目录，不批量暴露 Prompt、来源全文或画像。 */
public record CreativeBriefVersionSummaryVO(
        @Schema(description = "不可变版本 ID，十进制字符串") String versionId,
        @Schema(description = "原草稿 ID，十进制字符串") String briefId,
        @Schema(description = "业务版本号，十进制字符串") String versionNo,
        @Schema(description = "首次冻结前头 CAS，十进制字符串") String briefHeadVersion,
        @Schema(description = "目标形式 article/image/video/audio") String contentType,
        @Schema(description = "完整原输入摘要") String inputHash) {
    /** 只转换查询列，不解析历史正文。 */
    public static CreativeBriefVersionSummaryVO from(CreativeBriefVersionSummaryDTO dto) {
        return new CreativeBriefVersionSummaryVO(dto.versionId().toString(), dto.briefId().toString(), dto.versionNo().toString(),
                dto.briefHeadVersion().toString(), dto.contentType(), dto.inputHash());
    }
}
