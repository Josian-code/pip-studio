package com.pip.studio.module.account.service;

import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.mapper.TbPlatformEvidenceMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.entity.TbPlatformScene;
import com.pip.studio.module.account.model.form.PlatformEvidenceSaveForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import jakarta.validation.Validation;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import jakarta.validation.ValidatorFactory;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class PlatformEvidenceServiceTest {
    private static final ValidatorFactory VALIDATOR_FACTORY = Validation.buildDefaultValidatorFactory();

    @AfterAll
    static void closeValidator() {
        VALIDATOR_FACTORY.close();
    }

    @Test
    void rejectsReviewDueBeforeObservedAt() {
        TbPlatformScene scene = new TbPlatformScene();
        scene.setSceneKey("wechat_mp.article.draft");
        scene.setVersion(1L);
        var scenes = mock(TbPlatformSceneMapper.class);
        org.mockito.Mockito.when(scenes.lockBySceneKey("wechat_mp.article.draft")).thenReturn(scene);
        var service = new PlatformEvidenceService(
                mock(TbPlatformEvidenceMapper.class),
                scenes,
                mock(SocialPlatformCatalogService.class),
                mock(PlatformRuleService.class),
                mock(AdminPermissionService.class),
                mock(AuditLogService.class),
                VALIDATOR_FACTORY.getValidator());
        var observedAt = Instant.parse("2026-10-02T00:00:00Z");
        var form = new PlatformEvidenceSaveForm(
                "wechat_mp.article.draft", null,
                com.pip.studio.common.enums.PlatformEvidenceTypeEnum.OFFICIAL_DOCUMENT,
                "https://example.com/spec", observedAt, "范围", "",
                observedAt.minusSeconds(1), 1L, null, null,
                "测试复查期限");

        assertThatThrownBy(() -> service.append(
                new com.pip.studio.module.user.model.dto.CurrentUserIdentity(1L, "admin", "admin"), form))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("复查时间不能早于查阅时间");
    }
}
