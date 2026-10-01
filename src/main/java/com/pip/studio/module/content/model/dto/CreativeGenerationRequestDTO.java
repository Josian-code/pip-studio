package com.pip.studio.module.content.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.module.content.model.form.CreativeImageRetryPrepareForm;
import com.pip.studio.module.content.model.form.CreativeGenerationPrepareForm;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** Command 保存的有界引用，不包含正文、Prompt 或价格；原工作稿即使变化也不改此记录。 */
public record CreativeGenerationRequestDTO(
        @Min(1) @Max(2) @Schema(description = "请求格式版本，普通生成 1，单图新意图 2") int schemaVersion,
        @NotNull @Positive @Schema(description = "原不可变输入版本") Long briefVersionId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "原完整输入摘要") String inputHash,
        @NotNull @Positive @Schema(description = "现有作品") Long contentItemId,
        @NotNull @PositiveOrZero @Max(Long.MAX_VALUE - 1) @Schema(description = "准备生成时的作品头 CAS") Long baseItemVersion,
        @NotNull @Positive @Schema(description = "生成时的工作行 ID") Long baseBodyId,
        @NotNull @PositiveOrZero @Max(Long.MAX_VALUE - 1) @Schema(description = "生成时的工作行 CAS") Long baseBodyVersion,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "生成时工作行的完整摘要") String baseBodyHash,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Positive
        @Schema(description = "单图补生成所依赖的终态 Command，普通生成不出现") Long retryOfCommandId,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Pattern(regexp = "image\\.compose\\.(?:[1-9]|1[0-9]|20)")
        @Schema(description = "原冻结单图位置，补生成使用新的步骤键") String retryStepKey) {
    /** 当前 Command 引用封装版本。 */
    private static final int SCHEMA_VERSION = 1;
    /** 单图明确新意图，原冻结输入、原工作基线均不可由浏览器重写。 */
    private static final int RETRY_SCHEMA_VERSION = 2;
    public CreativeGenerationRequestDTO {
        if (schemaVersion == SCHEMA_VERSION && (retryOfCommandId != null || retryStepKey != null)
                || schemaVersion == RETRY_SCHEMA_VERSION && (retryOfCommandId == null || retryStepKey == null)) {
            throw new IllegalArgumentException("invalid generation request version");
        }
    }
    /** 保留原表单中的精确引用，不读取全局激活账号。 */
    public static CreativeGenerationRequestDTO from(CreativeGenerationPrepareForm form) {
        return new CreativeGenerationRequestDTO(SCHEMA_VERSION, form.briefVersionId(), form.expectedInputHash(), form.contentItemId(),
                form.expectedVersion(), form.contentBodyId(), form.expectedBodyVersion(), form.expectedBodyHash(), null, null);
    }

    /** 继承原冻结输入身份，使用用户当前查看的独立工作稿 CAS 作为新候选基线。 */
    public static CreativeGenerationRequestDTO retry(CreativeGenerationRequestDTO parent, CreativeImageRetryPrepareForm form) {
        return new CreativeGenerationRequestDTO(RETRY_SCHEMA_VERSION, parent.briefVersionId(), parent.inputHash(),
                parent.contentItemId(), form.expectedVersion(), form.contentBodyId(), form.expectedBodyVersion(),
                form.expectedBodyHash(), form.parentCommandId(), form.stepKey());
    }
}
