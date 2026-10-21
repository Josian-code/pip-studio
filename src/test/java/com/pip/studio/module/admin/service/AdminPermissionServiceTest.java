package com.pip.studio.module.admin.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AdminPermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.admin.entity.TbAdminPermissionGrant;
import com.pip.studio.module.admin.mapper.TbAdminPermissionGrantMapper;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserReferenceService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_ACCOUNT_READ;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 显式管理职责的拒绝边界，不依赖外部数据库或会话中的总角色。 */
class AdminPermissionServiceTest {
    @Test
    void adminRoleDoesNotImplicitlyGrantPlatformOrAccountRead() {
        var grants = mock(TbAdminPermissionGrantMapper.class);
        var users = mock(UserReferenceService.class);
        var actor = new CurrentUserIdentity(701L, "admin", "admin");
        when(users.activeAccessIdentity(701L, false)).thenReturn(new UserRefDTO(701L, "admin", "admin"));
        var service = new AdminPermissionService(grants, users);

        assertThat(service.current(actor).permissions()).isEmpty();
        assertDenied(service, actor, SOCIAL_PLATFORM_READ);
        assertDenied(service, actor, SOCIAL_PLATFORM_ACCOUNT_READ);
    }

    @Test
    void platformReadGrantDoesNotGrantAccountReadOrSatisfyCombinedRequirement() {
        var grants = mock(TbAdminPermissionGrantMapper.class);
        var users = mock(UserReferenceService.class);
        var actor = new CurrentUserIdentity(701L, "admin", "admin");
        when(users.activeAccessIdentity(701L, false)).thenReturn(new UserRefDTO(701L, "admin", "admin"));
        var grant = new TbAdminPermissionGrant();
        grant.setPermissionKey(SOCIAL_PLATFORM_READ.getValue());
        when(grants.enabledGrants(eq(701L), anyList(), eq(false))).thenAnswer(invocation -> {
            List<String> requested = invocation.getArgument(1);
            return requested.contains(SOCIAL_PLATFORM_READ.getValue()) ? List.of(grant) : List.of();
        });
        var service = new AdminPermissionService(grants, users);

        assertThat(service.current(actor).permissions()).containsExactly(SOCIAL_PLATFORM_READ);
        assertThatCode(() -> service.require(actor, SOCIAL_PLATFORM_READ)).doesNotThrowAnyException();
        assertDenied(service, actor, SOCIAL_PLATFORM_ACCOUNT_READ);
        assertDenied(service, actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_ACCOUNT_READ);
    }

    @Test
    void inactiveDatabaseIdentityRejectsStaleAdminSessionBeforeReadingGrants() {
        var grants = mock(TbAdminPermissionGrantMapper.class);
        var users = mock(UserReferenceService.class);
        var service = new AdminPermissionService(grants, users);
        var actor = new CurrentUserIdentity(701L, "admin", "admin");

        assertDenied(service, actor, SOCIAL_PLATFORM_READ);
        assertThatThrownBy(() -> service.current(actor)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.ADMIN_PERMISSION_DENIED.getCode());
        verifyNoInteractions(grants);
    }

    private void assertDenied(AdminPermissionService service, CurrentUserIdentity actor,
                              AdminPermissionEnum... required) {
        assertThatThrownBy(() -> service.require(actor, required))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.ADMIN_PERMISSION_DENIED.getCode());
    }
}
