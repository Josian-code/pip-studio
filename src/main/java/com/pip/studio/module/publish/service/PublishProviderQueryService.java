package com.pip.studio.module.publish.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishProviderStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformProtocolCredentialReadDTO;
import com.pip.studio.module.account.service.AccountProtocolCredentialService;
import com.pip.studio.module.external.publish.client.PublishProviderQueryClient;
import com.pip.studio.module.external.publish.model.dto.PublishProviderQueryTargetDTO;
import com.pip.studio.module.publish.entity.TbPublishReceipt;
import com.pip.studio.module.publish.mapper.TbPublishProviderQueryMapper;
import com.pip.studio.module.publish.mapper.TbPublishReceiptMapper;
import com.pip.studio.module.publish.mapper.TbPublishPackageVersionMapper;
import com.pip.studio.module.publish.model.dto.PublishProviderStatusDTO;
import com.pip.studio.module.publish.model.vo.PublishProviderQueryVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/** 已受理投稿主动查询；占用配额提交后才调用外部协议，不在数据库事务内等待网络。 */
@Service
public class PublishProviderQueryService {
    /** 独立审核回执类型，不使用同步投稿回执推断审核。 */
    private static final String PROVIDER_STATUS = "providerStatus";
    /** 第三方本次无新审核事件。 */
    private static final String PENDING = "pending";
    private final WorkspaceService workspace;
    private final TbPublishProviderQueryMapper queries;
    private final TbPublishReceiptMapper receipts;
    private final PublishProviderStatusService statuses;
    private final PublishProviderQueryBudgetService budget;
    private final List<PublishProviderQueryClient> clients;
    private final TbPublishPackageVersionMapper versions;
    private final PublishProtocolExecutionService protocolExecution;
    private final AccountProtocolCredentialService credentials;

    public PublishProviderQueryService(WorkspaceService workspace, TbPublishProviderQueryMapper queries,
            TbPublishReceiptMapper receipts, PublishProviderStatusService statuses,
            PublishProviderQueryBudgetService budget, List<PublishProviderQueryClient> clients,
            TbPublishPackageVersionMapper versions, PublishProtocolExecutionService protocolExecution,
            AccountProtocolCredentialService credentials) {
        this.workspace = workspace;
        this.queries = queries;
        this.receipts = receipts;
        this.statuses = statuses;
        this.budget = budget;
        this.clients = clients;
        this.versions = versions;
        this.protocolExecution = protocolExecution;
        this.credentials = credentials;
    }

    /**
     * 按原 Attempt 查询第三方审核状态；没有新结果保持原受理事实，不改 Claim。
     * @param context 已解析的当前 Workspace 操作者
     * @param attemptId 已成功且取得 accepted 回执的投稿
     * @return 本次查询及独立审核回执结果
     */
    public PublishProviderQueryVO query(WorkspaceRequestContext context, Long attemptId) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null
                || attemptId == null || attemptId <= 0) {
            throw new BusinessException(Code.PUBLISH_PROVIDER_STATUS_INVALID);
        }
        workspace.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_READ);
        var request = queries.accepted(context.getWorkspaceId(), attemptId);
        if (request == null) throw new BusinessException(Code.PUBLISH_PROVIDER_STATUS_INVALID);
        var latest = latest(context.getWorkspaceId(), attemptId);
        if (latest != null && (PublishProviderStatusEnum.PUBLIC.getValue().equals(latest.getStatus())
                || PublishProviderStatusEnum.REJECTED.getValue().equals(latest.getStatus())
                || PublishProviderStatusEnum.WITHDRAWN.getValue().equals(latest.getStatus()))) {
            return new PublishProviderQueryVO(false, latest.getStatus(), latest.getId().toString(), true);
        }
        var version = request.getPackageVersionId() == null ? null : versions.selectById(request.getPackageVersionId());
        if (version == null || !Objects.equals(version.getWorkspaceId(), request.getWorkspaceId())
                || !Objects.equals(version.getDeleted(), 0)
                || !Objects.equals(version.getPlatformAccountId(), request.getPlatformAccountId())
                || !Objects.equals(version.getPlatformKey(), request.getPlatformKey())
                || !Objects.equals(version.getAdapterKey(), request.getAdapterKey())) {
            throw new BusinessException(Code.PUBLISH_PROVIDER_STATUS_INVALID);
        }
        var snapshot = protocolExecution.requireQuerySnapshot(context, version, request.getAdapterVersion());
        var originalTarget = protocolExecution.target(snapshot);
        var matchingClients = clients.stream().filter(c -> request.getAdapterKey().equals(c.adapterKey())
                && Objects.equals(request.getAdapterVersion(), c.adapterVersion())).limit(2).toList();
        if (matchingClients.size() != 1) throw new BusinessException(Code.PUBLISH_ADAPTER_NOT_FOUND);
        var client = matchingClients.getFirst();
        if (budget.reserve(request.getWorkspaceId(), request.getAttemptId()) != 1) {
            throw new BusinessException(Code.PUBLISH_PROVIDER_QUERY_NOT_DUE);
        }
        var credential = snapshot == null ? null : credentials.readForQuery(context,
                new PlatformProtocolCredentialReadDTO(request.getPlatformAccountId(), snapshot.identityVersion(),
                        snapshot.authVersion(), snapshot.credentialVersion(), snapshot.bindingSnapshot()));
        // 预算/凭据锁等待后再核原版本和部署控制；不能持凭据改向新地址查询旧资源。
        var checkedSnapshot = protocolExecution.requireQuerySnapshot(context, version, request.getAdapterVersion());
        if (!Objects.equals(snapshot, checkedSnapshot)
                || !Objects.equals(originalTarget, protocolExecution.target(snapshot))
                || snapshot != null && (originalTarget == null || originalTarget.descriptor() == null
                    || !Objects.equals(originalTarget.descriptor().endpointProfileHash(), snapshot.bindingSnapshot().endpointProfileHash())
                    || credential == null || credential.context() == null
                    || !credential.context().isComplete()
                    || !Objects.equals(credential.context().workspaceId(), request.getWorkspaceId())
                    || !Objects.equals(credential.context().accountId(), request.getPlatformAccountId())
                    || !Objects.equals(credential.context().identityVersion(), snapshot.identityVersion())
                    || !Objects.equals(credential.context().authVersion(), snapshot.authVersion())
                    || !Objects.equals(credential.platformKey(), request.getPlatformKey())
                    || !Objects.equals(credential.credentialVersion(), snapshot.credentialVersion())
                    || !Objects.equals(credential.bindingHash(), snapshot.bindingSnapshot().bindingHash())
                    || !Objects.equals(credential.endpointProfileHash(), snapshot.bindingSnapshot().endpointProfileHash()))) {
            throw new BusinessException(Code.PUBLISH_EXECUTION_CONTRACT_CHANGED);
        }
        var event = client.query(new PublishProviderQueryTargetDTO(request.getWorkspaceId(), request.getAttemptId(),
                request.getPlatformAccountId(), request.getPlatformKey(), request.getAdapterKey(),
                request.getAdapterVersion(), request.getExternalRefId(), originalTarget,
                snapshot == null ? null : snapshot.bindingSnapshot().bindingHash(),
                snapshot == null ? null : snapshot.bindingSnapshot().endpointProfileHash(),
                snapshot == null ? null : snapshot.credentialVersion(), credential));
        if (event == null) throw new BusinessException(Code.PUBLISH_PROVIDER_STATUS_INVALID);
        if (event.isEmpty()) {
            var unchanged = latest(context.getWorkspaceId(), attemptId);
            return unchanged == null
                    ? new PublishProviderQueryVO(true, PENDING, null, false)
                    : new PublishProviderQueryVO(true, unchanged.getStatus(), unchanged.getId().toString(), true);
        }
        var verified = event.get();
        if (!Objects.equals(verified.workspaceId(), request.getWorkspaceId())
                || !Objects.equals(verified.attemptId(), request.getAttemptId())
                || !Objects.equals(verified.platformAccountId(), request.getPlatformAccountId())
                || !Objects.equals(verified.platformKey(), request.getPlatformKey())
                || !Objects.equals(verified.adapterKey(), request.getAdapterKey())
                || !Objects.equals(verified.externalRefId(), request.getExternalRefId())
                || !"query".equals(verified.source())) {
            throw new BusinessException(Code.PUBLISH_PROVIDER_STATUS_INVALID);
        }
        PublishProviderStatusDTO result = statuses.recordVerified(verified);
        var current = result.current() ? null : latest(context.getWorkspaceId(), attemptId);
        return new PublishProviderQueryVO(true, current == null ? result.status() : current.getStatus(),
                current == null ? result.receiptId().toString() : current.getId().toString(), result.current());
    }

    private TbPublishReceipt latest(Long workspaceId, Long attemptId) {
        return receipts.selectList(Wrappers.<TbPublishReceipt>lambdaQuery()
                .eq(TbPublishReceipt::getWorkspaceId, workspaceId)
                .eq(TbPublishReceipt::getPublishAttemptId, attemptId)
                .eq(TbPublishReceipt::getReceiptType, PROVIDER_STATUS)
                .orderByDesc(TbPublishReceipt::getProviderSequence).last("LIMIT 1"))
                .stream().findFirst().orElse(null);
    }

}
