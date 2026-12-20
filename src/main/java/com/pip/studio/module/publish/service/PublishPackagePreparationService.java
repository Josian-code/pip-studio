package com.pip.studio.module.publish.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformFieldSourceEnum;
import com.pip.studio.common.enums.PlatformRuleStatusEnum;
import com.pip.studio.common.enums.PublishPlanStatusEnum;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.service.PlatformAccountIdentityService;
import com.pip.studio.module.account.service.PlatformRuleValidationService;
import com.pip.studio.module.account.service.PlatformRuleService;
import com.pip.studio.module.account.service.PlatformRuleSelectionService;
import com.pip.studio.module.account.service.PlatformRuleTestGrantService;
import com.pip.studio.module.account.service.PlatformSceneResourceQueryService;
import com.pip.studio.module.account.service.SocialPlatformCatalogService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.service.ContentRevisionService;
import com.pip.studio.module.content.service.ContentDocumentService;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentFrozenReferenceDTO;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.publish.entity.TbPublishPackage;
import com.pip.studio.module.publish.entity.TbPublishPackageVersion;
import com.pip.studio.module.publish.entity.TbPublishPlan;
import com.pip.studio.module.publish.entity.TbPublishPlanTarget;
import com.pip.studio.module.publish.mapper.TbPublishPackageMapper;
import com.pip.studio.module.publish.mapper.TbPublishPackageVersionMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanTargetMapper;
import com.pip.studio.module.publish.model.dto.PublishPlanDTO;
import com.pip.studio.module.publish.model.form.PublishPackageVersionPrepareForm;
import com.pip.studio.module.publish.model.form.PublishPackageRequestHash;
import com.pip.studio.module.publish.model.form.PublishPackageVersionReprepareForm;
import com.pip.studio.module.publish.model.vo.PublishPackageVersionVO;
import com.pip.studio.module.publish.model.vo.PublishPackageRecoveryVO;
import com.pip.studio.module.publish.model.vo.PublishArticlePackagePreviewVO;
import com.pip.studio.module.publish.model.vo.PublishGalleryPackagePreviewVO;
import com.pip.studio.module.publish.model.vo.PublishPackageReviewVO;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import com.pip.studio.module.publish.service.adapter.PublishPackageProjectorRegistry;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 发布包准备 Owner；把一次平台投影冻结为不可变版本，不执行外部投递。 */
@Service
@RequiredArgsConstructor
public class PublishPackagePreparationService {
    /** 平台载荷外壳仅接受字段对象，目标形式由服务端根据场景填入。 */
    private static final Set<String> REQUEST_PAYLOAD_KEYS = Set.of("fields");
    private static final int MAX_JSON_CHARS = 200000;
    /** 本版图文预览允许的最大图片出现次数，与 content 富文本边界一致。 */
    private static final int MAX_PREVIEW_IMAGES = 41;
    /** 单目标确认前最多保留的冻结包版本，防止反复提交无界增长。 */
    private static final int MAX_PACKAGE_VERSIONS = 50;
    private static final String PACKAGE_STATUS_PREPARED = "prepared";
    private static final String PACKAGE_TYPE_VERSIONED = "versioned";
    private static final String VERSION_STATUS_NEEDS_INPUT = "needsInput";
    private static final String VERSION_STATUS_READY = "ready";
    private static final String REQUEST_TYPE_PREPARE = "prepare";
    private static final String REQUEST_TYPE_REPREPARE = "reprepare";
    private static final String AUDIT_RESOURCE = "publish_package_version";
    private static final String AUDIT_ACTION = "publish.package.version.prepare";
    /** 发布包准备请求键的数据库唯一索引；只有该约束竞争才允许按原键读回。 */
    private static final String REQUEST_UNIQUE_INDEX = "uk_tb_publish_package_version_request";
    /** 补齐字段或更新可见内容后追加版本的审计动作。 */
    private static final String REPREPARE_ACTION = "publish.package.version.reprepare";

    private final WorkspaceService workspaceService;
    private final TbPublishPlanMapper planMapper;
    private final TbPublishPlanTargetMapper targetMapper;
    private final TbPublishPackageMapper packageMapper;
    private final TbPublishPackageVersionMapper versionMapper;
    private final SocialPlatformCatalogService catalogService;
    private final PlatformRuleService ruleService;
    private final PlatformRuleSelectionService ruleSelection;
    private final PlatformRuleTestGrantService testGrants;
    private final PlatformRuleValidationService ruleValidationService;
    private final PublishAdapterRegistry adapterRegistry;
    private final AuditLogService auditService;
    private final IdentifierGenerator identifierGenerator;
    private final Validator validator;
    private final ObjectMapper objectMapper;
    private final PublishMediaManifestValidationService mediaManifestValidationService;
    private final ContentRevisionService contentRevisionService;
    private final PublishPackageProjectorRegistry projectorRegistry;
    private final PlatformAccountIdentityService identityService;
    private final PlatformSceneResourceQueryService sceneResources;
    private final ImmutableImageService immutableImageService;
    private final PlatformTransactionManager transactionManager;
    private final PublishProtocolExecutionService protocolExecution;
    private final PublishAdapterRuntimeStatusService adapterRuntimeStatus;

    /** 显式空值代表本次不署名，请求本身仍用于幂等校验，不能就地改写。 */
    static JsonNode withDefaultAuthor(JsonNode fields, String name) {
        if (fields.has("author") || name == null || name.isBlank()) return fields;
        ObjectNode copy = fields.deepCopy();
        return copy.put("author", name.strip());
    }

    /**
     * 为计划目标追加一个不可变平台包版本，并以目标 CAS 绑定包头。
     *
     * @param context 当前空间发布成员
     * @param form 目标 CAS、平台投影、媒体和差异快照
     * @return 新版本摘要；未通过规则完整性时为 needsInput，不可确认
     */
    @Transactional(propagation = Propagation.NEVER)
    public PublishPackageVersionVO prepare(WorkspaceRequestContext context, PublishPackageVersionPrepareForm form) {
        return prepareInternal(context, form, null, REQUEST_TYPE_PREPARE);
    }

    /**
     * 在原计划确认前追加一版冻结包；只接收可补字段并复算中立作品的全部投影与素材证据。
     *
     * @param context 当前空间成员
     * @param form 目标 CAS、现行包版本 ID 与新的受限字段输入
     * @return 新的当前版本；网络结果未知时应查询原目标 current，不重复追加
     */
    @Transactional(propagation = Propagation.NEVER)
    public PublishPackageVersionVO reprepare(WorkspaceRequestContext context, PublishPackageVersionReprepareForm form) {
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        return prepareInternal(context, new PublishPackageVersionPrepareForm(form.workspaceId(), form.planTargetId(),
                form.expectedTargetVersion(), form.packageRequestId(), form.requestHash(), form.payloadJson(), null, null, null, null),
                form.expectedCurrentVersionId(), REQUEST_TYPE_REPREPARE);
    }

    private PublishPackageVersionVO prepareInternal(WorkspaceRequestContext context,
            PublishPackageVersionPrepareForm form, Long expectedCurrentVersionId, String requestType) {
        if (context == null || form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(context.getWorkspaceId(), form.workspaceId())) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                com.pip.studio.common.enums.WorkspacePermissionEnum.PUBLISH_WRITE);
        var target = targetMapper.selectOne(Wrappers.<TbPublishPlanTarget>lambdaQuery()
                .eq(TbPublishPlanTarget::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPlanTarget::getId, form.planTargetId())
                .eq(TbPublishPlanTarget::getDeleted, 0));
        if (target == null) throw new BusinessException(Code.PUBLISH_PLAN_NOT_FOUND);
        var plan = planMapper.selectById(target.getPlanId());
        if (plan == null || !Objects.equals(plan.getWorkspaceId(), context.getWorkspaceId())
                || !Objects.equals(plan.getDeleted(), 0)) {
            throw new BusinessException(Code.PUBLISH_PLAN_NOT_FOUND);
        }
        if (!Objects.equals(plan.getCreateUserId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        String computedRequestHash = requestHash(context, form, expectedCurrentVersionId, requestType);
        if (!Objects.equals(form.requestHash(), computedRequestHash)) {
            throw new BusinessException(Code.PUBLISH_PACKAGE_REQUEST_CONFLICT);
        }
        var existingRequest = versionMapper.findRequest(context.getWorkspaceId(), target.getId(), form.packageRequestId());
        if (existingRequest != null) {
            if (!Objects.equals(existingRequest.getRequestHash(), computedRequestHash)
                    || !Objects.equals(existingRequest.getRequestType(), requestType)
                    || !Objects.equals(existingRequest.getPlanTargetId(), target.getId())) {
                throw new BusinessException(Code.PUBLISH_PACKAGE_REQUEST_CONFLICT);
            }
            return versionView(existingRequest);
        }
        var preflight = contentRevisionService.frozenReference(context, plan.getContentBodyId());
        var document = contentRevisionService.frozenDocument(context, plan.getContentBodyId());
        Map<Long, ImmutableImageRefDTO> verified = new HashMap<>();
        for (var media : document.media()) {
            if (verified.containsKey(media.assetId())) continue;
            var image = immutableImageService.read(context, media.assetId(), media.image().checksum()).image();
            if (!Objects.equals(image.workspaceId(), context.getWorkspaceId())
                    || !media.image().equals(evidence(image))) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "冻结图片证据与原图字节不一致");
            }
            verified.put(media.assetId(), image);
        }
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        try {
            return Objects.requireNonNull(transaction.execute(status ->
                    prepareTransaction(context, form, expectedCurrentVersionId, requestType, computedRequestHash,
                            preflight, document, verified)));
        } catch (DuplicateKeyException exception) {
            if (!isRequestUniqueViolation(exception)) {
                throw exception;
            }
            return recoverRequestAfterUniqueConflict(context, form.planTargetId(), form.packageRequestId(),
                    computedRequestHash, requestType);
        }
    }

    /**
     * 竞争请求键唯一索引后，在原写事务已经回滚的前提下独立读取胜者。
     *
     * @param context 当前空间和操作者
     * @param planTargetId 竞争的计划目标
     * @param requestId 原发布包请求键
     * @param requestHash 服务端计算的原请求摘要
     * @param requestType prepare 或 reprepare
     * @return 已提交的胜者版本
     */
    private PublishPackageVersionVO recoverRequestAfterUniqueConflict(WorkspaceRequestContext context,
            Long planTargetId, String requestId, String requestHash, String requestType) {
        var recovery = new TransactionTemplate(transactionManager);
        recovery.setReadOnly(true);
        recovery.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        TbPublishPackageVersion version = recovery.execute(status ->
                versionMapper.findRequest(context.getWorkspaceId(), planTargetId, requestId));
        if (version == null) {
            throw new BusinessException(Code.PUBLISH_PACKAGE_REQUEST_UNKNOWN);
        }
        if (!Objects.equals(version.getRequestHash(), requestHash)
                || !Objects.equals(version.getRequestType(), requestType)) {
            throw new BusinessException(Code.PUBLISH_PACKAGE_REQUEST_CONFLICT);
        }
        return versionView(version);
    }

    /**
     * 仅识别发布包请求键唯一索引，避免把版本号等其他完整性错误误判为可恢复竞争。
     *
     * @param exception 数据库唯一键异常
     * @return 是否属于发布包原请求键唯一索引
     */
    private boolean isRequestUniqueViolation(DuplicateKeyException exception) {
        Throwable current = exception;
        while (current != null) {
            String message = current.getMessage();
            if (message != null && message.toLowerCase(java.util.Locale.ROOT)
                    .contains(REQUEST_UNIQUE_INDEX)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private PublishPackageVersionVO prepareTransaction(WorkspaceRequestContext context,
            PublishPackageVersionPrepareForm form, Long expectedCurrentVersionId, String requestType,
            String computedRequestHash, ContentFrozenReferenceDTO preflight, ContentDocumentDTO preflightDocument,
            Map<Long, ImmutableImageRefDTO> verified) {
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_WRITE);
        var originalTarget = targetMapper.selectOne(Wrappers.<TbPublishPlanTarget>lambdaQuery()
                .eq(TbPublishPlanTarget::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPlanTarget::getId, form.planTargetId())
                .eq(TbPublishPlanTarget::getDeleted, 0));
        if (originalTarget == null) throw new BusinessException(Code.PUBLISH_PLAN_NOT_FOUND);
        var plan = planMapper.lockById(context.getWorkspaceId(), originalTarget.getPlanId());
        var target = targetMapper.selectOne(Wrappers.<TbPublishPlanTarget>lambdaQuery()
                .eq(TbPublishPlanTarget::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPlanTarget::getId, form.planTargetId())
                .eq(TbPublishPlanTarget::getPlanId, originalTarget.getPlanId())
                .eq(TbPublishPlanTarget::getDeleted, 0));
        if (plan == null || !Objects.equals(plan.getWorkspaceId(), context.getWorkspaceId())
                || !Objects.equals(plan.getDeleted(), 0)
                || !Objects.equals(plan.getCreateUserId(), context.getOperatorUserId())
                || !Objects.equals(plan.getStatus(), PublishPlanStatusEnum.PREPARING.getValue())) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        var concurrentRequest = versionMapper.findRequest(context.getWorkspaceId(), form.planTargetId(),
                form.packageRequestId());
        if (concurrentRequest != null) {
            if (!Objects.equals(concurrentRequest.getRequestHash(), computedRequestHash)
                    || !Objects.equals(concurrentRequest.getRequestType(), requestType)
                    || !Objects.equals(concurrentRequest.getPlanTargetId(), form.planTargetId())) {
                throw new BusinessException(Code.PUBLISH_PACKAGE_REQUEST_CONFLICT);
            }
            return versionView(concurrentRequest);
        }
        if (target == null || !Objects.equals(target.getVersion(), form.expectedTargetVersion())
                || (target.getPublishPackageId() == null) != (expectedCurrentVersionId == null)
                || target.getClaimId() != null) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        var frozen = contentRevisionService.frozenReference(context, plan.getContentBodyId());
        if (!Objects.equals(frozen.contentItemId(), plan.getContentItemId())
                || !Objects.equals(frozen.contentBodyId(), plan.getContentBodyId())
                || !Objects.equals(frozen.bodyHash(), plan.getBodyHash())
                || !Objects.equals(frozen.distributionIdentity(), plan.getDistributionIdentity())
                || !frozen.equals(preflight)) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        JsonNode payload = requireObject(form.payloadJson(), "平台载荷");
        payload.fieldNames().forEachRemaining(key -> {
            if (!REQUEST_PAYLOAD_KEYS.contains(key)) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "平台载荷含有未支持的字段");
            }
        });
        if (!requireObjectOrEmpty(form.mediaManifestJson(), "媒体清单").isEmpty()) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "发布媒体清单由冻结作品生成，不能由客户端指定");
        }
        requireJson(form.policySnapshotJson());
        requireJson(form.metaJson());
        var scene = catalogService.scene(target.getSceneKey());
        var platform = catalogService.platform(target.getPlatformKey());
        if (!Objects.equals(scene.platformKey(), target.getPlatformKey())
                || !Objects.equals(scene.version(), target.getSceneVersion())
                || !Objects.equals(scene.deliveryMode(), target.getDeliveryMode())
                || !Objects.equals(scene.deliveryAction(), target.getDeliveryAction())) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        var grant = target.getTestGrantId() == null ? null : testGrants.requireForTarget(context,
                target.getTestGrantId(), target.getPlatformAccountId(), scene.sceneKey(), scene.deliveryAction());
        var selected = grant == null ? ruleSelection.forTarget(scene, context, target.getPlatformAccountId()) : null;
        boolean canary = selected != null && selected.canary();
        if (!SocialPlatformStatusEnum.ACTIVE.getValue().equals(platform.status())
                || scene.emergencyDisabled()
                || grant == null && !canary && (!platform.allowPrepare() || scene.disabled())) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "当前平台或场景已停止准备发布包");
        }
        ObjectNode frozenPayload = (ObjectNode) payload.deepCopy();
        frozenPayload.put("contentType", scene.contentType());
        if (scene.presentationSubtype() == null || scene.presentationSubtype().isBlank()) {
            frozenPayload.remove("presentationSubtype");
        } else {
            frozenPayload.put("presentationSubtype", scene.presentationSubtype());
        }
        payload = frozenPayload;
        var rule = grant == null ? selected.rule() : ruleService.rule(grant.ruleBundleId());
        if (rule == null || !Objects.equals(rule.sceneKey(), scene.sceneKey())
                || grant != null && !Objects.equals(rule.ruleHash(), grant.ruleHash())
                || grant == null && !canary && !ruleSelection.isActive(scene, rule)
                || grant != null && !PlatformRuleStatusEnum.DRAFT.getValue().equals(rule.status())) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "当前场景没有可用的生效规则");
        }
        var compatibility = adapterRegistry.compatibility(scene, rule.spec());
        if (!compatibility.blockedReasons().isEmpty()
                || compatibility.combination() == null
                || !compatibility.combination().versionedPreparationSupported()) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                    "当前场景的发布适配器尚未接入版本化准备能力");
        }
        if (!adapterRuntimeStatus.isReady(rule.spec().adapterKey(), compatibility.descriptor().version())) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                    "当前发布适配器没有近期可用实例，暂不能准备发布包");
        }
        if (!sceneResources.inspect(scene, rule.ruleBundleId(), rule.spec()).blockers().isEmpty()) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                    "当前场景的平台字段、媒体或样式资源不可用");
        }
        if (!Objects.equals(frozen.contentType().getValue(), scene.contentType())
                || !Objects.equals(frozen.presentationSubtype(), scene.presentationSubtype())) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "冻结作品形式与目标场景不一致");
        }
        var document = contentRevisionService.frozenDocument(context, plan.getContentBodyId());
        if (!document.equals(preflightDocument)) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        JsonNode fields = payload.get("fields");
        if (fields == null || !fields.isObject()) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "平台载荷必须包含 fields 对象");
        }
        var projector = projectorRegistry.require(rule.spec().adapterKey(), scene);
        var editableFields = rule.spec().fields().stream()
                .filter(field -> field.source() == PlatformFieldSourceEnum.USER
                        && projector.editableFields().contains(field.key()))
                .map(PlatformRuleSpecDTO.FieldDTO::key).collect(java.util.stream.Collectors.toSet());
        JsonNode requestedFields = fields;
        requestedFields.fieldNames().forEachRemaining(key -> {
            if (!editableFields.contains(key) || !requestedFields.get(key).isTextual()) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "当前规则不允许补充该平台字段");
            }
        });
        if ("wechat_mp".equals(scene.platformKey()) && "article".equals(scene.contentType())
                && editableFields.contains("author") && !fields.has("author")) {
            var account = identityService.snapshot(context, target.getPlatformAccountId());
            if (!Objects.equals(account.platformKey(), target.getPlatformKey())
                    || !Objects.equals(account.identityVersion(), target.getIdentityVersion())) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
            fields = withDefaultAuthor(fields, account.authorName());
        }
        var styleTemplate = sceneResources.activeStyleTemplate(scene, rule.spec());
        var projection = projector.project(document, fields, verified, styleTemplate);
        if (projection == null || projection.fields() == null || projection.mediaManifest() == null) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "平台投影未提供完整的冻结载荷");
        }
        ObjectNode projectedFields = projection.fields();
        frozenPayload.set("fields", projectedFields);
        payload = frozenPayload;
        fields = projectedFields;
        if (!sceneResources.inspectFields(scene, rule.ruleBundleId(), rule.spec(), fields).blockers().isEmpty()) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                    "平台字段包含已失效或不在当前字典中的值");
        }
        JsonNode mediaManifest = projection.mediaManifest();
        if (!document.media().isEmpty() && !mediaManifest.has("schemaVersion")) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "冻结作品媒体必须生成资产证据清单");
        }
        requireCompleteGallery(document, mediaManifest);
        boolean fieldsAccepted = ruleValidationService.acceptsFields(rule.spec(), fields) && projector.acceptsFields(fields);
        if (mediaManifest.has("schemaVersion")) {
            mediaManifestValidationService.validateFrozenImages(mediaManifest, rule.spec(), verified);
        } else {
            mediaManifestValidationService.validate(context.getWorkspaceId(), mediaManifest, rule.spec());
        }
        if (!sceneResources.inspectMediaManifest(scene, rule.ruleBundleId(), rule.spec(), mediaManifest)
                .blockers().isEmpty()) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                    "冻结媒体不符合当前平台媒体策略");
        }
        String differenceJson = serverDifference(rule.spec(), fields, fieldsAccepted, document, mediaManifest);
        TbPublishPackage header;
        TbPublishPackageVersion previous = null;
        if (expectedCurrentVersionId == null) {
            header = new TbPublishPackage();
            header.setId(identifierGenerator.nextId(header).longValue());
            header.setWorkspaceId(context.getWorkspaceId());
            header.setContentItemId(plan.getContentItemId());
            header.setPlatformAccountId(target.getPlatformAccountId());
            header.setPlanTargetId(target.getId());
            header.setSceneKey(target.getSceneKey());
            header.setPackageType(PACKAGE_TYPE_VERSIONED);
            header.setPlatformKey(target.getPlatformKey());
            header.setContentType(scene.contentType());
            header.setStatus(PACKAGE_STATUS_PREPARED);
            header.setIdempotencyKey("plan-target:" + target.getId());
            header.setPackageJson(payload.toString());
            header.setPolicySnapshotJson(form.policySnapshotJson());
            header.setMetaJson(form.metaJson());
            header.setCreateUserId(context.getOperatorUserId());
            header.setUpdateUserId(context.getOperatorUserId());
            packageMapper.insert(header);
        } else {
            header = packageMapper.selectOne(Wrappers.<TbPublishPackage>lambdaQuery()
                    .eq(TbPublishPackage::getWorkspaceId, context.getWorkspaceId())
                    .eq(TbPublishPackage::getId, target.getPublishPackageId())
                    .eq(TbPublishPackage::getPlanTargetId, target.getId())
                    .eq(TbPublishPackage::getDeleted, 0));
            if (header == null || !Objects.equals(header.getCurrentVersionId(), expectedCurrentVersionId)
                    || !Objects.equals(header.getContentItemId(), plan.getContentItemId())
                    || !Objects.equals(header.getPlatformAccountId(), target.getPlatformAccountId())
                    || !Objects.equals(header.getPlatformKey(), target.getPlatformKey())
                    || !Objects.equals(header.getSceneKey(), target.getSceneKey())
                    || !Objects.equals(header.getContentType(), scene.contentType())
                    || !PACKAGE_STATUS_PREPARED.equals(header.getStatus())
                    || !PACKAGE_TYPE_VERSIONED.equals(header.getPackageType())
                    || header.getPackageVersionNo() == null || header.getPackageVersionNo() < 1
                    || header.getPackageVersionNo() >= MAX_PACKAGE_VERSIONS) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
            previous = versionMapper.selectOne(Wrappers.<TbPublishPackageVersion>lambdaQuery()
                    .eq(TbPublishPackageVersion::getWorkspaceId, context.getWorkspaceId())
                    .eq(TbPublishPackageVersion::getId, expectedCurrentVersionId)
                    .eq(TbPublishPackageVersion::getPublishPackageId, header.getId())
                    .eq(TbPublishPackageVersion::getPlanTargetId, target.getId())
                    .eq(TbPublishPackageVersion::getDeleted, 0));
            if (previous == null || !Objects.equals(previous.getVersionNo(), header.getPackageVersionNo())
                    || !Objects.equals(previous.getContentBodyId(), plan.getContentBodyId())
                    || !Objects.equals(previous.getPlatformAccountId(), target.getPlatformAccountId())
                    || !Objects.equals(previous.getPlatformKey(), target.getPlatformKey())
                    || !Objects.equals(previous.getSceneKey(), target.getSceneKey())
                    || !Objects.equals(previous.getTestGrantId(), target.getTestGrantId())
                    || !Set.of(VERSION_STATUS_READY, VERSION_STATUS_NEEDS_INPUT).contains(previous.getStatus())
                    || !Objects.equals(previous.getPayloadHash(), DigestUtil.sha256Hex(
                            previous.getPayloadJson() + "\n" + previous.getMediaManifestJson()))) {
                throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            }
        }

        var version = new TbPublishPackageVersion();
        version.setId(identifierGenerator.nextId(version).longValue());
        version.setWorkspaceId(context.getWorkspaceId());
        version.setPublishPackageId(header.getId());
        version.setPlanTargetId(target.getId());
        version.setVersionNo(previous == null ? 1 : previous.getVersionNo() + 1);
        version.setContentBodyId(plan.getContentBodyId());
        version.setPlatformAccountId(target.getPlatformAccountId());
        version.setPlatformKey(target.getPlatformKey());
        version.setSceneKey(target.getSceneKey());
        version.setSceneVersion(target.getSceneVersion());
        version.setRuleBundleId(rule.ruleBundleId());
        version.setRuleVersionNo(rule.versionNo());
        version.setRuleHash(rule.ruleHash());
        version.setAdapterKey(rule.spec().adapterKey());
        version.setTestGrantId(target.getTestGrantId());
        version.setStatus(fieldsAccepted ? VERSION_STATUS_READY : VERSION_STATUS_NEEDS_INPUT);
        version.setPayloadJson(payload.toString());
        version.setMediaManifestJson(mediaManifest.toString());
        version.setDifferenceJson(differenceJson);
        version.setPayloadHash(DigestUtil.sha256Hex(payload.toString() + "\n" + mediaManifest.toString()));
        version.setRequestId(form.packageRequestId());
        version.setRequestHash(computedRequestHash);
        version.setRequestType(requestType);
        version.setExpectedTargetVersion(form.expectedTargetVersion());
        version.setExpectedCurrentVersionId(expectedCurrentVersionId);
        var executionSnapshot = protocolExecution.freeze(context, target.getPlatformAccountId(), scene, rule,
                compatibility.descriptor().version());
        version.setProtocolBindingSnapshotJson(executionSnapshot == null ? null
                : com.pip.studio.common.util.JsonPayloads.toJsonString(executionSnapshot));
        version.setExecutionContractHash(protocolExecution.hash(version, executionSnapshot));
        if (previous != null && Objects.equals(previous.getPayloadHash(), version.getPayloadHash())
                && Objects.equals(previous.getRuleHash(), version.getRuleHash())
                && Objects.equals(previous.getRuleBundleId(), version.getRuleBundleId())
                && Objects.equals(previous.getTestGrantId(), version.getTestGrantId())
                && protocolExecution.sameExecution(previous, executionSnapshot)) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "发布包内容和规则未改变，请直接审阅当前版本");
        }
        version.setPolicySnapshotJson(previous == null ? form.policySnapshotJson() : previous.getPolicySnapshotJson());
        version.setMetaJson(previous == null ? form.metaJson() : previous.getMetaJson());
        version.setCreateUserId(context.getOperatorUserId());
        version.setUpdateUserId(context.getOperatorUserId());
        versionMapper.insert(version);
        if (previous == null) {
            if (targetMapper.attachPackage(context.getWorkspaceId(), target.getId(), form.expectedTargetVersion(),
                    header.getId(), context.getOperatorUserId()) != 1) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
            header.setCurrentVersionId(version.getId());
            header.setPackageVersionNo(version.getVersionNo());
            if (packageMapper.updateById(header) != 1) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
        } else {
            if (packageMapper.advanceCurrentVersion(context.getWorkspaceId(), header.getId(), target.getId(),
                    previous.getId(), previous.getVersionNo(), version.getId(), version.getPayloadJson(),
                    context.getOperatorUserId()) != 1
                    || targetMapper.touchPreparedPackage(context.getWorkspaceId(), plan.getId(), target.getId(),
                            header.getId(), form.expectedTargetVersion(), context.getOperatorUserId()) != 1) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
            }
        }
        auditService.recordWorkspaceAction(context, AUDIT_RESOURCE, version.getId(),
                previous == null ? AUDIT_ACTION : REPREPARE_ACTION,
                previous == null ? "" : previous.getPayloadHash(),
                version.getStatus(), com.pip.studio.common.util.JsonPayloads.objectNode()
                        .put("requestId", version.getRequestId())
                        .put("requestHash", version.getRequestHash())
                        .put("requestType", version.getRequestType())
                        .put("planTargetId", target.getId())
                        .put("packageVersionId", version.getId())
                        .put("payloadHash", version.getPayloadHash())
                        .put("previousVersionId", previous == null ? "" : String.valueOf(previous.getId())));
        return versionView(version);
    }

    /**
     * 按原请求键只读恢复发布包准备结果，不触发重新准备或平台调用。
     *
     * @param context 当前空间读取成员
     * @param planTargetId 计划目标
     * @param packageRequestId 原发布包请求键
     * @param requestHash 原请求输入摘要
     * @param requestType 原请求动作类型
     * @param expectedTargetVersion 原请求目标 CAS
     * @param expectedCurrentVersionId 原 reprepare 请求当前包版本 CAS
     * @return 已观察到的不可变版本或未观察到标记
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PublishPackageRecoveryVO recover(WorkspaceRequestContext context, Long planTargetId,
            String packageRequestId, String requestHash, String requestType,
            Long expectedTargetVersion, Long expectedCurrentVersionId) {
        if (context == null || planTargetId == null || planTargetId <= 0
                || packageRequestId == null || !packageRequestId.matches("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")
                || requestHash == null || !requestHash.matches("[a-f0-9]{64}")
                || !(REQUEST_TYPE_PREPARE.equals(requestType) || REQUEST_TYPE_REPREPARE.equals(requestType))
                || expectedTargetVersion == null || expectedTargetVersion < 0
                || (REQUEST_TYPE_PREPARE.equals(requestType) && expectedCurrentVersionId != null)
                || (REQUEST_TYPE_REPREPARE.equals(requestType)
                    && (expectedCurrentVersionId == null || expectedCurrentVersionId <= 0))) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_READ);
        var target = targetMapper.selectOne(Wrappers.<TbPublishPlanTarget>lambdaQuery()
                .eq(TbPublishPlanTarget::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPlanTarget::getId, planTargetId)
                .eq(TbPublishPlanTarget::getDeleted, 0));
        if (target == null) throw new BusinessException(Code.PUBLISH_PLAN_NOT_FOUND);
        var version = versionMapper.findRequest(context.getWorkspaceId(), planTargetId, packageRequestId);
        if (version == null) {
            return new PublishPackageRecoveryVO(false, packageRequestId, null, requestType,
                    String.valueOf(expectedTargetVersion), expectedCurrentVersionId == null ? null
                            : String.valueOf(expectedCurrentVersionId), String.valueOf(planTargetId),
                    null, null, null, false, false, "query", null);
        }
        if (!Objects.equals(version.getRequestHash(), requestHash)
                || !Objects.equals(version.getRequestType(), requestType)
                || !Objects.equals(version.getPlanTargetId(), planTargetId)
                || !Objects.equals(version.getExpectedTargetVersion(), expectedTargetVersion)
                || !Objects.equals(version.getExpectedCurrentVersionId(), expectedCurrentVersionId)) {
            throw new BusinessException(Code.PUBLISH_PACKAGE_REQUEST_CONFLICT);
        }
        var header = target.getPublishPackageId() == null ? null : packageMapper.selectOne(
                Wrappers.<TbPublishPackage>lambdaQuery()
                        .eq(TbPublishPackage::getWorkspaceId, context.getWorkspaceId())
                        .eq(TbPublishPackage::getId, target.getPublishPackageId())
                        .eq(TbPublishPackage::getPlanTargetId, planTargetId)
                        .eq(TbPublishPackage::getDeleted, 0));
        if (header == null || !Objects.equals(header.getId(), version.getPublishPackageId())
                || !Objects.equals(target.getPublishPackageId(), header.getId())
                || !Objects.equals(header.getPlanTargetId(), planTargetId)
                || !Objects.equals(header.getWorkspaceId(), context.getWorkspaceId())) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        boolean current = header != null && Objects.equals(header.getCurrentVersionId(), version.getId());
        return new PublishPackageRecoveryVO(true, version.getRequestId(), version.getRequestHash(),
                version.getRequestType(), String.valueOf(version.getExpectedTargetVersion()),
                version.getExpectedCurrentVersionId() == null ? null : String.valueOf(version.getExpectedCurrentVersionId()),
                String.valueOf(planTargetId), id(version.getId()), version.getVersionNo(), version.getStatus(),
                current, false, current ? "review" : "readCurrent", versionView(version));
    }

    private String requestHash(WorkspaceRequestContext context, PublishPackageVersionPrepareForm form,
            Long expectedCurrentVersionId, String requestType) {
        try {
            return PublishPackageRequestHash.sha256(requestType, context.getWorkspaceId(), form.planTargetId(),
                    form.expectedTargetVersion(), expectedCurrentVersionId, form.payloadJson());
        } catch (RuntimeException exception) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "发布包请求摘要无法计算");
        }
    }

    private ContentDocumentDTO.ImageEvidence evidence(ImmutableImageRefDTO image) {
        return new ContentDocumentDTO.ImageEvidence(image.schemaVersion(), image.contentType(),
                image.sizeBytes(), image.width(), image.height(), image.checksum());
    }

    /** 图片组至少有一个平台媒体角色按原顺序包含全部原图；其他角色只能复用这些原图。 */
    private void requireCompleteGallery(ContentDocumentDTO document, JsonNode manifest) {
        if (document.contentType() != CreationContentTypeEnum.IMAGE) return;
        List<Long> original = document.media().stream().map(ContentDocumentDTO.MediaRef::assetId).toList();
        if (original.isEmpty() || manifest == null || !manifest.isObject()) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "图片作品缺少完整的原图投影");
        }
        boolean complete = false;
        var roles = manifest.fields();
        while (roles.hasNext()) {
            var role = roles.next();
            if ("schemaVersion".equals(role.getKey())) continue;
            if (!role.getValue().isArray()) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "图片媒体角色无效");
            }
            List<Long> ids = new ArrayList<>();
            for (JsonNode item : role.getValue()) {
                if (!item.path("assetId").isIntegralNumber() || !item.path("assetId").canConvertToLong()
                        || !original.contains(item.path("assetId").longValue())) {
                    throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "平台投影包含非本次原图");
                }
                ids.add(item.path("assetId").longValue());
            }
            complete |= ids.equals(original);
        }
        if (!complete) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "平台投影遗漏或打乱图片组原图");
        }
    }

    /**
     * 只读恢复目标当前已绑定的包版本，不根据客户端版本号猜测最终载荷。
     *
     * @param context 当前空间成员，需发布及账号读取权限
     * @param planTargetId 明确的计划目标 ID
     * @return 当前包版本摘要，不重新准备、不调用外部平台
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PublishPackageVersionVO currentVersion(WorkspaceRequestContext context, Long planTargetId) {
        if (context == null || planTargetId == null || planTargetId <= 0) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_READ);
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.ACCOUNT_READ);
        var target = targetMapper.selectOne(Wrappers.<TbPublishPlanTarget>lambdaQuery()
                .eq(TbPublishPlanTarget::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPlanTarget::getId, planTargetId).eq(TbPublishPlanTarget::getDeleted, 0));
        if (target == null || target.getPublishPackageId() == null) {
            throw new BusinessException(Code.PUBLISH_PLAN_NOT_FOUND);
        }
        var plan = planMapper.selectOne(Wrappers.<TbPublishPlan>lambdaQuery()
                .eq(TbPublishPlan::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPlan::getId, target.getPlanId()).eq(TbPublishPlan::getDeleted, 0));
        var header = packageMapper.selectOne(Wrappers.<TbPublishPackage>lambdaQuery()
                .eq(TbPublishPackage::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPackage::getId, target.getPublishPackageId())
                .eq(TbPublishPackage::getPlanTargetId, planTargetId)
                .eq(TbPublishPackage::getDeleted, 0));
        if (plan == null || header == null || header.getCurrentVersionId() == null) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var version = versionMapper.selectOne(Wrappers.<TbPublishPackageVersion>lambdaQuery()
                .eq(TbPublishPackageVersion::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPackageVersion::getId, header.getCurrentVersionId())
                .eq(TbPublishPackageVersion::getPlanTargetId, planTargetId)
                .eq(TbPublishPackageVersion::getPublishPackageId, header.getId())
                .eq(TbPublishPackageVersion::getDeleted, 0));
        if (version == null || !Objects.equals(version.getVersionNo(), header.getPackageVersionNo())
                || !Objects.equals(version.getPayloadJson(), header.getPackageJson())
                || !Objects.equals(version.getPayloadHash(), DigestUtil.sha256Hex(
                        version.getPayloadJson() + "\n" + version.getMediaManifestJson()))
                || !Objects.equals(version.getContentBodyId(), plan.getContentBodyId())
                || !Objects.equals(version.getPlatformAccountId(), target.getPlatformAccountId())
                || !Objects.equals(version.getSceneKey(), target.getSceneKey())
                || !Objects.equals(version.getPlatformKey(), target.getPlatformKey())) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        return versionView(version);
    }

    /**
     * 读取服务端实际冻结的文章包；仅作为隔离预览数据，不重新投影或执行发送。
     *
     * @param context 当前空间成员，需发布及账号读取权限
     * @param planTargetId 计划内明确目标 ID
     * @param packageVersionId 目标关联的不可变版本 ID
     * @return 账号、动作和完整可见图文；确认仍须校验规则与身份当前资格
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PublishArticlePackagePreviewVO previewArticle(
            WorkspaceRequestContext context, Long planTargetId, Long packageVersionId) {
        if (context == null || planTargetId == null || planTargetId <= 0
                || packageVersionId == null || packageVersionId <= 0) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_READ);
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.ACCOUNT_READ);
        var target = targetMapper.selectOne(Wrappers.<TbPublishPlanTarget>lambdaQuery()
                .eq(TbPublishPlanTarget::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPlanTarget::getId, planTargetId).eq(TbPublishPlanTarget::getDeleted, 0));
        if (target == null || target.getPublishPackageId() == null) {
            throw new BusinessException(Code.PUBLISH_PLAN_NOT_FOUND);
        }
        var plan = planMapper.selectOne(Wrappers.<TbPublishPlan>lambdaQuery()
                .eq(TbPublishPlan::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPlan::getId, target.getPlanId()).eq(TbPublishPlan::getDeleted, 0));
        if (plan == null) throw new BusinessException(Code.PUBLISH_PLAN_NOT_FOUND);
        var version = versionMapper.selectOne(Wrappers.<TbPublishPackageVersion>lambdaQuery()
                .eq(TbPublishPackageVersion::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPackageVersion::getId, packageVersionId)
                .eq(TbPublishPackageVersion::getPlanTargetId, planTargetId)
                .eq(TbPublishPackageVersion::getPublishPackageId, target.getPublishPackageId())
                .eq(TbPublishPackageVersion::getDeleted, 0));
        if (version == null || !Objects.equals(version.getPlatformAccountId(), target.getPlatformAccountId())
                || !Objects.equals(version.getSceneKey(), target.getSceneKey())
                || !Objects.equals(version.getPlatformKey(), target.getPlatformKey())
                || !Objects.equals(version.getContentBodyId(), plan.getContentBodyId())) {
            throw new BusinessException(Code.PUBLISH_PLAN_NOT_FOUND);
        }
        var scene = catalogService.scene(target.getSceneKey());
        var rule = ruleService.rule(version.getRuleBundleId());
        if (rule == null || !Objects.equals(rule.ruleHash(), version.getRuleHash())
                || !Objects.equals(scene.platformKey(), target.getPlatformKey())) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var projector = projectorRegistry.require(rule.spec().adapterKey(), scene);
        if (!projector.supportsArticleHtmlPreview()) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "当前场景没有可用的图文 HTML 预览");
        }
        JsonNode manifest = requireObject(version.getMediaManifestJson(), "媒体清单");
        JsonNode payload = requireObject(version.getPayloadJson(), "平台载荷");
        if (!Objects.equals(version.getPayloadHash(),
                DigestUtil.sha256Hex(version.getPayloadJson() + "\n" + version.getMediaManifestJson()))) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        List<PublishArticlePackagePreviewVO.ImageVO> images = previewImages(context, manifest);
        JsonNode fields = payload.path("fields");
        if (!fields.isObject() || !fields.path("title").isTextual()
                || !fields.path("content").isTextual()
                || !CreationContentTypeEnum.ARTICLE.getValue().equals(payload.path("contentType").asText())) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var identity = identityService.snapshot(context, target.getPlatformAccountId());
        if (!Objects.equals(identity.platformKey(), target.getPlatformKey())) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        JsonNode difference = requireObject(version.getDifferenceJson(), "差异");
        protocolExecution.read(version);
        return new PublishArticlePackagePreviewVO(String.valueOf(version.getId()),
                String.valueOf(target.getId()), version.getPayloadHash(), version.getStatus(),
                target.getPlatformKey(), String.valueOf(identity.id()), identity.name(),
                identity.identityBinding(), target.getSceneKey(), target.getDeliveryAction(),
                String.valueOf(version.getRuleBundleId()), fields.path("title").asText(),
                fields.path("content").asText(), fields.path("digest").asText(""),
                fields.path("author").asText(""), difference.path("schemaAccepted").asBoolean(false), images, version.getExecutionContractHash());
    }

    /**
     * 只读核对并返回最终图集包，保留原图片顺序；不读取对象字节或执行平台上传。
     *
     * @param context 当前空间成员，需发布及账号读取权限
     * @param planTargetId 当前计划中的图集目标
     * @param packageVersionId 与目标绑定的不可变包版本
     * @return 冻结标题、配文、账号、动作和经素材 Owner 核对的有序原图证据
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PublishGalleryPackagePreviewVO previewGallery(WorkspaceRequestContext context,
            Long planTargetId, Long packageVersionId) {
        if (context == null || planTargetId == null || planTargetId <= 0
                || packageVersionId == null || packageVersionId <= 0) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_READ);
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.ACCOUNT_READ);
        var target = targetMapper.selectOne(Wrappers.<TbPublishPlanTarget>lambdaQuery()
                .eq(TbPublishPlanTarget::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPlanTarget::getId, planTargetId).eq(TbPublishPlanTarget::getDeleted, 0));
        if (target == null || target.getPublishPackageId() == null) {
            throw new BusinessException(Code.PUBLISH_PLAN_NOT_FOUND);
        }
        var plan = planMapper.selectOne(Wrappers.<TbPublishPlan>lambdaQuery()
                .eq(TbPublishPlan::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPlan::getId, target.getPlanId()).eq(TbPublishPlan::getDeleted, 0));
        var version = versionMapper.selectOne(Wrappers.<TbPublishPackageVersion>lambdaQuery()
                .eq(TbPublishPackageVersion::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPackageVersion::getId, packageVersionId)
                .eq(TbPublishPackageVersion::getPlanTargetId, planTargetId)
                .eq(TbPublishPackageVersion::getPublishPackageId, target.getPublishPackageId())
                .eq(TbPublishPackageVersion::getDeleted, 0));
        if (plan == null || version == null
                || !Objects.equals(version.getPlatformAccountId(), target.getPlatformAccountId())
                || !Objects.equals(version.getSceneKey(), target.getSceneKey())
                || !Objects.equals(version.getPlatformKey(), target.getPlatformKey())
                || !Objects.equals(version.getContentBodyId(), plan.getContentBodyId())
                || !Objects.equals(version.getPayloadHash(), DigestUtil.sha256Hex(
                        version.getPayloadJson() + "\n" + version.getMediaManifestJson()))) {
            throw new BusinessException(Code.PUBLISH_PLAN_NOT_FOUND);
        }
        var scene = catalogService.scene(target.getSceneKey());
        var rule = ruleService.rule(version.getRuleBundleId());
        if (rule == null || !Objects.equals(rule.ruleHash(), version.getRuleHash())
                || !Objects.equals(scene.platformKey(), target.getPlatformKey())) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        projectorRegistry.require(rule.spec().adapterKey(), scene);
        JsonNode payload = requireObject(version.getPayloadJson(), "平台载荷");
        JsonNode fields = payload.path("fields");
        JsonNode manifest = requireObject(version.getMediaManifestJson(), "媒体清单");
        if (!CreationContentTypeEnum.IMAGE.getValue().equals(payload.path("contentType").asText())
                || !"imageGallery".equals(payload.path("presentationSubtype").asText())
                || !fields.isObject() || fields.size() != 2
                || !fields.path("title").isTextual() || !fields.path("content").isTextual()
                || manifest.size() != 2 || !manifest.path("schemaVersion").isIntegralNumber()
                || manifest.path("schemaVersion").intValue()
                    != PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION
                || !manifest.path("images").isArray() || manifest.path("images").isEmpty()
                || manifest.path("images").size() > 20) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var images = new ArrayList<PublishGalleryPackagePreviewVO.ImageVO>();
        for (JsonNode entry : manifest.path("images")) {
            if (!entry.isObject() || entry.size() != 6 || !entry.path("assetId").isIntegralNumber()
                    || !entry.path("assetId").canConvertToLong() || !entry.path("checksum").isTextual()) {
                throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            }
            var image = immutableImageService.reference(context, entry.path("assetId").longValue());
            if (!image.checksum().equals(entry.path("checksum").textValue())
                    || !image.contentType().equals(entry.path("contentType").asText())
                    || image.sizeBytes() != entry.path("sizeBytes").asLong(-1)
                    || image.width() != entry.path("width").asInt(-1)
                    || image.height() != entry.path("height").asInt(-1)) {
                throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            }
            images.add(new PublishGalleryPackagePreviewVO.ImageVO(images.size(), String.valueOf(image.assetId()),
                    image.checksum(), image.contentType(), image.sizeBytes(), image.width(), image.height()));
        }
        var identity = identityService.snapshot(context, target.getPlatformAccountId());
        if (!Objects.equals(identity.platformKey(), target.getPlatformKey())) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        JsonNode difference = requireObject(version.getDifferenceJson(), "差异");
        protocolExecution.read(version);
        return new PublishGalleryPackagePreviewVO(String.valueOf(version.getId()), String.valueOf(target.getId()),
                version.getPayloadHash(), version.getStatus(), target.getPlatformKey(),
                String.valueOf(identity.id()), identity.name(), identity.identityBinding(),
                target.getSceneKey(), target.getDeliveryAction(), String.valueOf(version.getRuleBundleId()),
                fields.path("title").textValue(), fields.path("content").textValue(),
                difference.path("schemaAccepted").asBoolean(false), List.copyOf(images), version.getExecutionContractHash());
    }

    /**
     * 只读审阅任意已接入投影的冻结字段和资产证据；不把未知媒体结构静默解释为可发送。
     *
     * @param context 当前空间内同时具有发布与账号读取权限的成员
     * @param planTargetId 所属计划目标
     * @param packageVersionId 原冻结版本
     * @return 文字字段、差异、媒体及真实目标；不调用平台或生成可变包
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PublishPackageReviewVO review(WorkspaceRequestContext context, Long planTargetId, Long packageVersionId) {
        if (context == null || planTargetId == null || planTargetId <= 0
                || packageVersionId == null || packageVersionId <= 0) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_READ);
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.ACCOUNT_READ);
        var target = targetMapper.selectOne(Wrappers.<TbPublishPlanTarget>lambdaQuery()
                .eq(TbPublishPlanTarget::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPlanTarget::getId, planTargetId).eq(TbPublishPlanTarget::getDeleted, 0));
        if (target == null || target.getPublishPackageId() == null) {
            throw new BusinessException(Code.PUBLISH_PLAN_NOT_FOUND);
        }
        var plan = planMapper.selectOne(Wrappers.<TbPublishPlan>lambdaQuery()
                .eq(TbPublishPlan::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPlan::getId, target.getPlanId()).eq(TbPublishPlan::getDeleted, 0));
        var version = versionMapper.selectOne(Wrappers.<TbPublishPackageVersion>lambdaQuery()
                .eq(TbPublishPackageVersion::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPackageVersion::getId, packageVersionId)
                .eq(TbPublishPackageVersion::getPlanTargetId, planTargetId)
                .eq(TbPublishPackageVersion::getPublishPackageId, target.getPublishPackageId())
                .eq(TbPublishPackageVersion::getDeleted, 0));
        if (plan == null || version == null
                || !Objects.equals(version.getContentBodyId(), plan.getContentBodyId())
                || !Objects.equals(version.getPlatformAccountId(), target.getPlatformAccountId())
                || !Objects.equals(version.getPlatformKey(), target.getPlatformKey())
                || !Objects.equals(version.getSceneKey(), target.getSceneKey())
                || !Objects.equals(version.getPayloadHash(), DigestUtil.sha256Hex(
                        version.getPayloadJson() + "\n" + version.getMediaManifestJson()))) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var payload = requireObject(version.getPayloadJson(), "冻结载荷");
        var fields = payload.path("fields");
        var difference = requireObject(version.getDifferenceJson(), "平台差异");
        if (!fields.isObject() || !difference.path("schemaAccepted").isBoolean()
                || !difference.path("missingRequiredFields").isArray()) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var actualFields = new ArrayList<PublishPackageReviewVO.FieldVO>();
        fields.fields().forEachRemaining(entry -> actualFields.add(new PublishPackageReviewVO.FieldVO(
                entry.getKey(), entry.getValue().isTextual() ? entry.getValue().textValue() : entry.getValue().toString())));
        var missing = new ArrayList<String>();
        difference.path("missingRequiredFields").forEach(value -> {
            if (!value.isTextual()) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            missing.add(value.textValue());
        });
        var identity = identityService.snapshot(context, target.getPlatformAccountId());
        if (!Objects.equals(identity.platformKey(), target.getPlatformKey())) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var rule = ruleService.rule(version.getRuleBundleId());
        Set<String> supported = Set.of();
        boolean htmlPreviewSupported = false;
        if (rule != null && Objects.equals(rule.ruleHash(), version.getRuleHash())) {
            try {
                var scene = catalogService.scene(target.getSceneKey());
                if (Objects.equals(scene.platformKey(), target.getPlatformKey())
                        && projectorRegistry.available(rule.spec().adapterKey(), scene)) {
                    var projector = projectorRegistry.require(rule.spec().adapterKey(), scene);
                    supported = projector.editableFields();
                    htmlPreviewSupported = CreationContentTypeEnum.ARTICLE.getValue().equals(scene.contentType())
                            && Objects.equals(scene.contentType(), payload.path("contentType").asText())
                            && Objects.equals(scene.presentationSubtype(), payload.path("presentationSubtype").asText(null))
                            && projector.supportsArticleHtmlPreview();
                }
            } catch (BusinessException ignored) {
                // 历史包仍可审阅；目录或投影器已移除时不提供编辑入口。
            }
        }
        Set<String> editableKeys = supported;
        var editable = rule == null ? List.<PublishPackageReviewVO.EditableFieldVO>of() : rule.spec().fields().stream()
                .filter(field -> field.source() == PlatformFieldSourceEnum.USER && editableKeys.contains(field.key()))
                .filter(field -> "string".equals(rule.spec().fieldsSchema()
                        .path("properties").path(field.key()).path("type").asText()))
                .map(field -> {
                    var property = rule.spec().fieldsSchema().path("properties").path(field.key());
                    int maxLength = property.path("maxLength").isIntegralNumber()
                            ? Math.min(8000, property.path("maxLength").asInt()) : 8000;
                    var values = property.path("enum");
                    if (values.isArray() && (!values.elements().hasNext()
                            || !java.util.stream.StreamSupport.stream(values.spliterator(), false)
                                .allMatch(JsonNode::isTextual))) {
                        return null;
                    }
                    List<String> options = values.isArray()
                            ? java.util.stream.StreamSupport.stream(values.spliterator(), false)
                                .map(JsonNode::textValue).toList() : List.of();
                    boolean required = java.util.stream.StreamSupport.stream(
                            rule.spec().fieldsSchema().path("required").spliterator(), false)
                            .anyMatch(value -> field.key().equals(value.asText()));
                    return new PublishPackageReviewVO.EditableFieldVO(
                            field.key(), field.label(), maxLength, required, options);
                }).filter(Objects::nonNull).toList();
        JsonNode manifest = requireObject(version.getMediaManifestJson(), "媒体清单");
        var images = reviewImages(context, manifest);
        PublishPackageReviewVO.ArticleHtmlPreviewVO articlePreview = null;
        if (htmlPreviewSupported && fields.path("title").isTextual() && fields.path("content").isTextual()
                && images.stream().allMatch(image -> Set.of("cover", "inlineImages").contains(image.role()))) {
            articlePreview = new PublishPackageReviewVO.ArticleHtmlPreviewVO(
                    fields.path("title").textValue(), fields.path("content").textValue());
        }
        protocolExecution.read(version);
        return new PublishPackageReviewVO(String.valueOf(version.getId()), String.valueOf(target.getId()),
                version.getPayloadHash(), version.getStatus(), target.getPlatformKey(), String.valueOf(identity.id()),
                identity.name(), identity.identityBinding(), target.getSceneKey(), target.getDeliveryMode(),
                target.getDeliveryAction(), String.valueOf(version.getRuleBundleId()),
                difference.path("schemaAccepted").booleanValue(), List.copyOf(missing), List.copyOf(actualFields),
                editable, images, articlePreview, version.getExecutionContractHash());
    }

    /** 仅接受冻结资产清单协议；未来新增媒体协议须实现对应审阅，不允许只显示文件名就确认。 */
    private List<PublishPackageReviewVO.ImageVO> reviewImages(WorkspaceRequestContext context, JsonNode manifest) {
        if (manifest.isEmpty()) return List.of();
        if (!manifest.path("schemaVersion").isIntegralNumber()
                || manifest.path("schemaVersion").intValue()
                    != PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var result = new ArrayList<PublishPackageReviewVO.ImageVO>();
        manifest.fields().forEachRemaining(entry -> {
            if ("schemaVersion".equals(entry.getKey())) return;
            if (!entry.getValue().isArray() || result.size() + entry.getValue().size() > MAX_PREVIEW_IMAGES) {
                throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            }
            int position = 0;
            for (JsonNode image : entry.getValue()) {
                if (!image.isObject() || image.size() != 6 || !image.path("assetId").isIntegralNumber()
                        || !image.path("assetId").canConvertToLong() || !image.path("checksum").isTextual()) {
                    throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
                }
                var asset = immutableImageService.reference(context, image.path("assetId").longValue());
                if (!Objects.equals(asset.checksum(), image.path("checksum").textValue())
                        || !Objects.equals(asset.contentType(), image.path("contentType").asText())
                        || asset.sizeBytes() != image.path("sizeBytes").asLong(-1)
                        || asset.width() != image.path("width").asInt(-1)
                        || asset.height() != image.path("height").asInt(-1)) {
                    throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
                }
                result.add(new PublishPackageReviewVO.ImageVO(entry.getKey(), position++,
                        String.valueOf(asset.assetId()), asset.checksum(), asset.contentType(), asset.sizeBytes(),
                        asset.width(), asset.height()));
            }
        });
        return List.copyOf(result);
    }

    private List<PublishArticlePackagePreviewVO.ImageVO> previewImages(
            WorkspaceRequestContext context, JsonNode manifest) {
        if (manifest.isEmpty()) return List.of();
        if (!manifest.path("schemaVersion").isIntegralNumber()
                || manifest.path("schemaVersion").intValue()
                    != PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION
                || manifest.size() > 3) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var result = new ArrayList<PublishArticlePackagePreviewVO.ImageVO>();
        manifest.fields().forEachRemaining(entry -> {
            if ("schemaVersion".equals(entry.getKey())) return;
            if (!Set.of("cover", "inlineImages").contains(entry.getKey())
                    || !entry.getValue().isArray()
                    || "cover".equals(entry.getKey()) && entry.getValue().size() > 1
                    || result.size() + entry.getValue().size() > MAX_PREVIEW_IMAGES) {
                throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            }
            int position = 0;
            for (JsonNode item : entry.getValue()) {
                if (!item.isObject() || item.size() != 6 || !item.path("assetId").isIntegralNumber()
                        || !item.path("assetId").canConvertToLong()
                        || !item.path("checksum").isTextual()) {
                    throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
                }
                var image = immutableImageService.reference(context, item.path("assetId").longValue());
                if (!image.checksum().equals(item.path("checksum").textValue())
                        || !image.contentType().equals(item.path("contentType").asText())
                        || image.sizeBytes() != item.path("sizeBytes").asLong(-1)
                        || image.width() != item.path("width").asInt(-1)
                        || image.height() != item.path("height").asInt(-1)) {
                    throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
                }
                result.add(new PublishArticlePackagePreviewVO.ImageVO(entry.getKey(), position++,
                        String.valueOf(image.assetId()), image.checksum(), image.contentType(),
                        image.sizeBytes(), image.width(), image.height()));
            }
        });
        return List.copyOf(result);
    }

    private JsonNode requireObject(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, label + "不能为空");
        }
        if (value.length() > MAX_JSON_CHARS) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, label + "超过大小限制");
        }
        try {
            JsonNode node = objectMapper.readTree(value);
            if (node == null || !node.isObject()) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, label + "必须是 JSON 对象");
            }
            return node;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, label + "不是合法 JSON");
        }
    }

    private void requireJson(String value) {
        if (value == null || value.isBlank()) return;
        if (value.length() > MAX_JSON_CHARS) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "平台准备载荷超过大小限制");
        }
        try {
            objectMapper.readTree(value);
        } catch (Exception e) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "平台准备载荷不是合法 JSON");
        }
    }

    private JsonNode requireObjectOrEmpty(String value, String label) {
        if (value == null || value.isBlank()) {
            return objectMapper.createObjectNode();
        }
        JsonNode node = requireObject(value, label);
        return node;
    }

    /**
     * 生成服务端权威差异摘要；不保存平台正文或用户原始提示，避免把前端声明当作确认事实。
     */
    private String serverDifference(PlatformRuleSpecDTO spec, JsonNode fields, boolean accepted,
            ContentDocumentDTO document, JsonNode manifest) {
        ObjectNode difference = objectMapper.createObjectNode();
        difference.put("schemaAccepted", accepted);
        difference.put("fieldCount", fields.size());
        difference.put("sourceSchemaVersion", document.schemaVersion());
        difference.put("inlineImageCount", manifest.path("inlineImages").size());
        difference.put("coverCount", manifest.path("cover").size());
        difference.put("galleryImageCount", manifest.path("images").size());
        List<String> missingFields = new ArrayList<>();
        spec.fieldsSchema().path("required").forEach(required -> {
            if (!fields.has(required.asText())) {
                missingFields.add(required.asText());
            }
        });
        difference.set("missingRequiredFields", objectMapper.valueToTree(missingFields));
        difference.put("source", "server");
        return difference.toString();
    }

    private PublishPackageVersionVO versionView(TbPublishPackageVersion version) {
        protocolExecution.read(version);
        return new PublishPackageVersionVO(id(version.getId()), id(version.getPublishPackageId()),
                id(version.getPlanTargetId()), version.getVersionNo(), version.getRequestId(), version.getRequestHash(),
                version.getRequestType(), version.getPlatformKey(),
                version.getSceneKey(), id(version.getRuleBundleId()), version.getRuleHash(),
                version.getAdapterKey(), id(version.getTestGrantId()), version.getStatus(), version.getPayloadHash(), version.getExecutionContractHash());
    }

    private String id(Long value) {
        return value == null ? null : value.toString();
    }
}
