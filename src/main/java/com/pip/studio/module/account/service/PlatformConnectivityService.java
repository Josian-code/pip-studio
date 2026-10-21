package com.pip.studio.module.account.service;

import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.external.publish.client.PlatformConnectivityClient;
import com.pip.studio.module.external.publish.model.dto.PlatformConnectivityResultDTO;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 平台级检测只核对目录权限和官方网络入口，不访问任何 Workspace 凭据。 */
@Service
@RequiredArgsConstructor
public class PlatformConnectivityService {
    private final AdminPermissionService permissions;
    private final SocialPlatformCatalogService catalog;
    private final PlatformConnectivityClient client;

    /** 对已登记平台进行一次无凭据 HTTPS 检测，不改变平台或账号状态。 */
    public PlatformConnectivityResultDTO probe(CurrentUserIdentity actor, String platformKey) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        catalog.platform(platformKey);
        return client.probe(platformKey);
    }
}
