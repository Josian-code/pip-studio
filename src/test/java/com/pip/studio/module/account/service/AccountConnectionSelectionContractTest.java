package com.pip.studio.module.account.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.entity.TbPlatformRuleBundle;
import com.pip.studio.module.account.mapper.TbPlatformRuleBundleMapper;
import com.pip.studio.module.account.model.dto.AccountConnectionRuleSnapshotDTO;
import com.pip.studio.module.account.model.dto.AccountCredentialSnapshotDTO;
import com.pip.studio.module.account.model.dto.PlatformProtocolBindingSnapshotDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO;
import com.pip.studio.module.account.model.dto.SocialPlatformRefDTO;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.external.account.client.AccountConnectionClient;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointRegistry;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

/** 选择、候选权限及精确原绑定的组件资产；不是供应商/数据库 Owner 全链验收。 */
class AccountConnectionSelectionContractTest {
    private static final String HASH = "a".repeat(64);

    @Test
    void oldFixedSnapshotDoesNotGainNullFieldsOrLoseItsOriginalNullCredentialVersion() throws Exception {
        var mapper = new ObjectMapper();
        var original = new AccountCredentialSnapshotDTO(1L, "wechat_mp", "fixture", 1, 1, null, "wechat_secret");
        var encoded = mapper.readTree(mapper.writeValueAsString(original));
        assertThat(encoded.has("ruleSelection")).isFalse();
        assertThat(encoded.has("protocolBinding")).isFalse();
        assertThat(encoded.has("credentialVersion")).isTrue();
        assertThat(encoded.path("credentialVersion").isNull()).isTrue();
        assertThat(mapper.readValue(encoded.toString(), AccountCredentialSnapshotDTO.class)).isEqualTo(original);
    }

    @Test
    void incompleteSelectionAndChangedEndpointNeverBecomeFixedFallbacks() {
        assertThatThrownBy(() -> AccountConnectionBindingService.requireRequestSelection("fixture.article", null, HASH))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.PARAM_VERIFY_FAILED.getCode());
        var old = binding(HASH);
        assertThat(AccountConnectionBindingService.sameTarget(old, binding("b".repeat(64)))).isFalse();
        assertThat(AccountConnectionBindingService.sameTarget(old, null)).isFalse();
        assertThat(AccountConnectionBindingService.matchesRequest(new AccountConnectionRuleSnapshotDTO(
                "fixture.article", 4L, HASH, LocalDateTime.now(ZoneOffset.UTC)), "fixture.article", 4L, HASH)).isTrue();
    }

    @Test
    void independentCandidateCanFreezeConfiguredIdentityNotListedInCode() throws InterruptedException {
        var catalog = mock(SocialPlatformCatalogService.class);
        var rules = mock(PlatformRuleService.class);
        var rows = mock(TbPlatformRuleBundleMapper.class);
        var bindings = mock(PlatformProtocolBindingService.class);
        var admins = mock(AdminPermissionService.class);
        var client = mock(AccountConnectionClient.class);
        var service = new AccountConnectionBindingService(catalog, rules, mock(PlatformRuleSelectionService.class), rows,
                bindings, mock(PlatformProtocolEndpointRegistry.class), admins, mock(WorkspaceService.class),
                mock(PlatformAccountIdentityService.class), mock(AccountConnectionStateQueryService.class), List.of(client));
        var platform = "fixture_" + java.util.UUID.randomUUID().toString().replace("-", "");
        var scene = new PlatformSceneRefDTO(3L, platform, platform + ".article", "Fixture", "article", "richArticle",
                "serverApi", "saveDraft", "draftSaved", null, null, true, false, 1L);
        var spec = new PlatformRuleSpecDTO(1, "fixture_adapter", 1, 1, "fixture_secret", List.of(), null,
                List.of(), List.of(), "fixture_style", 1);
        var rule = new PlatformSceneRuleRefDTO(4L, scene.sceneKey(), 1, 1L, "draft", HASH, spec);
        when(catalog.scene(scene.sceneKey())).thenReturn(scene);
        when(catalog.platform(platform)).thenReturn(new SocialPlatformRefDTO(3L, platform, "Fixture", "active", true, false, false, 1L));
        when(rules.lockEvidenceRule(4L)).thenReturn(rule);
        var row = new TbPlatformRuleBundle();
        row.setCreateUserId(9L);
        row.setUpdateUserId(10L);
        when(rows.selectById(4L)).thenReturn(row);
        var binding = new PlatformProtocolBindingSnapshotDTO(1, platform, "fixture_secret", "fixture_protocol", 1,
                "fixture_endpoint", HASH, HASH, scene.sceneKey(), 4L, HASH);
        when(bindings.resolve(any(), anyLong(), any(), any())).thenReturn(binding);
        when(client.strategyKey()).thenReturn("fixture_secret");
        when(client.identityMode()).thenReturn(PlatformProtocolIdentityModeEnum.CONFIGURED);
        when(client.platformKeys()).thenReturn(Set.of());
        when(client.protocolKey()).thenReturn("fixture_protocol");
        when(client.minProtocolContractVersion()).thenReturn(1);
        when(client.maxProtocolContractVersion()).thenReturn(1);
        var context = WorkspaceRequestContext.builder().workspaceId(1L).operatorUserId(2L).build();
        var account = new TbPlatformAccount();
        account.setId(5L);
        account.setPlatformKey(platform);
        var result = service.prepare(context, account, scene.sceneKey(), 4L, HASH);
        assertThat(result.client()).isSameAs(client);
        assertThat(result.binding()).isEqualTo(binding);
        assertThat(result.rule().bootstrapValidUntil()).isAfter(LocalDateTime.now(ZoneOffset.UTC));
        verify(admins).require(any(), any(), any());
        verify(client, never()).verify(any());
        row.setUpdateUserId(2L);
        assertThatThrownBy(() -> service.prepare(context, account, scene.sceneKey(), 4L, HASH))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.PLATFORM_PROTOCOL_BINDING_INVALID.getCode());
    }

    private PlatformProtocolBindingSnapshotDTO binding(String endpointHash) {
        return new PlatformProtocolBindingSnapshotDTO(1, "fixture", "fixture_secret", "fixture_protocol", 1,
                "fixture_endpoint", HASH, endpointHash, "fixture.article", 4L, HASH);
    }

}
