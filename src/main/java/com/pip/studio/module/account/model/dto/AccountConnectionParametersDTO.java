package com.pip.studio.module.account.model.dto;

import com.pip.studio.common.enums.PlatformConnectionMethodTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;

/** 无秘密参数状态；读取不解密，不验证平台，也不默认启用元数据声明的协议。 */
public record AccountConnectionParametersDTO(Long workspaceId, Long accountId, Long accountVersion,
        int identityVersion, int authVersion, Long credentialVersion, Long platformVersion,
        String selectedMethodKey, List<MethodDTO> methods, Map<String, String> values,
        Map<String, Boolean> secretConfigured, Long connectionConfigVersion, Long adoptedConnectionConfigVersion,
        boolean definitionChanged, String definitionHash, String adoptedDefinitionHash, MethodDTO adoptedMethod) {
    public AccountConnectionParametersDTO(Long workspaceId, Long accountId, Long accountVersion, int identityVersion,
            int authVersion, Long credentialVersion, Long platformVersion, String selectedMethodKey, List<MethodDTO> methods,
            Map<String, String> values, Map<String, Boolean> secretConfigured) {
        this(workspaceId, accountId, accountVersion, identityVersion, authVersion, credentialVersion, platformVersion,
                selectedMethodKey, methods, values, secretConfigured, null, null, false, null, null, null);
    }
    public record MethodDTO(
            @Schema(description = "本平台连接方式稳定键") String key,
            @Schema(description = "token/appCredentials/oauth/qrcode/localSession/none") PlatformConnectionMethodTypeEnum type,
            @Schema(description = "方式名称") String displayName,
            @Schema(description = "用途与限制") String description,
            @Schema(description = "可选策略声明，不代表真实部署") String strategyKey,
            @Schema(description = "是否存在可直接消费此表单的真实连接器") boolean connectionSupported,
            @Schema(description = "有界字段定义；不含秘密值") List<PlatformConnectionConfigSpecDTO.FieldDTO> fields,
            String authProtocol, String interaction, List<String> executionModes,
            PlatformConnectionConfigSpecDTO.GuideDTO guide) {
        public MethodDTO(String key, PlatformConnectionMethodTypeEnum type, String displayName, String description,
                String strategyKey, boolean connectionSupported, List<PlatformConnectionConfigSpecDTO.FieldDTO> fields) {
            this(key, type, displayName, description, strategyKey, connectionSupported, fields, null, null, null, null);
        }
        public static MethodDTO from(PlatformConnectionConfigSpecDTO.MethodDTO value, boolean supported) {
            return new MethodDTO(value.key(), value.type(), value.displayName(), value.description(),
                    value.strategyKey(), supported, value.fields().stream().filter(PlatformConnectionConfigSpecDTO.FieldDTO::accountOwned).toList(),
                    value.authProtocol(), value.interaction(), value.executionModes(), value.guide());
        }
    }
}
