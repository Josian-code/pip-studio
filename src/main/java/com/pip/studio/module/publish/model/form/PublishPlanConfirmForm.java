package com.pip.studio.module.publish.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 最终确认发布计划；客户端只提交用户确认时看到的不可变摘要引用。 */
public record PublishPlanConfirmForm(
        @NotNull @Positive @Schema(description = "工作空间") Long workspaceId,
        @NotNull @Positive @Schema(description = "发布计划") Long planId,
        @NotNull @PositiveOrZero @Schema(description = "用户看到的计划 CAS") Long expectedPlanVersion,
        @NotBlank @Pattern(regexp = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        @Schema(description = "本次最终确认幂等键") String confirmationId,
        @NotNull @Size(min = 1, max = 50) @Schema(description = "用户确认的完整目标集合")
        List<@NotNull @Valid Target> targets
) {
    /** 单个平台目标的包版本和摘要必须逐项确认。 */
    public record Target(
            @NotNull @Positive @Schema(description = "计划目标") Long targetId,
            @NotNull @PositiveOrZero @Schema(description = "用户看到的目标 CAS") Long expectedTargetVersion,
            @NotNull @Positive @Schema(description = "用户看到的不可变包版本") Long packageVersionId,
            @NotBlank @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "用户看到的最终载荷摘要")
            String expectedPayloadHash,
            @Positive @Schema(description = "用户看到的受限联调资格 ID；普通发布为空") Long expectedTestGrantId,
            @JsonInclude(JsonInclude.Include.NON_NULL) @Pattern(regexp = "[a-f0-9]{64}")
            @Schema(description = "用户审阅的独立执行摘要；configured 必填，fixed 历史缺省") String expectedExecutionContractHash
    ) {
        public Target(Long targetId, Long expectedTargetVersion, Long packageVersionId,
                String expectedPayloadHash, Long expectedTestGrantId) {
            this(targetId, expectedTargetVersion, packageVersionId, expectedPayloadHash, expectedTestGrantId, null);
        }
    }
}
