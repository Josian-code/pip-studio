package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.common.enums.PlatformConnectionFieldTypeEnum;
import com.pip.studio.common.enums.PlatformConnectionMethodTypeEnum;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.account.entity.TbAccountProfile;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.entity.TbSocialPlatform;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.mapper.TbSocialPlatformMapper;
import com.pip.studio.module.account.mapper.TbAccountProfileMapper;
import com.pip.studio.module.account.model.dto.*;
import com.pip.studio.module.account.model.form.PlatformAccountAdminRecordSaveForm;
import com.pip.studio.module.account.model.vo.PlatformAccountAdminDetailVO;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.publish.model.dto.PublishAccountRecordDTO;
import com.pip.studio.module.publish.model.dto.PublishAccountRefDTO;
import com.pip.studio.module.publish.model.dto.PublishStatisticsDTO;
import com.pip.studio.module.publish.service.PublishAccountAdminQueryService;
import org.springframework.transaction.PlatformTransactionManager;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_ACCOUNT_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_ACCOUNT_READ;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 跨空间账号普通资料维护；显式全局职责、物理分页、CAS 和无秘密投影。 */
class PlatformAccountAdminServiceTest {
    private final com.pip.studio.module.material.service.MaterialImageInspectionService imageInspection = new com.pip.studio.module.material.service.MaterialImageInspectionService();
    private final com.pip.studio.module.material.service.MediaStorageService mediaStorage = mock(com.pip.studio.module.material.service.MediaStorageService.class);
    private final ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
    private final TbPlatformAccountMapper accounts = mock(TbPlatformAccountMapper.class);
    private final TbSocialPlatformMapper platforms = mock(TbSocialPlatformMapper.class);
    private final AdminPermissionService permissions = mock(AdminPermissionService.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final WorkspaceService workspaces = mock(WorkspaceService.class);
    private final SocialPlatformCatalogService catalog = mock(SocialPlatformCatalogService.class);
    private final PlatformAccountIdentityService identities = new PlatformAccountIdentityService(
            accounts, workspaces, catalog, audit, factory.getValidator());
    private final AccountProfileService profiles = mock(AccountProfileService.class);
    private final AccountConnectionParametersService parameters = mock(AccountConnectionParametersService.class);
    private final AccountConnectionStateQueryService connections = mock(AccountConnectionStateQueryService.class);
    private final PublishAccountAdminQueryService publishQueries = mock(PublishAccountAdminQueryService.class);
    private final CurrentUserIdentity admin = new CurrentUserIdentity(9L, "administrator", "admin");

    @BeforeAll
    static void tableInfo() {
        var assistant = new MapperBuilderAssistant(new Configuration(), "");
        TableInfoHelper.initTableInfo(assistant, TbPlatformAccount.class);
        TableInfoHelper.initTableInfo(assistant, TbSocialPlatform.class);
        TableInfoHelper.initTableInfo(assistant, TbAccountProfile.class);
    }

    @AfterEach
    void closeValidator() { factory.close(); }

    @Test
    void membershipOrOldAdminRoleDoesNotGrantGlobalAccountRead() {
        doThrow(new BusinessException(Code.ADMIN_PERMISSION_DENIED)).when(permissions)
                .require(admin, SOCIAL_PLATFORM_ACCOUNT_READ);
        assertThatThrownBy(() -> service().page(admin, null, null, null, null, null, 1, 20))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.ADMIN_PERMISSION_DENIED.getCode());
        verifyNoInteractions(accounts, platforms, audit);
    }

    @Test
    void pageUsesDatabasePaginationAndOnlyReadsBoundedPlatformMetadataIncludingSingleLetterX() {
        var row = account();
        row.setPlatformKey("x");
        when(accounts.selectPage(any(Page.class), any())).thenAnswer(call -> {
            Page<TbPlatformAccount> page = call.getArgument(0);
            assertThat(page.getCurrent()).isEqualTo(2L);
            assertThat(page.getSize()).isEqualTo(20L);
            var query = (com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<?>) call.getArgument(1);
            assertThat(query.getSqlSegment()).contains("f_workspace_id", "f_create_user_id", "f_platform_key", "f_auth_status");
            assertThat(query.getParamNameValuePairs().values()).contains(100L, 7L, "x", "authorized");
            page.setRecords(List.of(row));
            page.setTotal(30_000L);
            return page;
        });
        var directory = new TbSocialPlatform();
        directory.setPlatformKey("x");
        directory.setName("X");
        when(platforms.selectList(any())).thenReturn(List.of(directory));
        when(catalog.registeredContentTypes(List.of("x"))).thenReturn(Map.of("x", List.of("video")));
        when(publishQueries.accountStatistics(admin, List.of(new PublishAccountRefDTO(100L, 200L))))
                .thenReturn(Map.of(200L, new PublishStatisticsDTO(4, 9, 2, 0, 1, 1, 0, 0, null)));
        when(workspaces.names(List.of(100L))).thenReturn(Map.of(100L, "运营团队"));
        var result = service().page(admin, 100L, 7L, "x", "运营", "authorized", 2, 20);
        assertThat(result.getRecords().getFirst().workspaceName()).isEqualTo("运营团队");
        assertThat(result.getTotalCount()).isEqualTo(30_000L);
        assertThat(result.getRecords().getFirst().platformName()).isEqualTo("X");
        assertThat(result.getRecords().getFirst().supportedContentTypes()).containsExactly("video");
        assertThat(result.getRecords().getFirst().publishStatistics().attemptCount()).isEqualTo(9);
        assertThat(result.getRecords().getFirst().profile()).isNull();
        assertThat(result.getRecords().getFirst().connectionParameters()).isNull();
        assertThat(result.getRecords().getFirst().connection()).isNull();
        verify(publishQueries).accountStatistics(admin, List.of(new PublishAccountRefDTO(100L, 200L)));
        verify(publishQueries, never()).accountStatistics(any(), anyLong(), anyLong());
        verifyNoInteractions(profiles, parameters, connections);
        verify(workspaces).names(List.of(100L));
        verify(accounts, never()).selectList(any());
        verify(permissions).require(admin, SOCIAL_PLATFORM_ACCOUNT_READ);
        verify(audit).recordSystemAction(eq(9L), eq("platform_account"), eq(0L),
                eq("socialPlatform.account.page"), isNull(), isNull(), eq("succeeded"), anyString(), any());
    }

    @Test
    void detailIsBoundToExplicitWorkspaceAndNeverProjectsCredentialsOrPrivateMetadata() throws Exception {
        when(accounts.selectOne(any())).thenAnswer(call -> {
            var query = (com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<?>) call.getArgument(0);
            assertThat(query.getSqlSegment()).contains("f_workspace_id", "f_id", "f_status");
            assertThat(query.getParamNameValuePairs().values()).contains(100L, 200L, "active");
            return account();
        });
        String publicJson = new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules()
                .writeValueAsString(PlatformAccountAdminDetailVO.from(service().detail(admin, 100L, 200L)));
        assertThat(publicJson).contains("\"workspaceId\":\"100\"", "\"credentialConfigured\":true");
        assertThat(publicJson).doesNotContain("private:credential", "private-meta-value", "credentialRef", "secretValue");
        doReturn(null).when(accounts).selectOne(any());
        assertThatThrownBy(() -> service().detail(admin, 101L, 200L)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PLATFORM_ACCOUNT_NOT_FOUND.getCode());
    }

    @Test
    void safeCasUpdatePreservesAccountOwnershipExternalIdentityAndAuthorization() {
        var row = account();
        when(accounts.lockAccount(100L, 200L, "active")).thenReturn(row);
        when(accounts.updateById(row)).thenReturn(1);
        var result = service().saveRecord(admin, new PlatformAccountAdminRecordSaveForm(
                100L, 200L, 3L, " 新运营名称 ", " 新署名 ", null, null));
        assertThat(result.name()).isEqualTo("新运营名称");
        assertThat(result.authorName()).isEqualTo("新署名");
        assertThat(row.getWorkspaceId()).isEqualTo(100L);
        assertThat(row.getCreateUserId()).isEqualTo(7L);
        assertThat(row.getPlatformKey()).isEqualTo("douyin");
        assertThat(row.getExternalAccountId()).isEqualTo("external-200");
        assertThat(row.getVerifiedExternalIdentity()).isEqualTo("external-200");
        assertThat(row.getIdentityVersion()).isEqualTo(4);
        assertThat(row.getAuthVersion()).isEqualTo(5);
        assertThat(row.getAuthStatus()).isEqualTo("authorized");
        assertThat(row.getCredentialRef()).isEqualTo("private:credential");
        assertThat(row.getScopesJson()).isEqualTo("[\"publish\"]");
        assertThat(row.getAuthExpiresAt()).isEqualTo(LocalDateTime.of(2030, 1, 1, 0, 0));
        assertThat(row.getMetaJson()).isEqualTo("{\"private\":\"private-meta-value\"}");
        assertThat(row.getUpdateUserId()).isEqualTo(9L);
        verify(permissions).require(admin, SOCIAL_PLATFORM_ACCOUNT_READ, SOCIAL_PLATFORM_ACCOUNT_EDIT);
        verify(audit).recordSystemAction(eq(9L), eq("platform_account"), eq(200L),
                eq("socialPlatform.account.saveRecord"), eq("active"), eq("active"), eq("succeeded"), anyString(), any());
    }

    @Test
    void forbiddenEditMissingWorkspaceAndStaleVersionCannotWriteOrAudit() {
        doThrow(new BusinessException(Code.ADMIN_PERMISSION_DENIED)).when(permissions)
                .require(admin, SOCIAL_PLATFORM_ACCOUNT_READ, SOCIAL_PLATFORM_ACCOUNT_EDIT);
        var form = new PlatformAccountAdminRecordSaveForm(100L, 200L, 3L, "名称", "", null, null);
        assertThatThrownBy(() -> service().saveRecord(admin, form)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.ADMIN_PERMISSION_DENIED.getCode());
        verifyNoInteractions(accounts, platforms, audit);
        reset(permissions);
        assertThatThrownBy(() -> service().saveRecord(admin, form)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PLATFORM_ACCOUNT_NOT_FOUND.getCode());
        when(accounts.lockAccount(100L, 200L, "active")).thenReturn(account());
        assertThatThrownBy(() -> service().saveRecord(admin,
                new PlatformAccountAdminRecordSaveForm(100L, 200L, 2L, "名称", "", null, null)))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.ACCOUNT_VERSION_CONFLICT.getCode());
        verify(accounts, never()).updateById(any(TbPlatformAccount.class));
        verifyNoInteractions(audit);
    }

    @Test
    void queryBoundsAndInvalidStatusAreRejectedBeforeDatabaseRead() {
        assertThatThrownBy(() -> service().page(admin, null, null, null, null, null, 0, 20))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service().page(admin, null, null, null, null, null, 1, 101))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service().page(admin, null, null, null, "a".repeat(101), null, 1, 20))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service().page(admin, null, null, null, null, "madeUp", 1, 20))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(accounts, platforms, audit);
    }

    @Test
    void detailReusesCompleteProfileAndConnectionOwnersWithoutMembersSecretsOrExternalActions() throws Exception {
        var row = account();
        row.setIdentityBinding("userReported");
        row.setVerifiedExternalIdentity(null);
        row.setAuthStatus("configured");
        row.setAuthExpiresAt(null);
        row.setScopesJson("[]");
        row.setConnectionStrategyKey("account_parameters_recorded");
        row.setDisplayName("教程号"); row.setAccountUrl("https://example.com/account"); row.setAccountType("channel");
        row.setContentTypesJson("[\"image\"]"); row.setActive(true);
        row.setMetaJson("""
                {"private":"private-meta-value","avatarUrl":"https://images.example/avatar.png"}
                """);
        when(accounts.selectOne(any())).thenReturn(row);
        var method = new PlatformConnectionConfigSpecDTO.MethodDTO("oauth", PlatformConnectionMethodTypeEnum.OAUTH,
                "授权参数", "仅保存参数，授权待接入", null, List.of(
                new PlatformConnectionConfigSpecDTO.FieldDTO("externalAccountId", "账号标识",
                        PlatformConnectionFieldTypeEnum.TEXT, false, false, 255, List.of()),
                new PlatformConnectionConfigSpecDTO.FieldDTO("accessToken", "令牌",
                        PlatformConnectionFieldTypeEnum.PASSWORD, true, true, 1024, List.of())));
        row.setConnectionParametersJson(JsonPayloads.toJsonString(Map.of("schemaVersion", 2, "methodKey", "oauth",
                "credentialType", "account_parameter_bundle", "values", Map.of("externalAccountId", "external-200"),
                "secretFields", List.of("accessToken"), "adoptedMethod", method, "adoptedConnectionConfigVersion", 1)));
        var platform = new TbSocialPlatform();
        platform.setPlatformKey("douyin"); platform.setName("抖音");
        platform.setLogoUrl("assets/images/platform-logos/douyin.svg");
        platform.setContentTypesJson("[\"article\",\"image\",\"video\"]");
        when(platforms.selectOne(any())).thenReturn(platform);
        when(catalog.platform("douyin")).thenReturn(new SocialPlatformRefDTO(1L, "douyin", "抖音", "active",
                true, false, false, 2L, null, null, null, null, platform.getLogoUrl(), null, null, "recordable",
                new PlatformConnectionConfigSpecDTO(1, List.of(method))));
        when(catalog.registeredContentTypes(List.of("douyin"))).thenReturn(Map.of("douyin", List.of("image", "video")));
        var profileMapper = mock(TbAccountProfileMapper.class);
        var profile = new TbAccountProfile();
        profile.setWorkspaceId(100L); profile.setPlatformAccountId(200L); profile.setProfileVersion(8);
        profile.setProfileSchemaVersion(3); profile.setProfileSource("userConfirmed");
        profile.setIpPositioning("面向新手的 AI 教程"); profile.setDomain("科技");
        profile.setTopicsJson("[\"使用教程\",\"工具测评\"]"); profile.setAudience("初学者"); profile.setLanguageTag("zh-CN");
        profile.setWritingPersona("实操讲解"); profile.setStyleProfile("清晰克制"); profile.setVisualStyle("蓝色扁平");
        profile.setMetaJson("{\"privateProfile\":\"private-profile-value\"}");
        profile.setConstraintJson("""
                {"tone":"直接","avoidTerms":["夸大承诺"],"mustPreserve":["核实来源"],
                 "mediaPreferences":{"text":{"structure":"问题到案例"},"image":{"style":"简洁","composition":"居中"},
                 "video":{"narrativeStyle":"演示","pace":"平稳"},"audio":{"voiceStyle":"自然"},
                 "code":{"languages":["Java"],"exampleDepth":"完整示例"}},
                 "contentDefaults":{"article":{"targetWords":1000},"image":{"canvas":{"mode":"ratio","ratioWidth":16,"ratioHeight":9},"imageCount":3}}}
                """);
        when(profileMapper.selectList(any())).thenAnswer(call -> {
            var query = (com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<?>) call.getArgument(0);
            assertThat(query.getSqlSegment()).contains("f_workspace_id", "f_platform_account_id");
            assertThat(query.getParamNameValuePairs().values()).contains(100L, 200L);
            return List.of(profile);
        });
        var objectMapper = new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules();
        var profileOwner = new AccountProfileService(profileMapper, identities, audit, factory.getValidator(), objectMapper);
        var credentials = mock(WorkspaceCredentialService.class);
        when(credentials.state(row)).thenReturn(new PlatformAccountCredentialStateDTO(
                100L, 200L, 4, 5, 2L, "encrypted", "fixture-format", "fixture-key", true));
        var commands = mock(CommandService.class);
        var transactions = mock(PlatformTransactionManager.class);
        var parameterOwner = new AccountConnectionParametersService(accounts, platforms, identities, catalog,
                new PlatformConnectionConfigService(factory.getValidator()), credentials, workspaces, commands, audit,
                objectMapper, factory.getValidator(), List.of(), transactions);
        var connectionOwner = new AccountConnectionStateQueryService(accounts, identities, credentials, workspaces,
                mock(PlatformProtocolBindingService.class), objectMapper, List.of());
        when(publishQueries.accountStatistics(admin, 100L, 200L))
                .thenReturn(new PublishStatisticsDTO(1, 3, 0, 0, 0, 0, 0, 1, null));

        var result = new PlatformAccountAdminService(accounts, platforms, permissions, audit, factory.getValidator(),
                identities, catalog, profileOwner, parameterOwner, connectionOwner, publishQueries, workspaces, imageInspection, mediaStorage).detail(admin, 100L, 200L);
        var response = PlatformAccountAdminDetailVO.from(result);
        assertThat(response.avatarUrl()).isEqualTo("https://images.example/avatar.png");
        assertThat(response.platformLogoUrl()).isEqualTo("assets/images/platform-logos/douyin.svg");
        assertThat(response.supportedContentTypes()).containsExactly("image", "video");
        assertThat(response.displayName()).isEqualTo("教程号");
        assertThat(response.accountUrl()).isEqualTo("https://example.com/account");
        assertThat(response.accountType()).isEqualTo("channel");
        assertThat(response.preferredContentTypes()).containsExactly("image");
        assertThat(response.platformDeclaredContentTypes()).containsExactly("article", "image", "video");
        assertThat(response.effectiveContentTypes()).containsExactly("article", "image", "video");
        assertThat(response.workspaceDefault()).isTrue();
        assertThat(response.profile().profileVersion()).isEqualTo(8);
        assertThat(response.profile().profile().mediaPreferences().code().languages()).containsExactly("Java");
        assertThat(response.profile().profile().contentDefaults().image().imageCount()).isEqualTo(3);
        assertThat(response.connectionParameters().secretConfigured()).containsEntry("accessToken", true);
        assertThat(response.connectionParameters().methods().getFirst().connectionSupported()).isFalse();
        assertThat(response.connection().connectionSupported()).isFalse();
        assertThat(response.connection().credentialCurrentlyValid()).isFalse();
        assertThat(response.publishStatistics().publicCount()).isZero();
        assertThat(response.publishStatistics().unknownCount()).isEqualTo(1);
        String json = objectMapper.writeValueAsString(response);
        assertThat(json).contains("mediaPreferences", "contentDefaults", "\"workspaceId\":\"100\"");
        assertThat(json).doesNotContain("private:credential", "private-meta-value", "private-profile-value", "credentialRef", "secretValue");
        verify(credentials, never()).readParameterSecret(any(), any(), anyString(), any());
        verify(workspaces).names(List.of(100L));
        verifyNoInteractions(commands, transactions);
        verify(audit).recordSystemAction(eq(9L), eq("platform_account"), eq(200L), eq("socialPlatform.account.detail"),
                eq("active"), eq("active"), eq("succeeded"), anyString(), argThat(summary -> summary.size() == 2));
    }

    @Test
    void avatarCasMaintenancePreservesOtherMetadataAndDoesNotReplaceIdentityOrAuthorization() {
        var row = account();
        row.setMetaJson("""
                {"private":"private-meta-value","avatarUrl":"https://images.example/old.png",
                 "connectionParameters":{"methodKey":"oauth","secretFields":["accessToken"]}}
                """);
        when(accounts.lockAccount(100L, 200L, "active")).thenReturn(row);
        when(accounts.updateById(row)).thenReturn(1);
        var before = JsonPayloads.parseJson(row.getMetaJson());
        var result = service().saveRecord(admin, new PlatformAccountAdminRecordSaveForm(
                100L, 200L, 3L, "名称", "署名", " https://images.example/new.png ", null));
        assertThat(result.avatarUrl()).isEqualTo("https://images.example/new.png");
        var after = JsonPayloads.parseJson(row.getMetaJson());
        assertThat(after.path("private")).isEqualTo(before.path("private"));
        assertThat(after.path("connectionParameters")).isEqualTo(before.path("connectionParameters"));
        assertThat(row.getIdentityVersion()).isEqualTo(4);
        assertThat(row.getAuthVersion()).isEqualTo(5);
        assertThat(row.getCredentialRef()).isEqualTo("private:credential");
        assertThat(row.getAuthStatus()).isEqualTo("authorized");
        verify(workspaces).names(List.of(100L));
        verifyNoInteractions(parameters);
    }

    @Test
    void recordAndAttemptHistoryUsePublishOwnerWithExplicitScopeAndAudit() {
        when(accounts.selectOne(any())).thenReturn(account());
        var record = new PublishAccountRecordDTO(100L, 200L, 9_007_199_254_740_993L, null, null, null, null,
                null, null, null, "douyin", "douyin.image.handoff", "image", "示例作品", "prepared", null,
                "handoff", "draftSaved", null, null, null, null, null, true, null, null, null, null, null, null, null);
        when(publishQueries.pageAccountRecords(admin, 100L, 200L, 2, 20))
                .thenReturn(new PageResponseVO<>(List.of(record), 35L));
        when(publishQueries.pageAccountAttempts(admin, 100L, 200L, 3, 20))
                .thenReturn(new PageResponseVO<>(List.of(record), 41L));
        assertThat(service().publishRecordPage(admin, 100L, 200L, 2, 20).getTotalCount()).isEqualTo(35L);
        assertThat(service().publishAttemptPage(admin, 100L, 200L, 3, 20).getTotalCount()).isEqualTo(41L);
        assertThat(com.pip.studio.module.account.model.vo.PlatformAccountPublishRecordVO.from(record).publishPackageId())
                .isEqualTo("9007199254740993");
        verify(publishQueries).pageAccountRecords(admin, 100L, 200L, 2, 20);
        verify(publishQueries).pageAccountAttempts(admin, 100L, 200L, 3, 20);
        verify(audit).recordSystemAction(eq(9L), eq("platform_account"), eq(200L),
                eq("socialPlatform.account.publishRecord.page"), isNull(), isNull(), eq("succeeded"), anyString(),
                argThat(summary -> summary.path("workspaceId").asLong() == 100L && summary.path("page").asInt() == 2));
        verify(audit).recordSystemAction(eq(9L), eq("platform_account"), eq(200L),
                eq("socialPlatform.account.publishAttempt.page"), isNull(), isNull(), eq("succeeded"), anyString(), any());
        verifyNoInteractions(platforms, profiles, parameters, connections, workspaces);
    }

    @Test
    void globalReadDenialAndWrongWorkspaceDoNotExposeAnyDetailOrPublishOwner() {
        doThrow(new BusinessException(Code.ADMIN_PERMISSION_DENIED)).when(permissions).require(admin, SOCIAL_PLATFORM_ACCOUNT_READ);
        assertThatThrownBy(() -> service().detail(admin, 100L, 200L)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service().publishRecordPage(admin, 100L, 200L, 1, 20)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(accounts, platforms, catalog, profiles, parameters, connections, publishQueries, audit);
        reset(permissions);
        when(accounts.selectOne(any())).thenReturn(account());
        assertThatThrownBy(() -> service().detail(admin, 101L, 200L)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PLATFORM_ACCOUNT_NOT_FOUND.getCode());
        assertThatThrownBy(() -> service().publishAttemptPage(admin, 101L, 200L, 1, 20)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PLATFORM_ACCOUNT_NOT_FOUND.getCode());
        verifyNoInteractions(platforms, catalog, profiles, parameters, connections, publishQueries, audit);
    }

    @Test
    void avatarUploadValidatesBytesAndTargetAndDoesNotChangeTheAccountBeforeSave() throws Exception {
        when(accounts.selectOne(any())).thenReturn(account());
        var bytes = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", bytes);
        var file = new org.springframework.mock.web.MockMultipartFile("file", "avatar.png", "image/png", bytes.toByteArray());
        when(mediaStorage.storeMediaBytes(eq(100L), eq("accountAvatar"), anyString(), any(), eq("image/png")))
                .thenReturn(new com.pip.studio.module.material.service.MediaStorageService.StoredMedia(
                        "https://images.example/avatar.png", "minio", "object", "checksum", 80L, "image/png"));
        assertThat(service().uploadAvatar(admin, 100L, 200L, file)).isEqualTo("https://images.example/avatar.png");
        verify(accounts, never()).updateById(any(TbPlatformAccount.class));
        assertThatThrownBy(() -> service().uploadAvatar(admin, 101L, 200L, file))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.PLATFORM_ACCOUNT_NOT_FOUND.getCode());
        var invalid = new org.springframework.mock.web.MockMultipartFile("file", "fake.png", "image/png", "not an image".getBytes());
        assertThatThrownBy(() -> service().uploadAvatar(admin, 100L, 200L, invalid)).isInstanceOf(BusinessException.class);
        verify(mediaStorage, times(1)).storeMediaBytes(any(), any(), any(), any(), any());
        doThrow(new BusinessException(Code.ADMIN_PERMISSION_DENIED)).when(permissions)
                .require(admin, SOCIAL_PLATFORM_ACCOUNT_READ, SOCIAL_PLATFORM_ACCOUNT_EDIT);
        assertThatThrownBy(() -> service().uploadAvatar(admin, 100L, 200L, file)).isInstanceOf(BusinessException.class);
        verify(mediaStorage, times(1)).storeMediaBytes(any(), any(), any(), any(), any());
    }

    @Test
    void combinedSaveReturnsTheVersionAfterProfilePersistence() {
        var before = account();
        var after = account(); after.setVersion(5L);
        when(accounts.lockAccount(100L, 200L, "active")).thenReturn(before);
        when(accounts.updateById(before)).thenReturn(1);
        when(accounts.selectOne(any())).thenReturn(after);
        var profile = new AccountProfileSpecDTO("定位", "教育", List.of("教程"), "初学者", "zh-CN", "讲解者", "清晰", "简洁", null, null);
        var preferences = new PlatformAccountAdminRecordSaveForm.Preferences(4, 0, profile, null);
        var result = service().saveRecord(admin, new PlatformAccountAdminRecordSaveForm(100L, 200L, 3L, "名称", "署名", null, preferences));
        assertThat(result.version()).isEqualTo(5L);
        verify(profiles).saveForAdmin(before, 9L, preferences);
        verify(profiles).snapshot(after);
        verifyNoInteractions(mediaStorage);
    }

    private PlatformAccountAdminService service() {
        return new PlatformAccountAdminService(accounts, platforms, permissions, audit, factory.getValidator(),
                identities, catalog, profiles, parameters, connections, publishQueries, workspaces, imageInspection, mediaStorage);
    }

    private TbPlatformAccount account() {
        var row = new TbPlatformAccount();
        row.setId(200L);
        row.setWorkspaceId(100L);
        row.setCreateUserId(7L);
        row.setUpdateUserId(7L);
        row.setPlatformKey("douyin");
        row.setName("运营名称");
        row.setExternalAccountId("external-200");
        row.setAuthorName("署名");
        row.setIdentityBinding("providerVerified");
        row.setIdentityVersion(4);
        row.setVerifiedExternalIdentity("external-200");
        row.setAuthVersion(5);
        row.setAuthStatus("authorized");
        row.setCredentialRef("private:credential");
        row.setAuthExpiresAt(LocalDateTime.of(2030, 1, 1, 0, 0));
        row.setScopesJson("[\"publish\"]");
        row.setVersion(3L);
        row.setStatus("active");
        row.setMetaJson("{\"private\":\"private-meta-value\"}");
        return row;
    }
}
