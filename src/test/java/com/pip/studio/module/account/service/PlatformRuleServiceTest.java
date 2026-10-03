package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.entity.TbPlatformRuleBundle;
import com.pip.studio.module.account.entity.TbPlatformScene;
import com.pip.studio.module.account.mapper.TbPlatformRuleBundleMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.model.form.PlatformRuleSaveForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_CONFIG_EDIT;

@ExtendWith(MockitoExtension.class)
class PlatformRuleServiceTest {
    private static final CurrentUserIdentity ADMIN = new CurrentUserIdentity(9L, "admin", "admin");
    private static final String SCENE = "fixture.article.draft";
    @Mock private TbPlatformRuleBundleMapper rules;
    @Mock private TbPlatformSceneMapper scenes;
    @Mock private AuditLogService audit;
    @Mock private AdminPermissionService permissions;
    private final PlatformRuleValidationService validation = new PlatformRuleValidationService();
    private final ValidatorFactory factory = Validation.buildDefaultValidatorFactory();

    @AfterEach
    void closeValidator() {
        factory.close();
    }

    @Test
    void allocatesVersionFromLockedSceneAndNeverActivatesRule() {
        TbPlatformScene scene = new TbPlatformScene();
        scene.setSceneKey(SCENE);
        scene.setNextVersionNo(7);
        scene.setVersion(2L);
        scene.setCurrentRuleBundleId(100L);
        when(scenes.lockBySceneKey(SCENE)).thenReturn(scene);
        when(scenes.updateById(any(TbPlatformScene.class))).thenReturn(1);
        when(rules.insert(any(TbPlatformRuleBundle.class))).thenAnswer(invocation -> {
            invocation.<TbPlatformRuleBundle>getArgument(0).setId(9007199254740993L);
            return 1;
        });

        var result = service().saveDraft(ADMIN, new PlatformRuleSaveForm(SCENE, null, null,
                PlatformRuleTestFixtures.rule(), 2L, "创建测试规则"));

        assertThat(result.versionNo()).isEqualTo(7);
        assertThat(result.version()).isZero();
        assertThat(result.status()).isEqualTo("draft");
        assertThat(scene.getNextVersionNo()).isEqualTo(8);
        assertThat(scene.getCurrentRuleBundleId()).isEqualTo(100L);
        var order = inOrder(scenes, rules);
        order.verify(scenes).lockBySceneKey(SCENE);
        order.verify(scenes).updateById(scene);
        order.verify(rules).insert(any(TbPlatformRuleBundle.class));
    }

    @Test
    void updatesOnlyDraftAtExpectedCasVersion() {
        TbPlatformRuleBundle row = draft();
        when(rules.selectById(21L)).thenReturn(row);
        when(rules.updateDraft(any(), eq(3L), eq("draft"))).thenReturn(1);
        var result = service().saveDraft(ADMIN, new PlatformRuleSaveForm(SCENE, 21L, 3L,
                PlatformRuleTestFixtures.rule(), null, "更新测试规则"));
        assertThat(result.version()).isEqualTo(4L);
        assertThat(result.versionNo()).isEqualTo(7);
        ArgumentCaptor<TbPlatformRuleBundle> updated = ArgumentCaptor.forClass(TbPlatformRuleBundle.class);
        verify(rules).updateDraft(updated.capture(), eq(3L), eq("draft"));
        assertThat(updated.getValue().getUpdateUserId()).isEqualTo(ADMIN.userId());
        verifyNoInteractions(scenes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"validated", "inReview", "canary", "active", "retired", "unknown"})
    void refusesEditingAnyNonDraftState(String state) {
        TbPlatformRuleBundle row = draft();
        row.setStatus(state);
        when(rules.selectById(21L)).thenReturn(row);
        assertThatThrownBy(() -> service().saveDraft(ADMIN,
                new PlatformRuleSaveForm(SCENE, 21L, 3L, PlatformRuleTestFixtures.rule(), null, "更新测试规则")))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.PLATFORM_RULE_IMMUTABLE.getCode());
        verify(rules, never()).updateDraft(any(), any(), any());
        verifyNoInteractions(scenes, audit);
    }

    @Test
    void concurrentPublicationOrEditRejectsZeroRowCasWithoutSuccessAudit() {
        when(rules.selectById(21L)).thenReturn(draft());
        when(rules.updateDraft(any(), eq(3L), eq("draft"))).thenReturn(0);
        assertThatThrownBy(() -> service().saveDraft(ADMIN,
                new PlatformRuleSaveForm(SCENE, 21L, 3L, PlatformRuleTestFixtures.rule(), null, "更新测试规则")))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.PLATFORM_VERSION_CONFLICT.getCode());
        verifyNoInteractions(audit);
    }

    @Test
    void rejectsUnknownSceneAndActorWithoutExplicitPermissionBeforeCreating() {
        var owner = new CurrentUserIdentity(10L, "owner", "owner");
        doThrow(new BusinessException(Code.ADMIN_PERMISSION_DENIED)).when(permissions)
                .require(owner, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT);
        assertThatThrownBy(() -> service().saveDraft(owner,
                new PlatformRuleSaveForm(SCENE, null, null, PlatformRuleTestFixtures.rule(), 0L, "创建测试规则")))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.ADMIN_PERMISSION_DENIED.getCode());
        verifyNoInteractions(rules, scenes);
        assertThatThrownBy(() -> service().saveDraft(ADMIN,
                new PlatformRuleSaveForm(SCENE, null, null, PlatformRuleTestFixtures.rule(), 0L, "创建测试规则")))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.SOCIAL_PLATFORM_NOT_FOUND.getCode());
        verifyNoInteractions(rules, audit);
    }

    @Test
    void rejectsStaleVersionWrongSceneAndCorruptRead() {
        TbPlatformRuleBundle row = draft();
        when(rules.selectById(21L)).thenReturn(row);
        assertThatThrownBy(() -> service().saveDraft(ADMIN,
                new PlatformRuleSaveForm(SCENE, 21L, 2L, PlatformRuleTestFixtures.rule(), null, "更新测试规则")))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.PLATFORM_VERSION_CONFLICT.getCode());
        assertThatThrownBy(() -> service().saveDraft(ADMIN,
                new PlatformRuleSaveForm("other.article.draft", 21L, 3L, PlatformRuleTestFixtures.rule(), null, "更新测试规则")))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.PLATFORM_RULE_NOT_FOUND.getCode());
        var compiled = validation.compile(PlatformRuleTestFixtures.rule());
        row.setRuleJson(compiled.ruleJson());
        row.setRuleHash("corrupted");
        row.setSchemaVersion(1);
        row.setAdapterKey(compiled.spec().adapterKey());
        assertThatThrownBy(() -> service().rule(21L)).isInstanceOf(BusinessException.class);
        row.setRuleHash(compiled.ruleHash());
        assertThat(service().rule(21L).ruleHash()).isEqualTo(compiled.ruleHash());
    }

    private TbPlatformRuleBundle draft() {
        TbPlatformRuleBundle row = new TbPlatformRuleBundle();
        row.setId(21L);
        row.setSceneKey(SCENE);
        row.setStatus("draft");
        row.setVersion(3L);
        row.setVersionNo(7);
        var compiled = validation.compile(PlatformRuleTestFixtures.rule());
        row.setRuleJson(compiled.ruleJson());
        row.setRuleHash(compiled.ruleHash());
        row.setSchemaVersion(compiled.spec().schemaVersion());
        row.setAdapterKey(compiled.spec().adapterKey());
        return row;
    }

    private PlatformRuleService service() {
        return new PlatformRuleService(rules, scenes, validation, permissions, audit, factory.getValidator());
    }
}
