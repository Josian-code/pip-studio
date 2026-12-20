package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.entity.TbPlatformRuleBundle;
import com.pip.studio.module.account.entity.TbPlatformScene;
import com.pip.studio.module.account.entity.TbSocialPlatform;
import com.pip.studio.module.account.mapper.TbPlatformRuleBundleMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbSocialPlatformMapper;
import com.pip.studio.module.account.model.dto.PlatformConfigDependencyDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO;
import com.pip.studio.module.account.model.form.PlatformProductionControlForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.publish.service.PlatformDisableImpactQueryService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlatformProductionControlServiceTest {
    @Test
    void opensExistingCatalogOnlyAfterApprovalAndPreservesAccountPolicy() {
        var platforms = mock(TbSocialPlatformMapper.class);
        var scenes = mock(TbPlatformSceneMapper.class);
        var rules = mock(TbPlatformRuleBundleMapper.class);
        var approvals = mock(PlatformProductionApprovalService.class);
        var dependencies = mock(PlatformConfigDependencyQueryService.class);
        var ruleService = mock(PlatformRuleService.class);
        var catalog = mock(SocialPlatformCatalogService.class);
        var impacts = mock(PlatformDisableImpactQueryService.class);
        var service = new PlatformProductionControlService(mock(AdminPermissionService.class), platforms, scenes,
                rules, approvals, dependencies, ruleService, catalog, mock(AuditLogService.class),
                mock(Validator.class), impacts);
        var actor = new CurrentUserIdentity(55L, "测试", "admin");
        var form = new PlatformProductionControlForm("telegram", 5L, true, "telegram.image.submit", 42L, "核对批准");
        var platform = new TbSocialPlatform();
        platform.setId(1L);
        platform.setVersion(5L);
        platform.setPlatformKey(form.platformKey());
        platform.setStatus("active");
        platform.setAllowAddAccount(false);
        platform.setAllowPrepare(false);
        platform.setAllowSubmit(false);
        var scene = new TbPlatformScene();
        scene.setPlatformKey(form.platformKey());
        scene.setSceneKey(form.sceneKey());
        scene.setDisabled(true);
        scene.setCurrentRuleBundleId(18L);
        var rule = new TbPlatformRuleBundle();
        rule.setId(18L);
        rule.setSceneKey(form.sceneKey());
        when(platforms.lockByPlatformKey("telegram")).thenReturn(platform);
        when(scenes.lockBySceneKey(form.sceneKey())).thenReturn(scene);
        when(rules.lockForGovernance(18L)).thenReturn(rule);
        when(ruleService.rule(18L)).thenReturn(mock(PlatformSceneRuleRefDTO.class));
        when(dependencies.inspect(null, 18L, null)).thenReturn(new PlatformConfigDependencyDTO(true, 1, List.of()));
        doThrow(new BusinessException(Code.PLATFORM_REVIEW_INVALID)).doNothing()
                .when(approvals).requireOpening(actor, 42L, scene, rule);
        assertThrows(BusinessException.class, () -> service.controlPlatform(actor, form));
        verify(platforms, never()).updateById(any(TbSocialPlatform.class));
        assertFalse(platform.getAllowSubmit());
        when(platforms.updateById(platform)).thenReturn(1);
        service.controlPlatform(actor, form);
        verify(approvals, times(2)).requireOpening(actor, 42L, scene, rule);
        assertTrue(platform.getAllowPrepare());
        assertTrue(platform.getAllowSubmit());
        assertFalse(platform.getAllowAddAccount());
        assertTrue(scene.getDisabled());
        verifyNoInteractions(impacts);
        assertThrows(BusinessException.class, () -> service.controlPlatform(actor, form));
        verify(platforms, times(1)).updateById(platform);
    }
}
