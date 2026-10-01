package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.CreativeRecordPageDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** 有界目录页，不新增公共分页元信息或修改旧列表响应。 */
public record CreativeRecordPageVO(
        @Schema(description = "目录种类 work/brief") String kind,
        @Schema(description = "本页最多 50 条轻量记录") List<CreativeRecordSummaryVO> records,
        @Schema(description = "是否有后续页；不是精确总数") boolean hasMore,
        @Schema(description = "下一页时间，原样回传，不用浏览器 Date 重建；可空") String nextUpdatedAt,
        @Schema(description = "下一页记录 ID，十进制字符串，与时间成对；可空") String nextRecordId) {
    /** 只投影本页事实，不为目录行逐条读取正文或账号。 */
    public static CreativeRecordPageVO from(CreativeRecordPageDTO page) {
        return new CreativeRecordPageVO(page.kind().getValue(), page.records().stream().map(CreativeRecordSummaryVO::from).toList(),
                page.hasMore(), page.nextUpdatedAt() == null ? null : page.nextUpdatedAt().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
                page.nextRecordId() == null ? null : page.nextRecordId().toString());
    }
}
