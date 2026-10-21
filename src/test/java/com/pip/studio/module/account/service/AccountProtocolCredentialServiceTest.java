package com.pip.studio.module.account.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountAuthorizationStatusEnum;
import com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.model.dto.PlatformProtocolBindingSnapshotDTO;
import com.pip.studio.module.account.model.dto.PlatformProtocolCredentialReadDTO;
import com.pip.studio.module.external.account.client.AccountConnectionClient;
import com.pip.studio.module.external.account.model.dto.PlatformProtocolCredentialDTO;
import com.pip.studio.module.external.publish.model.dto.PublishProviderQueryTargetDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 凭据 Owner 定向资产；仅编译，事务运行及并发锁序由用户隔离环境验收。 */
@ExtendWith(MockitoExtension.class)
class AccountProtocolCredentialServiceTest {
    @Mock PlatformAccountIdentityService identities;
    @Mock AccountConnectionBindingService bindings;
    @Mock WorkspaceCredentialService credentials;
    @Mock AccountConnectionClient client;
    private AccountProtocolCredentialService service;
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(100L).operatorUserId(9L).build();
    private final PlatformProtocolBindingSnapshotDTO binding = new PlatformProtocolBindingSnapshotDTO(
            1, "test_dynamic", "test_secret", "test_protocol", 1, "test_endpoint",
            "a".repeat(64), "b".repeat(64), "test_dynamic.article", 30L, "c".repeat(64));
    private final PlatformProtocolCredentialReadDTO expected = new PlatformProtocolCredentialReadDTO(200L, 2, 3, 0L, binding);

    @BeforeEach
    void createOwner() {
        service = new AccountProtocolCredentialService(identities, bindings, credentials);
    }

    @Test
    void deliveryLocksExplicitAccountThenReadsExactCredentialWithPublishNotManagePermission() {
        var account = account();
        when(identities.lockAccount(context, 200L, WorkspacePermissionEnum.PUBLISH_WRITE)).thenReturn(account);
        configureClient(account);
        when(credentials.readProtocolSecret(context, account, "test_secret", 0L,
                WorkspacePermissionEnum.PUBLISH_WRITE)).thenReturn("one-call-secret");
        var result = service.readForDelivery(context, expected);
        assertThat(result.platformKey()).isEqualTo("test_dynamic");
        assertThat(result.credentialVersion()).isZero();
        assertThat(result.context().identityVersion()).isEqualTo(2);
        assertThat(result.secret()).isEqualTo("one-call-secret");
        var order = inOrder(identities, bindings, credentials);
        order.verify(identities).lockAccount(context, 200L, WorkspacePermissionEnum.PUBLISH_WRITE);
        order.verify(bindings).requireAccountTarget(account, binding);
        order.verify(bindings).target(binding);
        order.verify(bindings).client("test_dynamic", "test_secret", binding);
        order.verify(credentials).readProtocolSecret(context, account, "test_secret", 0L, WorkspacePermissionEnum.PUBLISH_WRITE);
        order.verify(bindings).target(binding);
        verify(identities, never()).lockAccount(any(), any(), eq(WorkspacePermissionEnum.ACCOUNT_MANAGE));
    }

    @Test
    void queryUsesReadPermissionAndDeliveryCannotBorrowIt() {
        var account = account();
        when(identities.lockAccount(context, 200L, WorkspacePermissionEnum.PUBLISH_READ)).thenReturn(account);
        configureClient(account);
        when(credentials.readProtocolSecret(context, account, "test_secret", 0L,
                WorkspacePermissionEnum.PUBLISH_READ)).thenReturn("query-secret");
        assertThat(service.readForQuery(context, expected).secret()).isEqualTo("query-secret");
        doThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN)).when(identities)
                .lockAccount(context, 200L, WorkspacePermissionEnum.PUBLISH_WRITE);
        assertThatThrownBy(() -> service.readForDelivery(context, expected)).isInstanceOf(BusinessException.class);
        verify(credentials, never()).readProtocolSecret(any(), any(), any(), any(), eq(WorkspacePermissionEnum.PUBLISH_WRITE));
    }

    @Test
    void wrongAccountVersionsOrWorkspaceFailBeforeSecretRead() {
        var account = account();
        when(identities.lockAccount(context, 200L, WorkspacePermissionEnum.PUBLISH_WRITE)).thenReturn(account);
        for (var mutate : java.util.List.<java.util.function.Consumer<TbPlatformAccount>>of(
                value -> value.setWorkspaceId(101L), value -> value.setId(201L),
                value -> value.setIdentityVersion(4), value -> value.setAuthVersion(4),
                value -> value.setPlatformKey("other"), value -> value.setExternalAccountId(""))) {
            var fresh = account();
            account.setWorkspaceId(fresh.getWorkspaceId());
            account.setId(fresh.getId());
            account.setIdentityVersion(fresh.getIdentityVersion());
            account.setAuthVersion(fresh.getAuthVersion());
            account.setPlatformKey(fresh.getPlatformKey());
            account.setExternalAccountId(fresh.getExternalAccountId());
            mutate.accept(account);
            assertThatThrownBy(() -> service.readForDelivery(context, expected))
                    .isInstanceOf(BusinessException.class).extracting("codeInt")
                    .isEqualTo(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT.getCode());
        }
        verifyNoInteractions(bindings, credentials);
    }

    @Test
    void revokedOrExpiredAuthorizationDoesNotReadSecrets() {
        var account = account();
        when(identities.lockAccount(context, 200L, WorkspacePermissionEnum.PUBLISH_WRITE)).thenReturn(account);
        for (var status : java.util.List.of(AccountAuthorizationStatusEnum.REVOKED, AccountAuthorizationStatusEnum.EXPIRED,
                AccountAuthorizationStatusEnum.CONFIGURED)) {
            account.setAuthStatus(status.getValue());
            assertThatThrownBy(() -> service.readForDelivery(context, expected)).isInstanceOf(BusinessException.class);
        }
        account.setAuthStatus(AccountAuthorizationStatusEnum.AUTHORIZED.getValue());
        account.setConnectionValidUntil(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(1));
        assertThatThrownBy(() -> service.readForDelivery(context, expected)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(bindings, credentials);
    }

    @Test
    void changedTargetOrMissingVersionCannotReachDecryption() {
        when(identities.lockAccount(context, 200L, WorkspacePermissionEnum.PUBLISH_WRITE)).thenReturn(account());
        doThrow(new BusinessException(Code.PLATFORM_PROTOCOL_BINDING_CHANGED)).when(bindings)
                .requireAccountTarget(any(), eq(binding));
        assertThatThrownBy(() -> service.readForDelivery(context, expected)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.readForDelivery(context,
                new PlatformProtocolCredentialReadDTO(200L, 2, 3, null, binding))).isInstanceOf(BusinessException.class);
        verifyNoInteractions(credentials);
    }

    @Test
    void endpointUnavailableBeforeStorageReadDoesNotDecrypt() {
        var account = account();
        when(identities.lockAccount(context, 200L, WorkspacePermissionEnum.PUBLISH_WRITE)).thenReturn(account);
        when(bindings.target(binding)).thenThrow(new BusinessException(Code.PLATFORM_PROTOCOL_ENDPOINT_UNAVAILABLE));

        assertThatThrownBy(() -> service.readForDelivery(context, expected)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(credentials, client);
    }

    @Test
    void endpointChangedDuringCredentialWaitDoesNotReturnDecryptedSecret() {
        var account = account();
        when(identities.lockAccount(context, 200L, WorkspacePermissionEnum.PUBLISH_WRITE)).thenReturn(account);
        configureClient(account);
        when(bindings.target(binding)).thenReturn(null)
                .thenThrow(new BusinessException(Code.PLATFORM_PROTOCOL_BINDING_CHANGED));
        when(credentials.readProtocolSecret(context, account, "test_secret", 0L,
                WorkspacePermissionEnum.PUBLISH_WRITE)).thenReturn("must-not-leave-owner");

        assertThatThrownBy(() -> service.readForDelivery(context, expected)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PLATFORM_PROTOCOL_BINDING_CHANGED.getCode());
        var order = inOrder(bindings, credentials);
        order.verify(bindings).target(binding);
        order.verify(credentials).readProtocolSecret(context, account, "test_secret", 0L, WorkspacePermissionEnum.PUBLISH_WRITE);
        order.verify(bindings).target(binding);
    }

    @Test
    void secretsAreExcludedFromSerializationAndTransactionBoundariesAreExplicit() throws Exception {
        var secret = new PlatformProtocolCredentialDTO(null, "test_dynamic", "external", 0L,
                "a".repeat(64), "b".repeat(64), "must-not-leak");
        var query = new PublishProviderQueryTargetDTO(100L, 1L, 200L, "test_dynamic", "adapter", 1, "ref",
                null, secret.bindingHash(), secret.endpointProfileHash(), 0L, secret);
        var mapper = new ObjectMapper();
        assertThat(mapper.writeValueAsString(secret)).doesNotContain("must-not-leak", "secret");
        assertThat(mapper.writeValueAsString(query)).doesNotContain("must-not-leak");
        assertThat(mapper.valueToTree(query).has("credential")).isFalse();
        assertThat(mapper.valueToTree(query).path("credentialVersion").asLong()).isZero();
        assertThat(secret.toString() + query).doesNotContain("must-not-leak");
        for (String method : java.util.List.of("readForDelivery", "readForQuery")) {
            assertThat(AccountProtocolCredentialService.class.getMethod(method,
                    WorkspaceRequestContext.class, PlatformProtocolCredentialReadDTO.class)
                    .getAnnotation(Transactional.class).propagation()).isEqualTo(Propagation.REQUIRES_NEW);
        }
        assertThat(WorkspaceCredentialService.class.getDeclaredMethod("readProtocolSecret",
                WorkspaceRequestContext.class, TbPlatformAccount.class, String.class, Long.class,
                WorkspacePermissionEnum.class).getAnnotation(Transactional.class).propagation())
                .isEqualTo(Propagation.MANDATORY);
    }

    private void configureClient(TbPlatformAccount account) {
        when(bindings.client(account.getPlatformKey(), account.getConnectionStrategyKey(), binding)).thenReturn(client);
        when(client.identityMode()).thenReturn(PlatformProtocolIdentityModeEnum.CONFIGURED);
        when(client.credentialType()).thenReturn("test_secret");
    }

    private TbPlatformAccount account() {
        var account = new TbPlatformAccount();
        account.setId(200L);
        account.setWorkspaceId(100L);
        account.setPlatformKey("test_dynamic");
        account.setExternalAccountId("external");
        account.setIdentityVersion(2);
        account.setAuthVersion(3);
        account.setAuthStatus(AccountAuthorizationStatusEnum.AUTHORIZED.getValue());
        account.setConnectionStrategyKey("test_secret");
        account.setConnectionValidUntil(LocalDateTime.now(ZoneOffset.UTC).plusHours(1));
        account.setAuthExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(1));
        return account;
    }
}
