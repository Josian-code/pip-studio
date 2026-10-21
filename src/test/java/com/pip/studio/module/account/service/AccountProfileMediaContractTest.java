package com.pip.studio.module.account.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountProfileSourceEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.entity.TbAccountProfile;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.mapper.TbAccountProfileMapper;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import com.pip.studio.module.account.model.dto.AccountContentDefaultsDTO;
import com.pip.studio.module.account.model.form.AccountContentDefaultsSaveForm;
import com.pip.studio.common.enums.AccountCanvasModeEnum;
import com.pip.studio.module.account.model.dto.PlatformAccountIdentityDTO;
import com.pip.studio.module.account.model.dto.PlatformConnectionConfigSpecDTO;
import com.pip.studio.module.account.model.dto.SocialPlatformRefDTO;
import com.pip.studio.module.account.model.form.AccountProfileSaveForm;
import com.pip.studio.module.account.model.form.PlatformAccountSaveForm;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 画像 Owner 的格式、CAS 与 JSON 保留回归；所有持久化和外部依赖均使用受控替身。 */
class AccountProfileMediaContractTest {
    private final ValidatorFactory validation = Validation.buildDefaultValidatorFactory();
    private final ObjectMapper json = new ObjectMapper();
    private final TbAccountProfileMapper profiles = mock(TbAccountProfileMapper.class);
    private final PlatformAccountIdentityService identities = mock(PlatformAccountIdentityService.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
    private final AccountProfileService service = new AccountProfileService(profiles, identities, audit, validation.getValidator(), json);
    private final TbPlatformAccount account = new TbPlatformAccount();
    private final TbAccountProfile row = row();

    @BeforeEach void prepare() {
        account.setId(21L); account.setWorkspaceId(11L); account.setIdentityVersion(3);
        when(identities.lockAccount(context, 21L, WorkspacePermissionEnum.ACCOUNT_MANAGE)).thenReturn(account);
        when(identities.snapshot(context, 21L)).thenReturn(new PlatformAccountIdentityDTO(21L, 11L, 0L,
                "fixture", "演示账号", "external", "署名", "userReported", 3, null,
                "unconfigured", 1, List.of(), null, null, false));
        when(profiles.selectList(any())).thenReturn(List.of(row));
        when(profiles.updateById(row)).thenReturn(1);
    }
    @AfterEach void close() { validation.close(); }

    @Test void administratorSavesProfileAndSparseDefaultsWithoutMemberImpersonation() {
        account.setPlatformKey("fixture");
        var platform = new SocialPlatformRefDTO(1L, "fixture", "测试平台", "active",
                true, false, false, 0L, null, null, null, null, null, null, null, "recordable",
                PlatformConnectionConfigSpecDTO.empty(), List.of("article", "image"), null, 0, 1L);
        when(identities.platform("fixture")).thenReturn(platform);
        var base = spec(media());
        var defaults = new AccountContentDefaultsDTO(null, new AccountContentDefaultsDTO.Image(null, 5), null, null);
        var input = new AccountProfileSpecDTO(base.positioning(), base.domain(), base.topics(), base.audience(),
                base.languageTag(), base.writingPersona(), base.writingStyle(), base.visualStyle(), base.constraints(), base.mediaPreferences(), defaults);
        var saved = service.saveForAdmin(account, 99L,
                new com.pip.studio.module.account.model.form.PlatformAccountAdminRecordSaveForm.Preferences(3, 4, input, List.of("image")));
        assertThat(saved.profile().contentDefaults()).isEqualTo(defaults);
        assertThat(saved.platformContentDefaults().image().canvas().ratioWidth()).isEqualTo(16);
        assertThat(saved.platformContentDefaults().article().targetWords()).isEqualTo(800);
        assertThat(saved.platformContentDefaults().video()).isNull();
        assertThat(saved.profile().mediaPreferences().code().languages()).contains("Java");
        assertThat(saved.profile().mediaPreferences().image().imageCount()).isNull();
        assertThat(row.getUpdateUserId()).isEqualTo(99L);
        assertThat(row.getConstraintJson()).contains("legacyRule");
        verify(audit).recordSystemAction(eq(99L), eq("account_profile"), any(), eq("socialPlatform.account.savePreferences"),
                eq("4"), eq("5"), eq("succeeded"), any(), any());
        verify(audit, never()).recordWorkspaceAction(any(), any(), any(), any(), any(), any(), any());
        verify(identities, never()).lockAccount(any(), any(), any());
        clearInvocations(profiles);
        assertThatThrownBy(() -> service.saveForAdmin(account, 99L,
                new com.pip.studio.module.account.model.form.PlatformAccountAdminRecordSaveForm.Preferences(3, 4, input, null)))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.ACCOUNT_VERSION_CONFLICT.getCode());
        assertThatThrownBy(() -> service.saveForAdmin(account, 99L,
                new com.pip.studio.module.account.model.form.PlatformAccountAdminRecordSaveForm.Preferences(3, 5, input, List.of("audio"))))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.ACCOUNT_PROFILE_INVALID.getCode());
        verify(profiles, never()).updateById(any(TbAccountProfile.class));
    }

    @Test void platformFallbackKeepsFalseAndWholeCustomCanvas() {
        var value = new AccountContentDefaultsDTO(null, null, new AccountContentDefaultsDTO.Video(
                new AccountContentDefaultsDTO.Canvas(AccountCanvasModeEnum.PIXELS, null, null, 1080, 1920),
                null, null, null, false), null);
        var result = com.pip.studio.module.account.model.dto.AccountContentPolicy.platformDefaults(List.of("video"), value);
        assertThat(result.video().subtitles()).isFalse();
        assertThat(result.video().canvas().widthPx()).isEqualTo(1080);
        assertThat(result.video().canvas().ratioWidth()).isNull();
        assertThat(result.video().durationSeconds()).isEqualTo(60);
        assertThat(result.article()).isNull();
        assertThat(value.video().durationSeconds()).isNull();
    }

    @Test void savesTypedMediaInExistingNamespaceAndDoesNotLoseLegacyMetadata() {
        var saved = service.save(context, form(2, spec(media()), 4, 3));
        assertThat(saved.schemaVersion()).isEqualTo(2);
        assertThat(saved.profileVersion()).isEqualTo(5);
        assertThat(saved.profile().mediaPreferences().image().imageCount()).isEqualTo(3);
        assertThat(row.getConstraintJson()).contains("legacyRule", "mediaPreferences", "documentary");
        assertThat(row.getMetaJson()).isEqualTo("{\"defaultTheme\":\"old-theme\",\"stickerRatio\":\"3:4\"}");
        assertThat(service.snapshot(context, 21L)).isEqualTo(saved);
        // 规范化后的相同有效内容不会制造画像业务版本和写入。
        clearInvocations(profiles, audit);
        var same = service.save(context, form(2, spec(media()), 5, 3));
        assertThat(same.profileVersion()).isEqualTo(5);
        verify(profiles, never()).updateById(any(TbAccountProfile.class));
        verifyNoInteractions(audit);
    }

    @Test void legacyPostAndOldWechatSettingsPreserveNewMediaModules() {
        service.save(context, form(2, spec(media()), 4, 3));
        var legacy = service.save(context, form(1, spec(null), 5, 3));
        assertThat(legacy.schemaVersion()).isEqualTo(2);
        assertThat(legacy.profileVersion()).isEqualTo(5);
        assertThat(legacy.profile().mediaPreferences().code().languages()).containsExactly("Java", "TypeScript");
        var old = new PlatformAccountSaveForm();
        old.setTopics("主题"); old.setAudience("新的受众"); old.setWritingPersona("persona");
        old.setStyleProfile("文本风格"); old.setTone("温和"); old.setNotes("新说明"); old.setDefaultTheme("new-theme");
        var saved = service.saveSettingsProfile(context, 21L, old);
        assertThat(saved.profileVersion()).isEqualTo(6);
        assertThat(saved.profile().mediaPreferences()).isEqualTo(legacy.profile().mediaPreferences());
        assertThat(saved.profile().positioning()).isEqualTo("账号定位");
        assertThat(saved.profile().domain()).isEqualTo("教育");
        assertThat(saved.profile().visualStyle()).isEqualTo("品牌色");
        assertThat(row.getConstraintJson()).contains("legacyRule");
        assertThat(row.getMetaJson()).contains("stickerRatio", "new-theme");
    }

    @Test void currentCompleteFormClearsMediaAndKeepsActualFormatVersion() {
        service.save(context, form(2, spec(media()), 4, 3));
        var saved = service.save(context, form(2, spec(null), 5, 3));
        assertThat(saved.schemaVersion()).isEqualTo(2);
        assertThat(saved.profileVersion()).isEqualTo(6);
        assertThat(saved.profile().mediaPreferences()).isNull();
        assertThat(row.getConstraintJson()).doesNotContain("mediaPreferences").contains("legacyRule");
    }

    @Test void historicalFormatReadsAsOneAndDoesNotSerializeAnEmptyNewNamespace() throws Exception {
        var snapshot = service.snapshot(context, 21L);
        assertThat(snapshot.schemaVersion()).isEqualTo(1);
        assertThat(json.writeValueAsString(snapshot.profile())).isEqualTo("{\"positioning\":\"账号定位\",\"domain\":\"教育\",\"topics\":[\"主题\"],\"audience\":\"受众\",\"languageTag\":\"zh-CN\",\"writingPersona\":\"persona\",\"writingStyle\":\"文本风格\",\"visualStyle\":\"品牌色\",\"constraints\":{\"tone\":\"温和\",\"notes\":\"说明\",\"avoidTerms\":[],\"mustPreserve\":[]}}");
        var same = service.save(context, form(2, snapshot.profile(), 4, 3));
        assertThat(same.schemaVersion()).isEqualTo(1);
        assertThat(same.profileVersion()).isEqualTo(4);
        verify(profiles, never()).updateById(any(TbAccountProfile.class));
    }

    @Test void wrongVersionsOrWorkspaceCannotModifyTheProfile() {
        assertThatThrownBy(() -> service.save(context, form(2, spec(media()), 3, 3))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.save(context, form(2, spec(media()), 4, 2))).isInstanceOf(BusinessException.class);
        var other = new AccountProfileSaveForm(22L, 21L, 3, 4, 2, spec(media()));
        assertThatThrownBy(() -> service.save(context, other)).isInstanceOf(BusinessException.class);
        verify(profiles, never()).updateById(any(TbAccountProfile.class));
    }

    @Test void unsupportedFormatOrInvalidMediaCannotBeSavedAndMalformedStorageIsRejected() {
        assertThatThrownBy(() -> service.save(context, form(99, spec(media()), 4, 3))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.save(context, form(1, spec(media()), 4, 3))).isInstanceOf(BusinessException.class);
        var invalid = new AccountProfileSpecDTO.MediaPreferences(null,
                new AccountProfileSpecDTO.ImagePreferences(null, null, "9:16", 21), null, null, null);
        assertThatThrownBy(() -> service.save(context, form(2, spec(invalid), 4, 3))).isInstanceOf(BusinessException.class);
        row.setProfileSchemaVersion(2);
        row.setConstraintJson("{\"mediaPreferences\":{\"image\":{\"unexpectedScript\":\"bad\"}}}");
        assertThatThrownBy(() -> service.snapshot(context, 21L)).isInstanceOf(BusinessException.class);
        verify(profiles, never()).updateById(any(TbAccountProfile.class));
    }

    @Test void invalidStoredSchemaIsReportedAsBusinessConflictBeforeAnyWrite() {
        for (Integer schema : java.util.Arrays.asList(null, 99)) {
            row.setProfileSchemaVersion(schema);
            assertThatThrownBy(() -> service.save(context, form(2, spec(media()), 4, 3)))
                    .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.ACCOUNT_DATA_CONFLICT.getCode());
        }
        verify(profiles, never()).updateById(any(TbAccountProfile.class));
        verifyNoInteractions(audit);
    }

    @Test void typedMediaStorageDoesNotCoerceNumbersBooleansOrNumericStrings() {
        row.setProfileSchemaVersion(2);
        for (String mediaJson : List.of("{\"text\":{\"structure\":3}}", "{\"image\":{\"style\":true}}",
                "{\"image\":{\"imageCount\":\"3\"}}", "{\"image\":{\"imageCount\":3.5}}", "{\"code\":{\"languages\":[3]}}", "[]")) {
            row.setConstraintJson("{\"mediaPreferences\":" + mediaJson + "}");
            assertThatThrownBy(() -> service.snapshot(context, 21L)).isInstanceOf(BusinessException.class)
                    .extracting("codeInt").isEqualTo(Code.ACCOUNT_DATA_CONFLICT.getCode());
        }
        verify(profiles, never()).updateById(any(TbAccountProfile.class));
    }

    @Test void emptyMediaSectionsDoNotUpgradeOrIncrementAnUnchangedLegacyProfile() {
        var empty = new AccountProfileSpecDTO.MediaPreferences(
                new AccountProfileSpecDTO.TextPreferences("  ", "", null), null, null, null,
                new AccountProfileSpecDTO.CodePreferences(List.of(), null, "", null));
        var saved = service.save(context, form(2, spec(empty), 4, 3));
        assertThat(saved.schemaVersion()).isEqualTo(1);
        assertThat(saved.profileVersion()).isEqualTo(4);
        assertThat(saved.profile().mediaPreferences()).isNull();
        verify(profiles, never()).updateById(any(TbAccountProfile.class));
        verifyNoInteractions(audit);
    }

    @Test void oldSettingsMetadataOnlyChangePreservesProfileBusinessVersion() {
        var old = new PlatformAccountSaveForm();
        old.setTopics("主题"); old.setAudience("受众"); old.setWritingPersona("persona");
        old.setStyleProfile("文本风格"); old.setTone("温和"); old.setNotes("说明"); old.setDefaultTheme("new-theme");
        var saved = service.saveSettingsProfile(context, 21L, old);
        assertThat(saved.profileVersion()).isEqualTo(4);
        assertThat(saved.schemaVersion()).isEqualTo(1);
        assertThat(row.getMetaJson()).contains("new-theme", "stickerRatio");
        assertThat(row.getConstraintJson()).contains("legacyRule");
        verify(profiles).updateById(row);
    }

    @Test void defaultsSavePreservesProfileAndOldProfileSavesPreserveNewDefaults() {
        service.save(context, form(2, spec(media()), 4, 3));
        var defaults = imageDefaults(32, 18, 3);
        var saved = service.saveDefaults(context, new AccountContentDefaultsSaveForm(11L, 21L, 3, 5, 3, defaults));
        assertThat(saved.schemaVersion()).isEqualTo(3);
        assertThat(saved.profileVersion()).isEqualTo(6);
        assertThat(saved.profile().positioning()).isEqualTo("账号定位");
        assertThat(saved.profile().mediaPreferences().image().style()).isEqualTo("documentary");
        assertThat(saved.profile().mediaPreferences().image().imageCount()).isNull();
        assertThat(saved.profile().contentDefaults().image().canvas().ratioWidth()).isEqualTo(16);
        assertThat(row.getMetaJson()).contains("old-theme", "stickerRatio");
        assertThat(row.getConstraintJson()).contains("legacyRule", "contentDefaults");
        var oldClient = service.save(context, form(1, spec(null), 6, 3));
        assertThat(oldClient.profile().contentDefaults()).isEqualTo(saved.profile().contentDefaults());
        assertThat(oldClient.profileVersion()).isEqualTo(6);
        clearInvocations(profiles, audit);
        var same = service.saveDefaults(context, new AccountContentDefaultsSaveForm(11L, 21L, 3, 6, 3, imageDefaults(16, 9, 3)));
        assertThat(same.profileVersion()).isEqualTo(6);
        verify(profiles, never()).updateById(any(TbAccountProfile.class));
        verifyNoInteractions(audit);
    }

    @Test void preferredTypeOnlyChangeUsesProfileCasAndPreservesDefaultsIdentityAndConnection() {
        account.setPlatformKey("fixture"); account.setAuthVersion(9);
        account.setCredentialRef("credential:unchanged"); account.setConnectionParametersJson("{\"unchanged\":true}");
        when(identities.platform("fixture")).thenReturn(new SocialPlatformRefDTO(1L, "fixture", "测试平台", "active",
                true, false, false, 0L, null, null, null, null, null, null, null, "recordable",
                PlatformConnectionConfigSpecDTO.empty(), List.of("image", "video"), null, 0, 1L));
        var defaults = imageDefaults(16, 9, 3);
        service.saveDefaults(context, new AccountContentDefaultsSaveForm(11L, 21L, 3, 4, 3, defaults));
        var oldConstraints = row.getConstraintJson();
        var oldMetadata = row.getMetaJson();
        clearInvocations(profiles, audit);
        var saved = service.saveDefaults(context, new AccountContentDefaultsSaveForm(
                11L, 21L, 3, 5, 3, defaults, null, null, true, List.of("image")));
        assertThat(saved.profileVersion()).isEqualTo(6);
        assertThat(saved.preferredContentTypes()).containsExactly("image");
        assertThat(saved.profile().contentDefaults()).isEqualTo(defaults);
        assertThat(saved.profile().positioning()).isEqualTo("账号定位");
        assertThat(row.getConstraintJson()).isEqualTo(oldConstraints);
        assertThat(row.getMetaJson()).isEqualTo(oldMetadata);
        assertThat(row.getContentTypesJson()).isEqualTo("[\"image\"]");
        assertThat(account.getIdentityVersion()).isEqualTo(3);
        assertThat(account.getAuthVersion()).isEqualTo(9);
        assertThat(account.getCredentialRef()).isEqualTo("credential:unchanged");
        assertThat(account.getConnectionParametersJson()).isEqualTo("{\"unchanged\":true}");
        verify(profiles).updateById(row);
        clearInvocations(profiles, audit);
        assertThatThrownBy(() -> service.saveDefaults(context, new AccountContentDefaultsSaveForm(
                11L, 21L, 3, 6, 3, defaults, null, null, true, List.of("audio"))))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.ACCOUNT_PROFILE_INVALID.getCode());
        verify(profiles, never()).updateById(any(TbAccountProfile.class));
        var noPreference = service.saveDefaults(context, new AccountContentDefaultsSaveForm(
                11L, 21L, 3, 6, 3, defaults, null, null, true, List.of()));
        assertThat(noPreference.preferredContentTypes()).isEmpty();
        var inherited = service.saveDefaults(context, new AccountContentDefaultsSaveForm(
                11L, 21L, 3, 7, 3, defaults, null, null, true, null));
        assertThat(inherited.preferredContentTypes()).isNull();
        assertThat(row.getContentTypesJson()).isNull();
    }

    @Test void clearingDefaultsIsExplicitAndCannotReviveLegacyImageQuantity() {
        service.save(context, form(2, spec(media()), 4, 3));
        var saved = service.saveDefaults(context, new AccountContentDefaultsSaveForm(11L, 21L, 3, 5, 3, null));
        assertThat(saved.schemaVersion()).isEqualTo(3);
        assertThat(saved.profile().contentDefaults()).isNull();
        assertThat(saved.profile().mediaPreferences().image().aspectRatio()).isNull();
        assertThat(saved.profile().mediaPreferences().image().imageCount()).isNull();
        assertThat(saved.profile().mediaPreferences().image().composition()).isEqualTo("主体居中");
        clearInvocations(profiles, audit);
        var oldEditor = service.save(context, form(2, spec(media()), saved.profileVersion(), 3));
        assertThat(oldEditor.schemaVersion()).isEqualTo(3);
        assertThat(oldEditor.profileVersion()).isEqualTo(saved.profileVersion());
        assertThat(oldEditor.profile().mediaPreferences().image().aspectRatio()).isNull();
        assertThat(oldEditor.profile().mediaPreferences().image().imageCount()).isNull();
        verify(profiles, never()).updateById(any(TbAccountProfile.class));
        verifyNoInteractions(audit);
    }

    @Test void defaultsRejectStaleVersionsMixedCanvasUnitsAndMalformedStoredNumbers() {
        var valid = imageDefaults(16, 9, 3);
        assertThatThrownBy(() -> service.saveDefaults(context, new AccountContentDefaultsSaveForm(11L, 21L, 3, 3, 3, valid)))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.ACCOUNT_VERSION_CONFLICT.getCode());
        var mixed = new AccountContentDefaultsDTO(null, new AccountContentDefaultsDTO.Image(
                new AccountContentDefaultsDTO.Canvas(AccountCanvasModeEnum.RATIO, 16, 9, 1024, 1024), 3), null, null);
        assertThatThrownBy(() -> service.saveDefaults(context, new AccountContentDefaultsSaveForm(11L, 21L, 3, 4, 3, mixed)))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.ACCOUNT_PROFILE_INVALID.getCode());
        row.setProfileSchemaVersion(3);
        row.setConstraintJson("{\"contentDefaults\":{\"image\":{\"imageCount\":\"3\"}}}");
        assertThatThrownBy(() -> service.snapshot(context, 21L)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.ACCOUNT_DATA_CONFLICT.getCode());
        verify(profiles, never()).updateById(any(TbAccountProfile.class));
    }

    private static AccountContentDefaultsDTO imageDefaults(int width, int height, int count) {
        return new AccountContentDefaultsDTO(null, new AccountContentDefaultsDTO.Image(
                new AccountContentDefaultsDTO.Canvas(AccountCanvasModeEnum.RATIO, width, height, null, null), count), null, null);
    }

    private static AccountProfileSaveForm form(int schema, AccountProfileSpecDTO spec, int version, int identity) {
        return new AccountProfileSaveForm(11L, 21L, identity, version, schema, spec);
    }
    private static AccountProfileSpecDTO spec(AccountProfileSpecDTO.MediaPreferences media) {
        return new AccountProfileSpecDTO("账号定位", "教育", List.of("主题"), "受众", "zh-CN", "persona", "文本风格", "品牌色",
                new AccountProfileSpecDTO.Constraints("温和", "说明", List.of(), List.of()), media);
    }
    private static AccountProfileSpecDTO.MediaPreferences media() {
        return new AccountProfileSpecDTO.MediaPreferences(new AccountProfileSpecDTO.TextPreferences("先故事后方法", "简明", "说明来源"),
                new AccountProfileSpecDTO.ImagePreferences(" documentary ", "主体居中", "9:16", 3),
                new AccountProfileSpecDTO.VideoPreferences("实拍叙事", "平缓", "短", "清晰"),
                new AccountProfileSpecDTO.AudioPreferences("温和", "平缓", "短", "轻音乐"),
                new AccountProfileSpecDTO.CodePreferences(List.of("Java", "TypeScript", "Java"), "清晰", "先解释再示例", "完整"));
    }
    private static TbAccountProfile row() {
        var value = new TbAccountProfile();
        value.setId(31L); value.setWorkspaceId(11L); value.setPlatformAccountId(21L); value.setVersion(0L);
        value.setProfileVersion(4); value.setProfileSchemaVersion(1); value.setProfileSource(AccountProfileSourceEnum.USER_CONFIRMED.getValue());
        value.setIpPositioning("账号定位"); value.setDomain("教育"); value.setTopicsJson("[\"主题\"]"); value.setAudience("受众");
        value.setLanguageTag("zh-CN"); value.setWritingPersona("persona"); value.setStyleProfile("文本风格"); value.setVisualStyle("品牌色");
        value.setConstraintJson("{\"tone\":\"温和\",\"notes\":\"说明\",\"avoidTerms\":[],\"mustPreserve\":[],\"legacyRule\":true}");
        value.setMetaJson("{\"defaultTheme\":\"old-theme\",\"stickerRatio\":\"3:4\"}");
        return value;
    }
}
