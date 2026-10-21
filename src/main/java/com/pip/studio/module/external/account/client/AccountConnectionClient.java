package com.pip.studio.module.external.account.client;

import com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum;
import com.pip.studio.module.external.account.model.dto.AccountConnectionProductDescriptionDTO;
import com.pip.studio.module.external.account.model.dto.AccountConnectionVerificationDTO;
import com.pip.studio.module.external.account.model.dto.ConnectionCredentialRequest;

import java.util.Set;

/** 连接协议公开边界；业务路由、权限、确认和连接事实由 account 拥有。 */
public interface AccountConnectionClient {
    /** 返回已部署协议标识，不接受用户指定 URL 或执行脚本。 */
    String strategyKey();

    /** 返回该协议代码实际认可的平台身份；同协议可显式支持多个独立平台。 */
    Set<String> platformKeys();

    /** 默认保留固定平台；可复用协议必须显式声明 configured，且不预列平台身份。 */
    default PlatformProtocolIdentityModeEnum identityMode() { return PlatformProtocolIdentityModeEnum.FIXED; }

    /** configured 的已部署协议族；fixed 可为空，不接受用户配置请求模板。 */
    default String protocolKey() { return null; }

    /** configured 支持的最低精确协议版本，包含边界；fixed 默认不用该字段。 */
    default int minProtocolContractVersion() { return 0; }

    /** configured 支持的最高精确协议版本，包含边界；不选择最新版本代替冻结版本。 */
    default int maxProtocolContractVersion() { return 0; }

    /** 返回该协议需要的服务端凭据用途。 */
    String credentialType();

    /** 已部署方式的无秘密产品描述；字段与操作由协议代码声明，前台不解析策略键猜测。 */
    default AccountConnectionProductDescriptionDTO productDescription() {
        return AccountConnectionProductDescriptionDTO.generic();
    }

    /** 仅支持用户手动输入 Secret 的协议显式开放现有受控凭据配置链。 */
    default boolean supportsManualSecret() {
        return false;
    }

    /** 仅当协议已核验的外部账号身份同时是应用身份时，允许用其摘要核对规则验证范围。 */
    default boolean verifiedAccountIdentityIsApplicationIdentity() {
        return false;
    }

    /** 向供应商核实已保存凭据，只返回实际证据，不持久化账号状态或返回 Token。 */
    AccountConnectionVerificationDTO verify(ConnectionCredentialRequest request) throws InterruptedException;
}
