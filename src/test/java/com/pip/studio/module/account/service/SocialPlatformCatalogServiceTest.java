package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.entity.TbPlatformScene;
import com.pip.studio.module.account.entity.TbSocialPlatform;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbSocialPlatformMapper;
import com.pip.studio.module.account.model.form.PlatformSceneSaveForm;
import com.pip.studio.module.account.model.form.SocialPlatformSaveForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_CONFIG_EDIT;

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
