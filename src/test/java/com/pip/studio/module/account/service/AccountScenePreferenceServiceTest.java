package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.entity.TbPublishPreference;
import com.pip.studio.module.account.mapper.TbPublishPreferenceMapper;
import com.pip.studio.module.account.model.dto.PlatformAccountIdentityDTO;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.form.AccountScenePreferenceSaveForm;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.material.service.TemplateOptionService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 独立默认值的空间权限、版本冲突和旧元数据保留回归；不调用数据库或平台。 */
class AccountScenePreferenceServiceTest {
    private final TbPublishPreferenceMapper preferences = mock(TbPublishPreferenceMapper.class);
    private final PlatformAccountIdentityService identities = mock(PlatformAccountIdentityService.class);
    private final TemplateOptionService templates = mock(TemplateOptionService.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();

    private AccountScenePreferenceSaveForm form(Long workspaceId, long version, int identityVersion) {
        return new AccountScenePreferenceSaveForm(workspaceId, 21L, identityVersion, version, "custom-theme", 4, "1024:1536", 150, "品牌色保持一致");
    }

    @Test void independentSavePreservesUnknownMetadataAndExistingSendSettings() {
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var service = new AccountScenePreferenceService(preferences, identities, templates, audit, validation.getValidator());
            var account = new TbPlatformAccount(); account.setId(21L); account.setIdentityVersion(3); account.setPlatformKey("wechat_mp");
            when(identities.lockAccount(context, 21L, WorkspacePermissionEnum.ACCOUNT_MANAGE)).thenReturn(account);
            var row = new TbPublishPreference(); row.setId(31L); row.setVersion(8L); row.setRequireConfirmation(true);
            row.setMetaJson("{\"defaultTheme\":\"custom-theme\",\"legacyFlag\":true}");
            when(preferences.selectList(any())).thenReturn(List.of(row));
            when(preferences.updateById(row)).thenAnswer(call -> { row.setVersion(9L); return 1; });
            var saved = service.save(context, form(11L, 8L, 3));
            assertThat(saved.version()).isEqualTo("9");
            assertThat(saved.stickerDefaultRatio()).isEqualTo("1024:1536");
            assertThat(row.getMetaJson()).contains("legacyFlag", "custom-theme");
            assertThat(row.getRequireConfirmation()).isTrue();
            verify(templates, never()).themeOptions();
            verify(identities, never()).saveRecord(any(), any());
            verify(audit).recordWorkspaceAction(eq(context), any(), eq(31L), any(), eq("8"), eq("9"), any());
            // 原版本及身份不再匹配时不可覆盖；仍需经过账号管理权限检查。
            assertThatThrownBy(() -> service.save(context, form(11L, 8L, 3))).isInstanceOf(BusinessException.class)
                    .extracting("codeInt").isEqualTo(Code.ACCOUNT_VERSION_CONFLICT.getCode());
            assertThatThrownBy(() -> service.save(context, form(11L, 9L, 4))).isInstanceOf(BusinessException.class)
                    .extracting("codeInt").isEqualTo(Code.ACCOUNT_VERSION_CONFLICT.getCode());
            assertThatThrownBy(() -> service.save(context, form(99L, 9L, 3))).isInstanceOf(BusinessException.class)
                    .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
            verify(preferences, times(1)).updateById(row);
        }
    }

    @Test void unsupportedPlatformRemainsReadableWithoutInitializingPreferences() {
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var service = new AccountScenePreferenceService(preferences, identities, templates, audit, validation.getValidator());
            when(identities.snapshot(context, 21L)).thenReturn(new PlatformAccountIdentityDTO(21L, 11L, 0L,
                    "custom_platform", "普通账号", "", "", "userReported", 1, null, "unconfigured", 1, List.of(), null, null, false));
            assertThat(service.snapshot(context, 21L).supported()).isFalse();
            verifyNoInteractions(preferences, templates, audit);
        }
    }

    @Test void duplicateHistoricalRowsCannotBeSilentlyOverwritten() {
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var service = new AccountScenePreferenceService(preferences, identities, templates, audit, validation.getValidator());
            var account = new TbPlatformAccount(); account.setId(21L); account.setIdentityVersion(3); account.setPlatformKey("wechat_mp");
            when(identities.lockAccount(context, 21L, WorkspacePermissionEnum.ACCOUNT_MANAGE)).thenReturn(account);
            when(preferences.selectList(any())).thenReturn(List.of(new TbPublishPreference(), new TbPublishPreference()));
            assertThatThrownBy(() -> service.save(context, form(11L, 8L, 3))).isInstanceOf(BusinessException.class)
                    .extracting("codeInt").isEqualTo(Code.ACCOUNT_DATA_CONFLICT.getCode());
            verify(preferences, never()).updateById(any(TbPublishPreference.class));
        }
    }

    @Test void migratedDefaultsKeepLegacyCanvasReadOnlyWhileAllowingCaptionAndThemeEdits() {
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var profiles = mock(AccountProfileService.class);
            var service = new AccountScenePreferenceService(preferences, identities, templates, audit, validation.getValidator(), profiles);
            var account = new TbPlatformAccount(); account.setId(21L); account.setIdentityVersion(3); account.setPlatformKey("wechat_mp");
            when(identities.lockAccount(context, 21L, WorkspacePermissionEnum.ACCOUNT_MANAGE)).thenReturn(account);
            var row = new TbPublishPreference(); row.setId(31L); row.setVersion(8L);
            row.setMetaJson("{\"defaultTheme\":\"custom-theme\",\"stickerDefaultImageCount\":4,\"stickerDefaultRatio\":\"1024:1536\",\"legacyFlag\":true}");
            when(preferences.selectList(any())).thenReturn(List.of(row));
            when(profiles.snapshot(context, 21L)).thenReturn(new AccountProfileSnapshotDTO(11L, 21L, 3, 5, 3, "userConfirmed", null));
            var changedCanvas = new AccountScenePreferenceSaveForm(11L, 21L, 3, 8L,
                    "custom-theme", 5, "1024:1536", 150, "品牌色保持一致");
            assertThatThrownBy(() -> service.save(context, changedCanvas)).isInstanceOf(BusinessException.class)
                    .extracting("codeInt").isEqualTo(Code.ACCOUNT_CONFIG_INVALID.getCode());
            verify(preferences, never()).updateById(any(TbPublishPreference.class));
            when(preferences.updateById(row)).thenAnswer(call -> { row.setVersion(9L); return 1; });
            var saved = service.save(context, form(11L, 8L, 3));
            assertThat(saved.stickerDefaultCaptionWords()).isEqualTo(150);
            assertThat(saved.stickerDefaultImageCount()).isEqualTo(4);
            assertThat(saved.stickerDefaultRatio()).isEqualTo("1024:1536");
            assertThat(row.getMetaJson()).contains("legacyFlag");
            verify(preferences).updateById(row);
        }
    }
}
