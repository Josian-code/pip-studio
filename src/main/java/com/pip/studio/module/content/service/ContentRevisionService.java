package com.pip.studio.module.content.service;

import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentRevisionStatusEnum;
import com.pip.studio.common.enums.ContentJobTypeEnum;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.JobCompletionStatusEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationEntryEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.common.enums.CreativeBriefStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.entity.TbContentBody;
import com.pip.studio.module.content.entity.TbContentEditCandidate;
import com.pip.studio.module.content.entity.TbContentEditInput;
import com.pip.studio.module.content.entity.TbContentImageEditCandidate;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.entity.TbContentRelation;
import com.pip.studio.module.content.mapper.TbContentBodyMapper;
import com.pip.studio.module.content.mapper.TbContentEditCandidateMapper;
import com.pip.studio.module.content.mapper.TbContentEditInputMapper;
import com.pip.studio.module.content.mapper.TbContentImageEditCandidateMapper;
import com.pip.studio.module.content.mapper.TbContentItemMapper;
import com.pip.studio.module.content.mapper.TbContentRelationMapper;
import com.pip.studio.module.content.mapper.TbCreativeBriefMapper;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentEditSelectionDTO;
import com.pip.studio.module.content.model.dto.ContentEditSelectionSnapshotDTO;
import com.pip.studio.module.content.model.dto.ContentEditCandidateDTO;
import com.pip.studio.module.content.model.dto.ContentEditFrozenInputDTO;
import com.pip.studio.module.content.model.dto.ContentEditInputSnapshotDTO;
import com.pip.studio.module.content.model.dto.ContentFrozenReferenceDTO;
import com.pip.studio.module.content.model.dto.ContentRevisionDTO;
import com.pip.studio.module.content.model.dto.ContentRevisionSummaryDTO;
import com.pip.studio.module.content.model.dto.ContentRevisionWorkspaceDTO;
import com.pip.studio.module.content.model.dto.CreativeCandidateProvenanceDTO;
import com.pip.studio.module.content.model.dto.CreativeFrozenInputDTO;
import com.pip.studio.module.content.model.dto.CreativeGenerationRequestDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.form.CreativeBriefSaveForm;
import com.pip.studio.module.content.model.form.LegacyContentAdoptForm;
import com.pip.studio.module.content.model.form.ContentRevisionAdoptForm;
import com.pip.studio.module.content.model.form.ContentRevisionCopyForm;
import com.pip.studio.module.content.model.form.ContentRevisionCopyDraftForm;
import com.pip.studio.module.content.model.form.ContentRevisionConvertForm;
import com.pip.studio.module.content.model.form.ContentRevisionCreateForm;
import com.pip.studio.module.content.model.form.ContentRevisionFreezeForm;
import com.pip.studio.module.content.model.form.ContentRevisionReopenForm;
import com.pip.studio.module.content.model.form.ContentRevisionSaveForm;
import com.pip.studio.module.content.model.form.ContentWorkbenchReviewForm;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.ai.service.ManagedTextModelInvocationService;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.module.content.model.dto.ContentImageEditBaselineDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditSelectionDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditInputSnapshotDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditCandidateDTO;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * 现有 content_item/body 的中立版本 Owner，工作稿与冻结行分离。
 * 不写平台投影、不访问模型或发布服务；旧文章和贴图继续走原契约，不能反向覆盖本格式。
 */
@Service
@RequiredArgsConstructor
public class ContentRevisionService {
    /** 中立作品审计资源。 */
    private static final String AUDIT_RESOURCE = "content_item";
    /** 新建工作稿动作，不是开始 AI 生成。 */
    private static final String CREATE_ACTION = "content.revision.create";
    /** 工作稿保存动作。 */
    private static final String SAVE_ACTION = "content.revision.save";
    /** 冻结正文动作，不是平台确认。 */
    private static final String FREEZE_ACTION = "content.revision.freeze";
    /** 从历史正文开始新工作稿。 */
    private static final String REOPEN_ACTION = "content.revision.reopen";
    /** 同空间复制作品动作，保留分发身份。 */
    private static final String COPY_ACTION = "content.revision.copy";
    /** 本地修改另存为作品，不宣称复制了某个冻结版本。 */
    private static final String COPY_DRAFT_ACTION = "content.revision.copyDraft";
    /** 独立候选保存，不触碰当前工作稿。 */
    private static final String CANDIDATE_ACTION = "content.revision.candidate";
    /** 用户采用已查看候选，原工作稿保留历史。 */
    private static final String ADOPT_ACTION = "content.revision.adopt";
    /** 用户采用编辑候选，独立于生成候选。 */
    private static final String ADOPT_EDIT_ACTION = "content.revision.adoptEdit";
    /** 单图编辑候选采用，复用原工作稿双CAS而不变更父生成任务。 */
    private static final String ADOPT_IMAGE_EDIT_ACTION = "content.revision.adoptImageEdit";
    /** 编辑冻结输入封装版本 2 增加原样模型步骤和独立报价；版本 1 只供旧输入只读。 */
    private static final int EDIT_INPUT_SCHEMA_VERSION = 2;
    /** 同段跨文本节点的冻结输入版本，不占用已有单节点模型报价版本。 */
    private static final int RANGE_EDIT_INPUT_SCHEMA_VERSION = 3;
    /** 本次编辑要求长度上限，不能把任意大段来源塞入任务引用。 */
    private static final int MAX_EDIT_INSTRUCTION_CHARS = 1000;
    /** 用户确认格式转换；原工作行保留历史，不代表内容或平台审核。 */
    private static final String CONVERT_ACTION = "content.revision.convert";
    /** 复制关系的稳定值；不是平台变体或新分发资格。 */
    private static final String COPY_RELATION = "revisionCopy";
    /** 本地稿另存关系来源，不表示从某个不可变正文精确复制。 */
    private static final String LOCAL_DRAFT_COPY_ORIGIN = "localDraft";
    /** 历史作品经用户审阅后采用，不代表自动迁移或发送。 */
    private static final String LEGACY_ADOPT_ACTION = "content.revision.adoptLegacy";
    /** 保留历史作品、正文摘要和新工作稿的迁移关系。 */
    private static final String LEGACY_RELATION = "legacyMigration";
    /** 中立作品保留草稿业务状态，冻结正文不等于发布就绪。 */
    private static final String ITEM_STATUS = "draft";
    /** 原创作来源，不能与旧 articleId 投影元数据混用。 */
    private static final String ITEM_SOURCE = "creation";
    /** 普通复制关系记录状态。 */
    private static final String RELATION_STATUS = "active";
    /** 未使用的旧标签字段保持空数组，不承载媒体事实。 */
    private static final String EMPTY_ARRAY = "[]";
    /** 未使用的旧平台载荷字段保持空对象，不能嵌入新正文事实。 */
    private static final String EMPTY_OBJECT = "{}";
    /** 版本目录每页条数上限。 */
    private static final int MAX_PAGE_SIZE = 50;

    private final TbContentItemMapper itemMapper;
    private final TbContentBodyMapper bodyMapper;
    private final TbContentEditInputMapper editInputs;
    private final TbContentEditCandidateMapper editCandidates;
    private final TbContentRelationMapper relationMapper;
    private final TbCreativeBriefMapper briefMapper;
    private final CreativeBriefService briefService;
    private final ContentDocumentService documentService;
    private final ContentTextSelectionPatchService selectionPatches;
    private final ContentEditTextInputService editTextInputs;
    private final ManagedTextModelInvocationService textModels;
    private final ContentDocumentMediaService mediaService;
    private final WorkspaceService workspaceService;
    private final JobService jobService;
    private final CommandService commandService;
    private final AuditLogService auditService;
    private final IdentifierGenerator identifierGenerator;
    private final Validator validator;
    private final ObjectMapper objectMapper;
    private final LegacyContentMigrationService legacyMigrationService;
    private final TbContentImageEditCandidateMapper imageEditCandidates;
    private final ContentImageSelectionPatchService imageSelectionPatches;

    /**
     * 持原租约在冻结文档上保存唯一单图候选；不更新当前作品头或人工稿。
     * @param context 原空间与操作者
     * @param lease 专用图片编辑租约
     * @param frozen 经输入Owner严格校验的原输入
     * @param asset 已由素材Owner核验的实际不可变生成图
     * @return 原或新完整候选，尚未采用
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public ContentImageEditCandidateDTO appendImageEditCandidate(WorkspaceRequestContext context,
            JobExecutionLeaseDTO lease, ContentImageEditInputSnapshotDTO frozen, ImmutableImageRefDTO asset) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        requireImageEditIdentity(context, frozen);
        if (lease == null || !BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(lease.jobType())
                || !Objects.equals(lease.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(lease.operatorUserId(), context.getOperatorUserId())
                || !Objects.equals(lease.commandId(), frozen.commandId()) || lease.accountId() != null
                || asset == null || !Objects.equals(asset.workspaceId(), context.getWorkspaceId())) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        jobService.requireExecutionLease(lease, false);
        var evidence = new ContentDocumentDTO.ImageEvidence(asset.schemaVersion(), asset.contentType(),
                asset.sizeBytes(), asset.width(), asset.height(), asset.checksum());
        var document = imageSelectionPatches.replace(frozen.input().document(), frozen.input().target(),
                new ContentDocumentDTO.MediaRef(asset.assetId(), frozen.input().target().role(), evidence));
        mediaService.validate(context, document);
        String json = documentService.encode(document);
        var row = new TbContentImageEditCandidate();
        row.setId(identifierGenerator.nextId(row).longValue());
        row.setWorkspaceId(context.getWorkspaceId());
        row.setCreateUserId(context.getOperatorUserId());
        row.setEditInputId(frozen.inputId());
        row.setJobId(lease.jobId());
        row.setGeneratedAssetId(asset.assetId());
        row.setDocumentJson(json);
        row.setDocumentHash(documentService.hash(json));
        if (imageEditCandidates.insertIfAbsent(row) != 1) {
            row = imageEditCandidates.findInput(context.getWorkspaceId(), frozen.inputId());
        }
        if (row == null || !Objects.equals(row.getJobId(), lease.jobId())
                || !Objects.equals(row.getGeneratedAssetId(), asset.assetId())
                || !Objects.equals(row.getDocumentJson(), json)
                || !Objects.equals(row.getDocumentHash(), documentService.hash(json))) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
        return imageCandidate(row);
    }

    /**
     * 按原输入审阅精确成功候选，不替换为最新工作稿。
     * @param context 当前有权成员
     * @param candidateId 原候选定位
     * @param frozen 经输入Owner读回的原不可变输入
     * @return 完整文档与原采用回执
     */
    @Transactional(readOnly = true)
    public ContentImageEditCandidateDTO imageEditCandidate(WorkspaceRequestContext context, Long candidateId,
            ContentImageEditInputSnapshotDTO frozen) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        var row = requireImageEditCandidate(context, candidateId, false);
        validateImageCandidate(context, row, frozen);
        return imageCandidate(row);
    }

    /**
     * 原子采用单图候选；重复采用只读回原事实，冲突保留候选而不覆盖人工稿。
     * @param context 当前内容读写成员
     * @param candidateId 用户审阅的原候选
     * @param expectedDocumentHash 用户看到的候选Hash
     * @param expectedItemVersion 原作品头版本
     * @param frozen 原输入Owner读回的双版本快照
     * @return 采用后的当前工作区
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ContentRevisionWorkspaceDTO adoptImageEditCandidate(WorkspaceRequestContext context, Long candidateId,
            String expectedDocumentHash, Long expectedItemVersion, ContentImageEditInputSnapshotDTO frozen) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        var row = requireImageEditCandidate(context, candidateId, true);
        if (!Objects.equals(row.getDocumentHash(), expectedDocumentHash)) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        validateImageCandidate(context, row, frozen);
        var input = frozen.input();
        var item = requireItem(context, input.contentItemId(), true);
        if (row.getAdoptedBodyId() != null) {
            requireBody(context, item, row.getAdoptedBodyId());
            return workspaceSnapshot(context, item);
        }
        requireVersion(item.getVersion(), expectedItemVersion);
        requireVersion(item.getVersion(), input.baseItemVersion());
        var current = requireBody(context, item, input.baseBodyId());
        requireWorking(item, current);
        requireVersion(current.getVersion(), input.baseBodyVersion());
        if (!Objects.equals(current.getBodyHash(), input.baseBodyHash())) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT, "工作稿已变化，单图候选保留，不能覆盖人工修改");
        }
        var document = documentService.read(row.getDocumentJson(), row.getDocumentHash());
        requireType(item, document);
        mediaService.validate(context, document);
        current.setUpdateUserId(context.getOperatorUserId());
        if (bodyMapper.retireWorkingRevision(current, ContentRevisionStatusEnum.WORKING.getValue(),
                ContentRevisionStatusEnum.SUPERSEDED.getValue()) != 1) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        var body = newBody(context, item, document, current.getId(), current.getBriefVersionId());
        bodyMapper.insertRevision(body);
        item.setWorkingBodyId(body.getId());
        item.setTitle(body.getTitle());
        item.setSummary(body.getSummary());
        advanceHead(context, item);
        if (imageEditCandidates.markAdopted(context.getWorkspaceId(), candidateId, body.getId()) != 1) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        audit(context, item, body, ADOPT_IMAGE_EDIT_ACTION);
        return workspaceSnapshot(context, item);
    }

    private void requireImageEditIdentity(WorkspaceRequestContext context, ContentImageEditInputSnapshotDTO frozen) {
        if (frozen == null || frozen.commandId() == null || frozen.input() == null
                || !Objects.equals(frozen.input().workspaceId(), context.getWorkspaceId())) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
    }

    private TbContentImageEditCandidate requireImageEditCandidate(WorkspaceRequestContext context,
            Long candidateId, boolean lock) {
        if (candidateId == null || candidateId <= 0) throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        var row = imageEditCandidates.find(context.getWorkspaceId(), candidateId, lock);
        if (row == null || !Objects.equals(row.getCreateUserId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        }
        return row;
    }

    private void validateImageCandidate(WorkspaceRequestContext context, TbContentImageEditCandidate row,
            ContentImageEditInputSnapshotDTO frozen) {
        requireImageEditIdentity(context, frozen);
        var job = jobService.findJobRef(row.getJobId());
        var command = commandService.requireCommandRef(context.getWorkspaceId(), frozen.commandId());
        if (!Objects.equals(row.getEditInputId(), frozen.inputId())
                || !Objects.equals(row.getCreateUserId(), context.getOperatorUserId())
                || !Objects.equals(row.getWorkspaceId(), context.getWorkspaceId())
                || job == null || !Objects.equals(job.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(job.userId(), context.getOperatorUserId())
                || !Objects.equals(job.commandId(), frozen.commandId()) || job.accountId() != null
                || !BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(job.type())
                || !JobCompletionStatusEnum.COMPLETED.getValue().equals(job.status())
                || !BudgetedGenerationTypeEnum.IMAGE_EDIT.getCommandType().equals(command.commandType())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !CommandService.STATUS_SUCCEEDED.equals(command.status())) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
        var document = documentService.read(row.getDocumentJson(), row.getDocumentHash());
        var generated = document.media().stream().filter(ref -> Objects.equals(ref.assetId(), row.getGeneratedAssetId())
                && ref.role() == frozen.input().target().role()).findFirst()
                .orElseThrow(() -> new BusinessException(Code.CONTENT_REVISION_DATA_INVALID));
        var expected = imageSelectionPatches.replace(frozen.input().document(), frozen.input().target(), generated);
        if (!Objects.equals(documentService.encode(expected), row.getDocumentJson())) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
        mediaService.validate(context, document);
    }

    private ContentImageEditCandidateDTO imageCandidate(TbContentImageEditCandidate row) {
        return new ContentImageEditCandidateDTO(row.getId(), row.getEditInputId(), row.getJobId(),
                row.getGeneratedAssetId(), row.getDocumentHash(),
                documentService.read(row.getDocumentJson(), row.getDocumentHash()), row.getAdoptedBodyId());
    }

    /**
     * 将用户审阅的历史转换稿采用为新工作稿，旧作品保持可读且不原地升级。
     * @param context 当前明确空间与内容读写成员
     * @param form 精确历史快照、转换稿及永久采用键
     * @return 原或新工作稿；响应丢失可通过已有 itemRequestId 恢复入口定位
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ContentRevisionWorkspaceDTO adoptLegacy(WorkspaceRequestContext context, LegacyContentAdoptForm form) {
        requireForm(context, form, form == null ? null : form.workspaceId());
        var document = documentService.validateCreationTarget(form.document());
        String requestHash = documentService.hash(documentService.encode(new LegacyIdentity(LEGACY_ADOPT_ACTION, form)));
        var previous = findRequest(context, form.requestId());
        if (previous != null) return replay(context, previous, requestHash);
        var source = legacyMigrationService.lockReviewed(context, form.sourceContentItemId(),
                form.sourceBodyId(), form.expectedSourceHash());
        previous = findRequest(context, form.requestId());
        if (previous != null) return replay(context, previous, requestHash);
        if (source.contentType() != document.contentType()) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID, "历史迁移须保留作品形式，跨形式创作请使用创作入口");
        }
        // 历史生成方式未知，保留未选择方式，不能凭空补成独立创作或把旧账号当成当前目标。
        var input = new CreativeBriefInputDTO(CreationEntryEnum.CREATION, CreationModeEnum.GENERAL, null,
                document.contentType(), document.presentationSubtype(), null, null, "", null, List.of(), null, List.of());
        var brief = briefService.save(context, new CreativeBriefSaveForm(context.getWorkspaceId(), null, null,
                "legacy." + documentService.hash(form.requestId()), null, null, input));
        var item = newItem(context, form.requestId(), requestHash, brief.briefId(), null, null, document, source.contentItemId());
        var body = newBody(context, item, document, null, null);
        item.setWorkingBodyId(body.getId());
        if (itemMapper.insertRevisionIfAbsent(item) != 1) {
            return replay(context, findRequest(context, form.requestId()), requestHash);
        }
        bodyMapper.insertRevision(body);
        var relation = new TbContentRelation();
        relation.setWorkspaceId(context.getWorkspaceId());
        relation.setSourceContentItemId(source.contentItemId());
        relation.setTargetContentItemId(item.getId());
        relation.setRelationType(LEGACY_RELATION);
        relation.setRelationJson(JsonPayloads.objectNode().put("sourceBodyId", source.contentBodyId().toString())
                .put("sourceHash", source.sourceHash()).put("adoptedBodyId", body.getId().toString())
                .put("adoptedBodyHash", body.getBodyHash())
                // 原正文可能继续被旧编辑器覆盖；迁移关系保留采用事务锁定的原样证据，不靠原行长期不变。
                .put("sourceEvidenceJson", source.sourceEvidenceJson()).put("sourceEvidenceHash", source.sourceHash()).toString());
        relation.setStatus(RELATION_STATUS);
        relation.setMetaJson(EMPTY_OBJECT);
        relation.setCreateUserId(context.getOperatorUserId());
        relation.setUpdateUserId(context.getOperatorUserId());
        relationMapper.insert(relation);
        audit(context, item, body, LEGACY_ADOPT_ACTION);
        return workspaceSnapshot(context, item);
    }

    /**
     * 从明确 Brief 创建工作稿，永久创建键防止重试产生第二份作品。
     *
     * @param context 当前空间与操作者，要求内容读写
     * @param form 当前 Brief CAS 与完整初始正文；不要求自带模型或冻结空模型策略
     * @return 原或新作品当前工作状态；不创建 Job、不收费、不发送
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ContentRevisionWorkspaceDTO create(WorkspaceRequestContext context, ContentRevisionCreateForm form) {
        requireForm(context, form, form == null ? null : form.workspaceId());
        var document = documentService.validateCreationTarget(form.document());
        String requestHash = documentService.hash(documentService.encode(new CreateIdentity(CREATE_ACTION, form)));
        var previous = findRequest(context, form.requestId());
        if (previous != null) {
            return replay(context, previous, requestHash);
        }
        var head = briefMapper.lockDraft(context.getWorkspaceId(), form.briefId());
        previous = findRequest(context, form.requestId());
        if (previous != null) {
            return replay(context, previous, requestHash);
        }
        if (head == null || !Objects.equals(head.getVersion(), form.expectedBriefVersion())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        }
        var brief = briefService.detail(context, form.briefId());
        var input = brief.preview().input();
        if (brief.status() != CreativeBriefStatusEnum.INCOMPLETE
                || input.contentType() != document.contentType()
                || !Objects.equals(input.presentationSubtype(), document.presentationSubtype())) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        var item = newItem(context, form.requestId(), requestHash, brief.briefId(), input.accountId(), input.sceneKey(),
                document, null);
        var body = newBody(context, item, document, null, null);
        item.setWorkingBodyId(body.getId());
        if (itemMapper.insertRevisionIfAbsent(item) != 1) {
            return replay(context, findRequest(context, form.requestId()), requestHash);
        }
        bodyMapper.insertRevision(body);
        audit(context, item, body, CREATE_ACTION);
        return workspaceSnapshot(context, item);
    }

    /**
     * 读取当前工作指针及原正文，在同一只读快照中避免头/正文跨次查询混搭。
     *
     * @param context 当前明确空间与成员
     * @param contentItemId 现有作品表 ID
     * @return 当前工作稿；历史正文通过独立版本接口查询
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ContentRevisionWorkspaceDTO workspace(WorkspaceRequestContext context, Long contentItemId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        return workspaceSnapshot(context, requireItem(context, contentItemId, false));
    }

    /**
     * 在调用方的短事务中锁定并核对新作品当前工作稿与单节点选区，不写正文或启动模型。
     *
     * @param context 当前空间和操作者，必须具有内容读写权限
     * @param selection 原正文 ID、双版本、原样 Hash 及文本选区，不接受旧 articleId
     * @return 受控的精确正文快照；异步任务必须另行冻结，采用时必须重新校验基线
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public ContentEditSelectionSnapshotDTO lockEditSelection(WorkspaceRequestContext context,
            ContentEditSelectionDTO selection) {
        return lockEditSelection(context, selection, "replace");
    }

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public ContentEditSelectionSnapshotDTO lockEditSelection(WorkspaceRequestContext context,
            ContentEditSelectionDTO selection, String operation) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        if (selection == null || selection.contentBodyId() == null || selection.contentBodyId() <= 0
                || selection.expectedBodyHash() == null) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        var item = requireItem(context, selection.contentItemId(), true);
        requireVersion(item.getVersion(), selection.expectedItemVersion());
        var body = requireBody(context, item, selection.contentBodyId());
        requireWorking(item, body);
        requireVersion(body.getVersion(), selection.expectedBodyVersion());
        if (!Objects.equals(body.getBodyHash(), selection.expectedBodyHash())) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        var base = snapshot(item, body);
        mediaService.validate(context, base.document());
        if ("insertAfter".equals(operation)) selectionPatches.apply(base.document(), selection, "", operation);
        else selectionPatches.replace(base.document(), selection, selection.selectedText());
        return new ContentEditSelectionSnapshotDTO(context.getWorkspaceId(), item.getVersion(), base, selection);
    }

    /**
     * 沿原作品头/工作正文锁序验证单图基线；精确位置由图片patch校验，不扩大作品写入权限。
     * @param context 当前空间及原操作者
     * @param selection 已保存稿的双版本、Hash和不可变图片目标
     * @return 真实原工作稿，调用者不能换成当前最新稿继续原意图
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public ContentImageEditBaselineDTO lockImageEditBase(
            WorkspaceRequestContext context, ContentImageEditSelectionDTO selection) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        if (selection == null || selection.contentBodyId() == null || selection.contentBodyId() <= 0
                || selection.expectedBodyHash() == null || selection.target() == null) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        var item = requireItem(context, selection.contentItemId(), true);
        requireVersion(item.getVersion(), selection.expectedItemVersion());
        var body = requireBody(context, item, selection.contentBodyId());
        requireWorking(item, body);
        requireVersion(body.getVersion(), selection.expectedBodyVersion());
        if (!Objects.equals(body.getBodyHash(), selection.expectedBodyHash())) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        var base = snapshot(item, body);
        mediaService.validate(context, base.document());
        return new ContentImageEditBaselineDTO(
                context.getWorkspaceId(), item.getVersion(), base, selection);
    }

    /**
     * 将精确选区、原正文、模型步骤及报价只插入冻结为编辑输入；尚未创建确认、预算或模型任务。
     * @param context 原操作者与明确空间
     * @param selection 当前工作稿的双版本、Hash 及单节点选区
     * @param instruction 用户本次局部编辑要求
     * @param requestId 永久原请求键，重放只返回原冻结输入
     * @return 原或新输入 ID；模型提示词和原正文不写入 Command/Job
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public Long freezeEditInput(WorkspaceRequestContext context, ContentEditSelectionDTO selection,
            String instruction, String requestId) {
        return freezeEditInput(context, selection, instruction, requestId, null);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public Long freezeEditInput(WorkspaceRequestContext context, ContentEditSelectionDTO selection,
            String instruction, String requestId, String operation) {
        return freezeEditInput(context, selection, instruction, requestId, operation, null);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public Long freezeEditInput(WorkspaceRequestContext context, ContentEditSelectionDTO selection,
            String instruction, String requestId, String operation, Long previousCandidateId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        if (requestId == null || !requestId.matches(CreativeRecoveryService.REQUEST_KEY_PATTERN)
                || instruction == null || instruction.isBlank() || instruction.length() > MAX_EDIT_INSTRUCTION_CHARS
                || selection == null || operation != null && !List.of("replace", "insertAfter").contains(operation)) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        var identity = new EditRequestIdentity(selection, instruction, operation);
        if (previousCandidateId != null && "insertAfter".equals(operation)) throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        String requestHash = documentService.hash(documentService.encode(previousCandidateId == null ? identity
                : List.of(identity, previousCandidateId)));
        var previous = editInputs.findRequest(context.getWorkspaceId(), context.getOperatorUserId(), requestId);
        if (previous != null) return replayEditInput(previous, requestHash).getId();
        var snapshot = "insertAfter".equals(operation) ? lockEditSelection(context, selection, operation) : lockEditSelection(context, selection);
        var base = snapshot.base();
        if (base.document().contentType() != CreationContentTypeEnum.ARTICLE
                || !List.of(ContentDocumentService.RICH_SCHEMA_VERSION, ContentDocumentService.MEDIA_SCHEMA_VERSION)
                    .contains(base.document().schemaVersion())) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID, "当前选区不属于可编辑的中立图文正文");
        }
        String prior = previousCandidateId == null ? null : previousEditText(context, selection, previousCandidateId);
        var compiled = prior != null ? editTextInputs.compile(context, snapshot, instruction, "replace", prior)
                : operation == null ? editTextInputs.compile(context, snapshot, instruction)
                : editTextInputs.compile(context, snapshot, instruction, operation);
        var frozen = new ContentEditFrozenInputDTO(compiled.workspaceStep() != null ? 4 : selection.selectionVersion() == null
                ? EDIT_INPUT_SCHEMA_VERSION : RANGE_EDIT_INPUT_SCHEMA_VERSION, context.getWorkspaceId(),
                selection.contentItemId(), selection.contentBodyId(), snapshot.itemVersion(),
                selection.expectedBodyVersion(), selection.expectedBodyHash(), selection.path(),
                selection.startOffset(), selection.endOffset(), selection.selectedText(),
                instruction, base.document(), compiled.step(), compiled.inputHash(), compiled.maximumQuotaUnits(),
                selection.selectionVersion(), selection.range(), compiled.workspaceStep(),
                compiled.workspaceStep() == null ? ("insertAfter".equals(operation) ? operation : null) : operation == null ? "replace" : operation);
        return insertEditInput(context, requestId, requestHash, selection, frozen);
    }

    /** 仅由已确认的本人设备任务冻结选区，沿用内容服务原工作稿锁、版本与候选。 */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public Long freezeDeviceEdit(WorkspaceRequestContext context, ContentEditSelectionDTO selection,
                                 String instruction, String requestId, Long commandId) {
        if (requestId == null || !requestId.matches(CreativeRecoveryService.REQUEST_KEY_PATTERN)
                || instruction == null || instruction.isBlank() || instruction.length() > MAX_EDIT_INSTRUCTION_CHARS
                || selection == null || selection.selectedText() == null || selection.selectedText().isBlank()) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        var command = commandService.requireApprovedCommandRef(context.getWorkspaceId(), commandId);
        if (!CommandService.ASSISTANT_LOCAL.equals(command.commandType())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !Objects.equals(command.idempotencyKey(), requestId)) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        var snapshot = lockEditSelection(context, selection);
        var base = snapshot.base();
        if (base.document().contentType() != CreationContentTypeEnum.ARTICLE
                || !List.of(ContentDocumentService.RICH_SCHEMA_VERSION, ContentDocumentService.MEDIA_SCHEMA_VERSION)
                      .contains(base.document().schemaVersion())) throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        var frozen = new ContentEditFrozenInputDTO(5, context.getWorkspaceId(), selection.contentItemId(),
                selection.contentBodyId(), snapshot.itemVersion(), selection.expectedBodyVersion(), selection.expectedBodyHash(),
                selection.path(), selection.startOffset(), selection.endOffset(), selection.selectedText(), instruction,
                base.document(), null, null, null, selection.selectionVersion(), selection.range());
        String hash = documentService.hash(documentService.encode(new EditRequestIdentity(selection, instruction, "device")));
        Long id = insertEditInput(context, requestId, hash, selection, frozen);
        if (editInputs.bindCommand(context.getWorkspaceId(), id, commandId) != 1) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        return id;
    }

    private Long insertEditInput(WorkspaceRequestContext context, String requestId, String requestHash,
                                 ContentEditSelectionDTO selection, ContentEditFrozenInputDTO frozen) {
        String json = documentService.encode(frozen);
        var row = new TbContentEditInput();
        row.setId(identifierGenerator.nextId(row).longValue());
        row.setWorkspaceId(context.getWorkspaceId());
        row.setCreateUserId(context.getOperatorUserId());
        row.setRequestId(requestId);
        row.setRequestHash(requestHash);
        row.setContentItemId(selection.contentItemId());
        row.setBaseBodyId(selection.contentBodyId());
        row.setBaseItemVersion(frozen.baseItemVersion());
        row.setBaseBodyVersion(selection.expectedBodyVersion());
        row.setBaseBodyHash(selection.expectedBodyHash());
        row.setInputJson(json);
        row.setInputHash(documentService.hash(json));
        if (editInputs.insertIfAbsent(row) != 1) {
            return replayEditInput(editInputs.findRequest(context.getWorkspaceId(),
                    context.getOperatorUserId(), requestId), requestHash).getId();
        }
        return row.getId();
    }

    /**
     * 按原请求键读取冻结输入供确认和 Worker 使用；不会重新读取当前工作稿或改选模型。
     * @param context 原空间及原操作者
     * @param requestId 永久请求键
     * @return 不存在时为空；v1 输入没有收费步骤，不得创建新收费任务
     */
    @Transactional(readOnly = true)
    public ContentEditInputSnapshotDTO editInputByRequest(WorkspaceRequestContext context, String requestId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (requestId == null || !requestId.matches(CreativeRecoveryService.REQUEST_KEY_PATTERN)) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        var row = editInputs.findRequest(context.getWorkspaceId(), context.getOperatorUserId(), requestId);
        if (row == null) return null;
        var input = readEditInput(row);
        return new ContentEditInputSnapshotDTO(row.getId(), row.getInputHash(), row.getCommandId(), input);
    }

    /**
     * 在创建确认的同一事务中只绑定原 Command；原请求重放不得改绑另一笔收费意图。
     * @param context 原请求空间和操作者
     * @param inputId 不可变编辑输入
     * @param commandId 该请求由 execution Owner 创建的确认 ID
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void bindEditCommand(WorkspaceRequestContext context, Long inputId, Long commandId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        var input = requireEditInput(context, inputId);
        if (!readEditInput(input).executable()) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID, "旧编辑输入没有冻结模型报价，不能绑定收费确认");
        }
        if (!Objects.equals(input.getCreateUserId(), context.getOperatorUserId()) || commandId == null || commandId <= 0) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        var command = commandService.findCreationRequest(context, input.getRequestId());
        if (command == null || !Objects.equals(command.commandId(), commandId)
                || !BudgetedGenerationTypeEnum.ARTICLE_EDIT.getCommandType().equals(command.commandType())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        if (Objects.equals(input.getCommandId(), commandId)) return;
        if (input.getCommandId() != null || editInputs.bindCommand(context.getWorkspaceId(), inputId, commandId) != 1) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
    }

    /**
     * Worker 在有效编辑 Job 租约内保存独立候选；不修改人工工作稿。
     * @param context 原任务空间和操作者
     * @param lease 当前持久租约，Command 必须绑定原冻结输入
     * @param inputId 原输入 ID
     * @param replacement 模型返回的待审阅替换文字
     * @return 原或新候选。设备回复无法通过文档校验时在写入前返回 null，由原任务收口失败。
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public ContentEditCandidateDTO appendEditCandidate(WorkspaceRequestContext context, JobExecutionLeaseDTO lease,
            Long inputId, String replacement) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        boolean device = lease != null && JobService.ASSISTANT_JOB.equals(lease.jobType());
        if (lease == null || !device && !BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue().equals(lease.jobType())
                || !Objects.equals(lease.workspaceId(), context.getWorkspaceId())) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        jobService.requireExecutionLease(lease, false);
        var input = requireEditInput(context, inputId);
        if (device ? !readEditInput(input).deviceEdit() : !readEditInput(input).executable()) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        if (!Objects.equals(context.getOperatorUserId(), input.getCreateUserId())
                || !Objects.equals(lease.operatorUserId(), input.getCreateUserId())
                || !Objects.equals(lease.commandId(), input.getCommandId()) || input.getCommandId() == null) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        var frozen = readEditInput(input);
        String json;
        try {
            var document = "insertAfter".equals(frozen.operation())
                    ? selectionPatches.apply(frozen.document(), frozen.selection(), replacement, frozen.operation())
                    : selectionPatches.replace(frozen.document(), frozen.selection(), replacement);
            documentService.validate(document, false);
            json = documentService.encode(document);
        } catch (BusinessException ex) {
            // 只把当前替换文本导致的纯校验错误作为无效回复，权限、租约、数据库异常继续回滚。
            if (device && ex.getCodeInt() == Code.CONTENT_REVISION_INVALID.getCode()) return null;
            throw ex;
        }
        var previous = editCandidates.findInput(context.getWorkspaceId(), inputId);
        if (previous != null) return replayEditCandidate(previous, lease.jobId(), json);
        var row = new TbContentEditCandidate();
        row.setId(identifierGenerator.nextId(row).longValue());
        row.setWorkspaceId(context.getWorkspaceId());
        row.setEditInputId(inputId);
        row.setJobId(lease.jobId());
        row.setDocumentJson(json);
        row.setDocumentHash(documentService.hash(json));
        row.setCreateUserId(context.getOperatorUserId());
        if (editCandidates.insertIfAbsent(row) != 1) {
            return replayEditCandidate(editCandidates.findInput(context.getWorkspaceId(), inputId),
                    lease.jobId(), json);
        }
        return replayEditCandidate(row, lease.jobId(), json);
    }

    /** 每页对话只核对一次本人候选的采用状态，不把完整作品带入助手历史。 */
    public java.util.Set<Long> adoptedEditIds(WorkspaceRequestContext context, List<Long> ids) {
        if (ids == null || ids.isEmpty()) return java.util.Set.of();
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        return java.util.Set.copyOf(editCandidates.adoptedIds(context.getWorkspaceId(), context.getOperatorUserId(), ids));
    }

    /**
     * 只读审阅原候选；未完成任务不能当作可采用结果，正文不经平台 HTML 投影。
     * @param context 有本空间内容读取权限的成员
     * @param candidateId 精确编辑候选 ID
     * @return 经原样 Hash 和任务归属校验的文档
     */
    @Transactional(readOnly = true)
    public ContentEditCandidateDTO editCandidate(WorkspaceRequestContext context, Long candidateId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        return editCandidate(context, requireEditCandidate(context, candidateId, false));
    }

    /**
     * 在原 Command 和 Job 成功后按冻结输入只读返回唯一候选，禁止猜测最新作品正文。
     * @param context 原空间和操作者
     * @param inputId 原不可变输入 ID
     * @param jobId 原独立编辑 Job
     * @return 原候选；持久任务成功但没有候选属于数据不一致
     */
    @Transactional(readOnly = true)
    public ContentEditCandidateDTO editCandidateByInput(WorkspaceRequestContext context, Long inputId, Long jobId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        var input = requireEditInput(context, inputId);
        if (!Objects.equals(input.getCreateUserId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        }
        var row = editCandidates.findInput(context.getWorkspaceId(), inputId);
        if (row == null || !Objects.equals(row.getJobId(), jobId)) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
        return editCandidate(context, row);
    }

    /**
     * 采用已完成的独立编辑候选；原工作行和候选均保留，冲突不覆盖人工稿。
     * @param context 当前内容读写成员
     * @param candidateId 用户审阅的精确候选
     * @param expectedDocumentHash 用户审阅的候选正文 Hash
     * @param expectedItemVersion 原工作稿对应的作品头 CAS
     * @return 当前工作区；同候选重放不产生第二次采用
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ContentRevisionWorkspaceDTO adoptEditCandidate(WorkspaceRequestContext context, Long candidateId,
            String expectedDocumentHash, Long expectedItemVersion) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        var candidate = requireEditCandidate(context, candidateId, true);
        if (!Objects.equals(candidate.getDocumentHash(), expectedDocumentHash)) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        var input = requireEditInput(context, candidate.getEditInputId());
        var frozen = readEditInput(input);
        var item = requireItem(context, input.getContentItemId(), true);
        var document = editCandidate(context, candidate).document();
        requireType(item, document);
        if (candidate.getAdoptedBodyId() != null) {
            requireBody(context, item, candidate.getAdoptedBodyId());
            return workspaceSnapshot(context, item);
        }
        requireEditJob(context, candidate);
        requireVersion(item.getVersion(), expectedItemVersion);
        requireVersion(item.getVersion(), frozen.baseItemVersion());
        var current = requireBody(context, item, frozen.baseBodyId());
        requireWorking(item, current);
        requireVersion(current.getVersion(), frozen.baseBodyVersion());
        if (!Objects.equals(current.getBodyHash(), frozen.baseBodyHash())) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT, "工作稿已变化，编辑候选保留供审阅，不能覆盖人工修改");
        }
        mediaService.validate(context, document);
        current.setUpdateUserId(context.getOperatorUserId());
        if (bodyMapper.retireWorkingRevision(current, ContentRevisionStatusEnum.WORKING.getValue(),
                ContentRevisionStatusEnum.SUPERSEDED.getValue()) != 1) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        var body = newBody(context, item, document, current.getId(), current.getBriefVersionId());
        bodyMapper.insertRevision(body);
        item.setWorkingBodyId(body.getId());
        item.setTitle(body.getTitle());
        item.setSummary(body.getSummary());
        advanceHead(context, item);
        if (editCandidates.markAdopted(context.getWorkspaceId(), candidateId, body.getId()) != 1) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        audit(context, item, body, ADOPT_EDIT_ACTION);
        return workspaceSnapshot(context, item);
    }

    /** 只可沿用本人已完成且尚未采用的替换内容，不能把另一作品、段落或成员的资料带入本轮。 */
    @Transactional(readOnly = true)
    public String previousEditText(WorkspaceRequestContext context, ContentEditSelectionDTO selection, Long candidateId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        var row = requireEditCandidate(context, candidateId, false);
        if (!Objects.equals(row.getCreateUserId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        }
        var frozen = readEditInput(requireEditInput(context, row.getEditInputId()));
        if (row.getAdoptedBodyId() != null || "insertAfter".equals(frozen.operation())
                || !Objects.equals(frozen.selection(), selection)) throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        return editReplacement(frozen, editCandidate(context, row).document());
    }

    /** 从相同选区所在段落核对替换内容，保留原来相同的前后缀，避免按关键字错配。 */
    public String editReplacement(ContentEditFrozenInputDTO input, ContentDocumentDTO candidate) {
        var range = input.range();
        var path = range == null ? input.path().subList(0, input.path().size() - 1) : range.blockPath();
        var before = input.document().richText();
        var after = candidate.richText();
        for (int index : path) {
            before = before.path("content").path(index);
            after = after.path("content").path(index);
        }
        int child = range == null ? input.path().getLast() : range.startChildIndex();
        int start = range == null ? input.startOffset() : range.startOffset();
        var original = new StringBuilder();
        var result = new StringBuilder();
        int i = 0;
        for (var node : before.path("content")) {
            String part = "hardBreak".equals(node.path("type").asText()) ? "\n" : node.path("text").asText("");
            if (i++ < child) start += part.length();
            original.append(part);
        }
        for (var node : after.path("content"))
            result.append("hardBreak".equals(node.path("type").asText()) ? "\n" : node.path("text").asText(""));
        String prefix = original.substring(0, start);
        String suffix = original.substring(start + input.selectedText().length());
        if (!result.toString().startsWith(prefix) || !result.toString().endsWith(suffix)
                || result.length() < start + suffix.length()) throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        return result.substring(start, result.length() - suffix.length());
    }

    private TbContentEditInput replayEditInput(TbContentEditInput row, String requestHash) {
        if (row == null || !Objects.equals(row.getRequestHash(), requestHash)) {
            throw new BusinessException(Code.CONTENT_REVISION_REQUEST_CONFLICT);
        }
        readEditInput(row);
        return row;
    }

    private TbContentEditInput requireEditInput(WorkspaceRequestContext context, Long inputId) {
        if (inputId == null || inputId <= 0) throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        var row = editInputs.find(context.getWorkspaceId(), inputId);
        if (row == null) throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        readEditInput(row);
        return row;
    }

    private ContentEditFrozenInputDTO readEditInput(TbContentEditInput row) {
        try {
            if (row.getInputJson() == null || !Objects.equals(row.getInputHash(), documentService.hash(row.getInputJson()))) {
                throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
            }
            ContentEditFrozenInputDTO value = objectMapper.readerFor(ContentEditFrozenInputDTO.class)
                    .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                    .readValue(row.getInputJson());
            if (value == null || value.document() == null
                    || value.schemaVersion() != 1 && !value.executable() && !value.deviceEdit()
                    || !Objects.equals(value.workspaceId(), row.getWorkspaceId())
                    || !Objects.equals(value.contentItemId(), row.getContentItemId())
                    || !Objects.equals(value.baseBodyId(), row.getBaseBodyId())
                    || !Objects.equals(value.baseItemVersion(), row.getBaseItemVersion())
                    || !Objects.equals(value.baseBodyVersion(), row.getBaseBodyVersion())
                    || !Objects.equals(value.baseBodyHash(), row.getBaseBodyHash())
                    || !Objects.equals(documentService.hash(documentService.encode(value.document())), row.getBaseBodyHash())) {
                throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
            }
            JsonNode encoded = objectMapper.readTree(row.getInputJson());
            if ((value.schemaVersion() == RANGE_EDIT_INPUT_SCHEMA_VERSION || (value.schemaVersion() == 4 || value.deviceEdit()) && value.selectionVersion() != null)
                    ? !Objects.equals(value.selectionVersion(), 2) || value.range() == null
                        || encoded.has("path") || encoded.has("startOffset") || encoded.has("endOffset")
                    : encoded.has("selectionVersion") || encoded.has("range")) {
                throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
            }
            if (value.schemaVersion() == 4) {
                if (value.workspaceInput() == null || value.textInput() != null || value.maximumQuotaUnits() != null
                        || !("replace".equals(value.operation()) || "insertAfter".equals(value.operation()))
                        || !Objects.equals(value.textInputHash(), editTextInputs.workspaceHash(value.workspaceInput())))
                    throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
            } else if (value.workspaceInput() != null || value.operation() != null
                    && (!value.executable() || !"insertAfter".equals(value.operation())) || (value.executable()
                    ? value.textInput() == null || value.maximumQuotaUnits() == null
                        || value.maximumQuotaUnits().signum() <= 0
                        || !Objects.equals(value.textInputHash(), textModels.frozenInputHash(value.textInput()))
                    : value.textInput() != null || value.textInputHash() != null
                        || value.maximumQuotaUnits() != null)) {
                throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
            }
            if ("insertAfter".equals(value.operation())) selectionPatches.apply(value.document(), value.selection(), "", value.operation());
            else selectionPatches.replace(value.document(), value.selection(), value.selectedText());
            return value;
        } catch (JsonProcessingException | IllegalArgumentException | BusinessException e) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
    }

    private TbContentEditCandidate requireEditCandidate(WorkspaceRequestContext context, Long id, boolean lock) {
        if (id == null || id <= 0) throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        var row = editCandidates.find(context.getWorkspaceId(), id, lock);
        if (row == null) throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        return row;
    }

    private ContentEditCandidateDTO editCandidate(WorkspaceRequestContext context, TbContentEditCandidate row) {
        var input = requireEditInput(context, row.getEditInputId());
        if (!Objects.equals(row.getWorkspaceId(), input.getWorkspaceId())
                || !Objects.equals(row.getCreateUserId(), input.getCreateUserId())) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
        requireEditJob(context, row);
        var document = documentService.read(row.getDocumentJson(), row.getDocumentHash());
        var frozen = readEditInput(input);
        if (document.contentType() != CreationContentTypeEnum.ARTICLE
                || !Objects.equals(document.title(), frozen.document().title())
                || !Objects.equals(document.summary(), frozen.document().summary())
                || !Objects.equals(document.media(), frozen.document().media())) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
        return new ContentEditCandidateDTO(row.getId(), row.getEditInputId(), row.getJobId(),
                row.getDocumentHash(), document, row.getAdoptedBodyId());
    }

    private void requireEditJob(WorkspaceRequestContext context, TbContentEditCandidate row) {
        var job = jobService.findJobRef(row.getJobId());
        var input = requireEditInput(context, row.getEditInputId());
        if (job == null || !Objects.equals(job.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(job.userId(), input.getCreateUserId())
                || !Objects.equals(job.commandId(), input.getCommandId())
                || (readEditInput(input).deviceEdit() ? !JobService.ASSISTANT_JOB.equals(job.type())
                    || !Objects.equals(context.getOperatorUserId(), input.getCreateUserId())
                    : !BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue().equals(job.type()))
                || !JobCompletionStatusEnum.COMPLETED.getValue().equals(job.status())) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID, "原编辑任务尚未成功完成");
        }
    }

    private ContentEditCandidateDTO replayEditCandidate(TbContentEditCandidate row,
            Long jobId, String json) {
        if (row == null || !Objects.equals(row.getJobId(), jobId)
                || !Objects.equals(row.getDocumentHash(), documentService.hash(json))
                || !Objects.equals(row.getDocumentJson(), json)) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        return new ContentEditCandidateDTO(row.getId(), row.getEditInputId(), row.getJobId(),
                row.getDocumentHash(), documentService.read(row.getDocumentJson(), row.getDocumentHash()),
                row.getAdoptedBodyId());
    }

    /**
     * 以作品头和工作行双 CAS 完整替换工作稿；同内容无变化时不额外写版本。
     *
     * @param context 当前明确空间及操作者
     * @param form 原指针、两个 CAS 与完整正文
     * @return 当前状态；仅紧邻相同保存允许重放，不覆盖更晚人工编辑
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ContentRevisionWorkspaceDTO save(WorkspaceRequestContext context, ContentRevisionSaveForm form) {
        requireForm(context, form, form == null ? null : form.workspaceId());
        var document = documentService.validateCreationTarget(form.document());
        var item = requireItem(context, form.contentItemId(), true);
        var body = requireBody(context, item, form.contentBodyId());
        requireWorking(item, body);
        requireType(item, document);
        if (!Objects.equals(body.getSchemaVersion(), document.schemaVersion())) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID, "正文格式变更请先检查转换预览，不能通过普通保存覆盖原稿");
        }
        mediaService.validate(context, document);
        String json = documentService.encode(document);
        String hash = documentService.hash(json);
        boolean same = Objects.equals(body.getBodyHash(), hash);
        if (same && incrementMatches(form.expectedVersion(), item.getVersion())
                && incrementMatches(form.expectedBodyVersion(), body.getVersion())) {
            return workspaceSnapshot(context, item);
        }
        requireVersion(item.getVersion(), form.expectedVersion());
        requireVersion(body.getVersion(), form.expectedBodyVersion());
        if (same) {
            return workspaceSnapshot(context, item);
        }
        if (document.contentType() == CreationContentTypeEnum.ARTICLE) {
            // 已存原稿可归档，即使本次编辑正是为了移除已失效的素材。恢复时仍校验新工作稿的素材。
            var history = allocateBody(context, item, snapshot(item, body).document(), body.getId(), body.getBriefVersionId());
            history.setStatus(ContentRevisionStatusEnum.SUPERSEDED.getValue());
            bodyMapper.insertRevision(history);
        }
        updateDocument(body, document, json, hash, context.getOperatorUserId());
        if (bodyMapper.updateWorkingRevision(body, form.expectedBodyVersion(), ContentRevisionStatusEnum.WORKING.getValue()) != 1) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        item.setTitle(document.title());
        item.setSummary(document.summary());
        advanceHead(context, item);
        audit(context, item, body, SAVE_ACTION);
        return workspaceSnapshot(context, item);
    }

    /**
     * 明确升级正文格式并新建工作行，原字节/摘要保留为历史工作稿。
     *
     * @param context 当前明确空间与内容读写成员
     * @param form 用户明确确认的目标正文及原工作行双 CAS/hash
     * @return 新工作稿；仅紧邻相同转换可重放，不自动采用模型、调用外部服务或发送
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ContentRevisionWorkspaceDTO convert(WorkspaceRequestContext context, ContentRevisionConvertForm form) {
        requireForm(context, form, form == null ? null : form.workspaceId());
        var document = documentService.validateCreationTarget(form.document());
        if (!List.of(ContentDocumentService.RICH_SCHEMA_VERSION, ContentDocumentService.MEDIA_SCHEMA_VERSION)
                .contains(document.schemaVersion()) || !document.media().isEmpty()) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        var item = requireItem(context, form.contentItemId(), true);
        var source = requireBody(context, item, form.contentBodyId());
        requireType(item, document);
        boolean fromMarkdown = Objects.equals(source.getSchemaVersion(), ContentDocumentService.SCHEMA_VERSION);
        boolean fromRich = Objects.equals(source.getSchemaVersion(), ContentDocumentService.RICH_SCHEMA_VERSION)
                && Objects.equals(document.schemaVersion(), ContentDocumentService.MEDIA_SCHEMA_VERSION);
        if ((!fromMarkdown && !fromRich)
                || !Objects.equals(source.getBodyHash(), form.expectedBodyHash())
                || !Objects.equals(source.getTitle(), document.title())
                || !Objects.equals(source.getSummary(), document.summary())
                || fromRich && !Objects.equals(snapshot(item, source).document().richText(), document.richText())) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        if (ContentRevisionStatusEnum.SUPERSEDED.getValue().equals(source.getStatus()) && item.getWorkingBodyId() != null) {
            var current = requireBody(context, item, item.getWorkingBodyId());
            if (incrementMatches(form.expectedVersion(), item.getVersion())
                    && incrementMatches(form.expectedBodyVersion(), source.getVersion())
                    && Objects.equals(current.getVersion(), 0L) && Objects.equals(current.getBaseBodyId(), source.getId())
                    && Objects.equals(current.getBodyHash(), documentService.hash(documentService.encode(document)))) {
                return workspaceSnapshot(context, item);
            }
        }
        requireWorking(item, source);
        requireVersion(item.getVersion(), form.expectedVersion());
        requireVersion(source.getVersion(), form.expectedBodyVersion());
        source.setUpdateUserId(context.getOperatorUserId());
        if (bodyMapper.retireWorkingRevision(source, ContentRevisionStatusEnum.WORKING.getValue(),
                ContentRevisionStatusEnum.SUPERSEDED.getValue()) != 1) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        var body = newBody(context, item, document, source.getId(), source.getBriefVersionId());
        bodyMapper.insertRevision(body);
        item.setWorkingBodyId(body.getId());
        advanceHead(context, item);
        audit(context, item, body, CONVERT_ACTION);
        return workspaceSnapshot(context, item);
    }

    /**
     * 将精确工作行冻结为不可变正文，原行 ID 和首次 CAS 使相同冻结可重复读取。
     *
     * @param context 当前内容读写成员；不是费用或平台发送确认
     * @param form 原头/正文 CAS 及用户查看的 bodyHash
     * @return 原冻结行；重放不改变当前工作指针或更晚版本
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ContentRevisionDTO freeze(WorkspaceRequestContext context, ContentRevisionFreezeForm form) {
        requireForm(context, form, form == null ? null : form.workspaceId());
        var item = requireItem(context, form.contentItemId(), true);
        var body = requireBody(context, item, form.contentBodyId());
        if (!Objects.equals(body.getBodyHash(), form.expectedBodyHash())) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        if (ContentRevisionStatusEnum.FROZEN.getValue().equals(body.getStatus())) {
            if (Objects.equals(body.getFrozenFromItemVersion(), form.expectedVersion())
                    && incrementMatches(form.expectedBodyVersion(), body.getVersion())) {
                return snapshot(item, body);
            }
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        requireWorking(item, body);
        requireVersion(item.getVersion(), form.expectedVersion());
        requireVersion(body.getVersion(), form.expectedBodyVersion());
        var document = documentService.validateCreationTarget(snapshot(item, body).document(), true);
        mediaService.validate(context, document);
        if (bodyMapper.freezeRevision(context.getWorkspaceId(), item.getId(), body.getId(), form.expectedBodyVersion(),
                form.expectedVersion(), form.expectedBodyHash(), context.getOperatorUserId(),
                ContentRevisionStatusEnum.WORKING.getValue(), ContentRevisionStatusEnum.FROZEN.getValue()) != 1) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        item.setWorkingBodyId(null);
        item.setFrozenBodyId(body.getId());
        advanceHead(context, item);
        audit(context, item, body, FREEZE_ACTION);
        return snapshot(item, requireBody(context, item, body.getId()));
    }

    /**
     * 从本作品任一冻结正文创建新工作行；不原位解冻，也不覆盖未处理的工作副本。
     *
     * @param context 当前内容读写成员
     * @param form 当前头 CAS 与原不可变正文 ID
     * @return 新工作稿；原冻结指针和分发身份保留
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ContentRevisionWorkspaceDTO reopen(WorkspaceRequestContext context, ContentRevisionReopenForm form) {
        requireForm(context, form, form == null ? null : form.workspaceId());
        var item = requireItem(context, form.contentItemId(), true);
        if (item.getWorkingBodyId() != null) {
            var working = requireBody(context, item, item.getWorkingBodyId());
            requireWorking(item, working);
            if (incrementMatches(form.expectedVersion(), item.getVersion())
                    && Objects.equals(working.getVersion(), 0L) && Objects.equals(working.getBaseBodyId(), form.sourceBodyId())) {
                return workspaceSnapshot(context, item);
            }
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT, "当前已有工作稿，请先保存并冻结后再选择历史版本");
        }
        requireVersion(item.getVersion(), form.expectedVersion());
        var source = requireBody(context, item, form.sourceBodyId());
        requireFrozen(source);
        var body = newBody(context, item, snapshot(item, source).document(), source.getId(), source.getBriefVersionId());
        bodyMapper.insertRevision(body);
        item.setWorkingBodyId(body.getId());
        item.setTitle(body.getTitle());
        item.setSummary(body.getSummary());
        advanceHead(context, item);
        audit(context, item, body, REOPEN_ACTION);
        return workspaceSnapshot(context, item);
    }

    /**
     * 复制本空间冻结正文或生成候选为新作品；复制关系与分发身份在同一事务持久化。
     *
     * @param context 当前内容读写成员
     * @param form 原不可变正文和永久创建幂等键
     * @return 原或新复制作品的当前状态，不产生新的同平台发送资格
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ContentRevisionWorkspaceDTO copy(WorkspaceRequestContext context, ContentRevisionCopyForm form) {
        requireForm(context, form, form == null ? null : form.workspaceId());
        String requestHash = documentService.hash(documentService.encode(new CopyIdentity(COPY_ACTION, form)));
        var previous = findRequest(context, form.requestId());
        if (previous != null) {
            return replay(context, previous, requestHash);
        }
        var sourceRow = findBody(context, form.sourceBodyId());
        var sourceItem = requireItem(context, sourceRow.getContentItemId(), true);
        var source = requireBody(context, sourceItem, sourceRow.getId());
        requireCopyable(source);
        var document = snapshot(sourceItem, source).document();
        var item = newItem(context, form.requestId(), requestHash, sourceItem.getBriefId(), sourceItem.getPlatformAccountId(),
                sourceItem.getCreationSceneKey(), document, sourceItem.getDistributionIdentity());
        var body = newBody(context, item, document, source.getId(), source.getBriefVersionId());
        item.setWorkingBodyId(body.getId());
        if (itemMapper.insertRevisionIfAbsent(item) != 1) {
            return replay(context, findRequest(context, form.requestId()), requestHash);
        }
        bodyMapper.insertRevision(body);
        insertCopyRelation(context, sourceItem, item, JsonPayloads.objectNode().put("sourceBodyId", source.getId().toString())
                .put("sourceBodyHash", source.getBodyHash()).toString());
        audit(context, item, body, COPY_ACTION);
        return workspaceSnapshot(context, item);
    }

    /**
     * 将完整本地稿另存为新作品，保留原作品与分发身份，原作品可能已被他人保存或冻结。
     *
     * @param context 当前空间和内容读写成员，有图片时素材 Owner 继续核对权限/证据
     * @param form 原作品、原永久键及用户明确选择的本地正文；不传可信分发身份或伪造基线摘要
     * @return 原或新副本当前状态；不修改原正文，不创建模型/平台任务，不产生新的分发资格
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ContentRevisionWorkspaceDTO copyDraft(WorkspaceRequestContext context, ContentRevisionCopyDraftForm form) {
        requireForm(context, form, form == null ? null : form.workspaceId());
        var document = documentService.validateCreationTarget(form.document());
        String requestHash = documentService.hash(documentService.encode(new CopyDraftIdentity(COPY_DRAFT_ACTION, form)));
        var previous = findRequest(context, form.requestId());
        if (previous != null) {
            return replay(context, previous, requestHash);
        }
        var sourceItem = requireItem(context, form.sourceContentItemId(), true);
        requireType(sourceItem, document);
        var item = newItem(context, form.requestId(), requestHash, sourceItem.getBriefId(),
                sourceItem.getPlatformAccountId(), sourceItem.getCreationSceneKey(), document, sourceItem.getDistributionIdentity());
        // 本地修改不等于任何冻结行的原内容，不能把可变工作行填为不可变基线。
        var body = newBody(context, item, document, null, null);
        item.setWorkingBodyId(body.getId());
        if (itemMapper.insertRevisionIfAbsent(item) != 1) {
            return replay(context, findRequest(context, form.requestId()), requestHash);
        }
        bodyMapper.insertRevision(body);
        insertCopyRelation(context, sourceItem, item, JsonPayloads.objectNode().put("origin", LOCAL_DRAFT_COPY_ORIGIN)
                .put("copiedDocumentHash", body.getBodyHash()).toString());
        audit(context, item, body, COPY_DRAFT_ACTION);
        return workspaceSnapshot(context, item);
    }

    /** 在调用方事务内保存复制关系，审计摘要不携带完整本地稿。 */
    private void insertCopyRelation(WorkspaceRequestContext context, TbContentItem sourceItem,
                                    TbContentItem item, String evidence) {
        var relation = new TbContentRelation();
        relation.setWorkspaceId(context.getWorkspaceId());
        relation.setSourceContentItemId(sourceItem.getId());
        relation.setTargetContentItemId(item.getId());
        relation.setRelationType(COPY_RELATION);
        relation.setRelationJson(evidence);
        relation.setStatus(RELATION_STATUS);
        relation.setMetaJson(EMPTY_OBJECT);
        relation.setCreateUserId(context.getOperatorUserId());
        relation.setUpdateUserId(context.getOperatorUserId());
        relationMapper.insert(relation);
    }

    /**
     * 检查生成启动所依据的工作稿，调用方事务内锁头，不改变工作内容。
     *
     * @param context 当前空间与原始操作者
     * @param request 原生成基线
     * @param input 原不可变输入，不能换用最新 Brief
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void requireGenerationBase(WorkspaceRequestContext context, CreativeGenerationRequestDTO request, CreativeFrozenInputDTO input) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        var item = requireItem(context, request.contentItemId(), true);
        var body = requireBody(context, item, request.baseBodyId());
        requireWorking(item, body);
        if (!Objects.equals(item.getBriefId(), input.briefId()) || !Objects.equals(item.getVersion(), request.baseItemVersion())
                || !Objects.equals(body.getVersion(), request.baseBodyVersion()) || !Objects.equals(body.getBodyHash(), request.baseBodyHash())
                || !Objects.equals(item.getPlatformAccountId(), input.input().accountId())
                || !Objects.equals(item.getContentType(), input.input().contentType().getValue())
                || !Objects.equals(item.getPresentationSubtype(), input.input().presentationSubtype())) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
    }

    /**
     * 保存已通过输出校验的独立候选；调用方必须先持有有效 Job 租约锁，与 Job 终态同事务。
     *
     * @param context 当前内容写入身份
     * @param lease 真实 Worker 身份，候选 Owner 再次核实租约，调用方先按 Job/预算顺序加锁
     * @param input 原不可变输入
     * @param document 生成结果校验器输出
     * @param provenance 原任务、输入、工作基线与模型核实说明
     * @return 新候选行；不因人工稿已变化而覆盖或丢掉候选
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public ContentRevisionDTO appendCandidate(WorkspaceRequestContext context, JobExecutionLeaseDTO lease, CreativeFrozenInputDTO input,
            ContentDocumentDTO document, CreativeCandidateProvenanceDTO provenance) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        jobService.requireExecutionLease(lease, false);
        if (!ContentJobTypeEnum.isGeneration(lease.jobType()) || provenance == null
                || !validator.validate(provenance).isEmpty() || input == null
                || !Objects.equals(lease.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(lease.operatorUserId(), context.getOperatorUserId())
                || !Objects.equals(input.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(lease.commandId(), provenance.commandId()) || !Objects.equals(lease.jobId(), provenance.jobId())) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
        documentService.validate(document, true);
        var item = requireItem(context, provenance.request().contentItemId(), true);
        requireType(item, document);
        if (!Objects.equals(item.getBriefId(), input.briefId())
                || !Objects.equals(item.getPlatformAccountId(), input.input().accountId())) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
        requireBody(context, item, provenance.request().baseBodyId());
        String generationJson = documentService.encode(provenance);
        String generationHash = documentService.hash(generationJson);
        documentService.readGeneration(generationJson, generationHash);
        var previous = bodyMapper.selectOne(Wrappers.<TbContentBody>lambdaQuery()
                .eq(TbContentBody::getWorkspaceId, context.getWorkspaceId()).eq(TbContentBody::getGenerationJobId, provenance.jobId()));
        if (previous != null) {
            if (!Objects.equals(previous.getGenerationHash(), generationHash)
                    || !Objects.equals(previous.getBodyHash(), documentService.hash(documentService.encode(document)))) {
                throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
            }
            return snapshot(item, previous);
        }
        var body = newBody(context, item, document, provenance.request().baseBodyId(), provenance.request().briefVersionId());
        body.setStatus(ContentRevisionStatusEnum.CANDIDATE.getValue());
        body.setGenerationJobId(provenance.jobId());
        body.setGenerationJson(generationJson);
        body.setGenerationHash(generationHash);
        bodyMapper.insertRevision(body);
        advanceHead(context, item);
        audit(context, item, body, CANDIDATE_ACTION);
        return snapshot(item, body);
    }

    /** 整稿修订候选沿用正文版本存储；单独记录真实修订基线，不伪造 Brief 生成归因。 */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public ContentRevisionDTO appendWorkbenchCandidate(WorkspaceRequestContext context, JobExecutionLeaseDTO lease,
            ContentWorkbenchReviewForm base, ContentDocumentDTO document) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        jobService.requireExecutionLease(lease, false);
        if (!BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue().equals(lease.jobType())
                || !Objects.equals(lease.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(lease.operatorUserId(), context.getOperatorUserId())
                || !Objects.equals(base.workspaceId(), context.getWorkspaceId()) || !"humanize".equals(base.operation())) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        documentService.validate(document, true);
        var item = requireItem(context, base.contentItemId(), true);
        requireType(item, document);
        var original = requireBody(context, item, base.contentBodyId());
        var previous = bodyMapper.selectOne(Wrappers.<TbContentBody>lambdaQuery()
                .eq(TbContentBody::getWorkspaceId, context.getWorkspaceId()).eq(TbContentBody::getGenerationJobId, lease.jobId()));
        if (previous != null) {
            var previousBase = workbenchCandidateBase(previous);
            if (!Objects.equals(previous.getBodyHash(), documentService.hash(documentService.encode(document)))
                    || !Objects.equals(previous.getContentItemId(), item.getId()) || previousBase == null
                    || !Objects.equals(previousBase.jobId(), lease.jobId()) || !Objects.equals(previousBase.commandId(), lease.commandId())
                    || !Objects.equals(previousBase.baseBodyId(), base.contentBodyId())
                    || !Objects.equals(previousBase.baseBodyVersion(), base.expectedBodyVersion())
                    || !Objects.equals(previousBase.baseBodyHash(), base.expectedBodyHash()))
                throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
            return snapshot(item, previous);
        }
        var body = newBody(context, item, document, original.getId(), original.getBriefVersionId());
        body.setStatus(ContentRevisionStatusEnum.CANDIDATE.getValue());
        body.setGenerationJobId(lease.jobId());
        var origin = JsonPayloads.objectNode().put("schemaVersion", 1).put("jobId", lease.jobId().toString())
                .put("commandId", lease.commandId().toString()).put("baseBodyId", base.contentBodyId().toString())
                .put("baseBodyVersion", base.expectedBodyVersion().toString()).put("baseBodyHash", base.expectedBodyHash());
        body.setMetaJson(JsonPayloads.objectNode().set("workbenchReview", origin).toString());
        bodyMapper.insertRevision(body);
        advanceHead(context, item);
        audit(context, item, body, CANDIDATE_ACTION);
        return snapshot(item, body);
    }

    /**
     * 将明确候选采用为新工作行，只在原工作内容未变时替换当前工作指针。
     *
     * @param context 当前内容读写成员
     * @param form 当前头 CAS 和已查看候选；冲突时可另行复制候选，不能强制覆盖
     * @return 新工作稿；原候选不改写，原工作行保留为 superseded
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ContentRevisionWorkspaceDTO adopt(WorkspaceRequestContext context, ContentRevisionAdoptForm form) {
        requireForm(context, form, form == null ? null : form.workspaceId());
        var item = requireItem(context, form.contentItemId(), true);
        var candidate = requireBody(context, item, form.candidateBodyId());
        if (!ContentRevisionStatusEnum.CANDIDATE.getValue().equals(candidate.getStatus())
                || !Objects.equals(candidate.getBodyHash(), form.expectedBodyHash())) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        if (item.getWorkingBodyId() == null) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT, "当前工作稿已冻结，候选已保留，可复制为另一份作品");
        }
        var current = requireBody(context, item, item.getWorkingBodyId());
        requireWorking(item, current);
        if (incrementMatches(form.expectedVersion(), item.getVersion()) && Objects.equals(current.getVersion(), 0L)
                && Objects.equals(current.getBaseBodyId(), candidate.getId())) {
            return workspaceSnapshot(context, item);
        }
        requireVersion(item.getVersion(), form.expectedVersion());
        var snapshot = snapshot(item, candidate);
        var reviewBase = workbenchCandidateBase(candidate);
        Long baseId = reviewBase == null ? snapshot.generation().request().baseBodyId() : reviewBase.baseBodyId();
        Long baseVersion = reviewBase == null ? snapshot.generation().request().baseBodyVersion() : reviewBase.baseBodyVersion();
        String baseHash = reviewBase == null ? snapshot.generation().request().baseBodyHash() : reviewBase.baseBodyHash();
        if (!Objects.equals(current.getId(), baseId) || !Objects.equals(current.getVersion(), baseVersion)
                || !Objects.equals(current.getBodyHash(), baseHash)) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT, "生成期间工作稿已改变，候选已保留，可复制为另一份作品");
        }
        current.setUpdateUserId(context.getOperatorUserId());
        if (bodyMapper.retireWorkingRevision(current, ContentRevisionStatusEnum.WORKING.getValue(),
                ContentRevisionStatusEnum.SUPERSEDED.getValue()) != 1) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        var body = newBody(context, item, snapshot.document(), candidate.getId(), candidate.getBriefVersionId());
        bodyMapper.insertRevision(body);
        item.setWorkingBodyId(body.getId());
        item.setTitle(body.getTitle());
        item.setSummary(body.getSummary());
        advanceHead(context, item);
        audit(context, item, body, ADOPT_ACTION);
        return workspaceSnapshot(context, item);
    }

    /**
     * 读取精确正文版本，不使用“最近正文”替代，不修改历史载荷。
     *
     * @param context 当前明确空间与成员
     * @param contentBodyId 正文 ID
     * @return 具有原状态、CAS、摘要和中立内容的正文事实
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ContentRevisionDTO detail(WorkspaceRequestContext context, Long contentBodyId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        var body = findBody(context, contentBodyId);
        return snapshot(requireItem(context, body.getContentItemId(), false), body);
    }

    /**
     * 向发布 Owner 提供精确冻结引用，校验正文原摘要和当前素材归属，不改写作品。
     *
     * @param context 当前空间和内容读取成员
     * @param contentBodyId 已冻结正文，不使用当前工作指针或最近版本替代
     * @return 经过结构与素材检查的引用；不是平台准备就绪或发送授权
     */
    @Transactional(readOnly = true)
    public ContentFrozenReferenceDTO frozenReference(
            WorkspaceRequestContext context, Long contentBodyId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        var body = findBody(context, contentBodyId);
        var item = requireItem(context, body.getContentItemId(), false);
        requireFrozen(body);
        var revision = snapshot(item, body);
        mediaService.validate(context, revision.document());
        return new ContentFrozenReferenceDTO(item.getWorkspaceId(),
                item.getId(), body.getId(), body.getBodyHash(), item.getDistributionIdentity(),
                revision.document().contentType(), revision.document().presentationSubtype());
    }

    /**
     * 向发布准备提供精确冻结的中立正文；返回原文档而非可变作品头或客户端提交的字段。
     *
     * @param context 当前空间和内容读取成员
     * @param contentBodyId 发布计划锁定的正文 ID
     * @return 经正文摘要、冻结状态及素材证据核验的文档
     */
    @Transactional(readOnly = true)
    public ContentDocumentDTO frozenDocument(WorkspaceRequestContext context, Long contentBodyId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        var body = findBody(context, contentBodyId);
        var item = requireItem(context, body.getContentItemId(), false);
        requireFrozen(body);
        var document = snapshot(item, body).document();
        mediaService.validate(context, document);
        return document;
    }

    /**
     * 按业务版本号倒序物理分页，不查询大正文、原 Prompt 或整个历史集合。
     *
     * @param context 当前内容读取成员
     * @param contentItemId 明确作品
     * @param page 页码，从 1 开始
     * @param size 每页 1～50 条
     * @return 轻量版本目录
     */
    public PageResponseVO<ContentRevisionSummaryDTO> list(WorkspaceRequestContext context, Long contentItemId, int page, int size, boolean historyOnly) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        requireItem(context, contentItemId, false);
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var result = bodyMapper.selectPage(new Page<>(page, size), Wrappers.<TbContentBody>lambdaQuery()
                .select(TbContentBody::getId, TbContentBody::getContentItemId, TbContentBody::getVersionNo,
                        TbContentBody::getVersion, TbContentBody::getStatus, TbContentBody::getTitle,
                        TbContentBody::getBodyHash, TbContentBody::getBriefVersionId, TbContentBody::getBaseBodyId, TbContentBody::getUpdateTime)
                .eq(historyOnly, TbContentBody::getStatus, ContentRevisionStatusEnum.SUPERSEDED.getValue())
                .eq(TbContentBody::getWorkspaceId, context.getWorkspaceId()).eq(TbContentBody::getContentItemId, contentItemId)
                .in(TbContentBody::getSchemaVersion, ContentDocumentService.SCHEMA_VERSION,
                        ContentDocumentService.RICH_SCHEMA_VERSION, ContentDocumentService.MEDIA_SCHEMA_VERSION,
                        ContentDocumentService.IMAGE_SCHEMA_VERSION, ContentDocumentService.VIDEO_SCHEMA_VERSION,
                        ContentDocumentService.AUDIO_SCHEMA_VERSION)
                .orderByDesc(TbContentBody::getVersionNo));
        return new PageResponseVO<>(result.getRecords().stream().map(body -> new ContentRevisionSummaryDTO(body.getId(),
                body.getContentItemId(), body.getVersionNo(), body.getVersion(), status(body.getStatus()), body.getTitle(),
                body.getBodyHash(), body.getBriefVersionId(), body.getBaseBodyId(), body.getUpdateTime())).toList(), result.getTotal());
    }

    private TbContentItem newItem(WorkspaceRequestContext context, String requestId, String requestHash, Long briefId,
                                  Long accountId, String creationSceneKey, ContentDocumentDTO document, Long distributionIdentity) {
        var item = new TbContentItem();
        item.setId(identifierGenerator.nextId(item).longValue());
        item.setWorkspaceId(context.getWorkspaceId());
        item.setPlatformAccountId(accountId);
        item.setCreationSceneKey(creationSceneKey);
        item.setRevisionSchemaVersion(ContentDocumentService.SCHEMA_VERSION);
        item.setBriefId(briefId);
        item.setContentType(document.contentType().getValue());
        item.setPresentationSubtype(document.presentationSubtype());
        item.setDistributionIdentity(distributionIdentity == null ? item.getId() : distributionIdentity);
        item.setNextVersionNo(1);
        item.setVersion(0L);
        item.setTitle(document.title());
        item.setSummary(document.summary());
        item.setStatus(ITEM_STATUS);
        item.setSourceType(ITEM_SOURCE);
        item.setSourceJson(EMPTY_OBJECT);
        item.setMetaJson(EMPTY_OBJECT);
        item.setCreationRequestId(requestId);
        item.setCreationRequestHash(requestHash);
        item.setCreateUserId(context.getOperatorUserId());
        item.setUpdateUserId(context.getOperatorUserId());
        return item;
    }

    /** 调用方持有原作品头锁，或正在创建尚未可见的新作品。 */
    private TbContentBody newBody(WorkspaceRequestContext context, TbContentItem item, ContentDocumentDTO document,
                                  Long baseBodyId, Long briefVersionId) {
        documentService.validate(document, false);
        mediaService.validate(context, document);
        return allocateBody(context, item, document, baseBodyId, briefVersionId);
    }

    private TbContentBody allocateBody(WorkspaceRequestContext context, TbContentItem item, ContentDocumentDTO document,
                                       Long baseBodyId, Long briefVersionId) {
        Integer next = item.getNextVersionNo();
        if (next == null || next < 1 || next == Integer.MAX_VALUE) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        var body = new TbContentBody();
        body.setId(identifierGenerator.nextId(body).longValue());
        body.setWorkspaceId(context.getWorkspaceId());
        body.setContentItemId(item.getId());
        body.setSchemaVersion(document.schemaVersion());
        body.setBodyType(ContentService.BODY_TYPE_PRIMARY);
        body.setContentFormat(documentService.contentFormat(document));
        body.setVersionNo(next);
        body.setVersion(0L);
        body.setStatus(ContentRevisionStatusEnum.WORKING.getValue());
        body.setBaseBodyId(baseBodyId);
        body.setBriefVersionId(briefVersionId);
        body.setHtmlContent("");
        body.setCaption("");
        body.setTagsJson(EMPTY_ARRAY);
        body.setPlanJson(EMPTY_OBJECT);
        body.setMetaJson(EMPTY_OBJECT);
        body.setCreateUserId(context.getOperatorUserId());
        String json = documentService.encode(document);
        updateDocument(body, document, json, documentService.hash(json), context.getOperatorUserId());
        item.setNextVersionNo(next + 1);
        return body;
    }

    private void updateDocument(TbContentBody body, ContentDocumentDTO document, String json, String hash, Long operatorUserId) {
        body.setTitle(document.title());
        body.setSummary(document.summary());
        body.setMarkdownContent(document.markdown());
        body.setPayloadJson(json);
        body.setBodyHash(hash);
        body.setMediaManifestJson(documentService.encode(mediaManifest(document)));
        body.setUpdateUserId(operatorUserId);
    }

    private void advanceHead(WorkspaceRequestContext context, TbContentItem item) {
        Long expected = item.getVersion();
        requireVersion(expected, expected);
        item.setUpdateUserId(context.getOperatorUserId());
        if (itemMapper.updateRevisionHead(item, expected) != 1) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        item.setVersion(expected + 1);
    }

    private ContentRevisionWorkspaceDTO workspaceSnapshot(WorkspaceRequestContext context, TbContentItem item) {
        validateItem(item);
        var working = item.getWorkingBodyId() == null ? null : requireBody(context, item, item.getWorkingBodyId());
        if (working != null) {
            requireWorking(item, working);
        }
        if (item.getFrozenBodyId() != null) {
            requireFrozen(requireBody(context, item, item.getFrozenBodyId()));
        }
        return new ContentRevisionWorkspaceDTO(item.getId(), item.getWorkspaceId(), item.getVersion(), item.getBriefId(),
                Arrays.stream(CreationContentTypeEnum.values())
                        .filter(value -> value.getValue().equals(item.getContentType()))
                        .findFirst()
                        .orElseThrow(() -> new BusinessException(Code.CONTENT_REVISION_DATA_INVALID)),
                item.getPresentationSubtype(), item.getDistributionIdentity(),
                working == null ? null : snapshot(item, working), item.getFrozenBodyId());
    }

    private ContentRevisionDTO snapshot(TbContentItem item, TbContentBody body) {
        var document = documentService.read(body.getPayloadJson(), body.getBodyHash());
        requireType(item, document);
        var state = status(body.getStatus());
        if (!Objects.equals(body.getWorkspaceId(), item.getWorkspaceId()) || !Objects.equals(body.getContentItemId(), item.getId())
                || !Objects.equals(body.getSchemaVersion(), document.schemaVersion())
                || body.getVersionNo() == null || body.getVersionNo() < 1 || body.getVersion() == null || body.getVersion() < 0
                || !Objects.equals(body.getTitle(), document.title()) || !Objects.equals(body.getSummary(), document.summary())
                || !Objects.equals(body.getMarkdownContent(), document.markdown())
                || !documentService.contentFormat(document).equals(body.getContentFormat())
                || !mediaManifestMatches(body.getMediaManifestJson(), document)
                || !ContentService.BODY_TYPE_PRIMARY.equals(body.getBodyType())
                || (state == ContentRevisionStatusEnum.FROZEN ? body.getFrozenFromItemVersion() == null
                    || body.getFrozenFromItemVersion() < 0 || body.getFrozenFromItemVersion() == Long.MAX_VALUE
                    : body.getFrozenFromItemVersion() != null)) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
        CreativeCandidateProvenanceDTO generation = null;
        var reviewBase = state == ContentRevisionStatusEnum.CANDIDATE ? workbenchCandidateBase(body) : null;
        if (state == ContentRevisionStatusEnum.CANDIDATE && reviewBase != null) {
            if (body.getGenerationJson() != null || body.getGenerationHash() != null
                    || !Objects.equals(reviewBase.jobId(), body.getGenerationJobId())
                    || !Objects.equals(reviewBase.baseBodyId(), body.getBaseBodyId())) {
                throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
            }
        } else if (state == ContentRevisionStatusEnum.CANDIDATE) {
            generation = documentService.readGeneration(body.getGenerationJson(), body.getGenerationHash());
            if (generation == null || generation.schemaVersion() != ContentDocumentService.SCHEMA_VERSION
                    || generation.request() == null || generation.request().schemaVersion() != ContentDocumentService.SCHEMA_VERSION
                    || !Objects.equals(generation.jobId(), body.getGenerationJobId()) || generation.jobId() == null || generation.jobId() <= 0
                    || generation.commandId() == null || generation.commandId() <= 0
                    || !Objects.equals(generation.request().contentItemId(), item.getId())
                    || !Objects.equals(generation.request().briefVersionId(), body.getBriefVersionId())
                    || !Objects.equals(generation.request().baseBodyId(), body.getBaseBodyId())
                    || generation.sourceThinking() == null || generation.verificationNotes() == null) {
                throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
            }
        } else if (body.getGenerationJobId() != null || body.getGenerationJson() != null || body.getGenerationHash() != null) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
        if (state == ContentRevisionStatusEnum.FROZEN || state == ContentRevisionStatusEnum.CANDIDATE) {
            documentService.validate(document, true);
        }
        return new ContentRevisionDTO(item.getId(), body.getId(), item.getWorkspaceId(), item.getPlatformAccountId(),
                item.getCreationSceneKey(),
                body.getVersionNo(), body.getVersion(),
                state, body.getBodyHash(), body.getBriefVersionId(), body.getBaseBodyId(), body.getFrozenFromItemVersion(), document, generation);
    }

    private WorkbenchCandidateBase workbenchCandidateBase(TbContentBody body) {
        var meta = JsonPayloads.parseJson(body.getMetaJson());
        if (meta == null || !meta.has("workbenchReview")) return null;
        try {
            var value = meta.get("workbenchReview");
            if (!value.isObject() || value.size() != 6 || value.path("schemaVersion").asInt() != 1)
                throw new IllegalArgumentException();
            var result = new WorkbenchCandidateBase(Long.valueOf(value.path("jobId").asText()),
                    Long.valueOf(value.path("commandId").asText()), Long.valueOf(value.path("baseBodyId").asText()),
                    Long.valueOf(value.path("baseBodyVersion").asText()), value.path("baseBodyHash").asText());
            if (result.jobId() <= 0 || result.commandId() <= 0 || result.baseBodyId() <= 0
                    || result.baseBodyVersion() < 0 || !result.baseBodyHash().matches("[a-f0-9]{64}"))
                throw new IllegalArgumentException();
            return result;
        } catch (RuntimeException exception) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
    }

    private record WorkbenchCandidateBase(Long jobId, Long commandId, Long baseBodyId, Long baseBodyVersion, String baseBodyHash) { }

    private TbContentItem requireItem(WorkspaceRequestContext context, Long id, boolean lock) {
        if (id == null || id <= 0) {
            throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        }
        var item = lock ? itemMapper.lockRevisionHead(context.getWorkspaceId(), id)
                : itemMapper.selectOne(Wrappers.<TbContentItem>lambdaQuery().eq(TbContentItem::getWorkspaceId, context.getWorkspaceId())
                    .eq(TbContentItem::getId, id));
        validateItem(item);
        return item;
    }

    private void validateItem(TbContentItem item) {
        if (item == null || item.getRevisionSchemaVersion() == null) {
            throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        }
        if (!Objects.equals(item.getRevisionSchemaVersion(), ContentDocumentService.SCHEMA_VERSION)
                || !List.of(CreationContentTypeEnum.ARTICLE.getValue(), CreationContentTypeEnum.IMAGE.getValue(),
                        CreationContentTypeEnum.VIDEO.getValue(), CreationContentTypeEnum.AUDIO.getValue())
                    .contains(item.getContentType())
                || item.getVersion() == null || item.getVersion() < 0
                || item.getDistributionIdentity() == null || item.getDistributionIdentity() <= 0
                || item.getBriefId() == null || item.getBriefId() <= 0 || item.getNextVersionNo() == null || item.getNextVersionNo() < 2
                || item.getCreationSceneKey() != null && item.getPlatformAccountId() == null
                || item.getWorkingBodyId() == null && item.getFrozenBodyId() == null) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
    }

    private TbContentBody findBody(WorkspaceRequestContext context, Long id) {
        if (id == null || id <= 0) {
            throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        }
        var body = bodyMapper.selectOne(Wrappers.<TbContentBody>lambdaQuery().eq(TbContentBody::getWorkspaceId, context.getWorkspaceId())
                .eq(TbContentBody::getId, id).isNotNull(TbContentBody::getSchemaVersion));
        if (body == null) {
            throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        }
        return body;
    }

    private TbContentBody requireBody(WorkspaceRequestContext context, TbContentItem item, Long id) {
        var body = findBody(context, id);
        if (!Objects.equals(body.getContentItemId(), item.getId())) {
            throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        }
        snapshot(item, body);
        return body;
    }

    private TbContentItem findRequest(WorkspaceRequestContext context, String requestId) {
        return itemMapper.selectOne(Wrappers.<TbContentItem>lambdaQuery().eq(TbContentItem::getWorkspaceId, context.getWorkspaceId())
                .eq(TbContentItem::getCreateUserId, context.getOperatorUserId()).eq(TbContentItem::getCreationRequestId, requestId));
    }

    /**
     * 只读定位本人的原创建或复制结果，不覆盖正文、不创建新作品。
     * @param context 当前明确空间与内容读取成员
     * @param requestId 原创建/复制键
     * @return 已提交作品 ID；空只表示此次读取未找到
     */
    public Long findCreatedId(WorkspaceRequestContext context, String requestId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (requestId == null || !requestId.matches(CreativeRecoveryService.REQUEST_KEY_PATTERN)) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        var item = itemMapper.selectOne(Wrappers.<TbContentItem>lambdaQuery().select(TbContentItem::getId)
                .eq(TbContentItem::getWorkspaceId, context.getWorkspaceId())
                .eq(TbContentItem::getCreateUserId, context.getOperatorUserId())
                .eq(TbContentItem::getCreationRequestId, requestId));
        return item == null ? null : item.getId();
    }

    private ContentRevisionWorkspaceDTO replay(WorkspaceRequestContext context, TbContentItem item, String hash) {
        if (item == null || !Objects.equals(item.getCreationRequestHash(), hash)) {
            throw new BusinessException(Code.CONTENT_REVISION_REQUEST_CONFLICT);
        }
        return workspaceSnapshot(context, requireItem(context, item.getId(), true));
    }

    private void requireType(TbContentItem item, ContentDocumentDTO document) {
        if (!Objects.equals(item.getContentType(), document.contentType().getValue())
                || !Objects.equals(item.getPresentationSubtype(), document.presentationSubtype())) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID, "不能通过正文保存改变作品的目标形式或表现子型");
        }
    }

    private Object mediaManifest(ContentDocumentDTO document) {
        return switch (document.contentType()) {
            case ARTICLE, IMAGE -> document.media();
            case VIDEO, AUDIO -> document.mediaAssets();
        };
    }

    private boolean mediaManifestMatches(String stored, ContentDocumentDTO document) {
        return Objects.equals(documentService.encode(mediaManifest(document)), stored);
    }

    private void requireWorking(TbContentItem item, TbContentBody body) {
        if (!Objects.equals(item.getWorkingBodyId(), body.getId())
                || !ContentRevisionStatusEnum.WORKING.getValue().equals(body.getStatus())) {
            throw new BusinessException(Code.CONTENT_REVISION_IMMUTABLE);
        }
    }

    private void requireFrozen(TbContentBody body) {
        if (!ContentRevisionStatusEnum.FROZEN.getValue().equals(body.getStatus())) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID, "请选择已冻结的正文版本");
        }
    }

    private void requireCopyable(TbContentBody body) {
        if (!ContentRevisionStatusEnum.FROZEN.getValue().equals(body.getStatus())
                && !ContentRevisionStatusEnum.CANDIDATE.getValue().equals(body.getStatus())) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID, "请选择已冻结正文或生成候选");
        }
    }

    private ContentRevisionStatusEnum status(String value) {
        return Arrays.stream(ContentRevisionStatusEnum.values()).filter(status -> status.getValue().equals(value)).findFirst()
                .orElseThrow(() -> new BusinessException(Code.CONTENT_REVISION_DATA_INVALID));
    }

    private void requireVersion(Long actual, Long expected) {
        if (expected == null || expected < 0 || expected == Long.MAX_VALUE || !Objects.equals(actual, expected)) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
    }

    private boolean incrementMatches(Long expected, Long actual) {
        return expected != null && expected >= 0 && expected < Long.MAX_VALUE && Objects.equals(expected + 1, actual);
    }

    private void requireForm(WorkspaceRequestContext context, Object form, Long workspaceId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (form == null || !validator.validate(form).isEmpty() || !Objects.equals(context.getWorkspaceId(), workspaceId)) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
    }

    private void requirePermission(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
    }

    private void audit(WorkspaceRequestContext context, TbContentItem item, TbContentBody body, String action) {
        auditService.recordWorkspaceAction(context, AUDIT_RESOURCE, item.getId(), action, "", item.getStatus(),
                JsonPayloads.objectNode().put("contentBodyId", body.getId().toString()).put("bodyHash", body.getBodyHash())
                    .put("versionNo", body.getVersionNo()).put("distributionIdentity", item.getDistributionIdentity().toString()));
    }

    private record CreateIdentity(String action, ContentRevisionCreateForm request) {
    }

    private record CopyIdentity(String action, ContentRevisionCopyForm request) {
    }

    private record CopyDraftIdentity(String action, ContentRevisionCopyDraftForm request) {
    }

    private record LegacyIdentity(String action, LegacyContentAdoptForm request) {
    }

    private record EditRequestIdentity(ContentEditSelectionDTO selection, String instruction,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String operation) {
    }
}
