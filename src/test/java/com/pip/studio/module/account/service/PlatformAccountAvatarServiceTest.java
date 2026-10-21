package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.model.form.PlatformAccountRecordSaveForm;
import com.pip.studio.module.account.model.vo.PlatformAccountIdentityVO;
import com.pip.studio.module.audit.service.AuditLogService;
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

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 账号头像低风险资料保存：旧请求保留、明确清除、隔离/CAS 与连接元数据保留。 */
class PlatformAccountAvatarServiceTest {
    private final ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
    private final TbPlatformAccountMapper accounts = mock(TbPlatformAccountMapper.class);
    private final WorkspaceService workspaces = mock(WorkspaceService.class);
    private final SocialPlatformCatalogService catalog = mock(SocialPlatformCatalogService.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(100L).operatorUserId(7L).build();
    private final PlatformAccountIdentityService service = new PlatformAccountIdentityService(
            accounts, workspaces, catalog, audit, factory.getValidator());

    @BeforeAll
    static void tableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbPlatformAccount.class);
    }

    @AfterEach
    void closeValidator() { factory.close(); }

    @Test
    void oldRequestPreservesTheAvatarAndAllOtherMetadataWithoutAuthorizationChanges() {
        var row = account();
        when(accounts.lockAccount(100L, 200L, "active")).thenReturn(row);
        when(accounts.updateById(row)).thenReturn(1);
        String before = row.getMetaJson();
        var result = service.saveRecord(context, form(3L, null));
        assertThat(result.avatarUrl()).isEqualTo("https://images.example/old.png");
        assertThat(row.getMetaJson()).isEqualTo(before);
        assertThat(row.getIdentityVersion()).isEqualTo(4);
        assertThat(row.getAuthVersion()).isEqualTo(5);
        assertThat(row.getCredentialRef()).isEqualTo("private:credential");
        assertThat(row.getAuthStatus()).isEqualTo("authorized");
        verifyNoInteractions(catalog);
    }

    @Test
    void explicitClearRemovesOnlyTheAvatarAndTheReadProjectionNeverReturnsPrivateMetadata() throws Exception {
        var row = account();
        when(accounts.lockAccount(100L, 200L, "active")).thenReturn(row);
        when(accounts.updateById(row)).thenReturn(1);
        var before = JsonPayloads.parseJson(row.getMetaJson());
        var result = service.saveRecord(context, form(3L, ""));
        var after = JsonPayloads.parseJson(row.getMetaJson());
        assertThat(result.avatarUrl()).isNull();
        assertThat(after.has("avatarUrl")).isFalse();
        assertThat(after.path("legacy")).isEqualTo(before.path("legacy"));
        assertThat(after.path("connectionParameters")).isEqualTo(before.path("connectionParameters"));
        when(accounts.selectOne(any())).thenReturn(row);
        String json = new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules()
                .writeValueAsString(PlatformAccountIdentityVO.from(service.snapshot(context, 200L)));
        assertThat(json).contains("\"avatarUrl\":null", "\"credentialConfigured\":true");
        assertThat(json).doesNotContain("private:credential", "private-meta-value", "secretFields", "credentialRef");
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://images.example/avatar.png", "https://images.example/avatar.png",
            "assets/images/avatar.png", "/assets/images/avatar.png", "platform-logos/douyin.svg"})
    void acceptsPublicImageUrlsAndControlledStaticPathsWithoutFetchingAnything(String avatar) {
        var row = account();
        when(accounts.lockAccount(100L, 200L, "active")).thenReturn(row);
        when(accounts.updateById(row)).thenReturn(1);
        var result = service.saveRecord(context, form(3L, " " + avatar + " "));
        assertThat(result.avatarUrl()).isEqualTo(avatar);
        assertThat(JsonPayloads.parseJson(row.getMetaJson()).path("connectionParameters").path("methodKey").asText())
                .isEqualTo("oauth");
        assertThat(row.getIdentityVersion()).isEqualTo(4);
        assertThat(row.getAuthVersion()).isEqualTo(5);
        verifyNoInteractions(catalog);
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:alert(1)", "data:image/png;base64,AAAA", "//images.example/avatar.png",
            "credential:account:200", "workspaces/100/private.png", "assets/images/../private.png",
            "assets/images/%2e%2e/private.png", "assets/images/\\private.png",
            "https://user:password@images.example/avatar.png"})
    void rejectsScriptsArbitraryKeysAndTraversalBeforeWriting(String avatar) {
        var row = account();
        when(accounts.lockAccount(100L, 200L, "active")).thenReturn(row);
        String before = row.getMetaJson();
        assertThatThrownBy(() -> service.saveRecord(context, form(3L, avatar)))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.PARAM_VERIFY_FAILED.getCode());
        assertThat(row.getMetaJson()).isEqualTo(before);
        verify(accounts, never()).updateById(any(TbPlatformAccount.class));
        verifyNoInteractions(audit, catalog);
    }

    @Test
    void staleCasAndForeignWorkspaceCannotChangeAnAvatar() {
        when(accounts.lockAccount(100L, 200L, "active")).thenReturn(account());
        assertThatThrownBy(() -> service.saveRecord(context, form(2L, "https://images.example/new.png")))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.ACCOUNT_VERSION_CONFLICT.getCode());
        assertThatThrownBy(() -> service.saveRecord(context, new PlatformAccountRecordSaveForm(
                101L, 200L, 3L, "douyin", "名称", "external-200", "署名", "https://images.example/new.png")))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.ACCOUNT_RECORD_INVALID.getCode());
        verify(accounts, never()).updateById(any(TbPlatformAccount.class));
        verifyNoInteractions(audit, catalog);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"legacy\":\"first\",\"legacy\":\"second\"}", "{\"legacy\":true} trailing", "[]"})
    void malformedMetadataIsRejectedWithoutDiscardingHistoricalValues(String metadata) {
        var row = account();
        row.setMetaJson(metadata);
        when(accounts.lockAccount(100L, 200L, "active")).thenReturn(row);
        assertThatThrownBy(() -> service.saveRecord(context, form(3L, "https://images.example/new.png")))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.ACCOUNT_DATA_CONFLICT.getCode());
        assertThat(row.getMetaJson()).isEqualTo(metadata);
        verify(accounts, never()).updateById(any(TbPlatformAccount.class));
        verifyNoInteractions(audit, catalog);
    }

    private PlatformAccountRecordSaveForm form(Long version, String avatar) {
        return new PlatformAccountRecordSaveForm(100L, 200L, version, "douyin", "名称", "external-200", "署名", avatar);
    }

    private TbPlatformAccount account() {
        var row = new TbPlatformAccount();
        row.setId(200L); row.setWorkspaceId(100L); row.setVersion(3L); row.setStatus("active"); row.setPlatformKey("douyin");
        row.setName("运营名称"); row.setExternalAccountId("external-200"); row.setAuthorName("署名");
        row.setIdentityBinding("providerVerified"); row.setIdentityVersion(4); row.setVerifiedExternalIdentity("external-200");
        row.setAuthVersion(5); row.setAuthStatus("authorized"); row.setCredentialRef("private:credential");
        row.setConnectionStrategyKey("fixture_authorization"); row.setScopesJson("[\"publish\"]");
        row.setAuthExpiresAt(LocalDateTime.of(2030, 1, 1, 0, 0));
        row.setMetaJson("""
                {"avatarUrl":"https://images.example/old.png","legacy":{"note":"private-meta-value","values":[1,2]},
                 "connectionParameters":{"methodKey":"oauth","secretFields":["accessToken"]}}
                """);
        return row;
    }
}
