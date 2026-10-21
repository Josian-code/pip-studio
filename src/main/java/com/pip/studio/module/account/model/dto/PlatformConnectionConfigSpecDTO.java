package com.pip.studio.module.account.model.dto;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.type.LogicalType;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformConnectionFieldTypeEnum;
import com.pip.studio.common.enums.PlatformConnectionMethodTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

/** 无秘密的账号参数定义；配置只决定表单，不产生平台授权或协议执行能力。 */
public record PlatformConnectionConfigSpecDTO(
        @Min(1) @Max(2) @Schema(description = "参数定义格式版本，历史1，当前2") int schemaVersion,
        @NotNull @Size(max = 8) @Valid
        @Schema(description = "最多 8 种连接方式，空列表表示未提供参数定义") List<MethodDTO> methods) {
    /** 复用同一 Jackson 基线读取有类型定义，不为每次目录查询重复创建解析器。 */
    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                    DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .withCoercionConfig(LogicalType.Textual, coercion -> coercion
                    .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
            .build();
    /** 空定义供历史目录与仅建档平台使用，不伪造连接方式。 */
    public static PlatformConnectionConfigSpecDTO empty() {
        return new PlatformConnectionConfigSpecDTO(1, List.of());
    }

    /** 只解析服务端持久定义；损坏配置明确报错，不静默切换连接方式。 */
    public static PlatformConnectionConfigSpecDTO parse(String json) {
        if (json == null || json.isBlank() || "{}".equals(json.strip())) return empty();
        try {
            var root = MAPPER.readTree(json);
            if (root == null || !root.isObject() || !root.path("schemaVersion").isIntegralNumber()) throw corrupt();
            if (root.path("schemaVersion").intValue() == 1) {
                for (var method : root.path("methods")) {
                    if (method.has("authProtocol") || method.has("interaction") || method.has("executionModes")) throw corrupt();
                    for (var field : method.path("fields")) if (field.has("valueOwner")) throw corrupt();
                }
            }
            var value = MAPPER.readValue(json, PlatformConnectionConfigSpecDTO.class);
            if (value == null || value.schemaVersion() < 1 || value.schemaVersion() > 2) throw corrupt();
            return value;
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.ACCOUNT_DATA_CONFLICT, "平台连接参数定义损坏，请联系管理员");
        }
    }

    public record MethodDTO(
            @NotBlank @Pattern(regexp = "[a-zA-Z][a-zA-Z0-9_]{0,63}")
            @Schema(description = "本平台连接方式稳定键") String key,
            @NotNull @Schema(description = "token/appCredentials/oauth/qrcode/localSession/none")
            PlatformConnectionMethodTypeEnum type,
            @NotBlank @Size(max = 128) @Schema(description = "方式名称") String displayName,
            @Size(max = 1000) @Schema(description = "用途与限制，不包含秘密") String description,
            @Pattern(regexp = "[a-z][a-z0-9_.-]{1,63}")
            @Schema(description = "可选协议声明；真实支持由已部署代码判断") String strategyKey,
            @NotNull @Size(max = 16) @Valid @Schema(description = "最多 16 个有类型参数")
            List<FieldDTO> fields,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            @Pattern(regexp = "oauth1|oauth2|apiKey|appCredentials|browserSession|none") String authProtocol,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            @Pattern(regexp = "form|redirect|qrcode|interactiveLogin|none") String interaction,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            @Size(max = 4) List<@Pattern(regexp = "serverApi|localWorker|appHandoff|relay") String> executionModes,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            @Valid GuideDTO guide) {
        public MethodDTO(String key, PlatformConnectionMethodTypeEnum type, String displayName, String description,
                String strategyKey, List<FieldDTO> fields, String authProtocol, String interaction, List<String> executionModes) {
            this(key, type, displayName, description, strategyKey, fields, authProtocol, interaction, executionModes, null);
        }
        public MethodDTO(String key, PlatformConnectionMethodTypeEnum type, String displayName, String description,
                String strategyKey, List<FieldDTO> fields) {
            this(key, type, displayName, description, strategyKey, fields, null, null, null);
        }
    }

    public record FieldDTO(
            @NotBlank @Pattern(regexp = "[a-zA-Z][a-zA-Z0-9_]{0,63}")
            @Schema(description = "字段稳定键，externalAccountId 可表示原账号身份") String key,
            @NotBlank @Size(max = 128) @Schema(description = "字段名称") String label,
            @NotNull @Schema(description = "text/password/select") PlatformConnectionFieldTypeEnum inputType,
            @Schema(description = "该方式是否必填") boolean required,
            @Schema(description = "秘密只能进入加密 Owner；不可回显") boolean secret,
            @Min(1) @Max(4096) @Schema(description = "最大字符数，1 至 4096") int maxLength,
            @Size(max = 50) @Valid @Schema(description = "select 的候选，其他控件为空") List<OptionDTO> options,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            @Pattern(regexp = "account|systemApplication") String valueOwner,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            @Size(max = 200) String placeholder,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            @Size(max = 500) String helpText) {
        public FieldDTO(String key, String label, PlatformConnectionFieldTypeEnum inputType, boolean required,
                boolean secret, int maxLength, List<OptionDTO> options, String valueOwner) {
            this(key, label, inputType, required, secret, maxLength, options, valueOwner, null, null);
        }
        public FieldDTO(String key, String label, PlatformConnectionFieldTypeEnum inputType, boolean required,
                boolean secret, int maxLength, List<OptionDTO> options) {
            this(key, label, inputType, required, secret, maxLength, options, null);
        }
        /** 格式1参数均由账号维护；系统应用字段只用于后台声明。 */
        public boolean accountOwned() { return valueOwner == null || "account".equals(valueOwner); }
    }

    /** 面向用户的操作说明，不参与连接技术定义摘要，不触发历史凭据失效。 */
    public record GuideDTO(
            @NotNull @Size(max = 8) List<@NotBlank @Size(max = 300) String> steps,
            @Size(max = 2048) String helpUrl) {}

    public record OptionDTO(
            @NotBlank @Size(max = 255) @Schema(description = "稳定选项值") String value,
            @NotBlank @Size(max = 128) @Schema(description = "选项名称") String label) {}

    private static BusinessException corrupt() {
        return new BusinessException(Code.ACCOUNT_DATA_CONFLICT, "平台连接参数定义损坏，请联系管理员");
    }
}
