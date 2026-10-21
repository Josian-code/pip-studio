package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.form.AccountContentDefaultsSaveForm;
import com.pip.studio.module.account.model.vo.AccountScenePreferenceVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** 明确采用旧默认须冻结旧偏好版本；普通保存不读取另一配置区域。 */
class AccountContentDefaultsServiceTest {
    private final PlatformAccountIdentityService identities = mock(PlatformAccountIdentityService.class);
    private final AccountScenePreferenceService scenes = mock(AccountScenePreferenceService.class);
    private final AccountProfileService profiles = mock(AccountProfileService.class);
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(11L).operatorUserId(12L).build();

    @Test void explicitMigrationRejectsChangedLegacyVersionOrIdentityBeforeWritingDefaults() {
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var service = new AccountContentDefaultsService(identities, scenes, profiles, validation.getValidator());
            var form = new AccountContentDefaultsSaveForm(11L, 21L, 3, 4, 3, null, true, 8L);
            when(scenes.snapshot(context, 21L)).thenReturn(scene("9", 3), scene("8", 4), scene("8", 3));
            assertThatThrownBy(() -> service.save(context, form)).isInstanceOf(BusinessException.class)
                    .extracting("codeInt").isEqualTo(Code.ACCOUNT_VERSION_CONFLICT.getCode());
            assertThatThrownBy(() -> service.save(context, form)).isInstanceOf(BusinessException.class)
                    .extracting("codeInt").isEqualTo(Code.ACCOUNT_VERSION_CONFLICT.getCode());
            verifyNoInteractions(profiles);
            service.save(context, form);
            verify(profiles).saveDefaults(context, form);
            verify(identities, times(3)).lockAccount(context, 21L, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        }
    }

    @Test void independentSaveSkipsLegacyReadsAndWrongWorkspaceCannotEnterTheOwner() {
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var service = new AccountContentDefaultsService(identities, scenes, profiles, validation.getValidator());
            var other = new AccountContentDefaultsSaveForm(99L, 21L, 3, 4, 3, null);
            assertThatThrownBy(() -> service.save(context, other)).isInstanceOf(BusinessException.class)
                    .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
            verifyNoInteractions(identities, scenes, profiles);
            var form = new AccountContentDefaultsSaveForm(11L, 21L, 3, 4, 3, null);
            service.save(context, form);
            verify(profiles).saveDefaults(context, form);
            verifyNoInteractions(scenes);
        }
    }

    private AccountScenePreferenceVO scene(String version, int identityVersion) {
        return new AccountScenePreferenceVO("11", "21", identityVersion, version, true,
                "professional-clean", 3, "1280:1707", 120, "");
    }
}
