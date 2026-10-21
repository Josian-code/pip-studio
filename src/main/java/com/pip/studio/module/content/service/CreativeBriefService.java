package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationEntryEnum;
import com.pip.studio.common.enums.CreationMethodEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.common.enums.CreationSourceKindEnum;
import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.enums.CreativeBriefIssueEnum;
import com.pip.studio.common.enums.CreativeBriefStatusEnum;
import com.pip.studio.common.enums.ReplicaMethodModeEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import com.pip.studio.module.account.service.AccountProfileService;
import com.pip.studio.module.account.service.PlatformAccountIdentityService;
import com.pip.studio.module.account.service.SocialPlatformCatalogService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.entity.TbCreativeBrief;
import com.pip.studio.module.content.mapper.TbCreativeBriefMapper;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefPreviewDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefSnapshotDTO;
import com.pip.studio.module.content.model.dto.CreativeReplicaAnalysisFrozenDTO;
import com.pip.studio.module.content.model.dto.CreativeReplicaMethodDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceEvidenceDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceInputDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceSnapshotDTO;
import com.pip.studio.module.content.model.dto.LegacyContentSnapshotDTO;
import com.pip.studio.module.content.model.form.CreativeBriefPreviewForm;
import com.pip.studio.module.content.model.form.CreativeBriefSaveForm;
import com.pip.studio.module.content.model.form.CreativeReplicaAnalysisAdoptForm;
import com.pip.studio.module.content.model.form.CreativeReplicaMethodAdoptForm;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/** 两种入口共用的草稿 Owner；普通保存同步完成，不启动模型、Job 或发布。 */
@Service
@RequiredArgsConstructor
public class CreativeBriefService {
    /** 当前可读写的输入格式版本。 */
    private static final int SCHEMA_VERSION = 1;
    /** 草稿操作审计资源。 */
    private static final String AUDIT_RESOURCE = "creative_brief";
    /** 草稿保存审计动作，不记录原文或完整画像。 */
    private static final String SAVE_ACTION = "content.brief.save";
    /** 明确选择来源证据的普通草稿操作，不表示生成、版权或发送确认。 */
    private static final String ADOPT_SOURCE_ACTION = "content.brief.adopt_source";
    /** 复刻方法采用仅保存用户确认，不表示模型分析或原文版权许可。 */
    private static final String ADOPT_REPLICA_METHOD_ACTION = "content.brief.adopt_replica_method";
    /** 初始意图摘要算法，只用于服务端幂等比较。 */
    private static final String HASH_ALGORITHM = "SHA-256";
    /** 历史来源专用永久创建键；普通保存不得占用。 */
    private static final String LEGACY_REQUEST_PREFIX = "legacy-source-adopt:";

    private final TbCreativeBriefMapper briefMapper;
    private final WorkspaceService workspaceService;
    private final AccountProfileService profileService;
    private final PlatformAccountIdentityService identityService;
    private final SocialPlatformCatalogService catalogService;
    private final CreativeRequirementService requirementService;
    private final CreativeSourceReferenceService sourceService;
    private final AuditLogService auditLogService;
    private final IdentifierGenerator identifierGenerator;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    /**
     * 新建或 CAS 更新完整草稿输入，同时记录采用画像和脱敏审计。
     * 创建请求键永久归属初始请求，重复请求只读返回当前草稿，不回滚后续编辑。
     *
     * @param context 明确空间及操作者，重新校验 content.write
     * @param form 创建幂等或编辑 CAS 输入及用户看到的账号/画像版本
     * @return 已保存草稿及缺口，不冻结、不收费、不发送
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CreativeBriefSnapshotDTO save(WorkspaceRequestContext context, CreativeBriefSaveForm form) {
        return saveCore(context, form, null);
    }

    /** 仅在历史正文已于同一事务内锁定并核实后创建来源 Brief。 */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public CreativeBriefSnapshotDTO createLegacySource(WorkspaceRequestContext context, CreativeBriefSaveForm form,
            LegacyContentSnapshotDTO reviewed) {
        if (reviewed == null || !Objects.equals(reviewed.workspaceId(), context.getWorkspaceId())
                || form == null || form.briefId() != null || form.input() == null
                || form.input().sources() == null || form.input().sources().size() != 1
                || form.creationRequestId() == null || !form.creationRequestId().startsWith(LEGACY_REQUEST_PREFIX)) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        var reference = form.input().sources().getFirst().legacyContent();
        if (reference == null || !Objects.equals(reference.contentItemId(), reviewed.contentItemId())
                || !Objects.equals(reference.bodyId(), reviewed.contentBodyId())
                || !Objects.equals(reference.sourceHash(), reviewed.sourceHash())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        return saveCore(context, form, reviewed);
    }

    /** 以原创建输入摘要只读核验永久键；不再锁定已经变化的历史来源。 */
    public CreativeBriefSnapshotDTO replayLegacySource(WorkspaceRequestContext context, CreativeBriefSaveForm form) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (form == null || form.briefId() != null || form.creationRequestId() == null
                || !form.creationRequestId().startsWith(LEGACY_REQUEST_PREFIX)
                || !Objects.equals(form.workspaceId(), context.getWorkspaceId())
                || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        var input = normalize(form.input());
        if (input.creationMethod() != CreationMethodEnum.MATERIAL || legacySources(input).size() != 1
                || input.sources().size() != 1) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        var row = findCreation(context, form.creationRequestId());
        return row == null ? null : replay(context, row,
                requestHash(input, form.expectedIdentityVersion(), form.expectedProfileVersion()));
    }

    private CreativeBriefSnapshotDTO saveCore(WorkspaceRequestContext context, CreativeBriefSaveForm form,
            LegacyContentSnapshotDTO reviewed) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        requireWorkspace(context, form.workspaceId());
        boolean creating = form.briefId() == null;
        if (creating ? form.creationRequestId() == null || form.expectedVersion() != null
                : form.creationRequestId() != null || form.expectedVersion() == null || form.expectedVersion() == Long.MAX_VALUE) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        var input = normalize(form.input());
        if (reviewed == null && creating && form.creationRequestId().startsWith(LEGACY_REQUEST_PREFIX)) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        if (reviewed == null && creating && hasLegacySource(input)) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        if (creating && input.replicaMethod() != null) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        validateAccountVersions(input, form.expectedIdentityVersion(), form.expectedProfileVersion());
        String hash = creating ? requestHash(input, form.expectedIdentityVersion(), form.expectedProfileVersion()) : null;
        TbCreativeBrief row = creating ? findCreation(context, form.creationRequestId()) : requireRow(context, form.briefId());
        if (creating && row != null) {
            return replay(context, row, hash);
        }
        if (!creating && (!Objects.equals(row.getVersion(), form.expectedVersion())
                || !CreativeBriefStatusEnum.INCOMPLETE.getValue().equals(row.getStatus()))) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        }
        if (!creating && !Objects.equals(row.getSchemaVersion(), SCHEMA_VERSION)) {
            throw new BusinessException(Code.CREATIVE_BRIEF_DATA_INVALID);
        }
        var profile = adoptProfile(context, input, form.expectedIdentityVersion(), form.expectedProfileVersion());
        sourceService.validateReferences(context, input.sources());
        if (!creating) {
            var previous = snapshot(context, row).preview().input();
            if (reviewed == null && !legacySources(input).isEmpty()
                    && !Objects.equals(legacySources(previous), legacySources(input))) {
                throw new BusinessException(Code.CREATIVE_BRIEF_INVALID, "历史来源须重新审阅后采用");
            }
            if (!Objects.equals(input.replicaMethod(), previous.replicaMethod())) {
                throw new BusinessException(Code.CREATIVE_BRIEF_INVALID, "复刻方法须经明确采用");
            }
            if (!Objects.equals(input.sources(), previous.sources())) {
                row.setSourceSnapshotId(null);
            }
            var method = input.replicaMethod();
            if (method != null && (!Objects.equals(method.sourceSnapshotId(), row.getSourceSnapshotId())
                    || !Objects.equals(method.contextHash(), replicaContextHash(withReplicaMethod(input, null),
                            profile, method.sourceSnapshotHash())))) {
                input = withReplicaMethod(input, null);
            }
        }
        if (creating) {
            row = new TbCreativeBrief();
            row.setId(identifierGenerator.nextId(row).longValue());
            row.setWorkspaceId(context.getWorkspaceId());
            row.setCreationRequestId(form.creationRequestId());
            row.setCreationRequestHash(hash);
            row.setSchemaVersion(SCHEMA_VERSION);
            row.setCreateUserId(context.getOperatorUserId());
        }
        row.setCreationMode(input.creationMode().getValue());
        row.setCreationMethod(input.creationMethod() == null ? null : input.creationMethod().getValue());
        row.setContentType(input.contentType() == null ? null : input.contentType().getValue());
        row.setPlatformAccountId(input.accountId());
        row.setInputJson(json(input));
        row.setAccountProfileJson(json(profile));
        row.setStatus(CreativeBriefStatusEnum.INCOMPLETE.getValue());
        row.setUpdateUserId(context.getOperatorUserId());
        int affected = creating ? briefMapper.insertIfAbsent(row)
                : briefMapper.updateDraft(row, form.expectedVersion(), CreativeBriefStatusEnum.INCOMPLETE.getValue());
        if (affected != 1) {
            if (!creating) {
                throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
            }
            // READ COMMITTED 下，下一条查询可见并发插入胜者；不捕获唯一冲突后继续使用已中止事务。
            return replay(context, findCreation(context, form.creationRequestId()), hash);
        }
        var saved = requireRow(context, row.getId());
        auditLogService.recordWorkspaceAction(context, AUDIT_RESOURCE, saved.getId(), SAVE_ACTION,
                creating ? "" : String.valueOf(form.expectedVersion()), String.valueOf(saved.getVersion()),
                JsonPayloads.objectNode().put("creationMode", saved.getCreationMode())
                        .put("sourceCount", input.sources().size()).put("version", String.valueOf(saved.getVersion())));
        return snapshot(context, saved);
    }

    /**
     * 在采用来源的原头 CAS 下确认用户自己的方法或明确跳过分析；不调用模型、收费或发布。
     * @param context 当前空间操作者
     * @param form 用户查看的来源摘要和原头版本
     * @param evidence 来源 Owner 已复查的不可变证据
     * @return 新草稿；相同确认可用原 CAS 安全重放
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CreativeBriefSnapshotDTO adoptReplicaMethod(WorkspaceRequestContext context, CreativeReplicaMethodAdoptForm form,
            CreativeSourceSnapshotDTO evidence) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (form == null || !validator.validate(form).isEmpty() || !Objects.equals(context.getWorkspaceId(), form.workspaceId())
                || form.expectedVersion() == Long.MAX_VALUE || evidence == null
                || !Objects.equals(evidence.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(evidence.briefId(), form.briefId())
                || !Objects.equals(evidence.snapshotId(), form.sourceSnapshotId())
                || !Objects.equals(evidence.snapshotHash(), form.sourceSnapshotHash())) {
            throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_CONFLICT);
        }
        String methodText = form.method() == null ? "" : form.method().strip();
        if (form.mode() == ReplicaMethodModeEnum.AI
                || form.mode() == ReplicaMethodModeEnum.USER && methodText.isBlank()
                || form.mode() == ReplicaMethodModeEnum.SKIP && !methodText.isBlank()) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        var row = briefMapper.lockDraft(context.getWorkspaceId(), form.briefId());
        if (row == null) throw new BusinessException(Code.CREATIVE_BRIEF_NOT_FOUND);
        var current = snapshot(context, row);
        var input = current.preview().input();
        if (current.status() != CreativeBriefStatusEnum.INCOMPLETE
                || input.creationMethod() != CreationMethodEnum.REPLICA
                || !Objects.equals(current.sourceSnapshotId(), evidence.snapshotId())
                || !Objects.equals(input.sources(), evidence.sources().stream().map(CreativeSourceEvidenceDTO::input).toList())
                || evidence.sources().stream().noneMatch(source -> source.input().kind() == CreationSourceKindEnum.LINK
                        && source.readableScope() == CreativeSourceScopeEnum.EXTRACTED_TEXT
                        && source.fragments().stream().anyMatch(fragment -> !fragment.text().isBlank()))) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INSUFFICIENT);
        }
        var adopted = new CreativeReplicaMethodDTO(form.mode(),
                form.mode() == ReplicaMethodModeEnum.SKIP ? null : methodText, evidence.snapshotId(),
                evidence.snapshotHash(), replicaContextHash(withReplicaMethod(input, null),
                        current.preview().accountProfile(), evidence.snapshotHash()));
        if (Objects.equals(row.getVersion(), form.expectedVersion() + 1)
                && Objects.equals(input.replicaMethod(), adopted)) return current;
        if (!Objects.equals(row.getVersion(), form.expectedVersion())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        }
        row.setInputJson(json(withReplicaMethod(input, adopted)));
        row.setUpdateUserId(context.getOperatorUserId());
        if (briefMapper.updateDraft(row, form.expectedVersion(), CreativeBriefStatusEnum.INCOMPLETE.getValue()) != 1) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        }
        auditLogService.recordWorkspaceAction(context, AUDIT_RESOURCE, row.getId(), ADOPT_REPLICA_METHOD_ACTION,
                String.valueOf(form.expectedVersion()), String.valueOf(form.expectedVersion() + 1),
                JsonPayloads.objectNode().put("sourceSnapshotId", evidence.snapshotId().toString())
                        .put("sourceSnapshotHash", evidence.snapshotHash()).put("mode", form.mode().getValue()));
        return snapshot(context, requireRow(context, row.getId()));
    }

    /** 已完成且归属核对的 AI 候选仅通过当前 Brief 头 CAS 成为创作方法。 */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CreativeBriefSnapshotDTO adoptAnalyzedReplicaMethod(WorkspaceRequestContext context,
            CreativeReplicaAnalysisAdoptForm form, CreativeReplicaAnalysisFrozenDTO frozen,
            CreativeSourceSnapshotDTO evidence) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (form == null || !validator.validate(form).isEmpty() || frozen == null || evidence == null
                || !Objects.equals(context.getWorkspaceId(), form.workspaceId())
                || !Objects.equals(frozen.input().briefId(), form.briefId())
                || !Objects.equals(frozen.input().briefVersion(), form.expectedVersion())
                || !Objects.equals(evidence.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(evidence.briefId(), form.briefId())
                || !Objects.equals(evidence.snapshotId(), frozen.input().sourceSnapshotId())
                || !Objects.equals(evidence.snapshotHash(), frozen.input().sourceSnapshotHash())
                || !Objects.equals(evidence.snapshotId(), form.sourceSnapshotId())
                || !Objects.equals(evidence.snapshotHash(), form.sourceSnapshotHash())) {
            throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_CONFLICT);
        }
        String methodText = form.method().strip();
        if (methodText.isBlank()) throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        var row = briefMapper.lockDraft(context.getWorkspaceId(), form.briefId());
        if (row == null) throw new BusinessException(Code.CREATIVE_BRIEF_NOT_FOUND);
        var current = snapshot(context, row);
        var input = current.preview().input();
        if (current.status() != CreativeBriefStatusEnum.INCOMPLETE
                || input.creationMethod() != CreationMethodEnum.REPLICA
                || !Objects.equals(current.sourceSnapshotId(), evidence.snapshotId())
                || !Objects.equals(input.sources(), evidence.sources().stream().map(CreativeSourceEvidenceDTO::input).toList())
                || evidence.sources().stream().noneMatch(source -> source.input().kind() == CreationSourceKindEnum.LINK
                        && source.readableScope() == CreativeSourceScopeEnum.EXTRACTED_TEXT
                        && source.fragments().stream().anyMatch(fragment -> !fragment.text().isBlank()))) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INSUFFICIENT);
        }
        var adopted = new CreativeReplicaMethodDTO(ReplicaMethodModeEnum.AI, methodText,
                evidence.snapshotId(), evidence.snapshotHash(),
                replicaContextHash(withReplicaMethod(input, null), current.preview().accountProfile(),
                        evidence.snapshotHash()), form.candidateId());
        if (Objects.equals(row.getVersion(), form.expectedVersion() + 1)
                && Objects.equals(input.replicaMethod(), adopted)) return current;
        if (!Objects.equals(row.getVersion(), form.expectedVersion())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        }
        row.setInputJson(json(withReplicaMethod(input, adopted)));
        row.setUpdateUserId(context.getOperatorUserId());
        if (briefMapper.updateDraft(row, form.expectedVersion(), CreativeBriefStatusEnum.INCOMPLETE.getValue()) != 1) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        }
        auditLogService.recordWorkspaceAction(context, AUDIT_RESOURCE, row.getId(), ADOPT_REPLICA_METHOD_ACTION,
                String.valueOf(form.expectedVersion()), String.valueOf(form.expectedVersion() + 1),
                JsonPayloads.objectNode().put("sourceSnapshotId", evidence.snapshotId().toString())
                        .put("sourceSnapshotHash", evidence.snapshotHash()).put("mode", "ai")
                        .put("analysisCandidateId", form.candidateId().toString()));
        return snapshot(context, requireRow(context, row.getId()));
    }

    /**
     * 冻结前核对方法与当前来源、画像和用户条件一致；历史已冻结版本不重新执行此校验。
     * @param brief 当前已保存的头快照
     * @param source 原已采用且复查过权限的来源
     */
    public void requireReplicaMethod(CreativeBriefSnapshotDTO brief, CreativeSourceSnapshotDTO source) {
        var input = brief.preview().input();
        if (input.creationMethod() != CreationMethodEnum.REPLICA) return;
        var method = input.replicaMethod();
        if (method == null || source == null
                || (method.mode() == ReplicaMethodModeEnum.AI) != (method.analysisCandidateId() != null)
                || method.mode() != ReplicaMethodModeEnum.SKIP
                    && (method.method() == null || method.method().isBlank())
                || !Objects.equals(method.sourceSnapshotId(), source.snapshotId())
                || !Objects.equals(method.sourceSnapshotHash(), source.snapshotHash())
                || !Objects.equals(method.contextHash(), replicaContextHash(withReplicaMethod(input, null),
                        brief.preview().accountProfile(), source.snapshotHash()))) {
            throw new BusinessException(Code.CREATIVE_FREEZE_CHANGED, "请先确认本次复刻方法");
        }
    }

    /**
     * 读取空间草稿，使用保存时画像计算解释，不访问来源正文、不刷新账号画像。
     *
     * @param context 明确空间和操作者，重新校验 content.read；含画像还需 account.read
     * @param briefId 草稿 ID
     * @return 草稿当前输入；来源当前可读性和生成资格仍需后续独立复查
     */
    public CreativeBriefSnapshotDTO detail(WorkspaceRequestContext context, Long briefId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        return snapshot(context, requireRow(context, briefId));
    }

    /**
     * 来源任务提交或落存前锁定原草稿头，不刷新画像、不访问外部来源。
     *
     * @param context 明确空间及当前操作者，要求 content.write/read
     * @param briefId 原草稿 ID
     * @param expectedVersion 原头 CAS 版本，不是生成冻结版本
     * @return 原版本快照；草稿变化或归档则拒绝本次采用
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public CreativeBriefSnapshotDTO lockForSourceResolution(WorkspaceRequestContext context, Long briefId, Long expectedVersion) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        var row = briefMapper.lockDraft(context.getWorkspaceId(), briefId);
        if (row == null) {
            throw new BusinessException(Code.CREATIVE_BRIEF_NOT_FOUND);
        }
        if (!Objects.equals(row.getVersion(), expectedVersion)
                || !CreativeBriefStatusEnum.INCOMPLETE.getValue().equals(row.getStatus())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        }
        return snapshot(context, row);
    }

    /**
     * 在来源 Owner 已回查证据的事务内，把证据引用采用到原草稿；不刷新画像或发起读取。
     *
     * @param context 明确空间及操作者，重新校验 content.write/read 与来源当前权限
     * @param evidence 由 CreativeSourceSnapshotService 验证并读取的服务器证据，不能由 HTTP 自报
     * @param expectedVersion 用户查看的头 CAS 版本；只支持紧邻成功版本的重复响应，不覆盖后续编辑
     * @return 当前草稿；引用变化时递增 CAS 并审计，不声明来源使用权或生成就绪
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public CreativeBriefSnapshotDTO adoptSourceSnapshot(WorkspaceRequestContext context, CreativeSourceSnapshotDTO evidence,
                                                        Long expectedVersion) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (evidence == null || expectedVersion == null || expectedVersion < 0 || expectedVersion == Long.MAX_VALUE
                || evidence.snapshotId() == null || evidence.snapshotId() <= 0
                || evidence.briefId() == null || evidence.briefId() <= 0
                || !Objects.equals(evidence.workspaceId(), context.getWorkspaceId())) {
            throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_CONFLICT);
        }
        var row = briefMapper.lockDraft(context.getWorkspaceId(), evidence.briefId());
        if (row == null) {
            throw new BusinessException(Code.CREATIVE_BRIEF_NOT_FOUND);
        }
        var current = snapshot(context, row);
        boolean alreadyAdopted = Objects.equals(current.sourceSnapshotId(), evidence.snapshotId());
        if (current.status() != CreativeBriefStatusEnum.INCOMPLETE
                || !(Objects.equals(current.version(), expectedVersion)
                    || alreadyAdopted && Objects.equals(current.version(), expectedVersion + 1))) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        }
        if (evidence.briefVersion() == null || evidence.briefVersion() < 0 || evidence.briefVersion() > expectedVersion
                || evidence.sources() == null || !Objects.equals(current.preview().input().sources(),
                    evidence.sources().stream().map(CreativeSourceEvidenceDTO::input).toList())) {
            throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_CONFLICT);
        }
        sourceService.validateReferences(context, current.preview().input().sources());
        if (alreadyAdopted) {
            return current;
        }
        if (briefMapper.adoptSourceSnapshot(context.getWorkspaceId(), row.getId(), evidence.snapshotId(),
                context.getOperatorUserId(), expectedVersion, CreativeBriefStatusEnum.INCOMPLETE.getValue()) != 1) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        }
        auditLogService.recordWorkspaceAction(context, AUDIT_RESOURCE, row.getId(), ADOPT_SOURCE_ACTION,
                String.valueOf(expectedVersion), String.valueOf(expectedVersion + 1),
                JsonPayloads.objectNode().put("sourceSnapshotId", evidence.snapshotId().toString())
                        .put("sourceSnapshotHash", evidence.snapshotHash()));
        return snapshot(context, requireRow(context, row.getId()));
    }

    /**
     * 预览本次输入和当前明确采用画像的合并结果，校验当前来源引用权限。
     *
     * @param context 明确空间和操作者，要求 content.write
     * @param form 待预览输入与账号/画像版本
     * @return 本地必填/冲突及后续预检缺口；不写库、不启动任务
     */
    public CreativeBriefPreviewDTO preview(WorkspaceRequestContext context, CreativeBriefPreviewForm form) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        requireWorkspace(context, form.workspaceId());
        var input = normalize(form.input());
        if (hasLegacySource(input)) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        validateAccountVersions(input, form.expectedIdentityVersion(), form.expectedProfileVersion());
        var profile = adoptProfile(context, input, form.expectedIdentityVersion(), form.expectedProfileVersion());
        sourceService.validateReferences(context, input.sources());
        return explain(input, profile, null);
    }

    private CreativeBriefInputDTO normalize(CreativeBriefInputDTO input) {
        if (input == null || !validator.validate(input).isEmpty()
                || (input.creationMode() == CreationModeEnum.GENERAL && (input.accountId() != null || input.sceneKey() != null))
                || (input.sceneKey() != null && input.accountId() == null)
                || (input.presentationSubtype() != null && input.contentType() == null)
                || (input.entry() == CreationEntryEnum.INSPIRATION && input.creationMethod() != null
                    && input.creationMethod() != CreationMethodEnum.INSPIRATION)) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        return new CreativeBriefInputDTO(input.entry(), input.creationMode(),
                input.entry() == CreationEntryEnum.INSPIRATION ? CreationMethodEnum.INSPIRATION : input.creationMethod(),
                input.contentType(), input.presentationSubtype(), input.accountId(), input.sceneKey(),
                input.intent() == null ? "" : input.intent().strip(), requirementService.normalize(input.requirements()),
                sourceService.normalize(input.sources()), input.replicaMethod(),
                input.factDecisions() == null ? List.of() : List.copyOf(input.factDecisions()));
    }

    private void validateAccountVersions(CreativeBriefInputDTO input, Integer identityVersion, Integer profileVersion) {
        if (input.accountId() == null ? identityVersion != null || profileVersion != null
                : identityVersion == null || profileVersion == null) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
    }

    private AccountProfileSnapshotDTO adoptProfile(WorkspaceRequestContext context, CreativeBriefInputDTO input,
                                                    Integer identityVersion, Integer profileVersion) {
        if (input.accountId() == null) {
            return null;
        }
        var profile = profileService.snapshot(context, input.accountId());
        if (!Objects.equals(profile.identityVersion(), identityVersion) || !Objects.equals(profile.profileVersion(), profileVersion)) {
            throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
        }
        if (input.sceneKey() != null) {
            var identity = identityService.snapshot(context, input.accountId());
            var scene = catalogService.scene(input.sceneKey());
            if (identity.identityVersion() != profile.identityVersion()) {
                throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT);
            }
            if (!Objects.equals(identity.platformKey(), scene.platformKey())
                    || (input.contentType() != null && !input.contentType().getValue().equals(scene.contentType()))
                    || (input.presentationSubtype() != null && !input.presentationSubtype().equals(scene.presentationSubtype()))) {
                throw new BusinessException(Code.CREATIVE_BRIEF_INVALID, "所选场景与账号或目标形式不一致");
            }
        }
        return profile;
    }

    private CreativeBriefPreviewDTO explain(CreativeBriefInputDTO input, AccountProfileSnapshotDTO profile, Long sourceSnapshotId) {
        var merge = requirementService.merge(input.requirements(), profile, input.contentType());
        var issues = new ArrayList<>(merge.issues());
        if (input.creationMethod() == null) {
            issues.add(CreativeBriefIssueEnum.METHOD_REQUIRED);
        }
        if (input.contentType() == null) {
            issues.add(CreativeBriefIssueEnum.CONTENT_TYPE_REQUIRED);
        }
        if (input.creationMode() == CreationModeEnum.SOCIAL && input.accountId() == null) {
            issues.add(CreativeBriefIssueEnum.ACCOUNT_REQUIRED);
        }
        if (input.creationMethod() != null) {
            switch (input.creationMethod()) {
                case INDEPENDENT -> {
                    if (input.intent().isBlank()) {
                        issues.add(CreativeBriefIssueEnum.INTENT_REQUIRED);
                    }
                }
                case INSPIRATION -> requireSource(input, CreationSourceKindEnum.INSPIRATION, CreativeBriefIssueEnum.INSPIRATION_REQUIRED, issues);
                case REPLICA -> {
                    requireSource(input, CreationSourceKindEnum.LINK, CreativeBriefIssueEnum.LINK_REQUIRED, issues);
                    if (input.replicaMethod() == null) issues.add(CreativeBriefIssueEnum.REPLICA_METHOD_REQUIRED);
                }
                case MATERIAL -> {
                    if (input.sources().stream().noneMatch(source -> source.kind() == CreationSourceKindEnum.MATERIAL
                            || source.kind() == CreationSourceKindEnum.LEGACY_CONTENT)) {
                        issues.add(CreativeBriefIssueEnum.MATERIAL_REQUIRED);
                    }
                    if (input.sources().stream().anyMatch(source ->
                            (source.kind() == CreationSourceKindEnum.MATERIAL || source.kind() == CreationSourceKindEnum.TEXT)
                                    && source.role() == null)) {
                        issues.add(CreativeBriefIssueEnum.MATERIAL_SOURCE_ROLE_REQUIRED);
                    }
                }
            }
        }
        boolean inputComplete = issues.isEmpty();
        if (!input.sources().isEmpty()) {
            issues.add(sourceSnapshotId == null ? CreativeBriefIssueEnum.SOURCE_RESOLUTION_PENDING
                    : CreativeBriefIssueEnum.SOURCE_REVALIDATION_PENDING);
        }
        if (input.creationMode() == CreationModeEnum.SOCIAL && input.sceneKey() != null) {
            issues.add(CreativeBriefIssueEnum.PLATFORM_CONSTRAINTS_PENDING);
        }
        if (input.contentType() == CreationContentTypeEnum.VIDEO || input.contentType() == CreationContentTypeEnum.AUDIO) {
            issues.add(CreativeBriefIssueEnum.PRODUCTION_UNIMPLEMENTED);
        }
        issues.add(CreativeBriefIssueEnum.GENERATION_POLICY_PENDING);
        issues.add(CreativeBriefIssueEnum.INPUT_FREEZE_PENDING);
        return new CreativeBriefPreviewDTO(input, profile, merge, List.copyOf(issues), inputComplete, false);
    }

    private void requireSource(CreativeBriefInputDTO input, CreationSourceKindEnum kind, CreativeBriefIssueEnum issue,
                               List<CreativeBriefIssueEnum> issues) {
        if (input.sources().stream().noneMatch(source -> source.kind() == kind)) {
            issues.add(issue);
        }
    }

    private boolean hasLegacySource(CreativeBriefInputDTO input) {
        return !legacySources(input).isEmpty();
    }

    private List<CreativeSourceInputDTO> legacySources(CreativeBriefInputDTO input) {
        return input.sources().stream().filter(source -> source.kind() == CreationSourceKindEnum.LEGACY_CONTENT).toList();
    }

    private CreativeBriefSnapshotDTO replay(WorkspaceRequestContext context, TbCreativeBrief row, String hash) {
        if (row == null || !Objects.equals(hash, row.getCreationRequestHash())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
        }
        return snapshot(context, row);
    }

    private TbCreativeBrief findCreation(WorkspaceRequestContext context, String key) {
        return briefMapper.selectOne(Wrappers.<TbCreativeBrief>lambdaQuery()
                .eq(TbCreativeBrief::getWorkspaceId, context.getWorkspaceId())
                .eq(TbCreativeBrief::getCreateUserId, context.getOperatorUserId()).eq(TbCreativeBrief::getCreationRequestId, key));
    }

    /**
     * 只读找回当前操作者创建的草稿定位，不重放保存或返回完整输入。
     * @param context 明确空间与内容读取成员
     * @param requestId 原创建键
     * @return 已提交草稿 ID；未找到返回空，不证明先前请求一定失败
     */
    public Long findCreatedId(WorkspaceRequestContext context, String requestId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (requestId == null || !requestId.matches(CreativeRecoveryService.REQUEST_KEY_PATTERN)) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        var row = briefMapper.selectOne(Wrappers.<TbCreativeBrief>lambdaQuery().select(TbCreativeBrief::getId)
                .eq(TbCreativeBrief::getWorkspaceId, context.getWorkspaceId())
                .eq(TbCreativeBrief::getCreateUserId, context.getOperatorUserId())
                .eq(TbCreativeBrief::getCreationRequestId, requestId));
        return row == null ? null : row.getId();
    }

    private TbCreativeBrief requireRow(WorkspaceRequestContext context, Long briefId) {
        if (briefId == null || briefId <= 0) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        var row = briefMapper.selectOne(Wrappers.<TbCreativeBrief>lambdaQuery()
                .eq(TbCreativeBrief::getWorkspaceId, context.getWorkspaceId()).eq(TbCreativeBrief::getId, briefId));
        if (row == null) {
            throw new BusinessException(Code.CREATIVE_BRIEF_NOT_FOUND);
        }
        return row;
    }

    private CreativeBriefSnapshotDTO snapshot(WorkspaceRequestContext context, TbCreativeBrief row) {
        if (!Objects.equals(row.getSchemaVersion(), SCHEMA_VERSION) || row.getVersion() == null || row.getVersion() < 0
                || row.getSourceSnapshotId() != null && row.getSourceSnapshotId() <= 0) {
            throw new BusinessException(Code.CREATIVE_BRIEF_DATA_INVALID);
        }
        var input = read(row.getInputJson(), CreativeBriefInputDTO.class);
        var profile = read(row.getAccountProfileJson(), AccountProfileSnapshotDTO.class);
        var status = Arrays.stream(CreativeBriefStatusEnum.values()).filter(value -> value.getValue().equals(row.getStatus()))
                .findFirst().orElseThrow(() -> new BusinessException(Code.CREATIVE_BRIEF_DATA_INVALID));
        if (input == null || !validator.validate(input).isEmpty() || input.requirements() == null || input.sources() == null
                || input.intent() == null || !Objects.equals(row.getCreationMode(), input.creationMode().getValue())
                || (input.replicaMethod() != null && (input.creationMethod() != CreationMethodEnum.REPLICA
                    || (input.replicaMethod().mode() == ReplicaMethodModeEnum.AI)
                        != (input.replicaMethod().analysisCandidateId() != null)
                    || !Objects.equals(row.getSourceSnapshotId(), input.replicaMethod().sourceSnapshotId())
                    || !Objects.equals(input.replicaMethod().contextHash(),
                        replicaContextHash(withReplicaMethod(input, null), profile,
                                input.replicaMethod().sourceSnapshotHash()))))
                || !Objects.equals(row.getCreationMethod(), input.creationMethod() == null ? null : input.creationMethod().getValue())
                || !Objects.equals(row.getContentType(), input.contentType() == null ? null : input.contentType().getValue())
                || !Objects.equals(row.getPlatformAccountId(), input.accountId())
                || (input.accountId() == null ? profile != null : profile == null
                    || !Objects.equals(profile.workspaceId(), context.getWorkspaceId())
                    || !Objects.equals(profile.accountId(), input.accountId()) || profile.profile() == null
                    || profile.identityVersion() < 1 || profile.profileVersion() < 0 || !AccountProfileSpecDTO.supportsSchema(profile.schemaVersion(), profile.profile())
                    || !validator.validate(profile.profile()).isEmpty())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_DATA_INVALID);
        }
        // 只校验已存格式与跨字段不变量；不重取外部来源或用最新账号配置改写草稿。
        try {
            if (!Objects.equals(input, normalize(input))) {
                throw new BusinessException(Code.CREATIVE_BRIEF_DATA_INVALID);
            }
        } catch (BusinessException exception) {
            throw new BusinessException(Code.CREATIVE_BRIEF_DATA_INVALID);
        }
        if (profile != null) {
            requirePermission(context, WorkspacePermissionEnum.ACCOUNT_READ);
        }
        return new CreativeBriefSnapshotDTO(row.getId(), row.getWorkspaceId(), row.getVersion(), SCHEMA_VERSION, status,
                row.getSourceSnapshotId(), explain(input, profile, row.getSourceSnapshotId()));
    }

    private String requestHash(CreativeBriefInputDTO input, Integer identityVersion, Integer profileVersion) {
        try {
            byte[] bytes = json(new CreationRequest(SCHEMA_VERSION, input, identityVersion, profileVersion)).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance(HASH_ALGORITHM).digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("运行环境缺少 SHA-256", exception);
        }
    }

    private CreativeBriefInputDTO withReplicaMethod(CreativeBriefInputDTO input, CreativeReplicaMethodDTO method) {
        return new CreativeBriefInputDTO(input.entry(), input.creationMode(), input.creationMethod(), input.contentType(),
                input.presentationSubtype(), input.accountId(), input.sceneKey(), input.intent(), input.requirements(),
                input.sources(), method, input.factDecisions());
    }

    private String replicaContextHash(CreativeBriefInputDTO input, AccountProfileSnapshotDTO profile, String sourceHash) {
        return DigestUtil.sha256Hex(json(new ReplicaContext(input, profile, sourceHash)));
    }

    private record ReplicaContext(CreativeBriefInputDTO input, AccountProfileSnapshotDTO profile, String sourceHash) {
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.CREATIVE_BRIEF_DATA_INVALID);
        }
    }

    private <T> T read(String value, Class<T> type) {
        if (value == null) {
            throw new BusinessException(Code.CREATIVE_BRIEF_DATA_INVALID);
        }
        try {
            return objectMapper.readerFor(type).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS).readValue(value);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.CREATIVE_BRIEF_DATA_INVALID);
        }
    }

    private void requirePermission(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
    }

    private void requireWorkspace(WorkspaceRequestContext context, Long workspaceId) {
        if (!Objects.equals(context.getWorkspaceId(), workspaceId)) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
    }

    /** 创建幂等比较的规范输入，不包含后续可能变化的实际画像正文。 */
    private record CreationRequest(int schemaVersion, CreativeBriefInputDTO input,
                                   Integer expectedIdentityVersion, Integer expectedProfileVersion) {
    }
}
