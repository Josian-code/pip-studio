package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformConfigPackageDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 配置下载内容采用原始 JSON 文本，后续导入保持严格解析边界。 */
public record PlatformConfigPackageVO(
        @Schema(description = "清单格式版本") int formatVersion,
        @Schema(description = "真实平台稳定键") String platformKey,
        @Schema(description = "规范清单 SHA-256，不是签名或验证证明") String packageHash,
        @Schema(description = "可下载的规范 JSON 封套，UTF-8 不超过 1 MiB") String packageJson
) {
    /** 输出明确封套与摘要，不将 DTO/Entity 作为 HTTP 原始响应。 */
    public static PlatformConfigPackageVO from(PlatformConfigPackageDTO value, String json) {
        return new PlatformConfigPackageVO(value.manifest().formatVersion(), value.manifest().platformKey(),
                value.packageHash(), json);
    }
}
