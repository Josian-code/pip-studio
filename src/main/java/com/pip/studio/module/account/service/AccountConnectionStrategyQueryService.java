package com.pip.studio.module.account.service;

import com.pip.studio.module.account.model.vo.AccountConnectionStrategyVO;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.external.account.client.AccountConnectionClient;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 连接代码注册表只读投影，不接受字符串创建客户端或外部请求。 */
@Service
@RequiredArgsConstructor
public class AccountConnectionStrategyQueryService {
    private final java.util.List<AccountConnectionClient> clients;
    private final AdminPermissionService permissions;

    public java.util.List<AccountConnectionStrategyVO> list(CurrentUserIdentity actor) {
        permissions.require(actor, com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ);
        return clients.stream().sorted(java.util.Comparator.comparing(AccountConnectionClient::strategyKey))
                .map(AccountConnectionStrategyVO::from).toList();
    }
}
