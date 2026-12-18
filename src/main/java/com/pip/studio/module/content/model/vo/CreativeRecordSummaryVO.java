package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.CreativeRecordSummaryDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.format.DateTimeFormatter;

/** 目录摘要不代替原详情接口的当前权限、版本和完整性检查。 */
public record CreativeRecordSummaryVO(
        @Schema(description = "当前目录内记录 ID，十进制字符串") String recordId,
        @Schema(description = "创作条件 ID，十进制字符串") String briefId,
        @Schema(description = "作品 ID，十进制字符串；条件目录为空") String contentItemId,
        @Schema(description = "最近一次已提交生成任务的 Command ID；普通目录为空") String commandId,
        @Schema(description = "标题或意图摘要，最多 120 字符，可能为空") String label,
        @Schema(description = "article/image/video/audio；未选择时为空") String contentType,
        @Schema(description = "当前条件模式 social/general；作品目录为空") String creationMode,
        @Schema(description = "当前条件方式 inspiration/replica/material/independent；可空") String creationMethod,
        @Schema(description = "条件保存状态 incomplete/ready/archived；作品目录为空") String briefStatus,
        @Schema(description = "是否有工作副本指针，不表示任务完成") boolean hasWorkingBody,
        @Schema(description = "是否有冻结正文指针，不表示已发布") boolean hasFrozenBody,
        @Schema(description = "数据库本地 ISO 日期时间，无时区偏移，不冒充 UTC；含完整微秒") String updatedAt) {
    /** Long 在服务端转字符串；时间不做未知时区换算。 */
    public static CreativeRecordSummaryVO from(CreativeRecordSummaryDTO row) {
        return new CreativeRecordSummaryVO(String.valueOf(row.getRecordId()),
                row.getBriefId() == null ? null : row.getBriefId().toString(),
                row.getContentItemId() == null ? null : row.getContentItemId().toString(),
                row.getCommandId() == null ? null : row.getCommandId().toString(),
                row.getLabel(), row.getContentType(), row.getCreationMode(), row.getCreationMethod(), row.getBriefStatus(),
                row.isHasWorkingBody(), row.isHasFrozenBody(),
                row.getUpdatedAt() == null ? null : row.getUpdatedAt().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
    }
}
