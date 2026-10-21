package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.config.security.CredentialCipher;
import com.pip.studio.config.security.CredentialEncryptionProperties;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.entity.TbWorkspaceCredential;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.mapper.TbWorkspaceCredentialMapper;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** 实际存储读取与真实认证加密的定向资产；事务和数据库全链由隔离资产另行证明。 */
@ExtendWith(MockitoExtension.class)
class WorkspaceProtocolCredentialReadTest {
    @Mock private TbWorkspaceCredentialMapper rows;
    @Mock private TbPlatformAccountMapper accounts;
    @Mock private PlatformAccountIdentityService identities;
    @Mock private WorkspaceService workspaces;
    @Mock private AuditLogService audit;
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(100L).operatorUserId(9L).build();
    private CredentialEncryptionProperties properties;
    private CredentialCipher cipher;
    private WorkspaceCredentialService service;
    private TbPlatformAccount account;
    private TbWorkspaceCredential row;

    @BeforeEach
    void createStorageBoundary() {
        properties = new CredentialEncryptionProperties();
        properties.setActiveKeyId("test_key");
        properties.setKeys(Map.of("test_key", Base64.getEncoder().encodeToString(new byte[32])));
        cipher = spy(new CredentialCipher(properties));
        service = new WorkspaceCredentialService(rows, accounts, identities, workspaces, audit, cipher);
        account = new TbPlatformAccount();
        account.setId(200L);
        account.setWorkspaceId(100L);
        account.setCredentialRef("credential:200");
        row = new TbWorkspaceCredential();
        row.setId(300L);
        row.setWorkspaceId(100L);
        row.setPlatformAccountId(200L);
        row.setCredentialRef(account.getCredentialRef());
        row.setCredentialType("test_secret");
        row.setVersion(0L);
        row.setStatus("active");
        row.setCipherFormat(CredentialCipher.FORMAT);
        row.setKeyId("test_key");
        row.setSecretValue(cipher.encrypt("single-call-secret", row.getKeyId(), authenticatedContext()));
    }

    @ParameterizedTest
    @EnumSource(value = WorkspacePermissionEnum.class, names = {"PUBLISH_WRITE", "PUBLISH_READ"})
    void exactAuthorizedRecordUsesRealCipherAndAccountBoundAuthenticatedContext(WorkspacePermissionEnum permission) {
        when(rows.lockCredential(100L, "credential:200")).thenReturn(row);

        assertThat(service.readProtocolSecret(context, account, "test_secret", 0L, permission))
                .isEqualTo("single-call-secret");
        verify(workspaces).requirePermission(100L, 9L, permission);
        verify(cipher).decrypt(eq(row.getSecretValue()), eq("test_key"),
                argThat(value -> Arrays.equals(value, authenticatedContext())));
        verifyNoInteractions(accounts, identities, audit);
    }

    @ParameterizedTest
    @EnumSource(InvalidRecord.class)
    void invalidStoredIdentityNeverDecrypts(InvalidRecord invalid) {
        switch (invalid) {
            case WORKSPACE -> row.setWorkspaceId(101L);
            case ACCOUNT -> row.setPlatformAccountId(201L);
            case MISSING_ACCOUNT -> row.setPlatformAccountId(null);
            case REFERENCE -> row.setCredentialRef("credential:another");
            case REVOKED -> row.setStatus("revoked");
            case TYPE -> row.setCredentialType("another_secret");
            case VERSION -> row.setVersion(1L);
            case LEGACY -> row.setCipherFormat(WorkspaceCredentialService.LEGACY_FORMAT);
            case UNKNOWN_CIPHER -> row.setCipherFormat("unknown_cipher");
            case EMPTY_SECRET -> row.setSecretValue("");
        }
        when(rows.lockCredential(100L, "credential:200")).thenReturn(row);

        assertThatThrownBy(() -> read()).isInstanceOf(BusinessException.class);
        verify(cipher, never()).decrypt(anyString(), anyString(), any());
        // 历史存储会先核对是否存在共享引用，但仍不得解密或写入身份。
        if (invalid == InvalidRecord.LEGACY) {
            verify(accounts).selectCount(any());
            verifyNoMoreInteractions(accounts);
        } else {
            verifyNoInteractions(accounts);
        }
        verifyNoInteractions(identities, audit);
    }

    @Test
    void missingVersionOrRecordNeverDecrypts() {
        when(rows.lockCredential(100L, "credential:200")).thenReturn(row, null);
        assertThatThrownBy(() -> service.readProtocolSecret(context, account, "test_secret", null,
                WorkspacePermissionEnum.PUBLISH_WRITE)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT.getCode());
        assertThatThrownBy(this::read).isInstanceOf(BusinessException.class);
        verify(cipher, never()).decrypt(anyString(), anyString(), any());
    }

    @Test
    void wrongWorkspaceManagePurposeOrRevokedPermissionCannotEvenLockStorage() {
        var another = WorkspaceRequestContext.builder().workspaceId(101L).operatorUserId(9L).build();
        assertThatThrownBy(() -> service.readProtocolSecret(another, account, "test_secret", 0L,
                WorkspacePermissionEnum.PUBLISH_WRITE)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.readProtocolSecret(context, account, "test_secret", 0L,
                WorkspacePermissionEnum.ACCOUNT_MANAGE)).isInstanceOf(BusinessException.class);
        doThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN)).when(workspaces)
                .requirePermission(100L, 9L, WorkspacePermissionEnum.PUBLISH_WRITE);
        assertThatThrownBy(this::read).isInstanceOf(BusinessException.class);
        verifyNoInteractions(rows);
        verify(cipher, never()).decrypt(anyString(), anyString(), any());
    }

    @Test
    void environmentReferenceIsNotAnAlternateSecretSource() {
        account.setCredentialRef("env:NOT_A_TEST_SECRET");
        assertThatThrownBy(this::read).isInstanceOf(BusinessException.class);
        verifyNoInteractions(rows);
        verify(cipher, never()).decrypt(anyString(), anyString(), any());
    }

    @Test
    void missingKeyAndTamperedCipherFailWithoutPlaintextFallback() {
        when(rows.lockCredential(100L, "credential:200")).thenReturn(row);
        properties.setKeys(Map.of());
        assertThatThrownBy(this::read).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.SECRET_ENCRYPTION_UNAVAILABLE.getCode());
        properties.setKeys(Map.of("test_key", Base64.getEncoder().encodeToString(new byte[32])));
        row.setSecretValue("not-an-authenticated-ciphertext");
        assertThatThrownBy(this::read).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.SECRET_CIPHERTEXT_INVALID.getCode());
        verifyNoInteractions(accounts, identities, audit);
    }

    private String read() {
        return service.readProtocolSecret(context, account, "test_secret", 0L, WorkspacePermissionEnum.PUBLISH_WRITE);
    }

    private byte[] authenticatedContext() {
        return JsonPayloads.toJsonString(List.of("pip-studio.account-credential", row.getWorkspaceId(),
                row.getPlatformAccountId(), row.getCredentialRef(), row.getCredentialType(), row.getCipherFormat(),
                row.getKeyId())).getBytes(StandardCharsets.UTF_8);
    }

    private enum InvalidRecord {
        WORKSPACE, ACCOUNT, MISSING_ACCOUNT, REFERENCE, REVOKED, TYPE, VERSION, LEGACY, UNKNOWN_CIPHER, EMPTY_SECRET
    }
}
