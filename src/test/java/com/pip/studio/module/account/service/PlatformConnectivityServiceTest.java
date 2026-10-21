package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.external.publish.client.PlatformConnectivityClient;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import org.junit.jupiter.api.Test;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class PlatformConnectivityServiceTest {
    private final AdminPermissionService permissions = mock(AdminPermissionService.class);
    private final SocialPlatformCatalogService catalog = mock(SocialPlatformCatalogService.class);
    private final PlatformConnectivityClient client = mock(PlatformConnectivityClient.class);
    private final PlatformConnectivityService service = new PlatformConnectivityService(permissions, catalog, client);
    private final CurrentUserIdentity actor = new CurrentUserIdentity(9L, "admin", "admin");

    @Test
    void deniedReaderCannotQueryCatalogOrMakeNetworkRequest() {
        doThrow(new BusinessException(Code.ADMIN_PERMISSION_DENIED)).when(permissions).require(actor, SOCIAL_PLATFORM_READ);
        assertThatThrownBy(() -> service.probe(actor, "douyin")).isInstanceOf(BusinessException.class);
        verifyNoInteractions(catalog, client);
    }

    @Test
    void unknownPlatformCannotMakeNetworkRequest() {
        when(catalog.platform("unknown")).thenThrow(new BusinessException(Code.PARAM_VERIFY_FAILED));
        assertThatThrownBy(() -> service.probe(actor, "unknown")).isInstanceOf(BusinessException.class);
        verifyNoInteractions(client);
    }

    @Test
    void networkProbeFollowsPermissionAndCatalogChecks() {
        service.probe(actor, "douyin");
        var order = inOrder(permissions, catalog, client);
        order.verify(permissions).require(actor, SOCIAL_PLATFORM_READ);
        order.verify(catalog).platform("douyin");
        order.verify(client).probe("douyin");
    }
}
