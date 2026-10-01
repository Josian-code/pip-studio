package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.CreativeSourceResolutionDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 来源读取任务定位；不返回内部任务 JSON、租约或原始异常。 */
public record CreativeSourceResolutionVO(
        @Schema(description = "任务 ID，十进制字符串") String jobId,
        @Schema(description = "queued/running/completed/failed/canceled；completed 不保证每条可读") String status,
        @Schema(description = "原 Brief ID，十进制字符串") String briefId,
        @Schema(description = "原 Brief 头版本，十进制字符串") String briefVersion,
        @Schema(description = "成功落存的快照 ID，可空") String snapshotId,
        @Schema(description = "已落存证据摘要，可空") String snapshotHash,
        @Schema(description = "固定失败代码，无失败时为空字符串") String errorCode,
        @Schema(description = "固定任务说明，不包含用户原文") String message) {
    /** 转换来源任务结果。 */
    public static CreativeSourceResolutionVO from(CreativeSourceResolutionDTO dto) {
        return new CreativeSourceResolutionVO(dto.jobId().toString(), dto.status(), dto.briefId().toString(),
                dto.briefVersion().toString(), dto.snapshotId() == null ? null : dto.snapshotId().toString(),
                dto.snapshotHash(), dto.errorCode(), dto.message());
    }
}
