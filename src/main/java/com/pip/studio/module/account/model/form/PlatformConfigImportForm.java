package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 导入确认只允许追加草稿；超时重试必须保留全部原始条件和原 requestId。 */
public record PlatformConfigImportForm(
        @NotBlank @Size(max = 1048576)
        @Schema(description = "与预览相同的原始配置包，UTF-8 不超过 1 MiB") String packageJson,
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
        @Schema(description = "原管理员范围内永久唯一的小写 UUID；不因超时更换") String requestId,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "服务器预览摘要，绑定平台/场景 CAS、旧生效指针与部署依赖") String previewHash,
        @NotNull @Schema(description = "明确接受所展示能力缺口，只保存休眠草稿") Boolean acceptMissingDependencies,
        @NotBlank @Size(max = 500)
        @Schema(description = "导入原因，最多 500 字符；不得填写凭据或私人内容") String reason
) {}
