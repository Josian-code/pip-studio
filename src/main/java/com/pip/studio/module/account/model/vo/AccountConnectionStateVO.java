package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.AccountConnectionStateDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 账号连接状态，不返回秘密、Token 或凭据引用。 */
public record AccountConnectionStateVO(
        @Schema(description = "账号身份及真实授权信息") PlatformAccountIdentityVO account,
        @Schema(description = "本系统凭据存储状态") PlatformAccountCredentialStateVO credential,
        @Schema(description = "最近一次凭据验证时间，UTC") LocalDateTime verifiedAt,
        @Schema(description = "接口凭据证据截止时间，UTC，不是授权期限") LocalDateTime credentialValidUntil,
        @Schema(description = "是否已部署账号连接协议") boolean connectionSupported,
        @Schema(description = "是否可经确认配置手动 Secret；歧义协议不可用") boolean manualSecretSupported,
        @Schema(description = "凭据证据是否仍有效；不是发送资格") boolean credentialCurrentlyValid,
        @Schema(description = "是否支持平台侧撤权，当前为 false") boolean providerRevocationSupported,
        @Schema(description = "configured 原绑定缺失或不可核验，需重新选择方案") boolean bindingSelectionRequired,
        @Schema(description = "当前已部署连接方式的产品描述；没有已核实策略时为空") AccountConnectionProductDescriptionVO productDescription) {
    public static AccountConnectionStateVO from(AccountConnectionStateDTO value) {
        return new AccountConnectionStateVO(PlatformAccountIdentityVO.from(value.account()),
                PlatformAccountCredentialStateVO.from(value.credential()), value.verifiedAt(),
                value.credentialValidUntil(), value.connectionSupported(), value.manualSecretSupported(),
                value.credentialCurrentlyValid(),
                value.providerRevocationSupported(), value.bindingSelectionRequired(), AccountConnectionProductDescriptionVO.from(value.productDescription()));
    }
}
