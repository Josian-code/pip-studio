package com.pip.studio.module.content.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 用户对来源事实冲突的明确选择；写入 Brief，进入后续冻结输入摘要。 */
public record CreativeFactDecisionDTO(
        @Schema(description = "来源快照中的稳定冲突键") String conflictKey,
        @PositiveOrZero @Schema(description = "用户选择采用的来源序号，与补充说明二选一") Integer selectedSourceOrdinal,
        @Size(max = 2000) @Schema(description = "用户对事实版本的补充说明；与来源选择二选一") String resolutionNote,
        @Positive @Schema(description = "产生冲突的不可变来源快照 ID") Long sourceSnapshotId,
        @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "来源快照 SHA-256") String sourceSnapshotHash,
        @PositiveOrZero @Schema(description = "用户作出决策时的 Brief 头 CAS 版本") Long briefVersion) {
}
