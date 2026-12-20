package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentImageEditOperationEnum;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.common.enums.ModelSelectionReasonEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.ai.model.dto.WorkspaceImageStepInputDTO;
import com.pip.studio.module.ai.service.CreationModelSelectionService;
import com.pip.studio.module.ai.service.ManagedImageStepQuoteService;
import com.pip.studio.module.ai.service.WorkspaceImageModelInvocationService;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.content.entity.TbContentImageEditInput;
import com.pip.studio.module.content.mapper.TbContentImageEditInputMapper;
import com.pip.studio.module.content.model.dto.*;
import com.pip.studio.module.execution.model.dto.ConfirmedCreationIntentDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.model.dto.WorkspaceCreationPolicyDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Objects;

/** 单图不可变输入Owner；对象读取在事务外，冻结与确认绑定在同一短事务。 */
@Service
@RequiredArgsConstructor
public class ContentImageEditInputService {
    /** 图片编辑外层版本，与文档及模型步骤版本独立。 */
    private static final int INPUT_SCHEMA = 1;
    /** 新图片编辑只使用用户空间配置；旧版本继续按原托管账本恢复。 */
    private static final int WORKSPACE_INPUT_SCHEMA = 2;
    /** 用户原准备键，仅接受小写UUID。 */
    private static final String REQUEST_PATTERN = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}";
    /** 摘要原样小写SHA-256。 */
    private static final String HASH_PATTERN = "[a-f0-9]{64}";
    /** 沿现有模型输入文字上限，单位UTF-16单元。 */
    private static final int MAX_PROMPT_CHARS = 200_000;
    /** 原图片安全像素上限。 */
    private static final long MAX_PIXELS = 16_000_000L;

    private final TbContentImageEditInputMapper inputs;
    private final ContentRevisionService revisions;
    private final ContentImageSelectionPatchService patches;
    private final ContentDocumentService documents;
    private final ContentDocumentMediaService media;
    private final CreationModelSelectionService selections;
    private final ManagedImageStepQuoteService quotes;
    private final WorkspaceImageModelInvocationService workspaceModels;
    private final CommandService commands;
    private final CreationQuotaService quota;
    private final WorkspaceService workspaces;
    private final IdentifierGenerator identifiers;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    /**
     * 只读检查编辑结构存在；不能替代升级前完整结构检查。
     * @param context 当前有效内容读取成员
     * @return 编辑事实结构是否已安装
     */
    public boolean available(WorkspaceRequestContext context) {
        permission(context, WorkspacePermissionEnum.CONTENT_READ);
        return Boolean.TRUE.equals(inputs.schemaReady());
    }

    /** 校验用户意图并计算原规范请求摘要，不访问策略、不读取对象。 */
    public String requestHash(WorkspaceRequestContext context, ContentImageEditIntentDTO intent) {
        permission(context, WorkspacePermissionEnum.CONTENT_READ);
        permission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        validateIntent(context, intent);
        return documents.hash(documents.encode(new RequestIdentity(intent.workspaceId(), intent.selection(),
                intent.prompt(), intent.widthPx(), intent.heightPx(), intent.useSourceAsReference())));
    }

    /**
     * 按当前操作者永久原键只读恢复；逻辑删除键和不完整绑定均不允许复活。
     * @param context 当前有权读取内容的成员
     * @param requestId 原准备UUID
     * @return 原冻结输入；未观察到为null，不表示请求失败
     */
    @Transactional(readOnly = true)
    public ContentImageEditInputSnapshotDTO findByRequest(WorkspaceRequestContext context, String requestId) {
        permission(context, WorkspacePermissionEnum.CONTENT_READ);
        requireRequest(requestId);
        var row = inputs.findRetainedRequest(context.getWorkspaceId(), context.getOperatorUserId(), requestId);
        return row == null ? null : readRow(context, row, true);
    }

    /** 按精确输入身份读回，不能读取其他操作者的冻结原文。 */
    @Transactional(readOnly = true)
    public ContentImageEditInputSnapshotDTO read(WorkspaceRequestContext context, Long inputId) {
        permission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (inputId == null || inputId <= 0) throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        var row = inputs.find(context.getWorkspaceId(), inputId);
        if (row == null) throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        return readRow(context, row, true);
    }

    /**
     * 在事务外读取精确基线并按成员所选来源冻结图片配置，托管步骤保留原报价确认。
     * @param context 原空间和操作者
     * @param intent 已规范校验的单图意图
     * @return 待短事务再次核验的冻结输入
     */
    @Transactional(propagation = Propagation.NEVER)
    public ContentImageEditFrozenInputDTO compile(WorkspaceRequestContext context, ContentImageEditIntentDTO intent) {
        requestHash(context, intent);
        var selection = intent.selection();
        var workspace = revisions.workspace(context, selection.contentItemId());
        var base = workspace.working();
        if (base == null || !Objects.equals(workspace.version(), selection.expectedItemVersion())
                || !Objects.equals(base.contentBodyId(), selection.contentBodyId())
                || !Objects.equals(base.bodyVersion(), selection.expectedBodyVersion())
                || !Objects.equals(base.bodyHash(), selection.expectedBodyHash())) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        patches.validateTarget(base.document(), selection.target());
        media.validate(context, base.document());
        if (Boolean.TRUE.equals(intent.useSourceAsReference())) {
            throw new BusinessException(Code.MODEL_SELECTION_INVALID, "当前自带图片模型仅支持文字生图，不能忽略原图进行参考创作。");
        }
        var model = selections.selected(context, CreationModelRoleEnum.IMAGE);
        if (model == null || model.reason() != ModelSelectionReasonEnum.CONFIGURED)
            throw new BusinessException(Code.IMAGE_MODEL_CONFIG_INVALID, "请先在当前工作空间的设置中配置默认图片模型。");
        if (model.source() == com.pip.studio.common.enums.CreationModelSourceEnum.MANAGED) {
            var managed = new com.pip.studio.module.ai.model.dto.ManagedImageStepInputDTO(1,
                    model.configurationId(),model.configurationHash(),intent.prompt(),intent.widthPx()+"x"+intent.heightPx());
            var quote = quotes.quote(context,managed);
            var frozen = new ContentImageEditFrozenInputDTO(INPUT_SCHEMA,context.getWorkspaceId(),selection.contentItemId(),
                    selection.contentBodyId(),selection.expectedItemVersion(),selection.expectedBodyVersion(),
                    selection.expectedBodyHash(),base.document(),selection.target(),intent.prompt(),intent.widthPx(),
                    intent.heightPx(),false,managed,quote.inputHash(),quote.maximumQuotaUnits());
            validateFrozen(frozen);
            return frozen;
        }
        var step = new WorkspaceImageStepInputDTO(1, model, intent.prompt(), intent.widthPx() + "x" + intent.heightPx());
        var frozen = new ContentImageEditFrozenInputDTO(WORKSPACE_INPUT_SCHEMA, context.getWorkspaceId(), selection.contentItemId(),
                selection.contentBodyId(), selection.expectedItemVersion(), selection.expectedBodyVersion(),
                selection.expectedBodyHash(), base.document(), selection.target(), intent.prompt(), intent.widthPx(),
                intent.heightPx(), false, null, workspaceModels.inputHash(step), null, step);
        validateFrozen(frozen);
        return frozen;
    }

    /**
     * P3持原事务冻结输入并绑定唯一Command；并发胜出者的原报价是唯一权威。
     * @param context 原空间与操作者
     * @param intent 原规范意图
     * @param compiled 事务外捕获并报价的精确冻结内容
     * @return 唯一已绑定确认的输入，不预占、不执行模型
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public ContentImageEditInputSnapshotDTO freezeAndBind(WorkspaceRequestContext context,
            ContentImageEditIntentDTO intent, ContentImageEditFrozenInputDTO compiled) {
        String hash = requestHash(context, intent);
        commands.lockCreationRequest(context, intent.requestId());
        var previous = inputs.findRetainedRequest(context.getWorkspaceId(), context.getOperatorUserId(), intent.requestId());
        if (previous != null) return replay(context, previous, hash, true);
        validateFrozen(compiled);
        if (!Objects.equals(hash, identityHash(compiled)) || !Objects.equals(compiled.workspaceId(), context.getWorkspaceId())) {
            throw new BusinessException(Code.CONTENT_REVISION_REQUEST_CONFLICT);
        }
        var baseline = revisions.lockImageEditBase(context, intent.selection());
        patches.validateTarget(baseline.base().document(), compiled.target());
        if (!Objects.equals(documents.encode(baseline.base().document()), documents.encode(compiled.document()))) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        var row = new TbContentImageEditInput();
        row.setId(identifiers.nextId(row).longValue());
        row.setWorkspaceId(context.getWorkspaceId());
        row.setCreateUserId(context.getOperatorUserId());
        row.setRequestId(intent.requestId());
        row.setRequestHash(hash);
        row.setContentItemId(compiled.contentItemId());
        row.setBaseBodyId(compiled.baseBodyId());
        row.setBaseItemVersion(compiled.baseItemVersion());
        row.setBaseBodyVersion(compiled.baseBodyVersion());
        row.setBaseBodyHash(compiled.baseBodyHash());
        row.setInputJson(documents.encode(compiled));
        row.setInputHash(documents.hash(row.getInputJson()));
        row.setDeleted(0);
        if (inputs.insertIfAbsent(row) != 1) {
            row = inputs.findRetainedRequest(context.getWorkspaceId(), context.getOperatorUserId(), intent.requestId());
            replay(context, row, hash, false);
        }
        var snapshot = readRow(context, row, false);
        if (snapshot.commandId() != null) return snapshot;
        String json = JsonPayloads.toJsonString(ContentImageEditReferenceDTO.from(snapshot));
        var command = snapshot.input().usesWorkspaceModel()
                ? commands.createConfirmedWorkspaceActionRef(context, null, intent.requestId(), json,
                    new WorkspaceCreationPolicyDTO(1, CreationModelSourceEnum.WORKSPACE, DigestUtil.sha256Hex(json)),
                    BudgetedGenerationTypeEnum.IMAGE_EDIT.getCommandType())
                : commands.createConfirmedImageEditRef(context, new ConfirmedCreationIntentDTO(null, intent.requestId(), json,
                    quota.quotePolicy(context, snapshot.input().maximumQuotaUnits(), DigestUtil.sha256Hex(json))));
        if (inputs.bindCommand(context.getWorkspaceId(), snapshot.inputId(), command.commandId()) != 1) {
            var bound = inputs.findRetainedRequest(context.getWorkspaceId(), context.getOperatorUserId(), intent.requestId());
            if (bound == null || !Objects.equals(bound.getCommandId(), command.commandId())) {
                throw new BusinessException(Code.CONTENT_REVISION_REQUEST_CONFLICT);
            }
        }
        return findByRequest(context, intent.requestId());
    }

    private ContentImageEditInputSnapshotDTO replay(WorkspaceRequestContext context, TbContentImageEditInput row,
            String requestHash, boolean requireBound) {
        if (row == null || !Objects.equals(row.getRequestHash(), requestHash)) {
            throw new BusinessException(Code.CONTENT_REVISION_REQUEST_CONFLICT);
        }
        return readRow(context, row, requireBound);
    }

    private ContentImageEditInputSnapshotDTO readRow(WorkspaceRequestContext context, TbContentImageEditInput row,
            boolean requireBound) {
        if (!Objects.equals(row.getWorkspaceId(), context.getWorkspaceId())
                || !Objects.equals(row.getCreateUserId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        }
        if (!Objects.equals(row.getDeleted(), 0) || row.getInputJson() == null
                || !Objects.equals(documents.hash(row.getInputJson()), row.getInputHash())
                || requireBound && (row.getCommandId() == null || row.getCommandId() <= 0)) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
        try {
            var input = objectMapper.readerFor(ContentImageEditFrozenInputDTO.class)
                    .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(row.getInputJson());
            var frozen = (ContentImageEditFrozenInputDTO) input;
            validateFrozen(frozen);
            if (!Objects.equals(frozen.workspaceId(), row.getWorkspaceId())
                    || !Objects.equals(frozen.contentItemId(), row.getContentItemId())
                    || !Objects.equals(frozen.baseBodyId(), row.getBaseBodyId())
                    || !Objects.equals(frozen.baseItemVersion(), row.getBaseItemVersion())
                    || !Objects.equals(frozen.baseBodyVersion(), row.getBaseBodyVersion())
                    || !Objects.equals(frozen.baseBodyHash(), row.getBaseBodyHash())
                    || !Objects.equals(identityHash(frozen), row.getRequestHash())) {
                throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
            }
            requireRequest(row.getRequestId());
            return new ContentImageEditInputSnapshotDTO(row.getId(), row.getRequestId(), row.getRequestHash(),
                    row.getInputHash(), row.getCommandId(), frozen);
        } catch (Exception exception) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
    }

    private String identityHash(ContentImageEditFrozenInputDTO input) {
        return documents.hash(documents.encode(new RequestIdentity(input.workspaceId(), selection(input),
                input.prompt(), input.widthPx(), input.heightPx(), input.useSourceAsReference())));
    }

    /** 从原冻结事实提取双版本定位，供首次执行及采用核对，不读取最新稿。 */
    public static ContentImageEditSelectionDTO selection(ContentImageEditFrozenInputDTO input) {
        return new ContentImageEditSelectionDTO(input.contentItemId(), input.baseBodyId(), input.baseItemVersion(),
                input.baseBodyVersion(), input.baseBodyHash(), input.target());
    }

    private void validateFrozen(ContentImageEditFrozenInputDTO input) {
        if (input == null || input.schemaVersion() != INPUT_SCHEMA && input.schemaVersion() != WORKSPACE_INPUT_SCHEMA
                || input.imageInputHash() == null || !input.imageInputHash().matches(HASH_PATTERN)) invalid();
        validateIntent(null, new ContentImageEditIntentDTO(input.workspaceId(), selection(input), input.prompt(),
                input.widthPx(), input.heightPx(), input.useSourceAsReference(), "00000000-0000-0000-0000-000000000000"));
        documents.validate(input.document(), false);
        var source = patches.validateTarget(input.document(), input.target());
        if (!Objects.equals(documents.hash(documents.encode(input.document())), input.baseBodyHash())) invalid();
        if (input.usesWorkspaceModel()) {
            var step = input.workspaceImageInput();
            if (input.imageInput() != null || input.maximumQuotaUnits() != null || input.useSourceAsReference()
                    || step == null || !Objects.equals(step.prompt(), input.prompt())
                    || !Objects.equals(step.size(), input.widthPx() + "x" + input.heightPx())
                    || !Objects.equals(workspaceModels.inputHash(step), input.imageInputHash())) invalid();
            return;
        }
        if (input.workspaceImageInput() != null || input.imageInput() == null
                || input.maximumQuotaUnits() == null || input.maximumQuotaUnits().compareTo(BigDecimal.ZERO) <= 0) invalid();
        var step = input.imageInput();
        if (!validator.validate(step).isEmpty() || !Objects.equals(step.prompt(), input.prompt())
                || !Objects.equals(step.size(), input.widthPx() + "x" + input.heightPx())
                || !Objects.equals(quotes.frozenInputHash(step), input.imageInputHash())
                || !Objects.equals(documents.hash(documents.encode(input.document())), input.baseBodyHash())
                || input.useSourceAsReference() != (step.referenceImage() != null)
                || !Objects.equals(step.schemaVersion(), input.useSourceAsReference() ? 2 : 1)) invalid();
        if (step.referenceImage() != null) {
            var ref = step.referenceImage();
            if (source == null || ref.sourceOrdinal() != 0
                    || !Objects.equals(ref.checksum(), source.image().checksum())
                    || !Objects.equals(ref.contentType(), source.image().contentType())
                    || ref.sizeBytes() != source.image().sizeBytes()
                    || ref.widthPx() != source.image().width() || ref.heightPx() != source.image().height()) invalid();
        }
    }

    private void validateIntent(WorkspaceRequestContext context, ContentImageEditIntentDTO intent) {
        if (intent == null || intent.workspaceId() == null || intent.workspaceId() <= 0
                || context != null && !Objects.equals(intent.workspaceId(), context.getWorkspaceId())
                || intent.selection() == null || intent.prompt() == null || intent.prompt().isBlank()
                || intent.prompt().length() > MAX_PROMPT_CHARS || intent.widthPx() == null || intent.widthPx() <= 0
                || intent.heightPx() == null || intent.heightPx() <= 0
                || (long) intent.widthPx() * intent.heightPx() > MAX_PIXELS || intent.useSourceAsReference() == null) invalid();
        requireRequest(intent.requestId());
        var selection = intent.selection();
        if (selection.contentItemId() == null || selection.contentItemId() <= 0
                || selection.contentBodyId() == null || selection.contentBodyId() <= 0
                || selection.expectedItemVersion() == null || selection.expectedItemVersion() < 0
                || selection.expectedBodyVersion() == null || selection.expectedBodyVersion() < 0
                || selection.expectedBodyHash() == null || !selection.expectedBodyHash().matches(HASH_PATTERN)
                || selection.target() == null || !validator.validate(selection.target()).isEmpty()) invalid();
        var target = selection.target();
        if (intent.useSourceAsReference() && (target.sourceAssetId() == null
                || target.operation() != ContentImageEditOperationEnum.REPLACE_GALLERY
                    && target.operation() != ContentImageEditOperationEnum.REPLACE_INLINE
                    && target.operation() != ContentImageEditOperationEnum.SET_COVER)) invalid();
    }

    private void requireRequest(String requestId) {
        if (requestId == null || !requestId.matches(REQUEST_PATTERN)) invalid();
    }

    private void permission(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null) throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
    }

    private void invalid() {
        throw new BusinessException(Code.CONTENT_REVISION_INVALID);
    }

    private record RequestIdentity(Long workspaceId, ContentImageEditSelectionDTO selection, String prompt,
            Integer widthPx, Integer heightPx, boolean useSourceAsReference) {
    }
}
