package com.pip.studio.module.content.model.dto;

import com.pip.studio.common.enums.CreativeRecordKindEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;

/** 最近保存目录；游标只定位下一页，不是权限或稳定历史快照。 */
public record CreativeRecordPageDTO(
        @Schema(description = "本页目录种类") CreativeRecordKindEnum kind,
        @Schema(description = "数据库有限页，不包含完整业务输入") List<CreativeRecordSummaryDTO> records,
        @Schema(description = "此次查询还观察到至少一条更早记录") boolean hasMore,
        @Schema(description = "下一页原样时间游标；无下一页时为空") LocalDateTime nextUpdatedAt,
        @Schema(description = "下一页同时间记录 ID 游标；与时间同时存在或同时为空") Long nextRecordId) {
}
