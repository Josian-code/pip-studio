package com.pip.studio.module.external.account.model.dto;

import com.pip.studio.common.enums.AccountConnectionOperationEnum;

import java.util.List;

/**
 * 已部署连接策略的产品描述；仅由代码提供，不含凭据、端点或可执行表达式。
 *
 * @param displayName 连接方式显示名称
 * @param description 当前真实方式的用途及限制
 * @param identityLabel 本方式要求的身份字段名称
 * @param secretLabel 现有受控凭据链所保存的秘密名称
 * @param supportedOperations 已实现的连接检查及本地断开动作，不代表平台权限
 * @param verificationMeaning 验证成功实际能够证明的事实
 * @param disconnectMeaning Pip Studio 本地断开的作用范围
 */
public record AccountConnectionProductDescriptionDTO(String displayName, String description,
        String identityLabel, String secretLabel, List<AccountConnectionOperationEnum> supportedOperations,
        String verificationMeaning, String disconnectMeaning) {
    /** 现有协议公开边界均可检查凭据；断开由 account Owner 本地执行，不撤销平台授权。 */
    private static final AccountConnectionProductDescriptionDTO GENERIC = new AccountConnectionProductDescriptionDTO(
            "平台凭据连接", "使用已部署连接策略检查账号凭据；平台操作权限另按场景核实。",
            "平台账号标识", "连接凭据", List.of(AccountConnectionOperationEnum.VERIFY,
                    AccountConnectionOperationEnum.REFRESH, AccountConnectionOperationEnum.DISCONNECT),
            "检查成功仅证明当前凭据检查通过，不代表已获得内容发送权限。",
            "仅在 Pip Studio 停用本账号连接，不撤销平台端授权，也不能撤回已经发出的请求。");

    public AccountConnectionProductDescriptionDTO {
        supportedOperations = List.copyOf(supportedOperations);
    }

    /** 返回供应商无关的现有检查协议描述，不推断 OAuth、扫码或第三方撤权能力。 */
    public static AccountConnectionProductDescriptionDTO generic() {
        return GENERIC;
    }
}
