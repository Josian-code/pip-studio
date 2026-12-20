package com.pip.studio.module.account.service;

import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.model.dto.PlatformAccountCredentialStateDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountIdentityDTO;
import com.pip.studio.module.account.model.dto.PlatformConnectionConfigSpecDTO;
import com.pip.studio.module.account.model.dto.SocialPlatformRefDTO;
import com.pip.studio.module.external.account.client.TelegramBotConnectionClient;
import com.pip.studio.module.external.publish.telegram.client.TelegramBotClient;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TelegramChannelCredentialServiceTest {
    private final PlatformAccountIdentityService identities = mock(PlatformAccountIdentityService.class);
    private final WorkspaceCredentialService credentials = mock(WorkspaceCredentialService.class);
    private final TelegramChannelCredentialService service = new TelegramChannelCredentialService(identities, credentials);
    private final WorkspaceRequestContext workspace = WorkspaceRequestContext.builder().workspaceId(10L).operatorUserId(11L).build();
    private final TbPlatformAccount row = new TbPlatformAccount();
    private final LocalDateTime expires = LocalDateTime.now(ZoneOffset.UTC).plusMinutes(5);

    @BeforeEach
    void authorizedAccount() {
        row.setConnectionValidUntil(expires);
        when(identities.lockAccount(workspace, 22L, WorkspacePermissionEnum.PUBLISH_WRITE)).thenReturn(row);
        when(identities.snapshot(row)).thenReturn(identity(10L, expires));
    }

    private PlatformAccountIdentityDTO identity(long owner, LocalDateTime until) {
        return new PlatformAccountIdentityDTO(22L, owner, 2L, "telegram", "测试频道", "-100", "", "providerVerified",
                7, "-100", "authorized", 4, List.of("can_post_messages"), until, "telegram_bot", true);
    }

    @Test
    void seededFormCanResolveTheDeployedBotWithoutOpeningPublication() {
        // 与初始化脚本在隔离库生成的表单一致，仅包含字段定义。
        var config = PlatformConnectionConfigSpecDTO.parse("""
                {"schemaVersion":1,"methods":[{"key":"telegram_bot","type":"token","displayName":"频道机器人",
                  "description":"将机器人设为有发布消息权限的频道管理员。","strategyKey":"telegram_bot",
                  "guide":{"steps":["将机器人添加为频道管理员，并授予发布消息权限。",
                    "填写固定的数字频道 ID 和 Bot Token，然后检查连接。"],"helpUrl":"https://core.telegram.org/bots/api"},
                  "fields":[{"key":"externalAccountId","label":"频道 ID","inputType":"text","secret":false,
                      "required":true,"maxLength":24,"options":[]},
                    {"key":"secret","label":"Bot Token","inputType":"password","secret":true,
                      "required":true,"maxLength":256,"options":[]}]}]}
                """);
        var catalog = mock(SocialPlatformCatalogService.class);
        var workspaces = mock(WorkspaceService.class);
        var bot = mock(TelegramBotClient.class);
        var definition = mock(SocialPlatformRefDTO.class);
        when(definition.allowAddAccount()).thenReturn(true);
        when(definition.status()).thenReturn("active");
        when(definition.declaredContentTypes()).thenReturn(List.of("article", "image"));
        when(definition.connectionConfig()).thenReturn(config);
        when(catalog.platform("telegram")).thenReturn(definition);
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var parameters = new AccountConnectionParametersService(null, null, identities, catalog,
                    new PlatformConnectionConfigService(validator), credentials, workspaces, null, null, null,
                    validator, List.of(new TelegramBotConnectionClient(bot)), null);
            var method = parameters.setup(workspace, "telegram").methods().getFirst();
            assertTrue(method.connectionSupported());
            assertEquals("telegram_bot", method.strategyKey());
            assertEquals(List.of("externalAccountId", "secret"), method.fields().stream()
                    .map(PlatformConnectionConfigSpecDTO.FieldDTO::key).toList());
            assertTrue(method.fields().getLast().secret());
            verify(workspaces).requirePermission(10L, 11L, WorkspacePermissionEnum.ACCOUNT_MANAGE);
            verifyNoInteractions(bot, credentials);
        }
    }

    @Test
    void secretIsBoundToWorkspaceOwnerWithExactCredentialVersionAndScope() {
        when(credentials.state(row)).thenReturn(new PlatformAccountCredentialStateDTO(
                10L, 22L, 7, 4, 12L, "encrypted", "cipher", "test", true));
        when(credentials.readProtocolSecret(workspace, row, "telegram_bot_token", 12L, WorkspacePermissionEnum.PUBLISH_WRITE))
                .thenReturn("test-secret");
        var value = service.require(workspace, 22L, 7);
        assertEquals(12L, value.credentialVersion());
        assertEquals(4, value.context().authVersion());
        assertEquals(22L, value.context().accountId());
        assertFalse(value.toString().contains(value.secret()));
    }

    @Test
    void changedIdentityExpiredEvidenceOrAnotherWorkspaceCannotReadSecret() {
        assertThrows(BusinessException.class, () -> service.require(workspace, 22L, 6));
        when(identities.snapshot(row)).thenReturn(identity(99L, expires));
        assertThrows(BusinessException.class, () -> service.require(workspace, 22L, 7));
        when(identities.snapshot(row)).thenReturn(identity(10L, expires.minusDays(1)));
        assertThrows(BusinessException.class, () -> service.require(workspace, 22L, 7));
        verifyNoInteractions(credentials);
    }

    @Test
    void receiptTypesStaySeparateAndTestSubmissionIsNotAProductionAdapter() {
        var environment = new MockEnvironment();
        assertTrue(ControlledDelivery.supportsSubmission("telegram", "telegram_gallery_adapter", environment));
        assertFalse(ControlledDelivery.supportsSubmission("telegram", "test_review_adapter", environment));
        assertFalse(ControlledDelivery.supportsSubmission("test_review", "test_review_adapter", environment));
        assertTrue(ControlledDelivery.supportsHandoff("xiaohongshu", "gallery_handoff_adapter", "gallery_manual"));
        assertFalse(ControlledDelivery.supportsHandoff("telegram", "gallery_handoff_adapter", "gallery_manual"));
        assertEquals("controlledHandoffReceipt", ControlledDelivery.runType("handoff"));
        assertEquals("handedOff", ControlledDelivery.receiptType("handoff"));
        assertEquals("accepted", ControlledDelivery.receiptType("submit"));
        assertThrows(BusinessException.class, () -> ControlledDelivery.runType("publish"));
    }
}
