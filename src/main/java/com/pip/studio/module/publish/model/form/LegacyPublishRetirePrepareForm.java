package com.pip.studio.module.publish.model.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 停用用户实际查看的未开始旧任务；不提供平台无效果结论或释放权限。 */
public record LegacyPublishRetirePrepareForm(
        @NotNull @Positive Long workspaceId,
        @NotNull @Positive Long jobId,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}") String expectedInspectionHash,
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}") String requestId,
        @Size(max = 256) String note
) {
}
