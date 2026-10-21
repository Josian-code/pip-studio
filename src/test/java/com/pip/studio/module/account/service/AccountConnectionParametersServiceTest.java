package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformConnectionFieldTypeEnum;
import com.pip.studio.common.enums.PlatformConnectionMethodTypeEnum;
import com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.entity.TbSocialPlatform;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.mapper.TbSocialPlatformMapper;
import com.pip.studio.module.account.model.dto.*;
import com.pip.studio.module.account.model.form.AccountParametersExecuteForm;
import com.pip.studio.module.account.model.form.AccountParametersPrepareForm;
import com.pip.studio.module.account.model.vo.AccountConnectionParametersVO;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedActionIntentDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.external.account.client.AccountConnectionClient;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 参数 Owner 输入、秘密边界和失败恢复测试；不接数据库或真实授权/投递。 */
class AccountConnectionParametersServiceTest {
    private final ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
    private final TbPlatformAccountMapper accounts = mock(TbPlatformAccountMapper.class);
    private final TbSocialPlatformMapper platforms = mock(TbSocialPlatformMapper.class);
    private final SocialPlatformCatalogService catalog = mock(SocialPlatformCatalogService.class);
    private final WorkspaceCredentialService credentials = mock(WorkspaceCredentialService.class);
    private final WorkspaceService workspaces = mock(WorkspaceService.class);
    private final CommandService commands = mock(CommandService.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(100L).operatorUserId(7L).build();
    private final PlatformConnectionConfigService configs = new PlatformConnectionConfigService(factory.getValidator());
    private final PlatformAccountIdentityService identities =
            new PlatformAccountIdentityService(accounts, workspaces, catalog, audit, factory.getValidator());
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeAll
    static void tableInfo() {
        var assistant = new MapperBuilderAssistant(new Configuration(), "");
        TableInfoHelper.initTableInfo(assistant, TbPlatformAccount.class);
        TableInfoHelper.initTableInfo(assistant, TbSocialPlatform.class);
    }

    @AfterEach
    void closeValidator() { factory.close(); }

    @Test
    void setupReturnsOnlyAccountFieldsAndDefaultsWithoutCreatingAccountOrReadingCredentials() {
        var systemField = new PlatformConnectionConfigSpecDTO.FieldDTO("systemSecret", "系统密钥",
                PlatformConnectionFieldTypeEnum.PASSWORD, true, true, 255, List.of(), "systemApplication");
        var accountField = new PlatformConnectionConfigSpecDTO.FieldDTO("accessToken", "用户令牌",
                PlatformConnectionFieldTypeEnum.PASSWORD, true, true, 255, List.of(), "account");
        var configured = new PlatformConnectionConfigSpecDTO.MethodDTO("oauth", PlatformConnectionMethodTypeEnum.OAUTH,
                "授权", "", null, List.of(systemField, accountField), "oauth2", "redirect", List.of("serverApi"));
        when(catalog.platform("douyin")).thenReturn(new SocialPlatformRefDTO(400L, "douyin", "抖音", "active",
                true, false, false, 2L, null, null, null, null, null, null, null, "recordable",
                new PlatformConnectionConfigSpecDTO(2, List.of(configured)), List.of("image"), null, 0, 1L));
        var result = service(List.of()).setup(context, "douyin");
        assertThat(result.platformDeclaredContentTypes()).containsExactly("image");
        assertThat(result.platformContentDefaults().image().imageCount()).isEqualTo(3);
        assertThat(result.methods().getFirst().fields()).extracting(PlatformConnectionConfigSpecDTO.FieldDTO::key)
                .contains("accessToken").doesNotContain("systemSecret");
        verify(workspaces).requirePermission(100L, 7L, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        verifyNoInteractions(accounts, credentials, commands, platforms, transactions, audit);
    }

    @Test
    void setupRejectsReadOnlyMembersBeforeReadingPlatform() {
        doThrow(new BusinessException(Code.PARAM_VERIFY_FAILED)).when(workspaces)
                .requirePermission(100L, 7L, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        assertThatThrownBy(() -> service(List.of()).setup(context, "douyin")).isInstanceOf(BusinessException.class);
        verifyNoInteractions(catalog, accounts, credentials, commands);
    }

    @Test
    void setupRejectsPlatformsClosedForNewAccounts() {
        when(catalog.platform("douyin")).thenReturn(new SocialPlatformRefDTO(400L, "douyin", "抖音", "active",
                false, false, false, 2L));
        assertThatThrownBy(() -> service(List.of()).setup(context, "douyin")).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.ACCOUNT_PLATFORM_DISABLED.getCode());
        verifyNoInteractions(accounts, credentials, commands);
    }

    @Test
    void readOnlyDetailReturnsFlagsWithoutReadingSecretsOrTrustingDeclaredStrategy() {
        var row = account("douyin");
        row.setCredentialRef("private:reference");
        row.setConnectionStrategyKey("account_parameters_recorded");
        row.setConnectionParametersJson(stored("oauth", "account_parameter_bundle", List.of("accessToken")));
        var definition = definition(method("oauth", "wechat_app_secret"));
        setup(row, definition, true, List.of());
        var result = service(List.of()).detail(context, row.getId());
        assertThat(result.secretConfigured()).containsEntry("accessToken", true);
        assertThat(result.values()).containsExactlyEntriesOf(Map.of("externalAccountId", "external-200"));
        assertThat(result.methods().getFirst().connectionSupported()).isFalse();
        String response = JsonPayloads.toJsonString(AccountConnectionParametersVO.from(result));
        assertThat(response).doesNotContain("private:reference", "credentialRef", "credentialType");
        verify(credentials, never()).readParameterSecret(any(), any(), anyString(), any());
        verify(credentials, never()).saveSecret(any(), any(), anyString(), anyString(), any());
        verifyNoInteractions(commands, transactions);
    }

    @Test
    void legacyParametersWithoutAdoptedSnapshotAreUnknownAndCannotReuseValuesOrSecrets() {
        var row = account("douyin");
        row.setCredentialRef("credential:old");
        row.setConnectionStrategyKey("account_parameters_recorded");
        row.setConnectionParametersJson(JsonPayloads.toJsonString(Map.of("schemaVersion", 1, "methodKey", "oauth",
                "values", Map.of("externalAccountId", "external-200"), "secretFields", List.of("accessToken"),
                "credentialType", "account_parameter_bundle")));
        var method = method("oauth", null);
        setup(row, definition(method), true, List.of());
        var service = service(List.of());
        var detail = service.detail(context, 200L);
        assertThat(detail.definitionChanged()).isTrue();
        assertThat(detail.adoptedMethod()).isNull();
        assertThat(detail.values()).isEmpty();
        assertThat(detail.secretConfigured()).isEmpty();
        var original = new AccountParametersPrepareForm(100L, 200L, 3L, 1, 1, 5L, 2L, "oauth",
                Map.of("externalAccountId", "external-200"), "params-200");
        assertThatThrownBy(() -> service.prepare(context, original)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT.getCode());
        verify(commands, never()).createConfirmedActionRef(any(), any());
        when(commands.createConfirmedActionRef(eq(context), any())).thenAnswer(call -> {
            ConfirmedActionIntentDTO intent = call.getArgument(1);
            return command(CommandService.STATUS_AWAITING_CONFIRMATION, intent.requestJson(), LocalDateTime.now());
        });
        var adoption = new AccountParametersPrepareForm(100L, 200L, 3L, 1, 1, 5L, 2L, "oauth",
                Map.of("externalAccountId", "external-200"), "params-200", true, configs.methodHash(method));
        assertThat(service.prepare(context, adoption).commandId()).isEqualTo(300L);
        when(commands.requireCommandRef(100L, 300L)).thenReturn(command(CommandService.STATUS_APPROVED,
                snapshot(row, method, false, "account_parameter_bundle", 5L), LocalDateTime.now()));
        assertThatThrownBy(() -> service.execute(context, new AccountParametersExecuteForm(100L, 300L, Map.of())))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.PARAM_VERIFY_FAILED.getCode());
        verify(credentials, never()).readParameterSecret(any(), any(), anyString(), any());
        verify(credentials, never()).disconnect(any(), any());
        verify(accounts, never()).updateById(any(TbPlatformAccount.class));
    }

    @Test
    void substantiveDefinitionChangeUsesAdoptedSnapshotAndRequiresExplicitCurrentHash() {
        var row = account("douyin");
        var originalMethod = method("oauth", null);
        row.setCredentialRef("credential:old");
        row.setConnectionParametersJson(stored(originalMethod, "account_parameter_bundle", List.of("accessToken")));
        var systemField = new PlatformConnectionConfigSpecDTO.FieldDTO("externalAccountId", "系统应用身份",
                PlatformConnectionFieldTypeEnum.TEXT, true, false, 255, List.of(), "systemApplication");
        var accountField = new PlatformConnectionConfigSpecDTO.FieldDTO("accessToken", "用户令牌",
                PlatformConnectionFieldTypeEnum.PASSWORD, true, true, 255, List.of(), "account");
        var revised = new PlatformConnectionConfigSpecDTO.MethodDTO("oauth", PlatformConnectionMethodTypeEnum.OAUTH,
                "新版方式", "需重新采用", null, List.of(systemField, accountField), "oauth2", "redirect", List.of("serverApi"));
        setup(row, new PlatformConnectionConfigSpecDTO(2, List.of(revised)), true, List.of());
        var service = service(List.of());
        var detail = service.detail(context, 200L);
        assertThat(detail.definitionChanged()).isTrue();
        assertThat(detail.adoptedMethod().fields().getFirst().valueOwner()).isNull();
        assertThat(detail.values()).containsEntry("externalAccountId", "external-200");
        assertThat(detail.adoptedDefinitionHash()).isEqualTo(configs.methodHash(originalMethod));
        var noAdoption = new AccountParametersPrepareForm(100L, 200L, 3L, 1, 1, 5L, 2L,
                "oauth", Map.of(), "params-200");
        assertThatThrownBy(() -> service.prepare(context, noAdoption)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT.getCode());
        var wrongHash = new AccountParametersPrepareForm(100L, 200L, 3L, 1, 1, 5L, 2L,
                "oauth", Map.of(), "params-200", true, configs.methodHash(originalMethod));
        assertThatThrownBy(() -> service.prepare(context, wrongHash)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT.getCode());
        var systemValue = new AccountParametersPrepareForm(100L, 200L, 3L, 1, 1, 5L, 2L,
                "oauth", Map.of("externalAccountId", "system-id"), "params-200", true, configs.methodHash(revised));
        assertThatThrownBy(() -> service.prepare(context, systemValue)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PARAM_VERIFY_FAILED.getCode());
        verify(commands, never()).createConfirmedActionRef(any(), any());
        verify(credentials, never()).readParameterSecret(any(), any(), anyString(), any());
    }

    @Test
    void methodHelpAndUnrelatedPlatformVersionChangesDoNotInvalidateFrozenIntent() {
        var row = account("douyin");
        var originalMethod = method("oauth", null);
        var updated = new PlatformConnectionConfigSpecDTO.MethodDTO(originalMethod.key(), originalMethod.type(),
                "新的展示名称", "更新帮助文字", originalMethod.strategyKey(), originalMethod.fields());
        assertThat(configs.methodHash(updated)).isEqualTo(configs.methodHash(originalMethod));
        setup(row, definition(updated), false, List.of());
        var platform = new TbSocialPlatform();
        platform.setPlatformKey("douyin"); platform.setVersion(99L); platform.setConnectionConfigVersion(1L);
        platform.setConnectionConfigJson(JsonPayloads.toJsonString(definition(updated, method("anotherMethod", null))));
        when(platforms.lockByPlatformKey("douyin")).thenReturn(platform);
        when(commands.requireCommandRef(100L, 300L)).thenReturn(command(CommandService.STATUS_APPROVED,
                snapshot(row, originalMethod, false, "account_parameter_bundle", null), LocalDateTime.now()));
        service(List.of()).execute(context, new AccountParametersExecuteForm(100L, 300L, Map.of("accessToken", "new-secret")));
        verify(accounts).updateById(row);
        verify(commands).completeConfirmedAction(eq(context), eq(300L), any());
        verify(commands, never()).failConfirmedAccountParameters(any(), any(), any(), any());
    }

    @Test
    void prepareRejectsSecretFieldsAndCasBeforeCreatingAnyCommand() {
        var row = account("douyin");
        setup(row, definition(method("oauth", null)), false, List.of());
        assertThatThrownBy(() -> service(List.of()).prepare(context,
                prepare("oauth", Map.of("externalAccountId", "external-200", "accessToken", "must-not-persist"), 3L)))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.PARAM_VERIFY_FAILED.getCode());
        assertThatThrownBy(() -> service(List.of()).prepare(context,
                prepare("oauth", Map.of("externalAccountId", "external-200"), 4L)))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT.getCode());
        verify(commands, never()).createConfirmedActionRef(any(), any());
        verify(credentials, never()).saveSecret(any(), any(), anyString(), anyString(), any());
    }

    @Test
    void malformedStoredParametersCannotBeCoercedOrExposedByReadonlyDetail() {
        var row = account("douyin");
        setup(row, definition(method("oauth", null)), true, List.of());
        var valid = stored("oauth", "account_parameter_bundle", List.of("accessToken"));
        for (var malformed : List.of(
                valid.replace("\"schemaVersion\":2", "\"schemaVersion\":\"2\""),
                valid.replace("\"schemaVersion\":2", "\"schemaVersion\":2.4"),
                valid.replace("\"schemaVersion\":2", "\"schemaVersion\":2,\"unexpected\":true"),
                valid.replace("\"external-200\"", "200"),
                valid.replace("[\"accessToken\"]", "[123]"),
                "null",
                "[]",
                valid + " {}")) {
            row.setConnectionParametersJson(malformed);
            assertThatThrownBy(() -> service(List.of()).detail(context, 200L))
                    .isInstanceOf(BusinessException.class).extracting("codeInt")
                    .isEqualTo(Code.ACCOUNT_DATA_CONFLICT.getCode());
        }
        verify(credentials, never()).readParameterSecret(any(), any(), anyString(), any());
    }

    @Test
    void prepareFreezesNonsecretDefinitionAndRecoveryKeepsTheOriginalIdempotentIntent() {
        var row = account("douyin");
        var definition = definition(method("oauth", null));
        setup(row, definition, false, List.of());
        var intent = new AtomicReference<ConfirmedActionIntentDTO>();
        when(commands.createConfirmedActionRef(eq(context), any())).thenAnswer(call -> {
            intent.set(call.getArgument(1));
            return command(CommandService.STATUS_AWAITING_CONFIRMATION, intent.get().requestJson(), LocalDateTime.now());
        });
        var form = prepare("oauth", Map.of("externalAccountId", "external-200"), 3L);
        var service = service(List.of());
        var first = service.prepare(context, form);
        assertThat(first.accountId()).isEqualTo(200L);
        var snapshot = JsonPayloads.parseJson(intent.get().requestJson());
        assertThat(snapshot.path("values").has("accessToken")).isFalse();
        assertThat(snapshot.path("method").path("fields").get(1).path("secret").asBoolean()).isTrue();
        assertThat(snapshot.path("connectionSupported").asBoolean()).isFalse();
        when(commands.lockConfirmedActionRequest(context, "account.parameters.save", "params-200"))
                .thenReturn(command(CommandService.STATUS_AWAITING_CONFIRMATION, intent.get().requestJson(), LocalDateTime.now()));
        assertThat(service.prepare(context, form).commandId()).isEqualTo(first.commandId());
        verify(commands, times(1)).createConfirmedActionRef(any(), any());
        when(commands.findConfirmedActionRequest(context, "account.parameters.save", "params-200"))
                .thenReturn(command(CommandService.STATUS_AWAITING_CONFIRMATION, intent.get().requestJson(), LocalDateTime.now()));
        assertThat(service.recover(context, "params-200").values()).isEqualTo(first.values());
        assertThatThrownBy(() -> service.prepare(context,
                prepare("oauth", Map.of("externalAccountId", "different"), 3L)))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
    }

    @Test
    void prepareCannotCreateAnApprovedIntentForChangingABoundIdentity() {
        var row = account("douyin");
        row.setCredentialRef("credential:old");
        setup(row, definition(method("oauth", null)), true, List.of());
        var form = new AccountParametersPrepareForm(100L, 200L, 3L, 1, 1, 5L, 2L, "oauth",
                Map.of("externalAccountId", "another-account"), "params-200");
        assertThatThrownBy(() -> service(List.of()).prepare(context, form)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.ACCOUNT_BOUND_IDENTITY_IMMUTABLE.getCode());
        assertThat(row.getExternalAccountId()).isEqualTo("external-200");
        assertThat(row.getAuthVersion()).isEqualTo(1);
        verify(commands, never()).createConfirmedActionRef(any(), any());
        verify(credentials, never()).disconnect(any(), any());
    }

    @Test
    void confirmedUndeployedMethodSavesThroughCredentialOwnerWithoutAuthorizationOrSecretLeaks() {
        var row = account("douyin");
        var definition = definition(method("oauth", null));
        setup(row, definition, false, List.of());
        var snapshot = snapshot(row, definition.methods().getFirst(), false, "account_parameter_bundle", null);
        when(commands.requireCommandRef(100L, 300L)).thenReturn(
                command(CommandService.STATUS_APPROVED, snapshot, LocalDateTime.now()));
        var result = service(List.of()).execute(context,
                new AccountParametersExecuteForm(100L, 300L, Map.of("accessToken", "secret-value")));
        var payload = ArgumentCaptor.forClass(String.class);
        verify(credentials).saveSecret(eq(context), eq(row), eq("account_parameter_bundle"), payload.capture(), eq(300L));
        assertThat(JsonPayloads.parseJson(payload.getValue()).path("accessToken").asText()).isEqualTo("secret-value");
        assertThat(row.getConnectionStrategyKey()).isEqualTo("account_parameters_recorded");
        assertThat(row.getAuthStatus()).isEqualTo("configured");
        assertThat(row.getVerifiedExternalIdentity()).isNull();
        assertThat(row.getScopesJson()).isEqualTo("[]");
        assertThat(result.methods().getFirst().connectionSupported()).isFalse();
        assertThat(row.getConnectionParametersJson()).doesNotContain("secret-value", row.getCredentialRef());
        assertThat(JsonPayloads.toJsonString(result)).doesNotContain("secret-value", row.getCredentialRef());
        var summary = ArgumentCaptor.forClass(com.fasterxml.jackson.databind.JsonNode.class);
        verify(commands).completeConfirmedAction(eq(context), eq(300L), summary.capture());
        assertThat(summary.getValue().toString()).doesNotContain("secret-value", "credential");
        verify(accounts).updateById(row);
    }

    @Test
    void unconfirmedCommandAndMissingRequiredSecretCannotWriteOrBeTerminatedAsStale() {
        var row = account("douyin");
        var definition = definition(method("oauth", null));
        setup(row, definition, false, List.of());
        var snapshot = snapshot(row, definition.methods().getFirst(), false, "account_parameter_bundle", null);
        when(commands.requireCommandRef(100L, 300L)).thenReturn(
                command(CommandService.STATUS_AWAITING_CONFIRMATION, snapshot, LocalDateTime.now()));
        var service = service(List.of());
        assertThatThrownBy(() -> service.execute(context, new AccountParametersExecuteForm(100L, 300L, Map.of())))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID.getCode());
        when(commands.requireCommandRef(100L, 300L)).thenReturn(
                command(CommandService.STATUS_APPROVED, snapshot, LocalDateTime.now()));
        assertThatThrownBy(() -> service.execute(context, new AccountParametersExecuteForm(100L, 300L, Map.of())))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.PARAM_VERIFY_FAILED.getCode());
        verify(accounts, never()).updateById(any(TbPlatformAccount.class));
        verify(credentials, never()).saveSecret(any(), any(), anyString(), anyString(), any());
        verify(commands, never()).failConfirmedAccountParameters(any(), any(), any(), any());
    }

    @Test
    void sameMethodRetainsEncryptedSecretButChangedMethodRequiresReentry() {
        var row = account("douyin");
        var definition = definition(method("oauth", null), method("otherOauth", null));
        row.setCredentialRef("credential:old");
        row.setConnectionStrategyKey("account_parameters_recorded");
        row.setConnectionParametersJson(stored("oauth", "account_parameter_bundle", List.of("accessToken")));
        setup(row, definition, true, List.of());
        when(credentials.readParameterSecret(context, row, "account_parameter_bundle", 5L))
                .thenReturn("{\"accessToken\":\"retained-secret\"}");
        when(commands.requireCommandRef(100L, 300L)).thenReturn(command(CommandService.STATUS_APPROVED,
                snapshot(row, definition.methods().getFirst(), false, "account_parameter_bundle", 5L), LocalDateTime.now()));
        service(List.of()).execute(context, new AccountParametersExecuteForm(100L, 300L, Map.of()));
        verify(credentials).readParameterSecret(context, row, "account_parameter_bundle", 5L);
        verify(accounts, never()).updateById(any(TbPlatformAccount.class));
        verify(credentials, never()).saveSecret(any(), any(), anyString(), anyString(), any());
        clearInvocations(credentials);
        when(commands.requireCommandRef(100L, 300L)).thenReturn(command(CommandService.STATUS_APPROVED,
                snapshot(row, definition.methods().getLast(), false, "account_parameter_bundle", 5L), LocalDateTime.now()));
        assertThatThrownBy(() -> service(List.of()).execute(context, new AccountParametersExecuteForm(100L, 300L, Map.of())))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.PARAM_VERIFY_FAILED.getCode());
        verify(credentials, never()).readParameterSecret(any(), any(), anyString(), any());
    }

    @Test
    void deployedWechatUsesOriginalRawCredentialTypeAndNeverVerifiesDuringParameterSave() throws InterruptedException {
        var row = account("wechat_mp");
        var definition = configs.resolve("wechat_mp", PlatformConnectionConfigSpecDTO.empty());
        var client = wechatClient();
        setup(row, PlatformConnectionConfigSpecDTO.empty(), false, List.of(client));
        when(commands.requireCommandRef(100L, 300L)).thenReturn(command(CommandService.STATUS_APPROVED,
                snapshot(row, definition.methods().getFirst(), true, "wechat_mp_secret", null), LocalDateTime.now()));
        var result = service(List.of(client)).execute(context,
                new AccountParametersExecuteForm(100L, 300L, Map.of("secret", "app-secret")));
        verify(credentials).saveSecret(context, row, "wechat_mp_secret", "app-secret", 300L);
        assertThat(result.methods().getFirst().connectionSupported()).isTrue();
        assertThat(row.getConnectionStrategyKey()).isEqualTo("wechat_app_secret");
        verify(client, never()).verify(any());
    }

    @Test
    void oldRawWechatCredentialCanBeKeptWhenEnteringTheTypedForm() {
        var row = account("wechat_mp");
        row.setCredentialRef("credential:old");
        row.setConnectionStrategyKey("wechat_app_secret");
        var definition = configs.resolve("wechat_mp", PlatformConnectionConfigSpecDTO.empty());
        var client = wechatClient();
        setup(row, PlatformConnectionConfigSpecDTO.empty(), true, List.of(client));
        when(credentials.readParameterSecret(context, row, "wechat_mp_secret", 5L)).thenReturn("old-app-secret");
        when(commands.requireCommandRef(100L, 300L)).thenReturn(command(CommandService.STATUS_APPROVED,
                snapshot(row, definition.methods().getFirst(), true, "wechat_mp_secret", 5L), LocalDateTime.now()));
        service(List.of(client)).execute(context, new AccountParametersExecuteForm(100L, 300L, Map.of()));
        verify(credentials).saveSecret(context, row, "wechat_mp_secret", "old-app-secret", 300L);
        assertThat(row.getConnectionParametersJson()).doesNotContain("old-app-secret");
    }

    @Test
    void unavailableStoredOptionalSecretCannotBeSilentlyDiscardedBySavingOrdinaryParameters() {
        var row = account("douyin");
        var method = new PlatformConnectionConfigSpecDTO.MethodDTO("oauth", PlatformConnectionMethodTypeEnum.OAUTH,
                "参数", "仅配置", null, List.of(field("externalAccountId", false, true), field("accessToken", true, false)));
        row.setCredentialRef("credential:old");
        row.setConnectionStrategyKey("account_parameters_recorded");
        row.setConnectionParametersJson(stored("oauth", "account_parameter_bundle", List.of("accessToken")));
        setup(row, definition(method), false, List.of());
        when(credentials.state(row)).thenReturn(new PlatformAccountCredentialStateDTO(100L, 200L, 1, 1,
                5L, "keyUnavailable", "gcm", "old_key", false));
        when(commands.requireCommandRef(100L, 300L)).thenReturn(command(CommandService.STATUS_APPROVED,
                snapshot(row, method, false, "account_parameter_bundle", 5L), LocalDateTime.now()));
        assertThatThrownBy(() -> service(List.of()).execute(context, new AccountParametersExecuteForm(100L, 300L, Map.of())))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE.getCode());
        verify(credentials, never()).disconnect(any(), any());
        verify(credentials, never()).saveSecret(any(), any(), anyString(), anyString(), any());
        verify(accounts, never()).updateById(any(TbPlatformAccount.class));
        verify(commands, never()).failConfirmedAccountParameters(any(), any(), any(), any());
    }

    @Test
    void changedStoredStrategyOrRemovedSecretForcesRebindingEvenWhenOrdinaryValuesAreUnchanged() {
        var row = account("douyin");
        var method = new PlatformConnectionConfigSpecDTO.MethodDTO("oauth", PlatformConnectionMethodTypeEnum.OAUTH,
                "参数", "仅配置", null, List.of(field("externalAccountId", false, true)));
        var definition = definition(method);
        row.setCredentialRef("credential:old");
        row.setConnectionStrategyKey("obsolete_strategy");
        row.setConnectionParametersJson(stored("oauth", "account_parameter_bundle", List.of("accessToken")));
        setup(row, definition, true, List.of());
        when(commands.requireCommandRef(100L, 300L)).thenReturn(command(CommandService.STATUS_APPROVED,
                snapshot(row, method, false, "account_parameter_bundle", 5L), LocalDateTime.now()));
        service(List.of()).execute(context, new AccountParametersExecuteForm(100L, 300L, Map.of()));
        verify(credentials).disconnect(context, row);
        verify(accounts).updateById(row);
        assertThat(row.getConnectionStrategyKey()).isEqualTo("account_parameters_recorded");
        assertThat(row.getCredentialRef()).isNull();
        assertThat(JsonPayloads.parseJson(row.getConnectionParametersJson()).path("secretFields")).isEmpty();
    }

    @Test
    void approvedStaleCasRollsBackThenTerminatesOnlyOriginalIntentAndRecoversFailed() {
        var row = account("douyin");
        var definition = definition(method("oauth", null));
        setup(row, definition, false, List.of());
        String snapshot = snapshot(row, definition.methods().getFirst(), false, "account_parameter_bundle", null);
        row.setVersion(4L);
        var original = new AtomicReference<>(command(CommandService.STATUS_APPROVED, snapshot, LocalDateTime.now()));
        when(commands.requireCommandRef(100L, 300L)).thenAnswer(call -> original.get());
        doAnswer(call -> {
            original.set(command(CommandService.STATUS_FAILED, snapshot, LocalDateTime.now()));
            return true;
        }).when(commands).failConfirmedAccountParameters(context, 300L, 200L, Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        assertThatThrownBy(() -> service(List.of()).execute(context,
                new AccountParametersExecuteForm(100L, 300L, Map.of("accessToken", "not-written"))))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT.getCode());
        var order = inOrder(transactions, commands);
        order.verify(transactions).rollback(any());
        order.verify(commands).failConfirmedAccountParameters(context, 300L, 200L, Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        order.verify(transactions).commit(any());
        when(commands.findConfirmedActionRequest(context, "account.parameters.save", "params-200")).thenReturn(original.get());
        assertThat(service(List.of()).recover(context, "params-200").status()).isEqualTo(CommandService.STATUS_FAILED);
        verify(credentials, never()).saveSecret(any(), any(), anyString(), anyString(), any());
        verify(accounts, never()).updateById(any(TbPlatformAccount.class));
    }

    @Test
    void confirmedExpiredIntentBecomesFailedWithoutReadingOrWritingSecrets() {
        var row = account("douyin");
        var definition = definition(method("oauth", null));
        setup(row, definition, false, List.of());
        when(commands.requireCommandRef(100L, 300L)).thenReturn(command(CommandService.STATUS_APPROVED,
                snapshot(row, definition.methods().getFirst(), false, "account_parameter_bundle", null),
                LocalDateTime.now().minusMinutes(16)));
        assertThatThrownBy(() -> service(List.of()).execute(context,
                new AccountParametersExecuteForm(100L, 300L, Map.of("accessToken", "not-written"))))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID.getCode());
        verify(commands).failConfirmedAccountParameters(context, 300L, 200L, Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID);
        verify(credentials, never()).readParameterSecret(any(), any(), anyString(), any());
        verify(credentials, never()).saveSecret(any(), any(), anyString(), anyString(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void approvedDeletedTargetSettlesTheOriginalIntentEvenAfterConfirmationExpires(boolean expired) {
        var row = account("douyin");
        var definition = definition(method("oauth", null));
        setup(row, definition, false, List.of());
        var snapshot = snapshot(row, definition.methods().getFirst(), false, "account_parameter_bundle", null);
        var created = expired ? LocalDateTime.now().minusMinutes(16) : LocalDateTime.now();
        var original = new AtomicReference<>(command(CommandService.STATUS_APPROVED, snapshot, created));
        when(commands.requireCommandRef(100L, 300L)).thenAnswer(call -> original.get());
        when(accounts.lockAccount(100L, 200L, "active")).thenReturn(null);
        doAnswer(call -> {
            original.set(command(CommandService.STATUS_FAILED, snapshot, created));
            return true;
        }).when(commands).failConfirmedAccountParameters(context, 300L, 200L, Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        assertThatThrownBy(() -> service(List.of()).execute(context,
                new AccountParametersExecuteForm(100L, 300L, Map.of("accessToken", "not-written"))))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT.getCode());
        var order = inOrder(accounts, transactions, commands);
        order.verify(accounts).lockAccount(100L, 200L, "active");
        order.verify(transactions).rollback(any());
        order.verify(accounts).lockAccount(100L, 200L, "active");
        order.verify(commands).failConfirmedAccountParameters(context, 300L, 200L, Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        order.verify(transactions).commit(any());
        when(commands.findConfirmedActionRequest(context, "account.parameters.save", "params-200")).thenReturn(original.get());
        assertThat(service(List.of()).recover(context, "params-200").status()).isEqualTo(CommandService.STATUS_FAILED);
        verifyNoInteractions(credentials);
        verify(accounts, never()).updateById(any(TbPlatformAccount.class));
    }

    @Test
    void removedMethodIsAStaleFrozenIntentRatherThanAnEditableSecretValidationFailure() {
        var row = account("douyin");
        var method = method("oauth", null);
        setup(row, PlatformConnectionConfigSpecDTO.empty(), false, List.of());
        when(commands.requireCommandRef(100L, 300L)).thenReturn(command(CommandService.STATUS_APPROVED,
                snapshot(row, method, false, "account_parameter_bundle", null), LocalDateTime.now()));
        assertThatThrownBy(() -> service(List.of()).execute(context,
                new AccountParametersExecuteForm(100L, 300L, Map.of("accessToken", "not-written"))))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT.getCode());
        verify(commands).failConfirmedAccountParameters(context, 300L, 200L, Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        verify(credentials, never()).saveSecret(any(), any(), anyString(), anyString(), any());
    }

    @Test
    void committedSuccessReplayNeverRewritesCredentialsOrAudits() {
        var row = account("douyin");
        var definition = definition(method("oauth", null));
        setup(row, definition, false, List.of());
        when(commands.requireCommandRef(100L, 300L)).thenReturn(command(CommandService.STATUS_SUCCEEDED,
                snapshot(row, definition.methods().getFirst(), false, "account_parameter_bundle", null), LocalDateTime.now()));
        service(List.of()).execute(context, new AccountParametersExecuteForm(100L, 300L, Map.of("accessToken", "ignored")));
        verify(credentials, never()).saveSecret(any(), any(), anyString(), anyString(), any());
        verify(accounts, never()).updateById(any(TbPlatformAccount.class));
        verifyNoInteractions(audit);
    }

    @Test
    void unknownCommitResultDoesNotTerminateOrCreateAnotherIntent() {
        var row = account("douyin");
        var definition = definition(method("oauth", null));
        setup(row, definition, false, List.of());
        when(commands.requireCommandRef(100L, 300L)).thenReturn(command(CommandService.STATUS_APPROVED,
                snapshot(row, definition.methods().getFirst(), false, "account_parameter_bundle", null), LocalDateTime.now()));
        doThrow(new org.springframework.transaction.TransactionSystemException("提交状态未知"))
                .when(transactions).commit(any());
        assertThatThrownBy(() -> service(List.of()).execute(context,
                new AccountParametersExecuteForm(100L, 300L, Map.of("accessToken", "secret-value"))))
                .isInstanceOf(org.springframework.transaction.TransactionSystemException.class);
        verify(commands, never()).failConfirmedAccountParameters(any(), any(), any(), any());
        verify(commands, never()).createConfirmedActionRef(any(), any());
        verify(transactions, times(1)).getTransaction(any());
    }

    @Test
    void writeOnlyExecuteFormNeverSerializesOrPrintsTheSecretMap() throws Exception {
        var form = new AccountParametersExecuteForm(100L, 300L, Map.of("accessToken", "must-remain-write-only"));
        assertThat(mapper.writeValueAsString(form)).doesNotContain("secretValues", "must-remain-write-only");
        assertThat(form.toString()).doesNotContain("secretValues", "must-remain-write-only");
        assertThat(mapper.readValue("{\"workspaceId\":100,\"commandId\":300,\"secretValues\":{\"accessToken\":\"input\"}}",
                AccountParametersExecuteForm.class).secretValues()).containsEntry("accessToken", "input");
    }

    private void setup(TbPlatformAccount row, PlatformConnectionConfigSpecDTO definition, boolean storedSecret,
            List<AccountConnectionClient> clients) {
        when(accounts.selectOne(any())).thenReturn(row);
        when(accounts.lockAccount(100L, 200L, "active")).thenReturn(row);
        when(accounts.updateById(any(TbPlatformAccount.class))).thenReturn(1);
        when(catalog.platform(row.getPlatformKey())).thenReturn(new SocialPlatformRefDTO(400L, row.getPlatformKey(),
                "平台", "active", true, false, false, 2L, null, null, null, null, null, null, null, "recordable", definition));
        var platform = new TbSocialPlatform();
        platform.setPlatformKey(row.getPlatformKey());
        platform.setVersion(2L);
        platform.setConnectionConfigJson(JsonPayloads.toJsonString(definition));
        when(platforms.lockByPlatformKey(row.getPlatformKey())).thenReturn(platform);
        when(credentials.state(row)).thenAnswer(call -> new PlatformAccountCredentialStateDTO(100L, 200L,
                row.getIdentityVersion(), row.getAuthVersion(), storedSecret ? 5L : null,
                storedSecret ? "encrypted" : "unconfigured", storedSecret ? "gcm" : null,
                storedSecret ? "test_key" : null, storedSecret));
        when(transactions.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
    }

    private AccountConnectionParametersService service(List<AccountConnectionClient> clients) {
        return new AccountConnectionParametersService(accounts, platforms, identities, catalog, configs, credentials,
                workspaces, commands, audit, mapper, factory.getValidator(), clients, transactions);
    }

    private TbPlatformAccount account(String platform) {
        var row = new TbPlatformAccount();
        row.setId(200L);
        row.setWorkspaceId(100L);
        row.setPlatformKey(platform);
        row.setName("测试号");
        row.setStatus("active");
        row.setExternalAccountId("external-200");
        row.setIdentityBinding("userReported");
        row.setIdentityVersion(1);
        row.setAuthVersion(1);
        row.setVersion(3L);
        row.setScopesJson("[]");
        row.setAuthStatus("configured");
        row.setMetaJson("{}");
        return row;
    }

    private PlatformConnectionConfigSpecDTO definition(PlatformConnectionConfigSpecDTO.MethodDTO... methods) {
        return new PlatformConnectionConfigSpecDTO(1, List.of(methods));
    }

    private PlatformConnectionConfigSpecDTO.MethodDTO method(String key, String strategy) {
        return new PlatformConnectionConfigSpecDTO.MethodDTO(key, PlatformConnectionMethodTypeEnum.OAUTH,
                "授权对接参数", "未接入真实授权", strategy,
                List.of(field("externalAccountId", false, true), field("accessToken", true, true)));
    }

    private PlatformConnectionConfigSpecDTO.FieldDTO field(String key, boolean secret, boolean required) {
        return new PlatformConnectionConfigSpecDTO.FieldDTO(key, key, secret ? PlatformConnectionFieldTypeEnum.PASSWORD
                : PlatformConnectionFieldTypeEnum.TEXT, required, secret, 255, List.of());
    }

    private String stored(String key, String type, List<String> fields) {
        return stored(method(key, null), type, fields);
    }

    private String stored(PlatformConnectionConfigSpecDTO.MethodDTO method, String type, List<String> fields) {
        return JsonPayloads.toJsonString(Map.of("schemaVersion", 2, "methodKey", method.key(),
                "values", Map.of("externalAccountId", "external-200"), "secretFields", fields, "credentialType", type,
                "adoptedConnectionConfigVersion", 1, "adoptedMethod", method, "adoptedDefinitionHash", configs.methodHash(method)));
    }

    private AccountParametersPrepareForm prepare(String method, Map<String, String> values, Long accountVersion) {
        return new AccountParametersPrepareForm(100L, 200L, accountVersion, 1, 1, null, 2L, method, values, "params-200");
    }

    private String snapshot(TbPlatformAccount row, PlatformConnectionConfigSpecDTO.MethodDTO method, boolean supported,
            String type, Long credentialVersion) {
        return JsonPayloads.toJsonString(new AccountParametersSnapshotDTO(1, 200L, row.getPlatformKey(),
                row.getVersion(), row.getIdentityVersion(), row.getAuthVersion(), credentialVersion, 2L, method,
                Map.of("externalAccountId", "external-200"), type, supported));
    }

    private CommandRefDTO command(String status, String request, LocalDateTime created) {
        return new CommandRefDTO(300L, 100L, 7L, 200L, "account.parameters.save", "web", "params-200", status,
                true, "high", CommandService.STATUS_AWAITING_CONFIRMATION.equals(status) ? null : created,
                request, null, "{}", null, "{}", null, null, "test", created, created, "{}");
    }

    private AccountConnectionClient wechatClient() {
        var client = mock(AccountConnectionClient.class);
        when(client.platformKeys()).thenReturn(Set.of("wechat_mp"));
        when(client.strategyKey()).thenReturn("wechat_app_secret");
        when(client.credentialType()).thenReturn("wechat_mp_secret");
        when(client.identityMode()).thenReturn(PlatformProtocolIdentityModeEnum.FIXED);
        when(client.supportsManualSecret()).thenReturn(true);
        return client;
    }
}
