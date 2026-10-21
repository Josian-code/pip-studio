package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.enums.SocialPlatformCatalogStageEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.entity.TbPlatformScene;
import com.pip.studio.module.account.entity.TbSocialPlatform;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbSocialPlatformMapper;
import com.pip.studio.module.account.model.form.PlatformSceneSaveForm;
import com.pip.studio.module.account.model.form.SocialPlatformSaveForm;
import com.pip.studio.module.account.model.form.PlatformCapabilityControlForm;
import com.pip.studio.module.account.model.form.PlatformAccountRecordSaveForm;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.account.model.dto.PlatformContentTypeDTO;
import com.pip.studio.module.account.model.dto.SocialPlatformCatalogRowDTO;
import com.pip.studio.module.account.model.dto.SocialPlatformRefDTO;
import com.pip.studio.module.account.model.vo.SocialPlatformVO;
import com.pip.studio.module.publish.model.dto.PublishStatisticsDTO;
import com.pip.studio.module.publish.service.PublishAccountAdminQueryService;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_CONFIG_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_INTEGRATION_EDIT;

@ExtendWith(MockitoExtension.class)
class SocialPlatformCatalogServiceTest {
    private static final CurrentUserIdentity ADMIN = new CurrentUserIdentity(9L, "admin", "admin");
    @Mock private TbSocialPlatformMapper platforms;
    @Mock private TbPlatformSceneMapper scenes;
    @Mock private AuditLogService audit;
    @Mock private AdminPermissionService permissions;
    private final ValidatorFactory factory = Validation.buildDefaultValidatorFactory();

    @BeforeAll
    static void tableInfo() {
        var assistant = new MapperBuilderAssistant(new Configuration(), "");
        TableInfoHelper.initTableInfo(assistant, TbSocialPlatform.class);
        TableInfoHelper.initTableInfo(assistant, TbPlatformScene.class);
        TableInfoHelper.initTableInfo(assistant, TbPlatformAccount.class);
    }

    @AfterEach
    void closeValidator() {
        factory.close();
    }

    @Test
    void catalogUsesDatabasePaginationAndDoesNotReadAllRows() {
        when(platforms.selectPage(any(Page.class), any())).thenAnswer(invocation -> {
            Page<TbSocialPlatform> page = invocation.getArgument(0);
            assertThat(page.getCurrent()).isEqualTo(3);
            assertThat(page.getSize()).isEqualTo(20);
            page.setTotal(3000);
            page.setRecords(List.of(platform()));
            return page;
        });
        var result = service().page("微信", 3, 20);
        assertThat(result.getTotalCount()).isEqualTo(3000);
        assertThat(result.getRecords()).hasSize(1);
        verify(platforms, never()).selectList(any());
        verifyNoInteractions(scenes);
        assertThatThrownBy(() -> service().page(null, 1, 101)).isInstanceOf(BusinessException.class);
    }

    @Test
    void missingCatalogDoesNotFallBackToInspirationOrWechat() {
        assertThatThrownBy(() -> service().platform("source-only"))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.SOCIAL_PLATFORM_NOT_FOUND.getCode());
    }

    @Test
    void videoEnumOnlyCreatesDisabledCatalogSceneWithNoCurrentRule() {
        when(platforms.selectOne(any())).thenReturn(platform());
        when(scenes.insert(any(TbPlatformScene.class))).thenReturn(1);
        var result = service().saveScene(ADMIN, sceneForm(CreationContentTypeEnum.VIDEO,
                PlatformDeliveryModeEnum.SERVER_API, PlatformDeliveryActionEnum.SAVE_DRAFT, null));
        assertThat(result.contentType()).isEqualTo("video");
        assertThat(result.disabled()).isTrue();
        assertThat(result.currentRuleBundleId()).isNull();
        assertThat(result.successMeaning()).isEqualTo("draftSaved");
    }

    @Test
    void rejectsUnknownActionCombinationAndCrossPlatformSceneKey() {
        when(platforms.selectOne(any())).thenReturn(platform());
        assertThatThrownBy(() -> service().saveScene(ADMIN, sceneForm(CreationContentTypeEnum.IMAGE,
                PlatformDeliveryModeEnum.EXPORT, PlatformDeliveryActionEnum.SAVE_DRAFT, null)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service().saveScene(ADMIN,
                new PlatformSceneSaveForm("wechat_mp", "other.image.draft", "test",
                        CreationContentTypeEnum.IMAGE, null, PlatformDeliveryModeEnum.SERVER_API,
                        PlatformDeliveryActionEnum.SAVE_DRAFT, null, "创建测试场景"))).isInstanceOf(BusinessException.class);
        verifyNoInteractions(scenes);
    }

    @Test
    void stableSceneIdentityCannotChangeContentType() {
        when(platforms.selectOne(any())).thenReturn(platform());
        TbPlatformScene row = new TbPlatformScene();
        row.setSceneKey("wechat_mp.fixture.draft");
        row.setPlatformKey("wechat_mp");
        row.setContentType("article");
        row.setVersion(1L);
        when(scenes.lockBySceneKey("wechat_mp.fixture.draft")).thenReturn(row);
        assertThatThrownBy(() -> service().saveScene(ADMIN, sceneForm(CreationContentTypeEnum.IMAGE,
                PlatformDeliveryModeEnum.SERVER_API, PlatformDeliveryActionEnum.SAVE_DRAFT, 1L)))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.PLATFORM_RULE_INVALID.getCode());
        verify(scenes, never()).updateById(any(TbPlatformScene.class));
    }

    @Test
    void newCatalogRemainsClosedAndConcurrentDuplicateIsTranslated() {
        when(platforms.insert(any(TbSocialPlatform.class))).thenReturn(1);
        var result = service().savePlatform(ADMIN, platformForm());
        assertThat(result.allowAddAccount()).isFalse();
        assertThat(result.allowPrepare()).isFalse();
        assertThat(result.allowSubmit()).isFalse();
        assertThat(result.status()).isEqualTo("disabled");
        when(platforms.insert(any(TbSocialPlatform.class))).thenThrow(new DuplicateKeyException("duplicate"));
        assertThatThrownBy(() -> service().savePlatform(ADMIN, platformForm()))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.SOCIAL_PLATFORM_DUPLICATE.getCode());
    }

    @Test
    void workspaceOwnerCannotAdministerGlobalCatalog() {
        var owner = new CurrentUserIdentity(10L, "owner", "owner");
        doThrow(new BusinessException(Code.ADMIN_PERMISSION_DENIED)).when(permissions)
                .require(owner, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT);
        assertThatThrownBy(() -> service().savePlatform(owner, platformForm()))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.ADMIN_PERMISSION_DENIED.getCode());
        verifyNoInteractions(platforms, scenes, audit);
    }

    @Test
    void ordinaryMetadataSaveDoesNotRequireReasonOrClearExistingControlReason() {
        var row = platform();
        row.setStatus("disabled");
        row.setAllowAddAccount(false);
        row.setAllowPrepare(false);
        row.setAllowSubmit(false);
        row.setDisabledReason("原有控制记录");
        when(platforms.selectOne(any())).thenReturn(row);
        when(platforms.updateById(any(TbSocialPlatform.class))).thenReturn(1);
        service().savePlatform(ADMIN, new SocialPlatformSaveForm("wechat_mp", "新名称",
                SocialPlatformStatusEnum.DISABLED, false, false, false, row.getVersion(), null));
        assertThat(row.getName()).isEqualTo("新名称");
        assertThat(row.getDisabledReason()).isEqualTo("原有控制记录");
        assertThat(row.getAllowSubmit()).isFalse();
    }

    @Test
    void metadataSaveOmissionPreservesConnectionDefinitionAndEditingRequiresIntegrationDuty() {
        var row = platform();
        row.setAllowAddAccount(false);
        row.setAllowPrepare(false);
        row.setAllowSubmit(false);
        var spec = new com.pip.studio.module.account.model.dto.PlatformConnectionConfigSpecDTO(1, List.of(
                new com.pip.studio.module.account.model.dto.PlatformConnectionConfigSpecDTO.MethodDTO("oauth",
                        com.pip.studio.common.enums.PlatformConnectionMethodTypeEnum.OAUTH,
                        "对接参数", "待接入", null, List.of())));
        row.setConnectionConfigJson(com.pip.studio.common.util.JsonPayloads.toJsonString(spec));
        when(platforms.selectOne(any())).thenReturn(row);
        when(platforms.updateById(row)).thenReturn(1);
        service().savePlatform(ADMIN, new SocialPlatformSaveForm("wechat_mp", "新名称",
                SocialPlatformStatusEnum.ACTIVE, false, false, false, 0L, "维护资料"));
        assertThat(row.getConnectionConfigJson()).contains("\"key\":\"oauth\"");
        verify(permissions, never()).require(ADMIN, SOCIAL_PLATFORM_INTEGRATION_EDIT);
        doNothing().when(permissions).require(ADMIN, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT);
        doThrow(new BusinessException(Code.ADMIN_PERMISSION_DENIED)).when(permissions)
                .require(ADMIN, SOCIAL_PLATFORM_INTEGRATION_EDIT);
        assertThatThrownBy(() -> service().savePlatform(ADMIN, new SocialPlatformSaveForm("wechat_mp", "新名称",
                SocialPlatformStatusEnum.ACTIVE, false, false, false, 0L, "维护定义",
                null, null, null, null, null, null, null, spec)))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.ADMIN_PERMISSION_DENIED.getCode());
        verify(platforms, times(1)).updateById(row);
    }

    @Test
    void catalogPaginationAndDetailResolveTheSameHistoricWechatDefinition() {
        when(platforms.selectOne(any())).thenReturn(platform());
        var historic = com.pip.studio.module.account.model.dto.SocialPlatformCatalogRowDTO.from(
                new com.pip.studio.module.account.model.dto.SocialPlatformRefDTO(1L, "wechat_mp", "微信",
                        "active", true, false, false, 0L));
        when(platforms.selectCatalogPage(any(Page.class), any(), any(), any(), any(), any(), any()))
                .thenAnswer(call -> {
                    Page<com.pip.studio.module.account.model.dto.SocialPlatformCatalogRowDTO> page = call.getArgument(0);
                    page.setRecords(List.of(historic));
                    page.setTotal(1L);
                    return page;
                });
        var page = service().catalogPage(null, null, null, null, null, null, 1, 20);
        var pageDefinition = com.pip.studio.module.account.model.dto.PlatformConnectionConfigSpecDTO
                .parse(page.getRecords().getFirst().connectionConfigJson());
        assertThat(pageDefinition).isEqualTo(service().platform("wechat_mp").connectionConfig());
        assertThat(pageDefinition.methods().getFirst().key()).isEqualTo("wechat_app_secret");
        verify(platforms, never()).selectList(any());
    }

    @Test
    void newRecordOnlyDirectoryCanOpenAccountsWithoutAnySceneOrProductionRule() {
        var persisted = new AtomicReference<TbSocialPlatform>();
        when(platforms.selectOne(any())).thenAnswer(call -> persisted.get());
        when(platforms.insert(any(TbSocialPlatform.class))).thenAnswer(call -> {
            TbSocialPlatform row = call.getArgument(0);
            row.setId(15L);
            persisted.set(row);
            return 1;
        });
        var catalog = service();
        var created = catalog.savePlatform(ADMIN, new SocialPlatformSaveForm("fixture_directory", "新平台",
                SocialPlatformStatusEnum.DISABLED, false, false, false, null, "创建仅建档目录",
                null, null, null, null, null, null, "recordOnly"));
        assertThat(created.status()).isEqualTo("disabled");
        assertThat(created.catalogStage()).isEqualTo("recordable");
        when(platforms.lockByPlatformKey("fixture_directory")).thenAnswer(call -> persisted.get());
        when(platforms.updateById(any(TbSocialPlatform.class))).thenReturn(1);
        var opened = catalog.controlCapabilities(ADMIN, new PlatformCapabilityControlForm("fixture_directory",
                created.version(), SocialPlatformCatalogStageEnum.RECORDABLE, true, false, false, null, "开放账号建档"));
        assertThat(opened.status()).isEqualTo("active");
        assertThat(opened.allowAddAccount()).isTrue();
        assertThat(opened.allowPrepare()).isFalse();
        assertThat(opened.allowSubmit()).isFalse();

        var accounts = mock(TbPlatformAccountMapper.class);
        when(accounts.insert(any(TbPlatformAccount.class))).thenAnswer(call -> {
            TbPlatformAccount row = call.getArgument(0);
            row.setId(200L);
            return 1;
        });
        var identities = new PlatformAccountIdentityService(accounts, mock(WorkspaceService.class), catalog, audit, factory.getValidator());
        var account = identities.saveRecord(WorkspaceRequestContext.builder().workspaceId(100L).operatorUserId(7L).build(),
                new PlatformAccountRecordSaveForm(100L, null, null, "fixture_directory", "新增运营账号", "", null));
        assertThat(account.platformKey()).isEqualTo("fixture_directory");
        assertThat(account.authStatus()).isEqualTo("unconfigured");
        verifyNoInteractions(scenes);
        verify(audit).recordSystemAction(eq(9L), eq("social_platform"), eq(15L),
                eq("socialPlatform.capabilities.control"), eq("recordable"), eq("recordable"), eq("succeeded"), anyString(),
                argThat(summary -> summary.path("beforeStatus").asText().equals("disabled")
                        && summary.path("afterStatus").asText().equals("active")
                        && summary.path("openingRecordsOnly").asBoolean()));
    }

    @Test
    void disabledDirectoryCannotUseRecordOnlyOpeningToEnablePublishingOrRetainOldPublishingSwitches() {
        var row = platform();
        row.setStatus("disabled");
        row.setAllowPrepare(false);
        row.setAllowSubmit(false);
        when(platforms.lockByPlatformKey("wechat_mp")).thenReturn(row);
        for (var form : List.of(
                capabilityForm(SocialPlatformCatalogStageEnum.RECORDABLE, true, true, false),
                capabilityForm(SocialPlatformCatalogStageEnum.RECORDABLE, true, false, true),
                capabilityForm(SocialPlatformCatalogStageEnum.CONNECTABLE, true, false, false),
                capabilityForm(SocialPlatformCatalogStageEnum.DELIVERABLE, true, true, true))) {
            assertThatThrownBy(() -> service().controlCapabilities(ADMIN, form)).isInstanceOf(BusinessException.class)
                    .extracting("codeInt").isEqualTo(Code.PLATFORM_CONTROL_ACTION_REQUIRED.getCode());
        }
        row.setAllowPrepare(true);
        assertThatThrownBy(() -> service().controlCapabilities(ADMIN,
                capabilityForm(SocialPlatformCatalogStageEnum.RECORDABLE, true, false, false))).isInstanceOf(BusinessException.class);
        row.setAllowPrepare(false);
        row.setAllowSubmit(true);
        assertThatThrownBy(() -> service().controlCapabilities(ADMIN,
                capabilityForm(SocialPlatformCatalogStageEnum.RECORDABLE, true, false, false))).isInstanceOf(BusinessException.class);
        row.setAllowSubmit(null);
        assertThatThrownBy(() -> service().controlCapabilities(ADMIN,
                capabilityForm(SocialPlatformCatalogStageEnum.RECORDABLE, true, false, false))).isInstanceOf(BusinessException.class);
        row.setAllowSubmit(false);
        row.setAllowPrepare(null);
        assertThatThrownBy(() -> service().controlCapabilities(ADMIN,
                capabilityForm(SocialPlatformCatalogStageEnum.RECORDABLE, true, false, false))).isInstanceOf(BusinessException.class);
        assertThat(row.getStatus()).isEqualTo("disabled");
        verify(platforms, never()).updateById(any(TbSocialPlatform.class));
        verifyNoInteractions(scenes, audit);
    }

    @Test
    void activeDirectoryKeepsExistingPrepareSubmitAndStageDependencies() {
        var row = platform();
        when(platforms.lockByPlatformKey("wechat_mp")).thenReturn(row);
        for (var form : List.of(
                capabilityForm(SocialPlatformCatalogStageEnum.DELIVERABLE, true, true, false),
                capabilityForm(SocialPlatformCatalogStageEnum.DELIVERABLE, true, false, true),
                capabilityForm(SocialPlatformCatalogStageEnum.CONNECTABLE, false, false, false),
                capabilityForm(SocialPlatformCatalogStageEnum.PREPARING, true, false, true))) {
            assertThatThrownBy(() -> service().controlCapabilities(ADMIN, form)).isInstanceOf(BusinessException.class)
                    .extracting("codeInt").isEqualTo(Code.PLATFORM_CONTROL_ACTION_REQUIRED.getCode());
        }
        when(platforms.updateById(row)).thenReturn(1);
        var result = service().controlCapabilities(ADMIN,
                capabilityForm(SocialPlatformCatalogStageEnum.DELIVERABLE, true, true, true));
        assertThat(result.status()).isEqualTo("active");
        assertThat(result.catalogStage()).isEqualTo("deliverable");
        assertThat(result.allowPrepare()).isTrue();
        assertThat(result.allowSubmit()).isTrue();
        verify(audit).recordSystemAction(eq(9L), eq("social_platform"), eq(1L),
                eq("socialPlatform.capabilities.control"), anyString(), eq("deliverable"), eq("succeeded"), anyString(),
                argThat(summary -> summary.path("beforeStatus").asText().equals("active")
                        && summary.path("afterStatus").asText().equals("active")
                        && !summary.path("openingRecordsOnly").asBoolean()));
    }

    @Test
    void recordOnlyOpeningStillRequiresGlobalPermissionAndFreshCas() {
        var form = capabilityForm(SocialPlatformCatalogStageEnum.RECORDABLE, true, false, false);
        doThrow(new BusinessException(Code.ADMIN_PERMISSION_DENIED)).when(permissions)
                .require(ADMIN, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT);
        assertThatThrownBy(() -> service().controlCapabilities(ADMIN, form)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.ADMIN_PERMISSION_DENIED.getCode());
        verifyNoInteractions(platforms, scenes, audit);
        doNothing().when(permissions).require(ADMIN, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT);
        var row = platform();
        row.setStatus("disabled");
        row.setVersion(2L);
        when(platforms.lockByPlatformKey("wechat_mp")).thenReturn(row);
        assertThatThrownBy(() -> service().controlCapabilities(ADMIN, form)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PLATFORM_VERSION_CONFLICT.getCode());
        verify(platforms, never()).updateById(any(TbSocialPlatform.class));
        verifyNoInteractions(audit);
    }

    @Test
    void adminCatalogPageBatchesRealPublishStatisticsAndRegisteredContentTypesAfterPagination() {
        var publishQueries = mock(PublishAccountAdminQueryService.class);
        when(platforms.selectCatalogPage(any(Page.class), any(), any(), any(), any(), any(), any()))
                .thenAnswer(call -> {
                    Page<SocialPlatformCatalogRowDTO> page = call.getArgument(0);
                    assertThat(page.getCurrent()).isEqualTo(2);
                    assertThat(page.getSize()).isEqualTo(20);
                    page.setRecords(List.of(SocialPlatformCatalogRowDTO.from(new SocialPlatformRefDTO(
                                    1L, "wechat_mp", "微信公众号", "active", true, true, true, 1L)),
                            SocialPlatformCatalogRowDTO.from(new SocialPlatformRefDTO(
                                    2L, "douyin", "抖音", "active", true, false, false, 2L))));
                    page.setTotal(14);
                    return page;
                });
        when(scenes.selectRegisteredContentTypes(List.of("wechat_mp", "douyin"))).thenReturn(List.of(
                new PlatformContentTypeDTO("wechat_mp", "article"), new PlatformContentTypeDTO("wechat_mp", "image"),
                new PlatformContentTypeDTO("douyin", "video")));
        when(publishQueries.platformStatistics(ADMIN, List.of("wechat_mp", "douyin"))).thenReturn(Map.of(
                "wechat_mp", new PublishStatisticsDTO(2, 3, 2, 0, 0, 0, 0, 0, null),
                "douyin", PublishStatisticsDTO.empty()));
        var catalog = new SocialPlatformCatalogService(platforms, scenes, permissions, audit, factory.getValidator(),
                null, new PlatformConnectionConfigService(factory.getValidator()), publishQueries);
        var result = catalog.catalogPage(ADMIN, null, null, null, null, null, null, 2, 20);
        var wechat = SocialPlatformVO.from(result.getRecords().getFirst());
        assertThat(result.getTotalCount()).isEqualTo(14);
        assertThat(wechat.supportedContentTypes()).containsExactly("article", "image");
        assertThat(wechat.publishStatistics().attemptCount()).isEqualTo(3);
        assertThat(wechat.publishStatistics().draftSavedCount()).isEqualTo(2);
        assertThat(wechat.publishStatistics().publicCount()).isZero();
        assertThat(wechat.connectionConfig().methods().getFirst().key()).isEqualTo("wechat_app_secret");
        assertThat(SocialPlatformVO.from(result.getRecords().get(1)).publishStatistics().packageCount()).isZero();
        verify(publishQueries).platformStatistics(ADMIN, List.of("wechat_mp", "douyin"));
        verify(scenes).selectRegisteredContentTypes(List.of("wechat_mp", "douyin"));
        verify(platforms, never()).selectList(any());
        verify(audit).recordSystemAction(eq(9L), eq("social_platform"), eq(0L), eq("socialPlatform.catalog.page"),
                isNull(), isNull(), eq("succeeded"), anyString(), argThat(summary -> summary.path("returnedCount").asInt() == 2));
    }

    @Test
    void adminCatalogDeniedPermissionCannotReadDirectoryOrPublishingFacts() {
        var publishQueries = mock(PublishAccountAdminQueryService.class);
        doThrow(new BusinessException(Code.ADMIN_PERMISSION_DENIED)).when(permissions).require(ADMIN, SOCIAL_PLATFORM_READ);
        var catalog = new SocialPlatformCatalogService(platforms, scenes, permissions, audit, factory.getValidator(),
                null, new PlatformConnectionConfigService(factory.getValidator()), publishQueries);
        assertThatThrownBy(() -> catalog.catalogPage(ADMIN, null, null, null, null, null, null, 1, 20))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.ADMIN_PERMISSION_DENIED.getCode());
        verifyNoInteractions(platforms, scenes, publishQueries, audit);
    }

    @Test
    void directoryDisableClosesDeliveryAndReenableDoesNotGrantPublishing() {
        var row = platform();
        row.setAllowPrepare(true);
        row.setAllowSubmit(true);
        row.setCatalogStage("deliverable");
        when(platforms.lockByPlatformKey("wechat_mp")).thenReturn(row);
        when(platforms.updateById(any(TbSocialPlatform.class))).thenReturn(1);
        service().setEnabled(ADMIN, new com.pip.studio.module.account.model.form.SocialPlatformEnabledForm("wechat_mp", 0L, false));
        assertThat(row.getStatus()).isEqualTo("disabled");
        assertThat(row.getAllowAddAccount()).isFalse();
        assertThat(row.getAllowPrepare()).isFalse();
        assertThat(row.getAllowSubmit()).isFalse();
        service().setEnabled(ADMIN, new com.pip.studio.module.account.model.form.SocialPlatformEnabledForm("wechat_mp", 0L, true));
        assertThat(row.getStatus()).isEqualTo("active");
        assertThat(row.getAllowAddAccount()).isTrue();
        assertThat(row.getAllowPrepare()).isFalse();
        assertThat(row.getAllowSubmit()).isFalse();
    }

    @Test
    void directoryEnableRequiresPermissionAndCurrentVersion() {
        var form = new com.pip.studio.module.account.model.form.SocialPlatformEnabledForm("wechat_mp", 0L, true);
        doThrow(new BusinessException(Code.ADMIN_PERMISSION_DENIED)).when(permissions)
                .require(ADMIN, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT);
        assertThatThrownBy(() -> service().setEnabled(ADMIN, form)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(platforms, audit);
        doNothing().when(permissions).require(ADMIN, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT);
        var row = platform();
        row.setVersion(2L);
        when(platforms.lockByPlatformKey("wechat_mp")).thenReturn(row);
        assertThatThrownBy(() -> service().setEnabled(ADMIN, form)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PLATFORM_VERSION_CONFLICT.getCode());
        verify(platforms, never()).updateById(any(TbSocialPlatform.class));
        verifyNoInteractions(audit);
    }

    @Test
    void builtInUnicodeLogoAndBlankAuditReasonPassMetadataValidation() {
        var form = new SocialPlatformSaveForm("douyin", "抖音", SocialPlatformStatusEnum.DISABLED,
                false, false, false, null, null, null, null, null, null,
                "assets/images/platform-logos/抖音.png", null, "recordOnly");
        assertThat(factory.getValidator().validate(form)).isEmpty();
    }

    private PlatformCapabilityControlForm capabilityForm(SocialPlatformCatalogStageEnum stage,
            boolean addAccount, boolean prepare, boolean submit) {
        return new PlatformCapabilityControlForm("wechat_mp", 0L, stage, addAccount, prepare, submit, null, "明确调整目录开关");
    }

    private TbSocialPlatform platform() {
        var platform = new TbSocialPlatform();
        platform.setId(1L);
        platform.setPlatformKey("wechat_mp");
        platform.setName("微信公众号");
        platform.setStatus("active");
        platform.setVersion(0L);
        return platform;
    }

    private SocialPlatformSaveForm platformForm() {
        return new SocialPlatformSaveForm("wechat_mp", "微信公众号", SocialPlatformStatusEnum.DISABLED,
                false, false, false, null, "创建测试目录");
    }

    private PlatformSceneSaveForm sceneForm(CreationContentTypeEnum contentType, PlatformDeliveryModeEnum mode,
                                            PlatformDeliveryActionEnum action, Long version) {
        return new PlatformSceneSaveForm("wechat_mp", "wechat_mp.fixture.draft", "测试场景",
                contentType, null, mode, action, version, "维护测试场景");
    }

    private SocialPlatformCatalogService service() {
        return new SocialPlatformCatalogService(platforms, scenes, permissions, audit, factory.getValidator());
    }
}
