package com.pip.studio.module.account.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.model.dto.PlatformAccountCredentialStateDTO;
import com.pip.studio.module.account.model.dto.PlatformProtocolBindingSnapshotDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO;
import com.pip.studio.module.external.account.client.AccountConnectionClient;
import com.pip.studio.module.external.account.client.WechatAccessTokenClient;
import com.pip.studio.module.external.account.client.WechatAppSecretConnectionClient;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 无秘密状态及治理三方目标核对资产；不替代数据库/供应商 Owner 全链。 */
class AccountConnectionStateQueryContractTest {
    private static final String HASH = "a".repeat(64);
    private final TbPlatformAccountMapper accounts = mock(TbPlatformAccountMapper.class);
    private final WorkspaceCredentialService credentials = mock(WorkspaceCredentialService.class);
    private final PlatformProtocolBindingService bindings = mock(PlatformProtocolBindingService.class);
    private final AccountConnectionClient client = mock(AccountConnectionClient.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final AccountConnectionStateQueryService service = new AccountConnectionStateQueryService(accounts,
            mock(PlatformAccountIdentityService.class), credentials, mock(WorkspaceService.class), bindings, mapper, List.of(client));

    @Test
    void firstConfiguredAccountRequiresSelectionWithoutClaimingConnectionSupport() throws InterruptedException {
        var account = account();
        when(client.identityMode()).thenReturn(PlatformProtocolIdentityModeEnum.CONFIGURED);
        when(client.supportsManualSecret()).thenReturn(true);
        when(credentials.state(account)).thenReturn(new PlatformAccountCredentialStateDTO(1L, 2L, 1, 1,
                null, "missing", null, null, false));
        var state = service.state(account);
        assertThat(state.bindingSelectionRequired()).isTrue();
        assertThat(state.connectionSupported()).isFalse();
        assertThat(state.manualSecretSupported()).isFalse();
        assertThat(state.productDescription()).isNull();
        verify(client, never()).verify(any());
    }

    @Test
    void fixedFirstAccountRetainsItsExistingPath() {
        var account = account();
        when(client.identityMode()).thenReturn(PlatformProtocolIdentityModeEnum.FIXED);
        when(client.platformKeys()).thenReturn(Set.of("fixture"));
        when(client.supportsManualSecret()).thenReturn(true);
        var state = service.state(account);
        assertThat(state.bindingSelectionRequired()).isFalse();
        assertThat(state.connectionSupported()).isTrue();
    }

    @Test
    void configuredExistingAccountStillRequiresAnExactSceneAndRuleSelection() throws Exception {
        var account = account();
        account.setConnectionStrategyKey("fixture_secret");
        account.setConnectionBindingJson(mapper.writeValueAsString(binding(HASH, HASH)));
        when(client.strategyKey()).thenReturn("fixture_secret");
        when(client.identityMode()).thenReturn(PlatformProtocolIdentityModeEnum.CONFIGURED);
        when(client.platformKeys()).thenReturn(Set.of());
        when(client.protocolKey()).thenReturn("fixture_protocol");
        when(client.minProtocolContractVersion()).thenReturn(1);
        when(client.maxProtocolContractVersion()).thenReturn(1);
        when(client.supportsManualSecret()).thenReturn(true);
        when(client.productDescription()).thenReturn(
                com.pip.studio.module.external.account.model.dto.AccountConnectionProductDescriptionDTO.generic());
        var state = service.state(account);
        assertThat(state.connectionSupported()).isTrue();
        assertThat(state.bindingSelectionRequired()).isTrue();
        assertThat(state.productDescription()).isNotNull();
        verify(client, never()).verify(any());
    }

    @Test
    void deployedWechatDescriptionExposesOnlyCredentialEvidenceWithoutCallingTheSupplier() throws Exception {
        var tokenClient = mock(WechatAccessTokenClient.class);
        var wechat = new WechatAppSecretConnectionClient(tokenClient);
        var account = account();
        account.setPlatformKey("wechat_mp");
        when(credentials.state(account)).thenReturn(new PlatformAccountCredentialStateDTO(1L, 2L, 1, 1,
                null, "missing", null, null, false));
        var identityService = mock(PlatformAccountIdentityService.class);
        var query = new AccountConnectionStateQueryService(accounts, identityService, credentials,
                mock(WorkspaceService.class), bindings, mapper, List.of(wechat));
        var state = query.state(account);
        assertThat(state.connectionSupported()).isTrue();
        assertThat(state.credentialCurrentlyValid()).isFalse();
        assertThat(state.providerRevocationSupported()).isFalse();
        assertThat(state.productDescription().identityLabel()).isEqualTo("AppID");
        assertThat(state.productDescription().secretLabel()).isEqualTo("AppSecret");
        assertThat(state.productDescription().verificationMeaning()).contains("不能据此", "草稿写入资格");
        // 描述是无秘密的查询响应，不修改账号权限，不访问供应商。
        var description = mapper.valueToTree(com.pip.studio.module.account.model.vo.AccountConnectionProductDescriptionVO
                .from(state.productDescription()));
        assertThat(description.path("supportedOperations").toString()).isEqualTo("[\"verify\",\"refresh\",\"disconnect\"]");
        assertThat(account.getScopesJson()).isNull();
        verify(tokenClient, never()).accessToken(any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void governanceRejectsAnOldGrantAtAnotherEndpointEvenForTheSameApplication() throws Exception {
        var account = account();
        account.setConnectionStrategyKey("fixture_secret");
        account.setConnectionBindingJson(mapper.writeValueAsString(binding(HASH, "b".repeat(64))));
        when(accounts.selectOne(any())).thenReturn(account);
        var scene = new PlatformSceneRefDTO(5L, "fixture", "fixture.article", "文章", "article", null,
                "serverApi", "saveDraft", "draftSaved", 3L, null, false, false, 0L);
        var rule = new PlatformSceneRuleRefDTO(3L, "fixture.article", 1, 0L, "active", HASH, null);
        when(bindings.resolve(scene, 3L, HASH, rule.spec())).thenReturn(binding(HASH, "b".repeat(64)));
        var context = WorkspaceRequestContext.builder().workspaceId(1L).operatorUserId(4L).build();
        assertThatThrownBy(() -> service.requireRuleTarget(context, 2L, scene, rule,
                mapper.writeValueAsString(binding(HASH, HASH))))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.PLATFORM_PROTOCOL_BINDING_CHANGED.getCode());
        verify(client, never()).verify(any());
    }

    @Test
    void ordinaryRuleHashChangeDoesNotForceReauthorizationButMissingGrantBindingIsRejected() throws Exception {
        var account = account();
        account.setConnectionStrategyKey("fixture_secret");
        account.setConnectionBindingJson(mapper.writeValueAsString(binding(HASH, HASH)));
        when(accounts.selectOne(any())).thenReturn(account);
        var scene = new PlatformSceneRefDTO(5L, "fixture", "fixture.article", "文章", "article", null,
                "serverApi", "saveDraft", "draftSaved", 3L, null, false, false, 0L);
        var rule = new PlatformSceneRuleRefDTO(3L, "fixture.article", 1, 0L, "active", HASH, null);
        when(bindings.resolve(scene, 3L, HASH, rule.spec())).thenReturn(binding("b".repeat(64), HASH));
        var context = WorkspaceRequestContext.builder().workspaceId(1L).operatorUserId(4L).build();
        service.requireRuleTarget(context, 2L, scene, rule, mapper.writeValueAsString(binding(HASH, HASH)));
        assertThatThrownBy(() -> service.requireRuleTarget(context, 2L, scene, rule, null))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.PLATFORM_PROTOCOL_BINDING_CHANGED.getCode());
    }

    private TbPlatformAccount account() {
        var account = new TbPlatformAccount();
        account.setId(2L);
        account.setWorkspaceId(1L);
        account.setPlatformKey("fixture");
        return account;
    }

    private PlatformProtocolBindingSnapshotDTO binding(String ruleHash, String endpointHash) {
        return new PlatformProtocolBindingSnapshotDTO(1, "fixture", "fixture_secret", "fixture_protocol", 1,
                "fixture_endpoint", HASH, endpointHash, "fixture.article", 3L, ruleHash);
    }
}
