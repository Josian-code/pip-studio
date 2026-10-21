package com.pip.studio.module.account.model.vo;

import com.pip.studio.common.enums.AccountConnectionOperationEnum;
import com.pip.studio.module.external.account.model.dto.AccountConnectionProductDescriptionDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** 已部署连接方式的有限展示元数据；不包含秘密或任何授权成功结论。 */
public record AccountConnectionProductDescriptionVO(
        @Schema(description = "当前连接方式的用户可读名称") String displayName,
        @Schema(description = "当前方式的实际用途和限制") String description,
        @Schema(description = "本方式要求的身份字段名称") String identityLabel,
        @Schema(description = "受控凭据输入的字段名称，不是秘密值") String secretLabel,
        @Schema(description = "已实现的 verify/refresh/disconnect 操作；不是平台授权范围") List<AccountConnectionOperationEnum> supportedOperations,
        @Schema(description = "检查成功实际能够证明什么") String verificationMeaning,
        @Schema(description = "Pip Studio 本地断开的作用范围，不代表平台侧撤权") String disconnectMeaning) {
    public static AccountConnectionProductDescriptionVO from(AccountConnectionProductDescriptionDTO value) {
        return value == null ? null : new AccountConnectionProductDescriptionVO(value.displayName(), value.description(),
                value.identityLabel(), value.secretLabel(), value.supportedOperations(), value.verificationMeaning(), value.disconnectMeaning());
    }
}
