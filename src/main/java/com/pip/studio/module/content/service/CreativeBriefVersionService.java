package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import com.pip.studio.module.account.model.dto.AccountContentDefaultsDTO;
import com.pip.studio.common.enums.AccountCanvasModeEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.common.enums.CreativeBriefStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.service.PlatformRuleValidationService;
import com.pip.studio.module.content.service.production.ContentProductionRegistry;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.entity.TbCreativeBriefVersion;
import com.pip.studio.module.content.mapper.TbCreativeBriefMapper;
import com.pip.studio.module.content.mapper.TbCreativeBriefVersionMapper;
import com.pip.studio.module.content.model.dto.CreativeBriefPreparationDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefSnapshotDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefVersionDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefVersionSummaryDTO;
import com.pip.studio.module.content.model.dto.CreativeFrozenInputDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceEvidenceDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceSnapshotDTO;
import com.pip.studio.module.content.model.form.CreativeBriefFreezeForm;
import com.pip.studio.module.content.model.form.CreativeBriefPrepareForm;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Objects;

/** 不可变输入 Owner；持久化冻结不调用模型，不等于费用确认、预算预占或发布授权。 */
@Service
public class CreativeBriefVersionService {
    /** 冻结输入规范 JSON 的最大字符数。 */
    private static final int MAX_INPUT_CHARS = 2_000_000;
    /** 只读版本目录的每页上限，不读取整份输入。 */
    private static final int MAX_PAGE_SIZE = 50;
    /** 不可变版本审计资源。 */
    private static final String AUDIT_RESOURCE = "creative_brief_version";
    /** 输入冻结审计动作；原文、Prompt 和完整画像不进入审计。 */
    private static final String FREEZE_ACTION = "content.brief.freeze";
    /** 审计后态，仅表示输入已冻结，不是 Brief 工作头状态或执行许可。 */
    private static final String FROZEN_AUDIT_STATE = "frozen";
    /** 输入摘要统一使用 SHA-256 小写十六进制。 */
    private static final String HASH_PATTERN = "[a-f0-9]{64}";
    private final CreativeBriefService briefService;
    private final CreativeSourceSnapshotService sourceService;
    private final CreativeSourceReferenceService referenceService;
    private final CreativeGenerationInputService inputService;
    private final ContentProductionRegistry productionRegistry;
    private final PlatformRuleValidationService ruleValidationService;
    private final TbCreativeBriefMapper briefMapper;
    private final TbCreativeBriefVersionMapper versionMapper;
    private final WorkspaceService workspaceService;
    private final AuditLogService auditService;
    private final IdentifierGenerator identifierGenerator;
    private final Validator validator;
    private final ObjectMapper mapper;

    public CreativeBriefVersionService(CreativeBriefService briefService, CreativeSourceSnapshotService sourceService,
            CreativeSourceReferenceService referenceService, CreativeGenerationInputService inputService,
            ContentProductionRegistry productionRegistry,
            PlatformRuleValidationService ruleValidationService,
            TbCreativeBriefMapper briefMapper, TbCreativeBriefVersionMapper versionMapper, WorkspaceService workspaceService,
            AuditLogService auditService, IdentifierGenerator identifierGenerator, Validator validator, ObjectMapper objectMapper) {
        this.briefService = briefService;
        this.sourceService = sourceService;
        this.referenceService = referenceService;
        this.inputService = inputService;
        this.productionRegistry = productionRegistry;
        this.ruleValidationService = ruleValidationService;
        this.briefMapper = briefMapper;
        this.versionMapper = versionMapper;
        this.workspaceService = workspaceService;
        this.auditService = auditService;
        this.identifierGenerator = identifierGenerator;
        this.validator = validator;
        this.mapper = objectMapper.copy().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS);
        // 原计价契约明确使用十进制字符串，只对 BigDecimal 保留该读取方式，其他标量禁止隐式转换。
        this.mapper.coercionConfigFor(BigDecimal.class).setCoercion(CoercionInputShape.String, CoercionAction.TryConvert);
    }

    /**
     * 只读组装待冻结输入及报价，来源必须已经明确采用；不打开文件、不发送模型请求。
     *
     * @param context 当前明确空间和操作者
     * @param form 原草稿 CAS 与模型来源，省略来源使用托管默认
     * @return 包含来源/画像/规则/实际 Prompt/模型策略的 inputHash；仍不是运行或费用许可
     */
    public CreativeBriefPreparationDTO prepare(WorkspaceRequestContext context, CreativeBriefPrepareForm form) {
        var normalized = requireForm(context, form);
        var result = assemble(context, normalized, false);
        if (!Objects.equals(briefService.detail(context, form.briefId()).version(), form.expectedVersion())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        }
        return result;
    }

    /**
     * 重新校验用户查看的准备摘要，在原草稿行锁内分配不可变版本并记录审计。
     *
     * @param context 当前明确空间和原操作者
     * @param form 原准备请求、预览摘要和永久幂等键
     * @return 新或原不可变版本；重复请求不重新选模型、不改写输入或递增版本
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CreativeBriefVersionDTO freeze(WorkspaceRequestContext context, CreativeBriefFreezeForm form) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.CREATIVE_FREEZE_INVALID);
        }
        var preparation = requireForm(context, form.preparation());
        String requestHash = hash(json(new FreezeRequest(preparation, form.expectedInputHash())));
        var previous = findRequest(context, form.requestId());
        if (previous != null) {
            return replay(context, previous, requestHash);
        }
        var head = briefMapper.lockDraft(context.getWorkspaceId(), preparation.briefId());
        if (head == null) {
            throw new BusinessException(Code.CREATIVE_BRIEF_NOT_FOUND);
        }
        // 同 Brief 的并发首请求先等待头锁，再看胜者；不让已经完成的冻结被旧 CAS 阻断重放。
        previous = findRequest(context, form.requestId());
        if (previous != null) {
            return replay(context, previous, requestHash);
        }
        if (!Objects.equals(head.getVersion(), preparation.expectedVersion())
                || !CreativeBriefStatusEnum.INCOMPLETE.getValue().equals(head.getStatus())
                || head.getNextVersionNo() == null || head.getNextVersionNo() < 1 || head.getNextVersionNo() == Long.MAX_VALUE) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        }
        var prepared = assemble(context, preparation, true);
        if (!Objects.equals(prepared.inputHash(), form.expectedInputHash())) {
            throw new BusinessException(Code.CREATIVE_FREEZE_CHANGED);
        }
        var input = prepared.input();
        var row = new TbCreativeBriefVersion();
        row.setId(identifierGenerator.nextId(row).longValue());
        row.setWorkspaceId(context.getWorkspaceId());
        row.setBriefId(head.getId());
        row.setBriefHeadVersion(head.getVersion());
        row.setVersionNo(head.getNextVersionNo());
        row.setRequestId(form.requestId());
        row.setRequestHash(requestHash);
        row.setSchemaVersion(input.schemaVersion());
        row.setContentType(input.input().contentType().getValue());
        row.setPlatformAccountId(input.input().accountId());
        row.setSourceSnapshotId(input.source() == null ? null : input.source().snapshotId());
        row.setInputHash(prepared.inputHash());
        row.setInputJson(json(input));
        row.setCreateUserId(context.getOperatorUserId());
        if (versionMapper.insertIfAbsent(row) != 1) {
            return replay(context, findRequest(context, form.requestId()), requestHash);
        }
        if (briefMapper.advanceFrozenVersion(context.getWorkspaceId(), head.getId(), head.getVersion(), head.getNextVersionNo(),
                context.getOperatorUserId(), CreativeBriefStatusEnum.INCOMPLETE.getValue()) != 1) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        }
        auditService.recordWorkspaceAction(context, AUDIT_RESOURCE, row.getId(), FREEZE_ACTION, "", FROZEN_AUDIT_STATE,
                JsonPayloads.objectNode().put("briefId", head.getId().toString()).put("versionNo", row.getVersionNo().toString())
                        .put("inputHash", row.getInputHash()).put("contentType", row.getContentType()));
        return new CreativeBriefVersionDTO(row.getId(), row.getVersionNo(), row.getBriefHeadVersion() + 1, prepared);
    }

    /**
     * 读取原版本并校验摘要及当前内容/来源读取权限；不依据最新画像、Prompt 或默认模型重建。
     *
     * @param context 当前空间及成员
     * @param versionId 不可变版本 ID，不是 Brief 头 CAS 或业务版本号
     * @return 原输入；当前模型启停、预算和真实执行资格仍需开始与 Worker 阶段复核
     */
    public CreativeBriefVersionDTO detail(WorkspaceRequestContext context, Long versionId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (versionId == null || versionId <= 0) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_NOT_FOUND);
        }
        var row = versionMapper.selectOne(Wrappers.<TbCreativeBriefVersion>lambdaQuery()
                .eq(TbCreativeBriefVersion::getWorkspaceId, context.getWorkspaceId()).eq(TbCreativeBriefVersion::getId, versionId));
        return stored(context, row);
    }

    /**
     * 物理分页读取版本目录，只查摘要列，不为列表解析每份完整 Prompt 或来源。
     *
     * @param context 当前明确空间和成员，要求 content.read
     * @param briefId 原草稿
     * @param page 页码，从 1 开始
     * @param size 每页 1～50 条
     * @return 轻量版本定位；选中后通过 detail 独立校验权限与原证据
     */
    public PageResponseVO<CreativeBriefVersionSummaryDTO> list(WorkspaceRequestContext context, Long briefId, int page, int size) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (briefId == null || briefId <= 0 || page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var result = versionMapper.selectPage(new Page<>(page, size), Wrappers.<TbCreativeBriefVersion>lambdaQuery()
                .select(TbCreativeBriefVersion::getId, TbCreativeBriefVersion::getBriefId, TbCreativeBriefVersion::getVersionNo,
                        TbCreativeBriefVersion::getBriefHeadVersion, TbCreativeBriefVersion::getContentType, TbCreativeBriefVersion::getInputHash)
                .eq(TbCreativeBriefVersion::getWorkspaceId, context.getWorkspaceId()).eq(TbCreativeBriefVersion::getBriefId, briefId)
                .orderByDesc(TbCreativeBriefVersion::getVersionNo));
        return new PageResponseVO<>(result.getRecords().stream().map(row -> new CreativeBriefVersionSummaryDTO(row.getId(),
                row.getBriefId(), row.getVersionNo(), row.getBriefHeadVersion(), row.getContentType(), row.getInputHash())).toList(),
                result.getTotal());
    }

    private CreativeBriefPreparationDTO assemble(WorkspaceRequestContext context, CreativeBriefPrepareForm form, boolean locked) {
        var brief = briefService.detail(context, form.briefId());
        if (brief.status() != CreativeBriefStatusEnum.INCOMPLETE || !Objects.equals(brief.version(), form.expectedVersion())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        }
        var source = source(context, brief, locked);
        sourceService.requireFactDecisions(brief.preview().input(), source, brief.version());
        briefService.requireReplicaMethod(brief, source);
        var input = inputService.prepare(context, brief, source, form);
        validate(input);
        return new CreativeBriefPreparationDTO(input, hash(json(input)));
    }

    private CreativeSourceSnapshotDTO source(WorkspaceRequestContext context, CreativeBriefSnapshotDTO brief, boolean locked) {
        if (brief.preview().input().sources().isEmpty()) {
            return null;
        }
        if (brief.sourceSnapshotId() == null) {
            throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_REQUIRED);
        }
        var source = locked ? sourceService.requireAdoptedSnapshot(context, brief.briefId(), brief.version())
                : sourceService.detail(context, brief.sourceSnapshotId());
        if (!Objects.equals(source.briefId(), brief.briefId()) || source.briefVersion() == null
                || source.briefVersion() < 0 || source.briefVersion() > brief.version()
                || !Objects.equals(brief.preview().input().sources(),
                    source.sources().stream().map(CreativeSourceEvidenceDTO::input).toList())) {
            throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_CONFLICT);
        }
        return source;
    }

    private CreativeBriefPrepareForm requireForm(WorkspaceRequestContext context, CreativeBriefPrepareForm form) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(form.workspaceId(), context.getWorkspaceId()) || form.expectedVersion() == Long.MAX_VALUE
                || ((form.modelSource() == null || form.modelSource() == CreationModelSourceEnum.MANAGED)
                    && form.workspaceProfileId() != null)) {
            throw new BusinessException(Code.CREATIVE_FREEZE_INVALID);
        }
        return new CreativeBriefPrepareForm(form.workspaceId(), form.briefId(), form.expectedVersion(),
                form.modelSource() == null ? CreationModelSourceEnum.MANAGED : form.modelSource(), form.workspaceProfileId());
    }

    private TbCreativeBriefVersion findRequest(WorkspaceRequestContext context, String requestId) {
        return versionMapper.selectOne(Wrappers.<TbCreativeBriefVersion>lambdaQuery()
                .eq(TbCreativeBriefVersion::getWorkspaceId, context.getWorkspaceId())
                .eq(TbCreativeBriefVersion::getCreateUserId, context.getOperatorUserId()).eq(TbCreativeBriefVersion::getRequestId, requestId));
    }

    /**
     * 按原操作者的请求键只读定位输入冻结版本，不重新准备或冻结。
     * @param context 当前空间与内容读取成员
     * @param requestId 原冻结键
     * @return 已提交版本 ID；未找到返回空
     */
    public Long findFrozenId(WorkspaceRequestContext context, String requestId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (requestId == null || !requestId.matches(CreativeRecoveryService.REQUEST_KEY_PATTERN)) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        var row = versionMapper.selectOne(Wrappers.<TbCreativeBriefVersion>lambdaQuery().select(TbCreativeBriefVersion::getId)
                .eq(TbCreativeBriefVersion::getWorkspaceId, context.getWorkspaceId())
                .eq(TbCreativeBriefVersion::getCreateUserId, context.getOperatorUserId())
                .eq(TbCreativeBriefVersion::getRequestId, requestId));
        return row == null ? null : row.getId();
    }

    private CreativeBriefVersionDTO replay(WorkspaceRequestContext context, TbCreativeBriefVersion row, String requestHash) {
        if (row == null || !Objects.equals(row.getRequestHash(), requestHash)) {
            throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
        }
        return stored(context, row);
    }

    private CreativeBriefVersionDTO stored(WorkspaceRequestContext context, TbCreativeBriefVersion row) {
        if (row == null) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_NOT_FOUND);
        }
        // 冻结 JSON 作为原样文本持久化，先核对原字节摘要，再解析；不重新序列化历史对象。
        if (row.getInputJson() == null || row.getInputJson().length() > MAX_INPUT_CHARS
                || !Objects.equals(row.getInputHash(), hash(row.getInputJson()))) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_INVALID);
        }
        var input = read(row.getInputJson());
        validate(input);
        if (!Objects.equals(row.getWorkspaceId(), context.getWorkspaceId()) || !Objects.equals(row.getWorkspaceId(), input.workspaceId())
                || !Objects.equals(row.getBriefId(), input.briefId()) || !Objects.equals(row.getBriefHeadVersion(), input.briefHeadVersion())
                || !Objects.equals(row.getSchemaVersion(), input.schemaVersion()) || row.getVersionNo() == null || row.getVersionNo() < 1
                || !Objects.equals(row.getContentType(), input.input().contentType().getValue())
                || !Objects.equals(row.getPlatformAccountId(), input.input().accountId())
                || !Objects.equals(row.getSourceSnapshotId(), input.source() == null ? null : input.source().snapshotId())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_INVALID);
        }
        if (input.accountProfile() != null) {
            requirePermission(context, WorkspacePermissionEnum.ACCOUNT_READ);
        }
        revalidateSources(context, input);
        return new CreativeBriefVersionDTO(row.getId(), row.getVersionNo(), row.getBriefHeadVersion() + 1,
                new CreativeBriefPreparationDTO(input, row.getInputHash()));
    }

    private void revalidateSources(WorkspaceRequestContext context, CreativeFrozenInputDTO input) {
        if (input.source() == null) {
            return;
        }
        var expected = input.source();
        var source = sourceService.detail(context, expected.snapshotId());
        var scopes = source.sources().stream().map(item -> new CreativeFrozenInputDTO.SourceScope(
                item.ordinal(), item.readableScope(), item.warnings())).toList();
        if (!Objects.equals(input.briefId(), source.briefId()) || source.briefVersion() == null
                || source.briefVersion() < 0 || source.briefVersion() > input.briefHeadVersion()
                || !Objects.equals(expected.snapshotHash(), source.snapshotHash())
                || !Objects.equals(expected.sourceInputHash(), source.sourceInputHash())
                || !Objects.equals(expected.readerVersion(), source.readerVersion()) || !Objects.equals(expected.scopes(), scopes)
                || !Objects.equals(input.input().sources(), source.sources().stream().map(CreativeSourceEvidenceDTO::input).toList())) {
            throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_CONFLICT);
        }
    }

    /** 只核对已存结构与内部关联，不重建历史合并结果或 Prompt。 */
    private void validate(CreativeFrozenInputDTO input) {
        try {
            require(input != null && (input.schemaVersion() == 1 || input.schemaVersion() == 2
                    || input.schemaVersion() == CreativeGenerationInputService.SCHEMA_VERSION)
                    && positive(input.workspaceId()) && positive(input.briefId())
                    && input.briefHeadVersion() != null && input.briefHeadVersion() >= 0 && input.briefHeadVersion() < Long.MAX_VALUE
                    && input.input() != null && validator.validate(input.input()).isEmpty());
            var brief = input.input();
            require(brief.creationMethod() != null
                    && brief.contentType() != null
                    && brief.intent() != null && brief.requirements() != null && brief.sources() != null
                    && Objects.equals(brief.sources(), referenceService.normalize(brief.sources()))
                    && input.requirements() != null && input.requirements().effective() != null
                    && input.requirements().origins() != null && input.requirements().issues() != null && input.requirements().issues().isEmpty());
            var media = input.requirements().mediaPreferences();
            if (brief.requirements().mediaPreferences() != null) {
                require(input.schemaVersion() == CreativeGenerationInputService.SCHEMA_VERSION
                        && Objects.equals(media, CreativeRequirementService.selectMedia(
                            input.accountProfile() == null ? null : input.accountProfile().profile(),
                            brief.requirements(), brief.contentType())));
                var imageOverride = brief.requirements().mediaPreferences().image();
                if (brief.contentType() == CreationContentTypeEnum.IMAGE && imageOverride != null && imageOverride.style() != null) {
                    require(Objects.equals(input.requirements().effective().visualStyle(), imageOverride.style()));
                }
            } else {
                // 历史格式仍按原账号媒介约束复核，不重新合并当前偏好或重建 Prompt。
                require(media == null || validator.validate(media).isEmpty() && input.accountProfile() != null
                        && input.accountProfile().schemaVersion() >= AccountProfileSpecDTO.MEDIA_SCHEMA_VERSION
                        && input.accountProfile().profile() != null && input.accountProfile().profile().mediaPreferences() != null
                        && media.video() == null && media.audio() == null && media.code() == null
                        && (brief.contentType() == CreationContentTypeEnum.ARTICLE ? media.text() != null && media.image() == null
                                && Objects.equals(media.text(), input.accountProfile().profile().mediaPreferences().text())
                                : brief.contentType() == CreationContentTypeEnum.IMAGE && media.image() != null && media.text() == null
                                    && input.accountProfile().profile().mediaPreferences().image() != null));
            }
            validateDefaults(input);
            if (brief.creationMode() == CreationModeEnum.GENERAL) {
                require(brief.accountId() == null && brief.sceneKey() == null && input.accountProfile() == null && input.platform() == null);
            } else {
                var profile = input.accountProfile();
                var platform = input.platform();
                require(positive(brief.accountId()) && profile != null && Objects.equals(profile.accountId(), brief.accountId())
                        && Objects.equals(profile.workspaceId(), input.workspaceId()) && profile.profile() != null
                        && validator.validate(profile.profile()).isEmpty() && profile.identityVersion() > 0
                        && profile.profileVersion() >= 0 && AccountProfileSpecDTO.supportsSchema(profile.schemaVersion(), profile.profile())
                        && (profile.platformContentDefaults() == null || validator.validate(profile.platformContentDefaults()).isEmpty()));
                if (platform == null) {
                    require(input.schemaVersion() == CreativeGenerationInputService.SCHEMA_VERSION && brief.sceneKey() == null);
                } else {
                    require(platform.platformKey() != null && platform.sceneKey() != null
                            && platform.platformVersion() != null && platform.platformVersion() >= 0
                            && platform.sceneVersion() != null && platform.sceneVersion() >= 0
                            && positive(platform.ruleBundleId()) && platform.ruleVersionNo() > 0
                            && digest(platform.ruleHash())
                            && (brief.presentationSubtype() == null || brief.presentationSubtype().equals(platform.presentationSubtype()))
                            && (brief.sceneKey() == null || brief.sceneKey().equals(platform.sceneKey())));
                    require(Objects.equals(platform.ruleHash(), ruleValidationService.compile(platform.spec()).ruleHash()));
                }
            }
            require(brief.sources().isEmpty() ? input.source() == null : input.source() != null
                    && positive(input.source().snapshotId()) && digest(input.source().snapshotHash())
                    && digest(input.source().sourceInputHash()) && input.source().readerVersion() != null
                    && !input.source().readerVersion().isBlank()
                    && input.source().scopes() != null && input.source().scopes().size() == brief.sources().size());
            if (input.source() != null) {
                for (int ordinal = 0; ordinal < input.source().scopes().size(); ordinal++) {
                    var scope = input.source().scopes().get(ordinal);
                    require(scope != null && scope.ordinal() == ordinal && scope.readableScope() != null
                            && scope.warnings() != null && scope.warnings().stream().noneMatch(Objects::isNull));
                }
            }
            productionRegistry.resolveFrozen(input).validateFrozen(input);
        } catch (BusinessException | IllegalArgumentException | NullPointerException exception) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_INVALID);
        }
    }

    /** 核对新增默认与采用画像及实际像素的一致性，不查询当前画像或重建历史 Prompt。 */
    private void validateDefaults(CreativeFrozenInputDTO input) {
        var brief = input.input();
        var effective = input.requirements().effective();
        var profile = input.accountProfile();
        var article = CreativeRequirementService.inheritedArticle(profile);
        if (brief.contentType() == CreationContentTypeEnum.ARTICLE) {
            require(Objects.equals(effective.targetWords(), brief.requirements().targetWords() != null
                    ? brief.requirements().targetWords() : article == null ? null : article.targetWords()));
            require(Objects.equals(effective.paragraphCount(), brief.requirements().paragraphCount() != null
                    ? brief.requirements().paragraphCount() : article == null ? null : article.paragraphCount()));
            // 老版本冻结记录没有采纳配图数量，不从当前默认反推历史输入。
            if (effective.articleImageCount() != null || brief.requirements().articleImageCount() != null) {
                require(Objects.equals(effective.articleImageCount(), brief.requirements().articleImageCount() != null
                        ? brief.requirements().articleImageCount() : article == null ? null : article.imageCount()));
            }
        }
        var defaults = input.requirements().contentDefaults();
        if (defaults == null) return;
        require(profile != null && validator.validate(defaults).isEmpty() && brief.contentType() == CreationContentTypeEnum.IMAGE
                && defaults.image() != null && defaults.article() == null && defaults.video() == null && defaults.audio() == null);
        var image = defaults.image();
        var original = CreativeRequirementService.inheritedImage(profile);
        require(original != null);
        if (image.imageCount() != null) {
            require(brief.requirements().imageCount() == null && Objects.equals(image.imageCount(), original.imageCount())
                    && Objects.equals(effective.imageCount(), image.imageCount()));
        }
        var canvas = image.canvas();
        if (canvas == null) return;
        require(brief.requirements().widthPx() == null && brief.requirements().heightPx() == null
                && Objects.equals(canvas, original.canvas()) && effective.widthPx() != null && effective.heightPx() != null);
        require(canvas.mode() == AccountCanvasModeEnum.RATIO
                ? (long) effective.widthPx() * canvas.ratioHeight() == (long) effective.heightPx() * canvas.ratioWidth()
                : Objects.equals(effective.widthPx(), canvas.widthPx()) && Objects.equals(effective.heightPx(), canvas.heightPx()));
    }

    private CreativeFrozenInputDTO read(String json) {
        if (json == null || json.length() > MAX_INPUT_CHARS) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_INVALID);
        }
        try {
            return mapper.readerFor(CreativeFrozenInputDTO.class).with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).with(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(json);
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_INVALID);
        }
    }

    /** Jackson 编码完整版本；原样文本存储避免 jsonb 重排键及数值表示改变历史摘要。 */
    private String json(Object input) {
        try {
            String result = mapper.writeValueAsString(input);
            if (result.length() > MAX_INPUT_CHARS) {
                throw new BusinessException(Code.CREATIVE_FREEZE_INVALID);
            }
            return result;
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_INVALID);
        }
    }

    private String hash(String value) {
        return DigestUtil.sha256Hex(value);
    }

    private boolean digest(String value) {
        return value != null && value.matches(HASH_PATTERN);
    }

    private boolean positive(Long value) {
        return value != null && value > 0;
    }

    private void require(boolean valid) {
        if (!valid) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_INVALID);
        }
    }

    private void requirePermission(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
    }

    private record FreezeRequest(CreativeBriefPrepareForm preparation, String expectedInputHash) {
    }
}
