package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.hutool.crypto.digest.DigestUtil;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO;
import com.pip.studio.module.account.service.AccountConnectionBindingService;
import com.pip.studio.module.account.service.AccountConnectionStateQueryService;
import com.pip.studio.module.account.service.PlatformConfigPackageCodec;
import com.pip.studio.module.account.service.PlatformProtocolBindingService;
import com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointRegistry;
import com.pip.studio.module.external.publish.model.dto.PlatformProtocolTargetDTO;
import com.pip.studio.module.publish.entity.TbPublishPackageVersion;
import com.pip.studio.module.publish.model.dto.PublishProtocolExecutionSnapshotDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Objects;

/** 发布包执行约束的无副作用核查；不可变版本由包 Owner 写，权限/Claim/租约仍由动作 Owner 管。 */
@Service
@RequiredArgsConstructor
public class PublishProtocolExecutionService {
    /** 当前原执行快照版本；未知版本不能回退 fixed。 */
    private static final int SNAPSHOT_VERSION = 1;
    /** 服务端持久载荷的有限读入上限，单位 UTF-16 字符。 */
    private static final int MAX_SNAPSHOT_CHARS = 200_000;
    private final AccountConnectionStateQueryService connections;
    private final PlatformProtocolBindingService bindings;
    private final PlatformConfigPackageCodec codec;
    private final ObjectMapper mapper;
    private final PublishAdapterRegistry adapters;
    private final PlatformProtocolEndpointRegistry endpoints;

    /** 从明确规则和已核实账号生成原目标，无写库/解密/外部请求；fixed 沿原契约返回 null。 */
    public PublishProtocolExecutionSnapshotDTO freeze(WorkspaceRequestContext context, Long accountId,
            PlatformSceneRefDTO scene, PlatformSceneRuleRefDTO rule, int adapterVersion) {
        if (adapterVersion <= 0) throw changed();
        var target = bindings.resolve(scene, rule.ruleBundleId(), rule.ruleHash(), rule.spec());
        if (target == null) return null;
        var state = connections.state(context, accountId);
        if (!state.connectionSupported() || !state.credentialCurrentlyValid()
                || !state.credential().canReadEncrypted() || state.credential().credentialVersion() == null
                || !Objects.equals(state.account().platformKey(), scene.platformKey())
                || !state.account().scopes().containsAll(rule.spec().requiredScopes())
                || !AccountConnectionBindingService.sameTarget(target, connections.binding(context, accountId))) throw changed();
        return new PublishProtocolExecutionSnapshotDTO(SNAPSHOT_VERSION, target, state.account().identityVersion(),
                state.account().authVersion(), state.credential().credentialVersion(), rule.spec().adapterKey(), adapterVersion);
    }

    /** 验证原包的结构与独立摘要，不取当前端点，历史预览不会因端点停用而消失。 */
    public PublishProtocolExecutionSnapshotDTO read(TbPublishPackageVersion version) {
        if (version == null) throw changed();
        if (version.getProtocolBindingSnapshotJson() == null && version.getExecutionContractHash() == null) return null;
        if (version.getProtocolBindingSnapshotJson() == null || version.getExecutionContractHash() == null
                || version.getProtocolBindingSnapshotJson().length() > MAX_SNAPSHOT_CHARS
                || !version.getExecutionContractHash().matches("[a-f0-9]{64}")) throw changed();
        try {
            var snapshot = mapper.readerFor(PublishProtocolExecutionSnapshotDTO.class)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .<PublishProtocolExecutionSnapshotDTO>readValue(version.getProtocolBindingSnapshotJson());
            if (snapshot == null || snapshot.schemaVersion() != SNAPSHOT_VERSION || snapshot.bindingSnapshot() == null
                    || version.getId() == null || version.getId() <= 0
                    || version.getContentBodyId() == null || version.getContentBodyId() <= 0
                    || version.getPlatformAccountId() == null || version.getPlatformAccountId() <= 0
                    || version.getSceneVersion() == null || version.getSceneVersion() <= 0
                    || version.getPayloadHash() == null || !version.getPayloadHash().matches("[a-f0-9]{64}")
                    || snapshot.identityVersion() <= 0 || snapshot.authVersion() <= 0
                    || snapshot.credentialVersion() == null || snapshot.credentialVersion() < 0 || snapshot.adapterVersion() <= 0
                    || !Objects.equals(snapshot.adapterKey(), version.getAdapterKey())
                    || !Objects.equals(snapshot.bindingSnapshot().platformKey(), version.getPlatformKey())
                    || !Objects.equals(snapshot.bindingSnapshot().sourceSceneKey(), version.getSceneKey())
                    || !Objects.equals(snapshot.bindingSnapshot().sourceRuleBundleId(), version.getRuleBundleId())
                    || !Objects.equals(snapshot.bindingSnapshot().sourceRuleHash(), version.getRuleHash())
                    || !Objects.equals(hash(version, snapshot), version.getExecutionContractHash())) throw changed();
            bindings.requireSnapshot(snapshot.bindingSnapshot());
            return snapshot;
        } catch (JsonProcessingException | IllegalArgumentException | BusinessException exception) {
            throw changed();
        }
    }

    /** 比较旧/新执行语义，不使用含新包 ID 的摘要把每次准备误判成变化。 */
    public boolean sameExecution(TbPublishPackageVersion previous, PublishProtocolExecutionSnapshotDTO next) {
        return Objects.equals(read(previous), next);
    }

    /** 所有包字段就绪后算独立执行摘要；原 payloadHash 算法不变，无数据库/外部副作用。 */
    public String hash(TbPublishPackageVersion version, PublishProtocolExecutionSnapshotDTO snapshot) {
        return snapshot == null ? null : codec.hash(new ExecutionIdentity(SNAPSHOT_VERSION, version.getId(),
                version.getContentBodyId(), version.getPlatformAccountId(), version.getSceneKey(), version.getSceneVersion(),
                version.getRuleBundleId(), version.getRuleHash(), version.getTestGrantId(), version.getPayloadHash(), snapshot));
    }

    /**
     * 将执行请求与发布 Owner 读回的原包逐项核对；无写入、解密或出站副作用。
     * 当前运行资格另由 Eligibility 检查，原摘要不能仅以非空替代权威比对。
     */
    public void requireRequest(TbPublishPackageVersion version, PublishDeliveryRequestDTO request) {
        if (version == null || request == null || !Objects.equals(version.getDeleted(), 0)
                || !Objects.equals(version.getId(), request.packageVersionId())
                || !Objects.equals(version.getWorkspaceId(), request.workspaceId())
                || !Objects.equals(version.getPlanTargetId(), request.planTargetId())
                || !Objects.equals(version.getPlatformAccountId(), request.platformAccountId())
                || !Objects.equals(version.getPlatformKey(), request.platformKey())
                || !Objects.equals(version.getSceneKey(), request.sceneKey())
                || !Objects.equals(version.getSceneVersion(), request.sceneVersion())
                || !Objects.equals(version.getRuleBundleId(), request.ruleBundleId())
                || !Objects.equals(version.getRuleHash(), request.ruleHash())
                || !Objects.equals(version.getAdapterKey(), request.adapterKey())
                || !Objects.equals(version.getTestGrantId(), request.testGrantId())
                || version.getPayloadJson() == null || version.getMediaManifestJson() == null
                || !Objects.equals(version.getPayloadJson(), request.payloadJson())
                || !Objects.equals(version.getMediaManifestJson(), request.mediaManifestJson())
                || !Objects.equals(version.getPayloadHash(), DigestUtil.sha256Hex(
                        version.getPayloadJson() + "\n" + version.getMediaManifestJson()))
                || !Objects.equals(version.getExecutionContractHash(), request.executionContractHash())) throw changed();
        var original = read(version);
        if (!Objects.equals(original, request.executionSnapshot())
                || original != null && !Objects.equals(original.identityVersion(), request.identityVersion())) throw changed();
    }

    /** 确认/执行前比较原授权版本、适配器及目标，configured 任何缺失都拒绝，不反写原包。 */
    public void requireCurrent(WorkspaceRequestContext context, Long accountId, PlatformSceneRefDTO scene,
            PlatformSceneRuleRefDTO rule, int adapterVersion, PublishProtocolExecutionSnapshotDTO original) {
        var current = freeze(context, accountId, scene, rule, adapterVersion);
        if (original == null ? current != null : current == null
                || original.schemaVersion() != SNAPSHOT_VERSION
                || original.identityVersion() != current.identityVersion() || original.authVersion() != current.authVersion()
                || !Objects.equals(original.credentialVersion(), current.credentialVersion())
                || !Objects.equals(original.adapterKey(), current.adapterKey()) || original.adapterVersion() != current.adapterVersion()
                || !AccountConnectionBindingService.sameTarget(original.bindingSnapshot(), current.bindingSnapshot())) throw changed();
        if (original != null) bindings.requireUnchanged(original.bindingSnapshot());
    }

    /**
     * 既有 Attempt 的查询只核对原目标和当前凭据身份，不把场景投递停用误作查询撤权。
     * 无写库/秘密读取/外部请求；原端点变化或凭据撤销时保留人工核对，不换当前路由。
     */
    public PublishProtocolExecutionSnapshotDTO requireQuerySnapshot(WorkspaceRequestContext context,
            TbPublishPackageVersion version, int adapterVersion) {
        var snapshot = read(version);
        if (snapshot == null) {
            var declaration = adapters.descriptor(version.getAdapterKey());
            if (declaration == null || declaration.combinations().stream().anyMatch(value ->
                    value.identityMode() == PlatformProtocolIdentityModeEnum.CONFIGURED)
                    || declaration.combinations().stream().noneMatch(value -> value.platformKeys().contains(version.getPlatformKey()))) throw changed();
            return null;
        }
        var state = connections.state(context, version.getPlatformAccountId());
        if (snapshot.adapterVersion() != adapterVersion || !state.credential().canReadEncrypted()
                || snapshot.identityVersion() != state.account().identityVersion()
                || snapshot.authVersion() != state.account().authVersion()
                || !Objects.equals(snapshot.credentialVersion(), state.credential().credentialVersion())
                || !Objects.equals(state.account().platformKey(), version.getPlatformKey())
                || !AccountConnectionBindingService.sameTarget(snapshot.bindingSnapshot(), connections.binding(context, version.getPlatformAccountId()))) throw changed();
        bindings.requireUnchanged(snapshot.bindingSnapshot());
        return snapshot;
    }

    /** 从已核验原快照交付短生命周期 typed 目标；无任意 URL 或默认端点回退。 */
    public PlatformProtocolTargetDTO target(PublishProtocolExecutionSnapshotDTO snapshot) {
        if (snapshot == null) return null;
        var binding = snapshot.bindingSnapshot();
        bindings.requireUnchanged(binding);
        return endpoints.requireTarget(binding.endpointProfileKey(), binding.protocolKey(),
                binding.protocolContractVersion(), binding.endpointProfileHash());
    }

    private BusinessException changed() { return new BusinessException(Code.PUBLISH_EXECUTION_CONTRACT_CHANGED); }

    private record ExecutionIdentity(int schemaVersion, Long packageVersionId, Long contentBodyId, Long platformAccountId,
            String sceneKey, Long sceneVersion, Long ruleBundleId, String ruleHash, Long testGrantId,
            String payloadHash, PublishProtocolExecutionSnapshotDTO executionSnapshot) {}
}
