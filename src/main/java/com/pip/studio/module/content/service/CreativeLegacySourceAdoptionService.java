package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationEntryEnum;
import com.pip.studio.common.enums.CreationMethodEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.common.enums.CreationSourceKindEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.service.PlatformAccountIdentityService;
import com.pip.studio.module.account.service.PlatformRuleSelectionService;
import com.pip.studio.module.account.service.SocialPlatformCatalogService;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefSnapshotDTO;
import com.pip.studio.module.content.model.dto.CreativeLegacySourceAdoptionDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceInputDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceResolutionDTO;
import com.pip.studio.module.content.model.dto.LegacyContentSourceDTO;
import com.pip.studio.module.content.model.form.CreativeBriefSaveForm;
import com.pip.studio.module.content.model.form.CreativeLegacySourceAdoptForm;
import com.pip.studio.module.content.model.form.CreativeSourceResolveForm;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/** 经原正文审阅后原子建立新资料 Brief 和真实读取任务，不迁移或重写旧作品。 */
@Service
@RequiredArgsConstructor
public class CreativeLegacySourceAdoptionService {
    /** 专用 Brief 创建键，不能由普通保存或来源任务复用。 */
    private static final String ADOPTION_PREFIX = "legacy-source-adopt:";
    /** 原来源解析 Job 键，与 Brief 创建键永久区分。 */
    private static final String READ_PREFIX = "legacy-source-read:";

    private final LegacyContentMigrationService migrationService;
    private final CreativeBriefService briefService;
    private final CreativeSourceSnapshotService sourceSnapshots;
    private final JobService jobService;
    private final WorkspaceService workspaces;
    private final Validator validator;
    private final PlatformAccountIdentityService identities;
    private final SocialPlatformCatalogService catalog;
    private final PlatformRuleSelectionService ruleSelection;

    /**
     * 原键重放优先核原始创建 Hash，不以可编辑的当前 Brief 或变化后的旧正文计算幂等。
     * 首次提交在同一短事务锁定原正文、创建 Brief 与来源 Job；不调用模型或平台。
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CreativeLegacySourceAdoptionDTO adopt(WorkspaceRequestContext context, CreativeLegacySourceAdoptForm form) {
        // Replay is still a write endpoint: validate the current caller before exposing
        // an existing adoption result through the idempotency path.
        require(context, form);
        var input = input(form);
        var save = saveForm(form, input);
        CreativeBriefSnapshotDTO previous = briefService.replayLegacySource(context, save);
        if (previous != null) {
            return new CreativeLegacySourceAdoptionDTO(previous, originalResolution(context, form.requestId(), previous.briefId()));
        }
        // Job-only 半事实不能用当前旧正文或默认配置补造 Brief；保持原键停在冲突态，
        // 由只读恢复和人工处理保留已有 Job 事实。
        if (jobService.findSourceResolutionJobRef(context, READ_PREFIX + form.requestId()) != null) {
            throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
        }
        var reviewed = migrationService.lockReviewed(context, form.sourceContentItemId(), form.sourceBodyId(),
                form.expectedSourceHash());
        requireScene(context, form);
        var brief = briefService.createLegacySource(context, save, reviewed);
        // 并发胜者可能刚刚提交了完整的 Brief+Job；不可用当前可编辑版本新建第二个 Job。
        if (jobService.findSourceResolutionJobRef(context, READ_PREFIX + form.requestId()) != null) {
            return new CreativeLegacySourceAdoptionDTO(brief, originalResolution(context, form.requestId(), brief.briefId()));
        }
        var resolution = sourceSnapshots.resolve(context, new CreativeSourceResolveForm(form.workspaceId(),
                brief.briefId(), brief.version(), READ_PREFIX + form.requestId()));
        if (!Objects.equals(resolution.briefId(), brief.briefId())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
        }
        return new CreativeLegacySourceAdoptionDTO(brief, resolution);
    }

    /** 只读核对本人原 Brief 与 Job 是否同时存在，不重开来源解析。 */
    public CreativeLegacySourceAdoptionDTO recover(WorkspaceRequestContext context, String requestId) {
        if (context == null || requestId == null
                || !requestId.matches("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_READ);
        Long briefId = briefService.findCreatedId(context, ADOPTION_PREFIX + requestId);
        var job = jobService.findSourceResolutionJobRefForRead(context, READ_PREFIX + requestId);
        if (briefId == null && job == null) return null;
        if (briefId == null || job == null) throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
        var brief = briefService.detail(context, briefId);
        return new CreativeLegacySourceAdoptionDTO(brief, originalResolution(context, requestId, briefId));
    }

    private CreativeSourceResolutionDTO originalResolution(WorkspaceRequestContext context, String requestId, Long briefId) {
        var job = jobService.findSourceResolutionJobRefForRead(context, READ_PREFIX + requestId);
        if (job == null) throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
        var result = sourceSnapshots.status(context, job.jobId());
        if (!Objects.equals(result.briefId(), briefId)) {
            throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
        }
        return result;
    }

    private void require(WorkspaceRequestContext context, CreativeLegacySourceAdoptForm form) {
        if (context == null || form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(context.getWorkspaceId(), form.workspaceId())
                || form.creationMode() == CreationModeEnum.GENERAL
                    && (form.accountId() != null || form.sceneKey() != null || form.expectedIdentityVersion() != null
                        || form.expectedProfileVersion() != null)
                || form.creationMode() == CreationModeEnum.SOCIAL
                    && (form.accountId() == null || form.expectedIdentityVersion() == null
                        || form.expectedProfileVersion() == null || form.sceneKey() == null)) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_READ);
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_WRITE);
    }

    private void requireScene(WorkspaceRequestContext context, CreativeLegacySourceAdoptForm form) {
        if (form.creationMode() != CreationModeEnum.SOCIAL) return;
        var identity = identities.snapshot(context, form.accountId());
        var platform = catalog.platform(identity.platformKey());
        var scene = catalog.scene(form.sceneKey());
        if (!SocialPlatformStatusEnum.ACTIVE.getValue().equals(platform.status())
                || scene.emergencyDisabled() || !identity.platformKey().equals(scene.platformKey())
                || !form.contentType().getValue().equals(scene.contentType())
                || !Objects.equals(form.presentationSubtype(), scene.presentationSubtype())) {
            throw new BusinessException(Code.CREATIVE_SCENE_REQUIRED);
        }
        // 来源采用只创建可继续编辑的草稿；具体规则/投递资格仍在冻结和发布时重新校验。
        var selection = ruleSelection.forTarget(scene, context, form.accountId());
        if (scene.disabled() && !selection.canary()) {
            throw new BusinessException(Code.CREATIVE_SCENE_REQUIRED);
        }
    }

    private CreativeBriefInputDTO input(CreativeLegacySourceAdoptForm form) {
        var ref = new LegacyContentSourceDTO(form.sourceContentItemId(), form.sourceBodyId(), form.expectedSourceHash());
        var source = new CreativeSourceInputDTO(CreationSourceKindEnum.LEGACY_CONTENT,
                null, null, null, null, null, null, null, null, null, ref);
        return new CreativeBriefInputDTO(CreationEntryEnum.CREATION, form.creationMode(), CreationMethodEnum.MATERIAL,
                form.contentType(), form.presentationSubtype(), form.accountId(), form.sceneKey(), "",
                form.requirements(), List.of(source), null, List.of());
    }

    private CreativeBriefSaveForm saveForm(CreativeLegacySourceAdoptForm form, CreativeBriefInputDTO input) {
        return new CreativeBriefSaveForm(form.workspaceId(), null, null, ADOPTION_PREFIX + form.requestId(),
                form.expectedIdentityVersion(), form.expectedProfileVersion(), input);
    }
}
