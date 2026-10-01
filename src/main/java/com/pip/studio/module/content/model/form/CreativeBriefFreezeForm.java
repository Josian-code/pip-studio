package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** 冻结普通业务输入，不是模型费用或平台发送的 Approval。 */
public record CreativeBriefFreezeForm(
        @NotNull @Valid @Schema(description = "与生成准备完全相同的草稿引用和显式模型来源")
        CreativeBriefPrepareForm preparation,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "用户查看的准备 inputHash，服务端重新组装并比较") String expectedInputHash,
        @NotNull @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}")
        @Schema(description = "空间/原操作者范围的永久冻结幂等键") String requestId) {
}
