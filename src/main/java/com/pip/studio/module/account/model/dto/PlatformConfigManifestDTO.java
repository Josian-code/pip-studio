package com.pip.studio.module.account.model.dto;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.enums.PlatformEvidenceTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 可移植的全局配置清单；没有租户、凭据、部署地址、启停开关或已验证标记。 */
public record PlatformConfigManifestDTO(
        @Schema(description = "配置包格式版本：1 仅原规则，2 可含规则 v1/v2") int formatVersion,
        @NotBlank @Pattern(regexp = "[a-z][a-z0-9_]{0,63}")
        @Schema(description = "真实平台稳定身份，不接受品牌别名") String platformKey,
        @NotBlank @Size(max = 128)
        @Schema(description = "平台名称；已存在平台导入时保留原名称") String name,
        @NotNull @Size(min = 1, max = 16) @Valid
        @Schema(description = "1 至 16 个不同场景，每场景一份规则草稿") List<@NotNull SceneDTO> scenes,
        @NotNull @Valid
        @Schema(description = "随平台规则一起迁移的字段、媒体和样式资源") ResourcesDTO resources
) {
    /** 兼容旧调用方；旧配置包没有独立资源清单。 */
    public PlatformConfigManifestDTO(int formatVersion, String platformKey, String name,
            List<SceneDTO> scenes) {
        this(formatVersion, platformKey, name, scenes, ResourcesDTO.empty());
    }

    public PlatformConfigManifestDTO {
        resources = resources == null ? ResourcesDTO.empty() : resources;
    }

    /** 场景固定身份与一份受限规则，不含本地 ID、CAS 或 active 指针。 */
    public record SceneDTO(
            @NotBlank @Pattern(regexp = "[a-z][a-z0-9_.-]{1,127}")
            @Schema(description = "带 platformKey 点前缀的稳定场景键") String sceneKey,
            @NotBlank @Size(max = 128) @Schema(description = "场景名称，已有场景不被覆盖") String name,
            @NotNull @Schema(description = "目标形式，与灵感来源类型独立") CreationContentTypeEnum contentType,
            @Pattern(regexp = "[a-zA-Z][a-zA-Z0-9_.-]{0,63}")
            @Schema(description = "可空表现子型") String presentationSubtype,
            @NotNull @Schema(description = "真实交付通道") PlatformDeliveryModeEnum deliveryMode,
            @NotNull @Schema(description = "与通道一致的交付动作") PlatformDeliveryActionEnum deliveryAction,
            @NotNull @Schema(description = "复用已有规则语言，不接收脚本或远程 Schema") PlatformRuleSpecDTO rule,
            @NotNull @Size(max = 16) @Valid
            @Schema(description = "最多 16 条未核实公开引用，不继承验证结论") List<@NotNull ReferenceDTO> references
    ) {}

    /**
     * 平台资源可迁移快照。媒体策略通过 scope 区分场景默认策略和当前规则版本策略，
     * 不把源环境数据库主键写入配置包。
     */
    public record ResourcesDTO(
            @Size(max = 256) @Valid List<@NotNull DictionaryDTO> dictionaries,
            @Size(max = 256) @Valid List<@NotNull MediaPolicyDTO> mediaPolicies,
            @Size(max = 128) @Valid List<@NotNull StyleTemplateDTO> styleTemplates
    ) {
        public ResourcesDTO {
            dictionaries = dictionaries == null ? List.of() : List.copyOf(dictionaries);
            mediaPolicies = mediaPolicies == null ? List.of() : List.copyOf(mediaPolicies);
            styleTemplates = styleTemplates == null ? List.of() : List.copyOf(styleTemplates);
        }

        public static ResourcesDTO empty() {
            return new ResourcesDTO(List.of(), List.of(), List.of());
        }
    }

    public record DictionaryDTO(
            @Size(max = 128) String sceneKey,
            @NotBlank @Size(max = 128) String dictionaryKey,
            @NotBlank @Size(max = 128) String externalVersion,
            @NotBlank @Size(max = 64) String source,
            @NotBlank @Size(max = 65536) String valuesJson,
            @NotBlank @Size(max = 32) String status,
            @Size(max = 64) String expiresAt
    ) {}

    public record MediaPolicyDTO(
            @NotBlank @Size(max = 128) String sceneKey,
            @NotBlank @Pattern(regexp = "default|rule") String scope,
            @NotBlank @Size(max = 64) String role,
            @NotBlank @Size(max = 4096) String mimeTypesJson,
            @Size(max = 4096) String containerTypesJson,
            @Size(max = 4096) String codecsJson,
            @NotNull Integer minCount,
            @NotNull Integer maxCount,
            Long maxBytes,
            Integer minWidthPx,
            Integer maxWidthPx,
            Integer minHeightPx,
            Integer maxHeightPx,
            Long minDurationMs,
            Long maxDurationMs,
            Integer minBitrateKbps,
            Integer maxBitrateKbps,
            @NotBlank @Size(max = 64) String acquisitionMode,
            @Size(max = 8192) String processingPolicyJson,
            @Size(max = 8192) String rightsPolicyJson,
            @NotBlank @Size(max = 32) String status
    ) {}

    public record StyleTemplateDTO(
            @NotBlank @Size(max = 128) String sceneKey,
            @NotBlank @Size(max = 64) String platformKey,
            @NotNull CreationContentTypeEnum contentType,
            @NotBlank @Size(max = 128) String templateKey,
            @NotNull Integer templateVersion,
            @NotBlank @Size(max = 65536) String schemaJson,
            @Size(max = 65536) String previewJson,
            @NotBlank @Size(max = 128) String adapterKey,
            @NotNull Integer minAdapterVersion,
            @NotNull Integer maxAdapterVersion,
            @NotBlank @Size(max = 32) String status
    ) {}

    /** 仅为查阅线索；不含原证据 ID、查阅人、时间、结论或测试内容。 */
    public record ReferenceDTO(
            @NotNull @Schema(description = "officialDocument/sourceCode") PlatformEvidenceTypeEnum sourceType,
            @NotBlank @Size(max = 2048)
            @Schema(description = "无参数 HTTPS 地址或受限仓库相对路径，不自动访问") String sourceReference
    ) {}
}
