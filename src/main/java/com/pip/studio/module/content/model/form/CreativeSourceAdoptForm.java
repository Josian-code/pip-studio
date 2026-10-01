package com.pip.studio.module.content.model.form;

import com.pip.studio.module.content.model.dto.CreativeFactDecisionDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 普通草稿采用：仅提交已看见的证据引用，不接收可伪造的正文、可读标记或版权声明。 */
public record CreativeSourceAdoptForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "目标草稿 ID，必须为来源快照的原 Brief") Long briefId,
        @NotNull @PositiveOrZero @Schema(description = "当前草稿头 CAS 版本；采用成功返回新头版本") Long expectedVersion,
        @NotNull @Positive @Schema(description = "用户明确采用的来源快照 ID") Long snapshotId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "用户查看的来源证据 SHA-256，服务端回查比较；不是生成授权") String snapshotHash,
        @Size(max = 50) @Valid
        @Schema(description = "可选的事实冲突决策；未提交的冲突仍会阻断冻结和生成")
        List<@NotNull @Valid CreativeFactDecisionDTO> factDecisions) {
}
