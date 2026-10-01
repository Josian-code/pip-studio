package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.common.enums.CreationSourceKindEnum;
import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.enums.CreativeSourceRoleEnum;
import com.pip.studio.common.enums.ModelSelectionReasonEnum;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.service.PlatformAccountIdentityService;
import com.pip.studio.module.account.service.PlatformRuleSelectionService;
import com.pip.studio.module.account.service.SocialPlatformCatalogService;
import com.pip.studio.module.ai.service.CreationModelSelectionService;
import com.pip.studio.module.ai.service.ManagedModelPolicyService;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefSnapshotDTO;
import com.pip.studio.module.content.model.dto.CreativeFrozenInputDTO;
import com.pip.studio.module.content.model.dto.CreativeFrozenInputDTO.PlatformSnapshot;
import com.pip.studio.module.content.model.dto.CreativeSourceEvidenceDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceSnapshotDTO;
import com.pip.studio.module.content.model.form.CreativeBriefPrepareForm;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.content.service.production.ContentProductionRegistry;
import com.pip.studio.module.content.model.dto.ContentProductionInputContextDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * 平台中立输入编译，只复用公开画像/规则/来源/AI 报价服务，不调用 publish 或模型。
 * 旧 ContentGenerationService 的 Prompt 依赖公众号模板与可变旧任务负载，不能直接用于此契约。
 */
@Service
@RequiredArgsConstructor
public class CreativeGenerationInputService {
    /** 带精确生产契约引用的完整冻结输入版本，历史 v1 只读。 */
    public static final int SCHEMA_VERSION = 2;

    private final SocialPlatformCatalogService catalogService;
    private final PlatformRuleSelectionService ruleSelection;
    private final PlatformAccountIdentityService identityService;
    private final CreationModelSelectionService modelSelectionService;
    private final ManagedModelPolicyService modelPolicyService;
    private final ContentProductionRegistry productionRegistry;

    /**
     * 编译已注册形式的完整输入和步骤报价；未实现的视频/音频明确拒绝。
     *
     * @param context 当前明确空间和操作者，各 Owner 独立校验权限
     * @param brief 已保存且按预期 CAS 读取的草稿
     * @param source 已明确采用并复查的证据；零来源为空
     * @param form 显式模型来源，不从激活账号或旧默认配置推断
     * @return 完整输入；不等于生成 Job 已实现、预算获批或发送资格
     */
    public CreativeFrozenInputDTO prepare(WorkspaceRequestContext context, CreativeBriefSnapshotDTO brief,
                                          CreativeSourceSnapshotDTO source, CreativeBriefPrepareForm form) {
        if (!brief.preview().inputComplete()) {
            throw new BusinessException(Code.CREATIVE_FREEZE_INVALID);
        }
        var input = brief.preview().input();
        var strategy = productionRegistry.prepareFor(input.contentType(), input.presentationSubtype());
        strategy.validateInput(input, brief.preview().requirements().effective());
        requireReadableSources(input, source);
        var platform = platform(context, brief);
        if (platform != null) {
            var platformStrategy = productionRegistry.prepareFor(input.contentType(), platform.presentationSubtype());
            if (!Objects.equals(platformStrategy.descriptor().ref(), strategy.descriptor().ref())) {
                throw new BusinessException(Code.CREATIVE_SCENE_REQUIRED);
            }
        }
        var role = strategy.descriptor().modelRole();
        var selection = modelSelectionService.preview(context, role,
                form.modelSource(), form.workspaceProfileId());
        if (selection.source() != CreationModelSourceEnum.MANAGED) {
            throw new BusinessException(Code.CREATIVE_GENERATION_UNSUPPORTED, "自带模型的冻结与计量尚未接入，不会改用系统模型");
        }
        if (selection.reason() != ModelSelectionReasonEnum.CONFIGURED) {
            throw new BusinessException(switch (selection.reason()) {
                case DEFAULT_MISSING -> Code.MODEL_POLICY_NOT_FOUND;
                case POLICY_DISABLED, ENDPOINT_CHANGED -> Code.MODEL_POLICY_CONFLICT;
                case ENDPOINT_UNAVAILABLE -> Code.MANAGED_MODEL_ENDPOINT_UNAVAILABLE;
                case PROTOCOL_UNSUPPORTED -> Code.CREATIVE_GENERATION_UNSUPPORTED;
                case PRICE_UNAVAILABLE -> Code.MODEL_PRICE_UNAVAILABLE;
                case WORKSPACE_PROFILE_UNAVAILABLE -> Code.MODEL_SELECTION_INVALID;
                case CONFIGURED -> throw new IllegalStateException("Configured model has no blocker");
            });
        }
        if (selection.configurationId() == null) {
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        }
        var policy = modelPolicyService.detail(selection.configurationId());
        if (policy.role() != role
                || !Objects.equals(policy.configurationHash(), selection.configurationHash())) {
            throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
        }
        var steps = strategy.prepareSteps(new ContentProductionInputContextDTO(context, brief, source, platform, policy));
        return new CreativeFrozenInputDTO(SCHEMA_VERSION, context.getWorkspaceId(), brief.briefId(), brief.version(),
                input, brief.preview().accountProfile(), brief.preview().requirements(), sourceRef(source), platform,
                steps.textSteps(), steps.imageSteps(), steps.maximumQuotaUnits(), strategy.descriptor().ref());
    }

    /**
     * 启动和 Worker 执行前复核原冻结条件的当前控制，不重建 Prompt、画像、来源或默认模型。
     *
     * @param context 当前真实操作者
     * @param input 原冻结输入，调用方先经 BriefVersion Owner 校验其来源权限和摘要
     */
    public void verifyFrozenControls(WorkspaceRequestContext context, CreativeFrozenInputDTO input) {
        var strategy = productionRegistry.resolveFrozen(input);
        strategy.validateInput(input.input(), input.requirements().effective());
        if (input.platform() != null) {
            var original = input.platform();
            var identity = identityService.snapshot(context, input.input().accountId());
            var platform = catalogService.platform(original.platformKey());
            var scene = catalogService.scene(original.sceneKey());
            var selected = ruleSelection.forTarget(scene, context, input.input().accountId());
            if (!identity.platformKey().equals(original.platformKey()) || input.accountProfile() == null
                    || identity.identityVersion() != input.accountProfile().identityVersion()
                    || !SocialPlatformStatusEnum.ACTIVE.getValue().equals(platform.status())
                    || scene.disabled() && !selected.canary() || scene.emergencyDisabled()
                    || selected.rule() == null || !selected.canary() && !ruleSelection.isActive(scene, selected.rule())
                    || !Objects.equals(selected.rule().ruleBundleId(), original.ruleBundleId())
                    || !Objects.equals(selected.rule().ruleHash(), original.ruleHash())
                    || !Objects.equals(scene.platformKey(), original.platformKey())
                    || !Objects.equals(scene.contentType(), input.input().contentType().getValue())
                    || !Objects.equals(scene.presentationSubtype(), original.presentationSubtype())) {
                throw new BusinessException(Code.CREATIVE_SCENE_REQUIRED);
            }
        }
        strategy.verifyFrozenControls(context, input);
    }

    private void requireReadableSources(CreativeBriefInputDTO input, CreativeSourceSnapshotDTO snapshot) {
        var sources = snapshot == null ? List.<CreativeSourceEvidenceDTO>of() : snapshot.sources();
        if (!Objects.equals(input.sources(), sources.stream().map(CreativeSourceEvidenceDTO::input).toList())) {
            throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_CONFLICT);
        }
        // 图文仍只有文本协议；图片只接受素材 Owner 冻结的一张视觉参考，不伪装 OCR。
        boolean supportsReference = productionRegistry.prepareFor(input.contentType(), input.presentationSubtype()).supportsMediaReference();
        if (!supportsReference
                && sources.stream().anyMatch(source -> source.readableScope() == CreativeSourceScopeEnum.MEDIA_REFERENCE)) {
            throw new BusinessException(Code.CREATIVE_SOURCE_UNDERSTANDING_UNAVAILABLE);
        }
        if (sources.stream().anyMatch(source -> source.input().role() == CreativeSourceRoleEnum.REQUIRED_FACT
                && !hasText(source))) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INSUFFICIENT,
                    "必须依据的资料尚无可读文字，请补充文字证据或调整资料用途后重新确认");
        }
        if (input.creationMethod() == com.pip.studio.common.enums.CreationMethodEnum.MATERIAL
                && input.sources().stream().anyMatch(source ->
                    (source.kind() == CreationSourceKindEnum.MATERIAL || source.kind() == CreationSourceKindEnum.TEXT)
                            && source.role() == null)) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID,
                    "请先为每份文字或上传资料选择用途，再开始生成");
        }
        boolean primaryReadable = switch (input.creationMethod()) {
            case INDEPENDENT -> !input.intent().isBlank();
            case INSPIRATION -> sources.stream().anyMatch(source -> source.input().kind() == CreationSourceKindEnum.INSPIRATION
                    && hasText(source));
            case REPLICA -> sources.stream().anyMatch(source -> source.input().kind() == CreationSourceKindEnum.LINK
                    && source.readableScope() == CreativeSourceScopeEnum.EXTRACTED_TEXT && hasText(source));
            case MATERIAL -> sources.stream().anyMatch(source ->
                    source.input().kind() == CreationSourceKindEnum.MATERIAL
                        && (source.readableScope() == CreativeSourceScopeEnum.DOCUMENT_TEXT && hasText(source)
                            || supportsReference && source.readableScope() == CreativeSourceScopeEnum.MEDIA_REFERENCE)
                    || source.input().kind() == CreationSourceKindEnum.LEGACY_CONTENT
                        && source.readableScope() == CreativeSourceScopeEnum.EXTRACTED_TEXT && hasText(source));
        };
        if (!primaryReadable) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INSUFFICIENT);
        }
        if (input.creationMethod() == com.pip.studio.common.enums.CreationMethodEnum.REPLICA
                && (input.replicaMethod() == null || snapshot == null
                    || !Objects.equals(input.replicaMethod().sourceSnapshotId(), snapshot.snapshotId())
                    || !Objects.equals(input.replicaMethod().sourceSnapshotHash(), snapshot.snapshotHash()))) {
            throw new BusinessException(Code.CREATIVE_FREEZE_CHANGED, "请先确认本次复刻方法");
        }
    }

    private boolean hasText(CreativeSourceEvidenceDTO source) {
        return source.readableScope() != CreativeSourceScopeEnum.UNAVAILABLE
                && source.fragments().stream().anyMatch(fragment -> !fragment.text().isBlank());
    }

    private PlatformSnapshot platform(WorkspaceRequestContext context, CreativeBriefSnapshotDTO brief) {
        var input = brief.preview().input();
        if (input.creationMode() == CreationModeEnum.GENERAL) {
            return null;
        }
        var identity = identityService.snapshot(context, input.accountId());
        var profile = brief.preview().accountProfile();
        if (profile == null || identity.identityVersion() != profile.identityVersion()) {
            throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        }
        var platform = catalogService.platform(identity.platformKey());
        if (!SocialPlatformStatusEnum.ACTIVE.getValue().equals(platform.status())) {
            throw new BusinessException(Code.CREATIVE_SCENE_REQUIRED);
        }
        var scene = input.sceneKey() == null ? null : catalogService.scene(input.sceneKey());
        if (scene == null) {
            var candidates = catalogService.creationCandidates(context.getWorkspaceId(), input.accountId(),
                    platform.platformKey(), input.contentType(), input.presentationSubtype());
            if (candidates.size() != 1) {
                throw new BusinessException(Code.CREATIVE_SCENE_REQUIRED);
            }
            scene = candidates.getFirst();
        }
        var selected = ruleSelection.forTarget(scene, context, input.accountId());
        if (scene.disabled() && !selected.canary() || scene.emergencyDisabled()
                || !scene.platformKey().equals(identity.platformKey())
                || !scene.contentType().equals(input.contentType().getValue())
                || input.presentationSubtype() != null && !Objects.equals(input.presentationSubtype(), scene.presentationSubtype())) {
            throw new BusinessException(Code.CREATIVE_SCENE_REQUIRED);
        }
        var rule = selected.rule();
        if (rule == null || !selected.canary() && !ruleSelection.isActive(scene, rule)) {
            throw new BusinessException(Code.CREATIVE_SCENE_REQUIRED);
        }
        return new PlatformSnapshot(platform.platformKey(), platform.name(), platform.version(), scene.sceneKey(), scene.name(),
                scene.version(), scene.presentationSubtype(), rule.ruleBundleId(), rule.versionNo(), rule.ruleHash(), rule.spec());
    }

    private CreativeFrozenInputDTO.SourceRef sourceRef(CreativeSourceSnapshotDTO source) {
        if (source == null) {
            return null;
        }
        return new CreativeFrozenInputDTO.SourceRef(source.snapshotId(), source.snapshotHash(), source.sourceInputHash(),
                source.readerVersion(), source.sources().stream().map(item -> new CreativeFrozenInputDTO.SourceScope(
                    item.ordinal(), item.readableScope(), item.warnings())).toList());
    }


}
