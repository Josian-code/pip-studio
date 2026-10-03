package com.pip.studio.module.publish.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishProviderStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformProtocolBindingSnapshotDTO;
import com.pip.studio.module.account.model.dto.PlatformProtocolCredentialReadDTO;
import com.pip.studio.module.account.service.AccountProtocolCredentialService;
import com.pip.studio.module.external.account.model.dto.PlatformCredentialContextDTO;
import com.pip.studio.module.external.account.model.dto.PlatformProtocolCredentialDTO;
import com.pip.studio.module.external.publish.client.PublishProviderQueryClient;
import com.pip.studio.module.external.publish.model.dto.PlatformProtocolEndpointDescriptorDTO;
import com.pip.studio.module.external.publish.model.dto.PlatformProtocolTargetDTO;
import com.pip.studio.module.external.publish.model.dto.PublishProviderQueryTargetDTO;
import com.pip.studio.module.external.publish.model.dto.PublishProviderStatusEventDTO;
import com.pip.studio.module.publish.entity.TbPublishReceipt;
import com.pip.studio.module.publish.mapper.TbPublishProviderQueryMapper;
import com.pip.studio.module.publish.mapper.TbPublishReceiptMapper;
import com.pip.studio.module.publish.mapper.TbPublishPackageVersionMapper;
import com.pip.studio.module.publish.entity.TbPublishPackageVersion;
import com.pip.studio.module.publish.model.dto.PublishProviderQueryRequestDTO;
import com.pip.studio.module.publish.model.dto.PublishProtocolExecutionSnapshotDTO;
import com.pip.studio.module.publish.model.dto.PublishProviderStatusDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import java.util.List;
import java.util.Optional;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.stream.Stream;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PublishProviderQueryServiceTest {
    @Mock private WorkspaceService workspaces;
    @Mock private TbPublishProviderQueryMapper queries;
    @Mock private TbPublishReceiptMapper receipts;
    @Mock private PublishProviderStatusService statuses;
    @Mock private PublishProviderQueryBudgetService budget;
    @Mock private PublishProviderQueryClient client;
    @Mock private TbPublishPackageVersionMapper versions;
    @Mock private PublishProtocolExecutionService protocolExecution;
    @Mock private AccountProtocolCredentialService credentials;
    @Mock private PublishProviderQueryClient anotherClient;
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(100L).operatorUserId(9L).build();
    private final PlatformProtocolBindingSnapshotDTO binding = new PlatformProtocolBindingSnapshotDTO(1,
            "test_review", "test_secret", "test_review_protocol", 1, "test_review_endpoint",
            "a".repeat(64), "b".repeat(64), "test_review.article", 30L, "c".repeat(64));
    private final PublishProtocolExecutionSnapshotDTO snapshot = new PublishProtocolExecutionSnapshotDTO(
            1, binding, 2, 3, 0L, "test_review_adapter", 1);
    private final PlatformProtocolTargetDTO protocolTarget = new PlatformProtocolTargetDTO(
            new PlatformProtocolEndpointDescriptorDTO("test_review_endpoint", "test_review_protocol", 1,
                    binding.endpointProfileHash(), true), URI.create("https://query.invalid"), List.of("/review/v1/"));
    private final PlatformProtocolCredentialDTO credential = new PlatformProtocolCredentialDTO(
            new PlatformCredentialContextDTO(100L, 200L, 2, 3), "test_review", "external", 0L,
            binding.bindingHash(), binding.endpointProfileHash(), "query-only-secret");

    @BeforeAll
    static void initTableInfo() {
        if (TableInfoHelper.getTableInfo(TbPublishReceipt.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbPublishReceipt.class);
        }
    }

    @Test
    void forwardsFrozenAcceptedIdentityToExternalQueryWithoutPublishing() {
        var context = WorkspaceRequestContext.builder().workspaceId(100L).operatorUserId(9L).build();
        var accepted = new PublishProviderQueryRequestDTO();
        accepted.setWorkspaceId(100L);
        accepted.setAttemptId(501L);
        accepted.setPackageVersionId(601L);
        accepted.setPlatformAccountId(200L);
        accepted.setPlatformKey("test_review");
        accepted.setAdapterKey("test_review_adapter");
        accepted.setAdapterVersion(1);
        accepted.setExternalRefId("test-submission:501");
        when(queries.accepted(100L, 501L)).thenReturn(accepted);
        var version = new TbPublishPackageVersion();
        version.setId(601L);
        version.setWorkspaceId(100L);
        version.setPlatformAccountId(200L);
        version.setPlatformKey("test_review");
        version.setAdapterKey("test_review_adapter");
        version.setDeleted(0);
        when(versions.selectById(601L)).thenReturn(version);
        when(client.adapterKey()).thenReturn("test_review_adapter");
        when(client.adapterVersion()).thenReturn(1);
        when(receipts.selectList(any())).thenReturn(List.of());
        when(budget.reserve(100L, 501L)).thenReturn(1);
        when(client.query(any())).thenReturn(Optional.empty());

        var result = new PublishProviderQueryService(workspaces, queries, receipts, statuses, budget,
                List.of(client), versions, protocolExecution, credentials).query(context, 501L);

        var target = ArgumentCaptor.forClass(PublishProviderQueryTargetDTO.class);
        verify(client).query(target.capture());
        assertThat(target.getValue()).isEqualTo(new PublishProviderQueryTargetDTO(
                100L, 501L, 200L, "test_review", "test_review_adapter", 1, "test-submission:501"));
        assertThat(result.queried()).isTrue();
        assertThat(result.status()).isEqualTo("pending");
        assertThat(result.receiptId()).isNull();
    }

    @Test
    void configuredQueryUsesOriginalTargetAndReadCredentialAfterBudgetThenRechecksBeforeOutbound() {
        var version = prepareQuery();
        configureProtocol(version);
        configureClient(client);
        when(budget.reserve(100L, 501L)).thenReturn(1);
        when(credentials.readForQuery(eq(context), any())).thenReturn(credential);
        var event = event(100L, 501L, 200L, "test_review", "test_review_adapter", "test-submission:501", "query");
        when(client.query(any())).thenReturn(Optional.of(event));
        when(statuses.recordVerified(event)).thenReturn(new PublishProviderStatusDTO(701L, "public", 1, true));

        var result = service(List.of(client)).query(context, 501L);

        var expectedRead = new PlatformProtocolCredentialReadDTO(200L, 2, 3, 0L, binding);
        var target = ArgumentCaptor.forClass(PublishProviderQueryTargetDTO.class);
        var order = inOrder(workspaces, protocolExecution, budget, credentials, client, statuses);
        order.verify(workspaces).requirePermission(100L, 9L, WorkspacePermissionEnum.PUBLISH_READ);
        order.verify(protocolExecution).requireQuerySnapshot(context, version, 1);
        order.verify(protocolExecution).target(snapshot);
        order.verify(client).adapterKey();
        order.verify(client).adapterVersion();
        order.verify(budget).reserve(100L, 501L);
        order.verify(credentials).readForQuery(context, expectedRead);
        order.verify(protocolExecution).requireQuerySnapshot(context, version, 1);
        order.verify(protocolExecution).target(snapshot);
        order.verify(client).query(target.capture());
        order.verify(statuses).recordVerified(event);
        assertThat(target.getValue()).isEqualTo(new PublishProviderQueryTargetDTO(100L, 501L, 200L, "test_review",
                "test_review_adapter", 1, "test-submission:501", protocolTarget, binding.bindingHash(),
                binding.endpointProfileHash(), 0L, credential));
        assertThat(result.queried()).isTrue();
        assertThat(result.status()).isEqualTo("public");
        assertThat(result.receiptId()).isEqualTo("701");
        verify(credentials, never()).readForDelivery(any(), any());
    }

    @ParameterizedTest
    @EnumSource(value = PublishProviderStatusEnum.class, names = {"PUBLIC", "REJECTED", "WITHDRAWN"})
    void locallyKnownTerminalResultDoesNotNeedCurrentDeliveryCapabilityOrSecrets(PublishProviderStatusEnum status) {
        when(queries.accepted(100L, 501L)).thenReturn(accepted());
        var receipt = new TbPublishReceipt();
        receipt.setId(701L);
        receipt.setStatus(status.getValue());
        when(receipts.selectList(any())).thenReturn(List.of(receipt));

        var result = service(List.of()).query(context, 501L);

        assertThat(result.queried()).isFalse();
        assertThat(result.status()).isEqualTo(status.getValue());
        verifyNoInteractions(versions, protocolExecution, budget, credentials, client, statuses);
    }

    @Test
    void missingOrAmbiguousClientCannotReserveBudgetOrReadSecrets() {
        var version = prepareQuery();
        configureProtocol(version);
        assertThatThrownBy(() -> service(List.of()).query(context, 501L)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PUBLISH_ADAPTER_NOT_FOUND.getCode());
        configureClient(client);
        configureClient(anotherClient);
        assertThatThrownBy(() -> service(List.of(client, anotherClient)).query(context, 501L))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.PUBLISH_ADAPTER_NOT_FOUND.getCode());
        verifyNoInteractions(budget, credentials, statuses);
        verify(client, never()).query(any());
        verify(anotherClient, never()).query(any());
    }

    @Test
    void originalTargetRejectedBeforeBudgetCannotReachCredentialOrSupplier() {
        var version = prepareQuery();
        when(protocolExecution.requireQuerySnapshot(context, version, 1)).thenReturn(snapshot);
        when(protocolExecution.target(snapshot)).thenThrow(new BusinessException(Code.PLATFORM_PROTOCOL_BINDING_CHANGED));

        assertThatThrownBy(() -> service(List.of(client)).query(context, 501L)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(budget, credentials, client, statuses);
    }

    @Test
    void queryBudgetNotDueCannotReadCredentialOrContactSupplier() {
        var version = prepareQuery();
        configureProtocol(version);
        configureClient(client);
        when(budget.reserve(100L, 501L)).thenReturn(0);

        assertThatThrownBy(() -> service(List.of(client)).query(context, 501L)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PUBLISH_PROVIDER_QUERY_NOT_DUE.getCode());
        verifyNoInteractions(credentials, statuses);
        verify(client, never()).query(any());
    }

    @Test
    void revokedOrChangedCredentialAfterBudgetDoesNotContactSupplier() {
        var version = prepareQuery();
        configureProtocol(version);
        configureClient(client);
        when(budget.reserve(100L, 501L)).thenReturn(1);
        when(credentials.readForQuery(eq(context), any()))
                .thenThrow(new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT));

        assertThatThrownBy(() -> service(List.of(client)).query(context, 501L)).isInstanceOf(BusinessException.class);
        verify(client, never()).query(any());
        verifyNoInteractions(statuses);
    }

    @Test
    void targetChangedWhileWaitingForCredentialDoesNotQueryNewRoute() {
        var version = prepareQuery();
        when(protocolExecution.requireQuerySnapshot(context, version, 1)).thenReturn(snapshot);
        var changed = new PlatformProtocolTargetDTO(protocolTarget.descriptor(), URI.create("https://changed.invalid"),
                protocolTarget.allowedPathPrefixes());
        when(protocolExecution.target(snapshot)).thenReturn(protocolTarget, changed);
        configureClient(client);
        when(budget.reserve(100L, 501L)).thenReturn(1);
        when(credentials.readForQuery(eq(context), any())).thenReturn(credential);

        assertThatThrownBy(() -> service(List.of(client)).query(context, 501L)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PUBLISH_EXECUTION_CONTRACT_CHANGED.getCode());
        verify(client, never()).query(any());
        verifyNoInteractions(statuses);
    }

    @Test
    void inconsistentCredentialIdentityFromBoundaryFailsClosedBeforeQuery() {
        var version = prepareQuery();
        configureProtocol(version);
        configureClient(client);
        when(budget.reserve(100L, 501L)).thenReturn(1);
        var wrong = new PlatformProtocolCredentialDTO(new PlatformCredentialContextDTO(101L, 200L, 2, 3),
                credential.platformKey(), credential.externalIdentity(), 0L, credential.bindingHash(),
                credential.endpointProfileHash(), credential.secret());
        when(credentials.readForQuery(eq(context), any())).thenReturn(wrong);

        assertThatThrownBy(() -> service(List.of(client)).query(context, 501L)).isInstanceOf(BusinessException.class);
        verify(client, never()).query(any());
        verifyNoInteractions(statuses);
    }

    @ParameterizedTest
    @MethodSource("wrongIdentityEvents")
    void supplierEventMustMatchEveryOriginalIdentityBeforeBusinessStatusRecording(PublishProviderStatusEventDTO wrong) {
        var version = prepareQuery();
        configureProtocol(version);
        configureClient(client);
        when(budget.reserve(100L, 501L)).thenReturn(1);
        when(credentials.readForQuery(eq(context), any())).thenReturn(credential);
        when(client.query(any())).thenReturn(Optional.of(wrong));

        assertThatThrownBy(() -> service(List.of(client)).query(context, 501L)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PUBLISH_PROVIDER_STATUS_INVALID.getCode());
        verifyNoInteractions(statuses);
    }

    private TbPublishPackageVersion prepareQuery() {
        when(queries.accepted(100L, 501L)).thenReturn(accepted());
        when(receipts.selectList(any())).thenReturn(List.of());
        var version = new TbPublishPackageVersion();
        version.setId(601L);
        version.setWorkspaceId(100L);
        version.setPlatformAccountId(200L);
        version.setPlatformKey("test_review");
        version.setAdapterKey("test_review_adapter");
        version.setDeleted(0);
        when(versions.selectById(601L)).thenReturn(version);
        return version;
    }

    private void configureProtocol(TbPublishPackageVersion version) {
        when(protocolExecution.requireQuerySnapshot(context, version, 1)).thenReturn(snapshot);
        when(protocolExecution.target(snapshot)).thenReturn(protocolTarget);
    }

    private void configureClient(PublishProviderQueryClient queryClient) {
        when(queryClient.adapterKey()).thenReturn("test_review_adapter");
        when(queryClient.adapterVersion()).thenReturn(1);
    }

    private PublishProviderQueryService service(List<PublishProviderQueryClient> queryClients) {
        return new PublishProviderQueryService(workspaces, queries, receipts, statuses, budget,
                queryClients, versions, protocolExecution, credentials);
    }

    private PublishProviderQueryRequestDTO accepted() {
        var request = new PublishProviderQueryRequestDTO();
        request.setWorkspaceId(100L);
        request.setAttemptId(501L);
        request.setPackageVersionId(601L);
        request.setPlatformAccountId(200L);
        request.setPlatformKey("test_review");
        request.setAdapterKey("test_review_adapter");
        request.setAdapterVersion(1);
        request.setExternalRefId("test-submission:501");
        return request;
    }

    private static Stream<PublishProviderStatusEventDTO> wrongIdentityEvents() {
        return Stream.of(event(101L, 501L, 200L, "test_review", "test_review_adapter", "test-submission:501", "query"),
                event(100L, 502L, 200L, "test_review", "test_review_adapter", "test-submission:501", "query"),
                event(100L, 501L, 201L, "test_review", "test_review_adapter", "test-submission:501", "query"),
                event(100L, 501L, 200L, "other_platform", "test_review_adapter", "test-submission:501", "query"),
                event(100L, 501L, 200L, "test_review", "other_adapter", "test-submission:501", "query"),
                event(100L, 501L, 200L, "test_review", "test_review_adapter", "other-ref", "query"),
                event(100L, 501L, 200L, "test_review", "test_review_adapter", "test-submission:501", "callback"));
    }

    private static PublishProviderStatusEventDTO event(Long workspace, Long attempt, Long account, String platform,
            String adapter, String reference, String source) {
        return new PublishProviderStatusEventDTO(workspace, attempt, account, platform, adapter, reference,
                "event-1", 1L, PublishProviderStatusEnum.PUBLIC, LocalDateTime.of(2026, 1, 1, 0, 0), source);
    }
}
