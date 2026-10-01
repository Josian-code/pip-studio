package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationEntryEnum;
import com.pip.studio.common.enums.CreationMethodEnum;
import com.pip.studio.common.enums.CreationSourceKindEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.entity.TbCreativeBriefAdoption;
import com.pip.studio.module.content.mapper.TbCreativeBriefAdoptionMapper;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefSnapshotDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceInputDTO;
import com.pip.studio.module.content.model.form.CreativeBriefSaveForm;
import com.pip.studio.module.content.model.form.CreativeInspirationAdoptForm;
import com.pip.studio.module.inspiration.model.dto.HotspotAdoptionSelectionDTO;
import com.pip.studio.module.inspiration.service.application.HotspotExpansionFacade;
import com.pip.studio.module.inspiration.service.subscription.SubscriptionExpansionService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.ArrayList;

/** content Owner 将选中方向和 Brief 原子落存；不保存未选候选、不启动模型或发送。 */
@Service
@RequiredArgsConstructor
public class CreativeInspirationAdoptionService {
    /** Brief 创建键与普通创作请求隔离，原采用请求永久可回查。 */
    private static final String BRIEF_REQUEST_PREFIX = "inspiration-adopt:";
    /** 采用审计资源类型，不写候选正文。 */
    private static final String AUDIT_RESOURCE = "creative_brief_adoption";
    /** 采用审计动作。 */
    private static final String AUDIT_ACTION = "content.brief.adopt_inspiration";
    /** 单个数据库事务的超时，单位秒。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;
    /** Brief 来源展示标签上限；完整来源标题保留在采用证据。 */
    private static final int SOURCE_LABEL_LENGTH = 256;

    private final TbCreativeBriefAdoptionMapper adoptionMapper;
    private final CreativeBriefService briefService;
    private final HotspotExpansionFacade expansions;
    private final SubscriptionExpansionService subscriptionExpansions;
    private final WorkspaceService workspaces;
    private final AuditLogService audit;
    private final Validator validator;

    /**
     * 首次采用先占请求键，再查本人临时会话、热点或订阅来源，并与 Brief 同事务提交。
     * 重放先查数据库且不依赖 Redis；失败回滚占用记录，换入参复用键必须拒绝。
     *
     * @param context 明确空间和操作者
     * @param form 一次选中方向、热点或订阅来源直采及本次创作条件
     * @return 可继续补齐条件的原 Brief；来源读取与生成仍须走后续既有链路
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED,
            timeout = TRANSACTION_TIMEOUT_SECONDS)
    public CreativeBriefSnapshotDTO adopt(WorkspaceRequestContext context, CreativeInspirationAdoptForm form) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null
                || form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(context.getWorkspaceId(), form.workspaceId())
                || (form.briefId() == null) != (form.expectedVersion() == null)
                || form.briefId() != null && (form.requirements() != null || form.initialInput() != null)
                || form.initialInput() != null && form.requirements() != null
                || form.sessionKind() != null && form.sessionId() == null
                || (form.sessionId() != null || form.candidateId() != null)
                    && (form.sessionId() == null || form.candidateId() == null
                        || form.hotspotItemId() != null || form.channelItemId() != null)
                || (form.sessionId() == null && form.candidateId() == null)
                    && ((form.hotspotItemId() == null) == (form.channelItemId() == null))) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.CONTENT_WRITE);
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.CONTENT_READ);
        ObjectNode request = (ObjectNode) JsonPayloads.toJsonNode(form);
        // 旧热点请求的规范 JSON 没有此字段；保持既有永久幂等回执可重放。
        if (form.channelItemId() == null) {
            request.remove("channelItemId");
        }
        if (form.sessionKind() == null) request.remove("sessionKind");
        String requestHash = DigestUtil.sha256Hex(JsonPayloads.toJsonString(request));
        var previous = find(context, form.requestId());
        if (previous != null) {
            return replay(context, previous, requestHash);
        }
        var row = new TbCreativeBriefAdoption();
        row.setId(IdWorker.getId());
        row.setWorkspaceId(context.getWorkspaceId());
        row.setCreateUserId(context.getOperatorUserId());
        row.setRequestId(form.requestId());
        row.setRequestHash(requestHash);
        if (adoptionMapper.reserve(row) != 1) {
            return replay(context, find(context, form.requestId()), requestHash);
        }
        HotspotAdoptionSelectionDTO selected = form.sessionId() != null
                ? "subscription".equals(form.sessionKind())
                    ? subscriptionExpansions.adoptionCandidate(context, form.sessionId(), form.candidateId())
                    : expansions.adoptionCandidate(context, form.sessionId(), form.candidateId())
                : form.hotspotItemId() != null
                    ? expansions.adoptionSource(context, form.hotspotItemId())
                    : expansions.adoptionSubscribedSource(context, form.channelItemId());
        String finalAngle = form.userAngle() == null || form.userAngle().isBlank()
                ? Objects.toString(selected.coreViewpoint(), "") : form.userAngle().strip();
        String title = selected.angleTitle() == null || selected.angleTitle().isBlank()
                ? selected.sourceTitle() : selected.angleTitle();
        if (title != null && title.length() > SOURCE_LABEL_LENGTH) {
            title = title.substring(0, SOURCE_LABEL_LENGTH);
        }
        String selectedJson = JsonPayloads.toJsonString(new AdoptedSelection(selected, finalAngle));
        if (selectedJson.length() > CreativeAdoptedDirectionService.MAX_SELECTION_CHARS) {
            throw new BusinessException(Code.CREATIVE_SOURCE_LIMIT_EXCEEDED);
        }
        var source = new CreativeSourceInputDTO(CreationSourceKindEnum.INSPIRATION,
                selected.hotspotItemId(), selected.channelItemId(), null, null, null,
                title, finalAngle, null, form.requestId());
        CreativeBriefInputDTO input;
        if (form.briefId() == null) {
            if (form.initialInput() == null) {
                input = new CreativeBriefInputDTO(CreationEntryEnum.INSPIRATION, form.creationMode(),
                        CreationMethodEnum.INSPIRATION, form.contentType(), null, form.accountId(), null,
                        finalAngle, form.requirements(), List.of(source), null, List.of());
            } else {
                var initial = form.initialInput();
                if (initial.entry() != CreationEntryEnum.CREATION
                        || initial.creationMethod() != CreationMethodEnum.INSPIRATION
                        || initial.creationMode() != form.creationMode()
                        || !Objects.equals(initial.contentType(), form.contentType())
                        || !Objects.equals(initial.accountId(), form.accountId())) {
                    throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
                }
                input = withSource(initial, finalAngle, source);
            }
        } else {
            var original = briefService.lockForSourceResolution(context, form.briefId(), form.expectedVersion());
            var current = original.preview().input();
            if (current.creationMode() != form.creationMode()
                    || current.creationMethod() != CreationMethodEnum.INSPIRATION
                    || !Objects.equals(current.accountId(), form.accountId())
                    || !Objects.equals(current.contentType(), form.contentType())
                    || original.preview().accountProfile() != null
                    && (!Objects.equals(original.preview().accountProfile().identityVersion(), form.expectedIdentityVersion())
                        || !Objects.equals(original.preview().accountProfile().profileVersion(), form.expectedProfileVersion()))) {
                throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
            }
            boolean hasLegacyDirection = current.sources().stream().anyMatch(existing ->
                    existing.kind() == CreationSourceKindEnum.INSPIRATION
                        && existing.direction() != null && !existing.direction().isBlank()
                        && (existing.adoptionRequestId() == null || existing.adoptionRequestId().isBlank()));
            if (hasLegacyDirection && current.sources().stream().noneMatch(existing ->
                    existing.kind() == CreationSourceKindEnum.INSPIRATION
                        && (selected.channelItemId() != null
                            && Objects.equals(existing.channelItemId(), selected.channelItemId())
                            || selected.hotspotItemId() != null
                                && Objects.equals(existing.hotspotItemId(), selected.hotspotItemId())))) {
                throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
            }
            input = withSource(current, finalAngle, source);
        }
        var brief = briefService.save(context, new CreativeBriefSaveForm(form.workspaceId(), form.briefId(),
                form.expectedVersion(), form.briefId() == null ? BRIEF_REQUEST_PREFIX + form.requestId() : null,
                form.expectedIdentityVersion(), form.expectedProfileVersion(), input));
        row.setBriefId(brief.briefId());
        row.setHotspotItemId(selected.hotspotItemId());
        row.setSessionId(selected.sessionId());
        row.setCandidateId(selected.candidateId());
        row.setSelectedJson(selectedJson);
        if (adoptionMapper.complete(row) != 1) {
            throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
        }
        audit.recordWorkspaceAction(context, AUDIT_RESOURCE, row.getId(), AUDIT_ACTION,
                "", "adopted", JsonPayloads.objectNode()
                        .put("briefId", brief.briefId().toString())
                        .put("hotspotItemId", Objects.toString(selected.hotspotItemId(), ""))
                        .put("channelItemId", Objects.toString(selected.channelItemId(), ""))
                        .put("sessionId", Objects.toString(selected.sessionId(), ""))
                        .put("candidateId", Objects.toString(selected.candidateId(), "")));
        return brief;
    }

    /**
     * 按本人原幂等键只读核对采用结果；空结果不表示原 HTTP 请求已明确失败。
     *
     * @param context 明确 Workspace 和操作者
     * @param requestId 原采用请求 UUID
     * @return 已提交事务的草稿 ID；尚未观察到时为空，不读取临时 Redis
     */
    public Long recover(WorkspaceRequestContext context, String requestId) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null
                || requestId == null || !requestId.matches("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.CONTENT_READ);
        var row = find(context, requestId);
        if (row == null) return null;
        if (row.getBriefId() == null || row.getSelectedJson() == null) {
            throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
        }
        briefService.detail(context, row.getBriefId());
        return row.getBriefId();
    }

    private CreativeBriefInputDTO withSource(CreativeBriefInputDTO original, String finalAngle,
                                             CreativeSourceInputDTO source) {
        var sources = new ArrayList<>(original.sources() == null ? List.<CreativeSourceInputDTO>of() : original.sources());
        String intent = original.intent();
        boolean followingPreviousDirection = intent == null || intent.isBlank()
                || sources.stream().anyMatch(previous -> previous.kind() == CreationSourceKindEnum.INSPIRATION
                    && (source.channelItemId() != null
                            && Objects.equals(previous.channelItemId(), source.channelItemId())
                        || source.hotspotItemId() != null
                            && Objects.equals(previous.hotspotItemId(), source.hotspotItemId()))
                    && previous.direction() != null && intent.strip().equals(previous.direction().strip()));
        sources.removeIf(previous -> previous.kind() == CreationSourceKindEnum.INSPIRATION
                && (source.channelItemId() != null
                        && Objects.equals(previous.channelItemId(), source.channelItemId())
                    || source.hotspotItemId() != null
                        && Objects.equals(previous.hotspotItemId(), source.hotspotItemId())));
        sources.add(source);
        return new CreativeBriefInputDTO(original.entry(), original.creationMode(), CreationMethodEnum.INSPIRATION,
                original.contentType(), original.presentationSubtype(), original.accountId(), original.sceneKey(),
                followingPreviousDirection ? finalAngle : intent,
                original.requirements(), sources, null, original.factDecisions());
    }

    private TbCreativeBriefAdoption find(WorkspaceRequestContext context, String requestId) {
        return adoptionMapper.selectOne(Wrappers.<TbCreativeBriefAdoption>lambdaQuery()
                .eq(TbCreativeBriefAdoption::getWorkspaceId, context.getWorkspaceId())
                .eq(TbCreativeBriefAdoption::getCreateUserId, context.getOperatorUserId())
                .eq(TbCreativeBriefAdoption::getRequestId, requestId));
    }

    private CreativeBriefSnapshotDTO replay(WorkspaceRequestContext context, TbCreativeBriefAdoption row, String hash) {
        if (row == null || !Objects.equals(row.getRequestHash(), hash)
                || row.getBriefId() == null || row.getSelectedJson() == null) {
            throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
        }
        return briefService.detail(context, row.getBriefId());
    }

    private record AdoptedSelection(HotspotAdoptionSelectionDTO source, String finalAngle) {
    }
}
