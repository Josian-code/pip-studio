package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.AccountConnectionParametersDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;

/** 通用参数配置响应，ID/CAS 字符串输出；不含 Token/Secret 或秘密摘要。 */
public record AccountConnectionParametersVO(
        @Schema(description = "空间 ID") String workspaceId,
        @Schema(description = "账号 ID") String accountId,
        @Schema(description = "账号 CAS 版本") String accountVersion,
        @Schema(description = "身份版本") int identityVersion,
        @Schema(description = "授权版本") int authVersion,
        @Schema(description = "凭据存储版本，无凭据为 null") String credentialVersion,
        @Schema(description = "平台配置 CAS 版本") String platformVersion,
        @Schema(description = "当前所选方式，可空") String selectedMethodKey,
        @Schema(description = "有类型方法定义及真实部署状态") List<AccountConnectionParametersDTO.MethodDTO> methods,
        @Schema(description = "当前非秘密参数，秘密字段不出现") Map<String, String> values,
        @Schema(description = "逐秘密字段已保存标志，不返回值或引用") Map<String, Boolean> secretConfigured,
        String connectionConfigVersion, String adoptedConnectionConfigVersion, boolean definitionChanged,
        String definitionHash, String adoptedDefinitionHash, AccountConnectionParametersDTO.MethodDTO adoptedMethod) {
    public static AccountConnectionParametersVO from(AccountConnectionParametersDTO value) {
        return new AccountConnectionParametersVO(id(value.workspaceId()), id(value.accountId()), id(value.accountVersion()),
                value.identityVersion(), value.authVersion(), id(value.credentialVersion()), id(value.platformVersion()),
                value.selectedMethodKey(), value.methods(), value.values(), value.secretConfigured(),
                id(value.connectionConfigVersion()), id(value.adoptedConnectionConfigVersion()), value.definitionChanged(),
                value.definitionHash(), value.adoptedDefinitionHash(), value.adoptedMethod());
    }
    private static String id(Long value) { return value == null ? null : value.toString(); }
}
