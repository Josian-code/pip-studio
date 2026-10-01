package com.pip.studio.module.publish.service;

import com.pip.studio.module.publish.model.dto.PublishDetail;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ArticlePublishSnapshotDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.operation.model.dto.MetricSourceRefDTO;
import com.pip.studio.module.operation.service.MetricService;
import com.pip.studio.module.publish.model.dto.PublishAttemptRefDTO;
import com.pip.studio.module.publish.model.dto.PublishPackageRefDTO;
import com.pip.studio.module.publish.model.form.PublishPackageCreateForm;
import com.pip.studio.module.publish.model.vo.PublishAttemptVO;
import com.pip.studio.module.publish.model.vo.PublishDraftVO;
import com.pip.studio.module.publish.model.vo.PublishPackageDetailVO;
import com.pip.studio.module.publish.model.vo.PublishPackageVO;
import com.pip.studio.module.publish.model.vo.PublishReceiptVO;
import com.pip.studio.module.publish.entity.TbPublishAttempt;
import com.pip.studio.module.publish.mapper.TbPublishAttemptMapper;
import com.pip.studio.module.publish.entity.TbPublishDraft;
import com.pip.studio.module.publish.mapper.TbPublishDraftMapper;
import com.pip.studio.module.publish.entity.TbPublishPackage;
import com.pip.studio.module.publish.mapper.TbPublishPackageMapper;
import com.pip.studio.module.publish.entity.TbPublishReceipt;
import com.pip.studio.module.publish.service.adapter.WechatDraftAdapterDefinition;
import com.pip.studio.module.publish.mapper.TbPublishReceiptMapper;
import com.pip.studio.module.operation.service.ReviewService;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * 发布包用例服务。
 */
@Service
@RequiredArgsConstructor
public class PublishService {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    public static final String PLATFORM_WECHAT_OFFICIAL_ACCOUNT = "wechat_mp";
    /** 微信草稿历史尝试与新代码注册共用同一个稳定适配器键。 */
    public static final String ADAPTER_WECHAT_OFFICIAL_ACCOUNT = WechatDraftAdapterDefinition.ADAPTER_KEY;
    public static final String PACKAGE_TYPE_WECHAT_ARTICLE_DRAFT = "wechatArticleDraft";
    public static final String PACKAGE_TYPE_WECHAT_NEWSPIC_DRAFT = "wechatNewspicDraft";
    public static final String DRAFT_TYPE_WECHAT_ARTICLE = "wechatArticleDraft";
    public static final String DRAFT_TYPE_WECHAT_NEWSPIC = "wechatNewspicDraft";
    public static final String STATUS_PREPARED = "prepared";
    public static final String STATUS_SUBMITTED = "submitted";
    public static final String STATUS_SUCCEEDED = "succeeded";
    public static final String STATUS_FAILED = "failed";
    public static final String ACTION_CREATE_DRAFT = "createDraft";
    public static final String FAILURE_CREDENTIAL_INVALID = "credentialInvalid";
    public static final String FAILURE_RATE_LIMITED = "rateLimited";
    public static final String FAILURE_CONTENT_RULE_VIOLATION = "contentRuleViolation";
    public static final String FAILURE_MEDIA_UPLOAD_FAILED = "mediaUploadFailed";
    public static final String FAILURE_PLATFORM_API_ERROR = "platformApiError";
    public static final String FAILURE_NETWORK_ERROR = "networkError";
    public static final String FAILURE_MANUAL_HANDOFF_REQUIRED = "manualHandoffRequired";
    public static final String FAILURE_UNKNOWN = "unknown";

    private final TbPublishPackageMapper publishPackageMapper;
    private final TbPublishAttemptMapper publishAttemptMapper;
    private final TbPublishDraftMapper publishDraftMapper;
    private final TbPublishReceiptMapper publishReceiptMapper;
    private final WorkspaceService workspaceApplicationService;
    private final CommandService commandApplicationService;
    private final ContentService contentApplicationService;
    private final AuditLogService auditLogApplicationService;
    private final MetricService metricApplicationService;
    private final ReviewService reviewApplicationService;
    private final ObjectStorageService objectStorageService;
    private final LegacyPublishDistributionGuardService legacyDistributionGuard;

    /**
     * 在生成或提交发布包前复核当前操作者资格，不以历史 OWNER 快照放行。
     *
     * @param workspaceId 已持久化或经过解析的目标空间
     * @param operatorUserId 真实操作者
     */
    public void requireSubmissionPermission(Long workspaceId, Long operatorUserId) {
        workspaceApplicationService.requirePermission(workspaceId, operatorUserId, WorkspacePermissionEnum.PUBLISH_WRITE);
    }

    /**
     * 创建发布包。存在相同幂等键时返回已有记录。
     *
     * @param context 工作空间上下文
     * @param request 创建请求
     * @return 发布包记录
     */
    @Transactional(rollbackFor = Exception.class)
    public TbPublishPackage createPublishPackage(WorkspaceRequestContext context, PublishPackageCreateForm request) {
        requireWorkspaceMember(context);
        requireSubmissionPermission(context.getWorkspaceId(), context.getOperatorUserId());
        if (request == null || request.getContentItemId() == null || request.getPlatformKey() == null
                || request.getPackageType() == null || request.getContentType() == null
                || !Objects.equals(context.getWorkspaceId(), request.getWorkspaceId())) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        String platformKey = request.getPlatformKey().trim();
        Long identity = legacyDistributionGuard.lockLegacyCreation(context.getWorkspaceId(),
                request.getContentItemId(), platformKey);
        if (request.getCommandId() != null) {
            commandApplicationService.requireCommandRef(context.getWorkspaceId(), request.getCommandId());
        }
        String idempotencyKey = blank(request.getIdempotencyKey());
        if (!idempotencyKey.isBlank()) {
            TbPublishPackage existing = findByIdempotencyKey(context.getWorkspaceId(), idempotencyKey);
            if (existing != null) {
                var locked = legacyDistributionGuard.lockLegacyPackage(context.getWorkspaceId(), existing.getId());
                Long accountId = request.getPlatformAccountId() == null
                        ? context.getActivePlatformAccountId() : request.getPlatformAccountId();
                if (!Objects.equals(locked.getContentItemId(), identity)
                        || !Objects.equals(locked.getPlatformKey(), platformKey)
                        || !Objects.equals(locked.getPlatformAccountId(), accountId)
                        || !Objects.equals(locked.getPackageType(), request.getPackageType().trim())
                        || !STATUS_PREPARED.equals(locked.getStatus())
                        || locked.getJobId() != null
                        || locked.getLegacyDispatchStartedTime() != null
                        || locked.getCommandId() != null && !Objects.equals(locked.getCommandId(), request.getCommandId())
                        || publishPackageMapper.hasLegacyAttempt(context.getWorkspaceId(), locked.getId())) {
                    throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                            "历史发布包已绑定任务、已执行或目标变化，请核对原发布记录");
                }
                updatePackageCommandIfMissing(context, existing, request.getCommandId());
                return requirePublishPackage(context.getWorkspaceId(), existing.getId());
            }
        }
        legacyDistributionGuard.requireNoLegacyHistory(context.getWorkspaceId(), identity, platformKey, null);
        TbPublishPackage publishPackage = new TbPublishPackage();
        publishPackage.setWorkspaceId(context.getWorkspaceId());
        publishPackage.setContentItemId(request.getContentItemId());
        publishPackage.setPlatformAccountId(request.getPlatformAccountId() == null ? context.getActivePlatformAccountId() : request.getPlatformAccountId());
        publishPackage.setCommandId(request.getCommandId());
        publishPackage.setJobId(request.getJobId());
        publishPackage.setPackageType(request.getPackageType().trim());
        publishPackage.setPlatformKey(request.getPlatformKey().trim());
        publishPackage.setContentType(request.getContentType().trim());
        publishPackage.setTitle(blank(request.getTitle()));
        publishPackage.setStatus(STATUS_PREPARED);
        publishPackage.setIdempotencyKey(idempotencyKey);
        publishPackage.setPackageJson(storageJson(context.getWorkspaceId(), request.getPackageJson(), "packageJson"));
        publishPackage.setPolicySnapshotJson(storageJson(context.getWorkspaceId(), request.getPolicySnapshotJson(), "policySnapshotJson"));
        publishPackage.setTraceId(blankDefault(context.getTraceId(), UUID.randomUUID().toString()));
        publishPackage.setMetaJson(storageJson(context.getWorkspaceId(), request.getMetaJson(), "metaJson"));
        publishPackage.setCreateUserId(context.getOperatorUserId());
        publishPackage.setUpdateUserId(context.getOperatorUserId());
        publishPackageMapper.insert(publishPackage);
        recordAudit(context, publishPackage, null, publishPackage.getStatus(), "publish.package.create");
        return publishPackage;
    }

    /**
     * 创建发布包并返回 HTTP 展示对象。
     *
     * @param context 工作空间上下文
     * @param request 创建请求
     * @return 发布包响应
     */
    @Transactional(rollbackFor = Exception.class)
    public PublishPackageVO createPublishPackageResponse(WorkspaceRequestContext context, PublishPackageCreateForm request) {
        return toPublishPackageVO(createPublishPackage(context, request));
    }

    /**
     * 查询发布包详情。
     *
     * @param workspaceId      工作空间 ID
     * @param publishPackageId 发布包 ID
     * @param operatorUserId   操作者用户 ID
     * @return 发布包详情
     */
    public PublishDetail getPublishPackageDetail(Long workspaceId, Long publishPackageId, Long operatorUserId) {
        requireWorkspaceMember(workspaceId, operatorUserId);
        TbPublishPackage publishPackage = requirePublishPackage(workspaceId, publishPackageId);
        List<TbPublishAttempt> attempts = publishAttemptMapper.selectList(new LambdaQueryWrapper<TbPublishAttempt>()
                .eq(TbPublishAttempt::getWorkspaceId, workspaceId)
                .eq(TbPublishAttempt::getPublishPackageId, publishPackageId)
                .orderByAsc(TbPublishAttempt::getCreateTime)
                .orderByAsc(TbPublishAttempt::getId));
        List<TbPublishDraft> drafts = publishDraftMapper.selectList(new LambdaQueryWrapper<TbPublishDraft>()
                .eq(TbPublishDraft::getWorkspaceId, workspaceId)
                .eq(TbPublishDraft::getPublishPackageId, publishPackageId)
                .orderByAsc(TbPublishDraft::getCreateTime)
                .orderByAsc(TbPublishDraft::getId));
        List<TbPublishReceipt> receipts = publishReceiptMapper.selectList(new LambdaQueryWrapper<TbPublishReceipt>()
                .eq(TbPublishReceipt::getWorkspaceId, workspaceId)
                .eq(TbPublishReceipt::getPublishPackageId, publishPackageId)
                .orderByAsc(TbPublishReceipt::getCreateTime)
                .orderByAsc(TbPublishReceipt::getId));
        return PublishDetail.builder()
                .publishPackage(toPublishPackageVO(publishPackage))
                .attempts(attempts.stream().map(this::toPublishAttemptVO).toList())
                .drafts(drafts.stream().map(this::toPublishDraftVO).toList())
                .receipts(receipts.stream().map(this::toPublishReceiptVO).toList())
                .build();
    }

    /**
     * 查询发布包详情并返回 HTTP 展示对象。
     *
     * @param workspaceId      工作空间 ID
     * @param publishPackageId 发布包 ID
     * @param operatorUserId   操作者用户 ID
     * @return 发布包详情响应
     */
    public PublishPackageDetailVO getPublishPackageDetailResponse(Long workspaceId, Long publishPackageId, Long operatorUserId) {
        PublishDetail detail = getPublishPackageDetail(workspaceId, publishPackageId, operatorUserId);
        return PublishPackageDetailVO.builder()
                .publishPackage(detail.getPublishPackage())
                .attempts(detail.getAttempts())
                .drafts(detail.getDrafts())
                .receipts(detail.getReceipts())
                .build();
    }

    /**
     * 为文章发布快照创建或复用微信草稿发布包。
     *
     * @param user      当前用户引用
     * @param account   平台账号快照
     * @param article   文章发布快照
     * @param task      任务
     * @param coverPath 封面路径
     * @return 发布包
     */
    @Transactional(rollbackFor = Exception.class)
    public TbPublishPackage prepareArticleDraftPackage(UserRefDTO user, PlatformAccountShellDTO account, ArticlePublishSnapshotDTO article, JobRefDTO task, String coverPath) {
        if (user == null || user.userId() == null || article == null || article.articleId() == null) {
            return null;
        }
        Long contentItemId = contentApplicationService.ensureArticleContentItemId(user, account, article);
        WorkspaceRequestContext context = contextFrom(user, account, "publish.article.wechat_draft");
        ObjectNode packageJson = PublishPayloads.objectNode();
        packageJson.put("articleId", article.articleId());
        packageJson.put("taskId", task == null ? null : task.jobId());
        packageJson.put("coverPath", controlledCoverReference(coverPath));
        packageJson.put("title", blank(article.title()));
        packageJson.put("summary", blank(article.summary()));
        PublishPackageCreateForm request = basePackageRequest(
                context,
                contentItemId,
                task == null ? null : task.jobId(),
                PACKAGE_TYPE_WECHAT_ARTICLE_DRAFT,
                ContentService.CONTENT_TYPE_ARTICLE,
                blank(article.title()),
                "article:" + article.articleId() + ":wechatArticleDraft"
        );
        request.setCommandId(task == null ? null : task.commandId());
        request.setPackageJson(PublishPayloads.toJsonString(packageJson));
        TbPublishPackage publishPackage = createPublishPackage(context, request);
        updatePackageJob(context, publishPackage.getId(), task == null ? null : task.jobId(), STATUS_SUBMITTED);
        return requirePublishPackage(context.getWorkspaceId(), publishPackage.getId());
    }

    /**
     * 查询文章发布快照最近一次公众号草稿发布包。
     *
     * @param user    当前用户引用
     * @param article 文章发布快照
     * @return 最近一次发布包；不存在时返回 null
     */
    public TbPublishPackage findLatestArticleDraftPackage(UserRefDTO user, ArticlePublishSnapshotDTO article) {
        if (user == null || user.userId() == null || article == null || article.articleId() == null) {
            return null;
        }
        Long workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name());
        return publishPackageMapper.selectOne(new LambdaQueryWrapper<TbPublishPackage>()
                .eq(TbPublishPackage::getWorkspaceId, workspaceId)
                .eq(TbPublishPackage::getIdempotencyKey, "article:" + article.articleId() + ":wechatArticleDraft")
                .eq(TbPublishPackage::getPackageType, PACKAGE_TYPE_WECHAT_ARTICLE_DRAFT)
                .orderByDesc(TbPublishPackage::getCreateTime)
                .orderByDesc(TbPublishPackage::getId)
                .last("limit 1"));
    }

    /**
     * 将封面引用规范成平台受控资源引用，避免发布包保存本地路径语义。
     *
     * @param coverPath 封面引用
     * @return 受控封面引用
     */
    private String controlledCoverReference(String coverPath) {
        String value = blank(coverPath).replace('\\', '/');
        return value.startsWith("pipfile/") ? value : "";
    }

    /**
     * 校验 Command 属于当前 workspace。
     *
     * @param workspaceId workspace ID
     * @param commandId   Command ID
     */
    public void requireCommandForPackage(Long workspaceId, Long commandId) {
        if (commandId != null) {
            commandApplicationService.requireCommandRef(workspaceId, commandId);
        }
    }

    /**
     * 记录文章微信草稿执行结果。
     *
     * @param user             当前用户引用
     * @param account          平台账号快照
     * @param article          文章发布快照
     * @param task             任务引用快照
     * @param publishPackageId 发布包 ID
     * @param success          是否成功
     * @param message          结果消息
     * @param resultJson       结果 JSON
     * @return 发布尝试
     */
    @Transactional(rollbackFor = Exception.class)
    public TbPublishAttempt recordArticleDraftAttempt(
            UserRefDTO user,
            PlatformAccountShellDTO account,
            ArticlePublishSnapshotDTO article,
            JobRefDTO task,
            Long publishPackageId,
            boolean success,
            String message,
            JsonNode resultJson
    ) {
        if (user == null || user.userId() == null || article == null) {
            return null;
        }
        TbPublishPackage publishPackage = publishPackageId == null
                ? prepareArticleDraftPackage(user, account, article, task, "")
                : requirePublishPackage(workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name()), publishPackageId);
        WorkspaceRequestContext context = contextFrom(user, account, "publish.article.wechat_draft");
        JsonNode responseJson = normalizedJsonNode(resultJson);
        String externalRefId = firstText(responseJson, "media_id", "mediaId");
        TbPublishAttempt attempt = createAttempt(context, publishPackage, task == null ? null : task.jobId(), success, message, responseJson, externalRefId);
        if (success) {
            createDraft(context, publishPackage, attempt, DRAFT_TYPE_WECHAT_ARTICLE, externalRefId, responseJson);
            createReceipt(context, publishPackage, attempt, "wechatDraft", externalRefId, responseJson);
            recordPostPublishOperationSignals(context, publishPackage, attempt);
        }
        updatePackageStatus(context, publishPackage.getId(), success ? STATUS_SUCCEEDED : STATUS_FAILED);
        return attempt;
    }

    /**
     * 为公众号贴图发布创建发布包。
     *
     * @param user          当前用户
     * @param account       平台账号快照
     * @param contentItemId 内容资产 ID
     * @param title         发布标题
     * @param payload       发布 Payload
     * @return 发布包
     */
    @Transactional(rollbackFor = Exception.class)
    public TbPublishPackage prepareStickerDraftPackage(UserRefDTO user, PlatformAccountShellDTO account, Long contentItemId, String title, JsonNode payload) {
        if (user == null || user.userId() == null || contentItemId == null) {
            return null;
        }
        WorkspaceRequestContext context = contextFrom(user, account, "publish.sticker.wechat_draft");
        contentApplicationService.requireContentItemOwnedByWorkspace(context.getWorkspaceId(), contentItemId);
        PublishPackageCreateForm request = basePackageRequest(
                context,
                contentItemId,
                null,
                PACKAGE_TYPE_WECHAT_NEWSPIC_DRAFT,
                ContentService.CONTENT_TYPE_STICKER_POST,
                blankDefault(title, "未命名贴图"),
                "stickerPost:" + contentItemId + ":wechatNewspicDraft"
        );
        request.setCommandId(firstLong(payload, "commandId", "command_id"));
        request.setPackageJson(PublishPayloads.toJsonString(normalizedJsonNode(payload)));
        return createPublishPackage(context, request);
    }

    /**
     * 记录公众号贴图草稿发布结果。
     *
     * @param user           当前用户引用
     * @param account        平台账号快照
     * @param publishPackage 发布包
     * @param success        是否成功
     * @param message        结果消息
     * @param responseJson   响应 JSON
     * @return 发布尝试
     */
    @Transactional(rollbackFor = Exception.class)
    TbPublishAttempt recordStickerDraftAttempt(UserRefDTO user, PlatformAccountShellDTO account, TbPublishPackage publishPackage, boolean success, String message, JsonNode responseJson) {
        if (user == null || user.userId() == null || publishPackage == null) {
            return null;
        }
        WorkspaceRequestContext context = contextFrom(user, account, "publish.sticker.wechat_draft");
        String externalRefId = firstText(responseJson, "media_id", "mediaId");
        TbPublishAttempt attempt = createAttempt(context, publishPackage, null, success, message, responseJson, externalRefId);
        if (success) {
            createDraft(context, publishPackage, attempt, DRAFT_TYPE_WECHAT_NEWSPIC, externalRefId, responseJson);
            createReceipt(context, publishPackage, attempt, "wechatNewspicDraft", externalRefId, responseJson);
            recordPostPublishOperationSignals(context, publishPackage, attempt);
        }
        updatePackageStatus(context, publishPackage.getId(), success ? STATUS_SUCCEEDED : STATUS_FAILED);
        return attempt;
    }

    private void recordPostPublishOperationSignals(WorkspaceRequestContext context, TbPublishPackage publishPackage, TbPublishAttempt attempt) {
        try {
            MetricSourceRefDTO metricSource = metricApplicationService.recordPublishAttemptMetricSourceRef(
                    context,
                    toPublishPackageRef(publishPackage),
                    toPublishAttemptRef(attempt)
            );
            reviewApplicationService.createPublishReviewTodoRef(
                    context,
                    toPublishPackageRef(publishPackage),
                    toPublishAttemptRef(attempt),
                    metricSource
            );
        } catch (Exception ignored) {
            // 运营复盘骨架是发布后的补充记录，不能影响当前发布成功链路。
        }
    }

    private PublishPackageRefDTO toPublishPackageRef(TbPublishPackage publishPackage) {
        if (publishPackage == null || publishPackage.getId() == null) {
            return null;
        }
        return new PublishPackageRefDTO(
                publishPackage.getId(),
                publishPackage.getWorkspaceId(),
                publishPackage.getContentItemId(),
                publishPackage.getPlatformAccountId()
        );
    }

    private PublishAttemptRefDTO toPublishAttemptRef(TbPublishAttempt attempt) {
        if (attempt == null || attempt.getId() == null) {
            return null;
        }
        return new PublishAttemptRefDTO(
                attempt.getId(),
                attempt.getWorkspaceId(),
                attempt.getPublishPackageId(),
                attempt.getStatus(),
                attempt.getActionType(),
                attempt.getExternalRefId(),
                attempt.getTraceId()
        );
    }

    private TbPublishAttempt createAttempt(WorkspaceRequestContext context, TbPublishPackage publishPackage, Long jobId, boolean success, String message, JsonNode responseJson, String externalRefId) {
        String failureCategory = success ? "" : classifyFailure(message, responseJson);
        ObjectNode normalizedResponseJson = normalizedAttemptResponse(responseJson, publishPackage, success, failureCategory, message);
        TbPublishAttempt attempt = new TbPublishAttempt();
        attempt.setWorkspaceId(context.getWorkspaceId());
        attempt.setPublishPackageId(publishPackage.getId());
        attempt.setContentItemId(publishPackage.getContentItemId());
        attempt.setPlatformAccountId(publishPackage.getPlatformAccountId());
        attempt.setCommandId(publishPackage.getCommandId());
        attempt.setJobId(jobId == null ? publishPackage.getJobId() : jobId);
        attempt.setAdapterKey(ADAPTER_WECHAT_OFFICIAL_ACCOUNT);
        attempt.setActionType(ACTION_CREATE_DRAFT);
        attempt.setStatus(success ? STATUS_SUCCEEDED : STATUS_FAILED);
        attempt.setFailureCategory(failureCategory);
        attempt.setErrorCode(success ? "" : "WECHAT_DRAFT_FAILED");
        attempt.setErrorMessage(success ? "" : blank(message));
        attempt.setRequestJson(publishPackage.getPackageJson());
        attempt.setResponseJson(storageText(
                context.getWorkspaceId(),
                PublishPayloads.toJsonString(normalizedResponseJson)
        ));
        attempt.setExternalRefId(blank(externalRefId));
        attempt.setStartedTime(LocalDateTime.now());
        attempt.setFinishedTime(LocalDateTime.now());
        attempt.setTraceId(blankDefault(publishPackage.getTraceId(), context.getTraceId()));
        attempt.setMetaJson(storageText(
                context.getWorkspaceId(),
                attemptMetaJson(publishPackage, success, failureCategory)
        ));
        attempt.setCreateUserId(context.getOperatorUserId());
        attempt.setUpdateUserId(context.getOperatorUserId());
        publishAttemptMapper.insert(attempt);
        return attempt;
    }

    private TbPublishDraft createDraft(WorkspaceRequestContext context, TbPublishPackage publishPackage, TbPublishAttempt attempt, String draftType, String externalRefId, JsonNode draftJson) {
        LocalDateTime now = LocalDateTime.now();
        TbPublishDraft draft = new TbPublishDraft();
        draft.setWorkspaceId(context.getWorkspaceId());
        draft.setPublishPackageId(publishPackage.getId());
        draft.setPublishAttemptId(attempt.getId());
        draft.setContentItemId(publishPackage.getContentItemId());
        draft.setPlatformAccountId(publishPackage.getPlatformAccountId());
        draft.setPlatformKey(publishPackage.getPlatformKey());
        draft.setDraftType(draftType);
        draft.setExternalDraftId(blank(externalRefId));
        draft.setExternalMediaId(blank(externalRefId));
        draft.setTitle(draftTitle(publishPackage, draftJson));
        draft.setStatus(STATUS_SUCCEEDED);
        draft.setDraftJson(storageText(
                context.getWorkspaceId(),
                PublishPayloads.toJsonString(normalizedJsonNode(draftJson))
        ));
        draft.setExternalUrl("");
        draft.setSubmittedTime(now);
        draft.setExpireTime(null);
        draft.setMetaJson(storageText(
                context.getWorkspaceId(),
                draftMetaJson(publishPackage, attempt)
        ));
        draft.setCreateUserId(context.getOperatorUserId());
        draft.setUpdateUserId(context.getOperatorUserId());
        publishDraftMapper.insert(draft);
        return draft;
    }

    private TbPublishReceipt createReceipt(WorkspaceRequestContext context, TbPublishPackage publishPackage, TbPublishAttempt attempt, String receiptType, String externalRefId, JsonNode receiptJson) {
        TbPublishReceipt receipt = new TbPublishReceipt();
        receipt.setWorkspaceId(context.getWorkspaceId());
        receipt.setPublishPackageId(publishPackage.getId());
        receipt.setPublishAttemptId(attempt.getId());
        receipt.setContentItemId(publishPackage.getContentItemId());
        receipt.setPlatformAccountId(publishPackage.getPlatformAccountId());
        receipt.setPlatformKey(publishPackage.getPlatformKey());
        receipt.setReceiptType(receiptType);
        receipt.setExternalRefId(blank(externalRefId));
        receipt.setExternalUrl("");
        receipt.setStatus(STATUS_SUCCEEDED);
        receipt.setReceiptJson(storageText(
                context.getWorkspaceId(),
                PublishPayloads.toJsonString(normalizedJsonNode(receiptJson))
        ));
        receipt.setReceivedTime(LocalDateTime.now());
        receipt.setMetaJson("{}");
        receipt.setCreateUserId(context.getOperatorUserId());
        receipt.setUpdateUserId(context.getOperatorUserId());
        publishReceiptMapper.insert(receipt);
        return receipt;
    }

    private PublishPackageCreateForm basePackageRequest(
            WorkspaceRequestContext context,
            Long contentItemId,
            Long jobId,
            String packageType,
            String contentType,
            String title,
            String idempotencyKey
    ) {
        PublishPackageCreateForm request = new PublishPackageCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setContentItemId(contentItemId);
        request.setPlatformAccountId(context.getActivePlatformAccountId());
        request.setJobId(jobId);
        request.setPackageType(packageType);
        request.setPlatformKey(PLATFORM_WECHAT_OFFICIAL_ACCOUNT);
        request.setContentType(contentType);
        request.setTitle(title);
        request.setIdempotencyKey(idempotencyKey);
        request.setPackageJson("{}");
        request.setPolicySnapshotJson("{}");
        request.setMetaJson("{}");
        return request;
    }

    /**
     * 将发布包绑定到异步 Job 并标记为已提交。
     *
     * @param user             当前用户引用
     * @param account          平台账号快照
     * @param publishPackageId 发布包 ID
     * @param jobId            Job ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void markPackageSubmitted(UserRefDTO user, PlatformAccountShellDTO account, Long publishPackageId, Long jobId) {
        if (user == null || user.userId() == null || publishPackageId == null) {
            return;
        }
        updatePackageJob(contextFrom(user, account, "publish.package.submit_job"), publishPackageId, jobId, STATUS_SUBMITTED);
    }

    private void updatePackageJob(WorkspaceRequestContext context, Long publishPackageId, Long jobId, String status) {
        if (publishPackageId == null || jobId == null || !STATUS_SUBMITTED.equals(status)) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        var row = legacyDistributionGuard.lockLegacyPackage(context.getWorkspaceId(), publishPackageId);
        if (STATUS_SUBMITTED.equals(row.getStatus()) && Objects.equals(row.getJobId(), jobId)
                && row.getLegacyDispatchStartedTime() == null
                && !publishPackageMapper.hasLegacyAttempt(context.getWorkspaceId(), publishPackageId)) {
            return;
        }
        if (publishPackageMapper.hasLegacyAttempt(context.getWorkspaceId(), publishPackageId)
                || publishPackageMapper.bindLegacyJob(context.getWorkspaceId(), publishPackageId,
                        jobId, context.getOperatorUserId()) != 1) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED, "历史发布包不能重新绑定或重复提交");
        }
    }

    private void updatePackageCommandIfMissing(WorkspaceRequestContext context, TbPublishPackage publishPackage, Long commandId) {
        if (publishPackage == null || publishPackage.getId() == null || publishPackage.getCommandId() != null || commandId == null) {
            return;
        }
        publishPackageMapper.update(null, new LambdaUpdateWrapper<TbPublishPackage>()
                .eq(TbPublishPackage::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPackage::getId, publishPackage.getId())
                .isNull(TbPublishPackage::getCommandId)
                .set(TbPublishPackage::getCommandId, commandId)
                .set(TbPublishPackage::getUpdateUserId, context.getOperatorUserId())
                .set(TbPublishPackage::getUpdateTime, LocalDateTime.now()));
    }

    private void updatePackageStatus(WorkspaceRequestContext context, Long publishPackageId, String status) {
        if (publishPackageId == null) {
            return;
        }
        publishPackageMapper.update(null, new LambdaUpdateWrapper<TbPublishPackage>()
                .eq(TbPublishPackage::getWorkspaceId, context.getWorkspaceId())
                .eq(TbPublishPackage::getId, publishPackageId)
                .set(TbPublishPackage::getStatus, status)
                .set(TbPublishPackage::getUpdateUserId, context.getOperatorUserId())
                .set(TbPublishPackage::getUpdateTime, LocalDateTime.now()));
    }

    /**
     * 查询并校验发布包属于指定 Workspace。
     *
     * @param workspaceId      工作空间 ID
     * @param publishPackageId 发布包 ID
     * @return 发布包实体
     */
    public TbPublishPackage requirePublishPackage(Long workspaceId, Long publishPackageId) {
        TbPublishPackage publishPackage = publishPackageMapper.selectOne(new LambdaQueryWrapper<TbPublishPackage>()
                .eq(TbPublishPackage::getWorkspaceId, workspaceId)
                .eq(TbPublishPackage::getId, publishPackageId)
                .last("limit 1"));
        if (publishPackage == null) {
            throw new BusinessException(Code.PUBLISH_PACKAGE_NOT_FOUND);
        }
        return publishPackage;
    }

    private TbPublishPackage findByIdempotencyKey(Long workspaceId, String idempotencyKey) {
        return publishPackageMapper.selectOne(new LambdaQueryWrapper<TbPublishPackage>()
                .eq(TbPublishPackage::getWorkspaceId, workspaceId)
                .eq(TbPublishPackage::getIdempotencyKey, idempotencyKey)
                .last("limit 1"));
    }

    private PublishPackageVO toPublishPackageVO(TbPublishPackage publishPackage) {
        return PublishPackageVO.builder()
                .publishPackageId(publishPackage.getId())
                .workspaceId(publishPackage.getWorkspaceId())
                .contentItemId(publishPackage.getContentItemId())
                .platformAccountId(publishPackage.getPlatformAccountId())
                .commandId(publishPackage.getCommandId())
                .jobId(publishPackage.getJobId())
                .packageType(publishPackage.getPackageType())
                .platformKey(publishPackage.getPlatformKey())
                .contentType(publishPackage.getContentType())
                .title(publishPackage.getTitle())
                .status(publishPackage.getStatus())
                .idempotencyKey(publishPackage.getIdempotencyKey())
                .packageJson(publicText(publishPackage.getWorkspaceId(), publishPackage.getPackageJson()))
                .traceId(publishPackage.getTraceId())
                .createTime(publishPackage.getCreateTime())
                .updateTime(publishPackage.getUpdateTime())
                .build();
    }

    private PublishAttemptVO toPublishAttemptVO(TbPublishAttempt attempt) {
        return PublishAttemptVO.builder()
                .publishAttemptId(attempt.getId())
                .publishPackageId(attempt.getPublishPackageId())
                .adapterKey(attempt.getAdapterKey())
                .actionType(attempt.getActionType())
                .status(attempt.getStatus())
                .failureCategory(attempt.getFailureCategory())
                .errorCode(attempt.getErrorCode())
                .errorMessage(attempt.getErrorMessage())
                .externalRefId(attempt.getExternalRefId())
                .startedTime(attempt.getStartedTime())
                .finishedTime(attempt.getFinishedTime())
                .build();
    }

    private PublishDraftVO toPublishDraftVO(TbPublishDraft draft) {
        return PublishDraftVO.builder()
                .publishDraftId(draft.getId())
                .publishPackageId(draft.getPublishPackageId())
                .publishAttemptId(draft.getPublishAttemptId())
                .platformKey(draft.getPlatformKey())
                .draftType(draft.getDraftType())
                .externalDraftId(draft.getExternalDraftId())
                .externalMediaId(draft.getExternalMediaId())
                .title(draft.getTitle())
                .status(draft.getStatus())
                .draftJson(publicText(draft.getWorkspaceId(), draft.getDraftJson()))
                .externalUrl(draft.getExternalUrl())
                .submittedTime(draft.getSubmittedTime())
                .expireTime(draft.getExpireTime())
                .build();
    }

    private PublishReceiptVO toPublishReceiptVO(TbPublishReceipt receipt) {
        return PublishReceiptVO.builder()
                .publishReceiptId(receipt.getId())
                .publishPackageId(receipt.getPublishPackageId())
                .publishAttemptId(receipt.getPublishAttemptId())
                .platformKey(receipt.getPlatformKey())
                .receiptType(receipt.getReceiptType())
                .externalRefId(receipt.getExternalRefId())
                .externalUrl(receipt.getExternalUrl())
                .status(receipt.getStatus())
                .receiptJson(publicText(receipt.getWorkspaceId(), receipt.getReceiptJson()))
                .receivedTime(receipt.getReceivedTime())
                .build();
    }

    private WorkspaceRequestContext contextFrom(UserRefDTO user, PlatformAccountShellDTO account, String requestSource) {
        if (user == null || user.userId() == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        Long workspaceId = account == null ? null : account.getWorkspaceId();
        if (account == null) {
            var workspace = workspaceApplicationService.findDefaultWorkspaceShell(user.userId());
            workspaceId = workspace == null ? null : workspace.id();
        }
        workspaceApplicationService.requireWorkspaceMember(workspaceId, user.userId());
        return WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(user.userId())
                .activePlatformAccountId(account == null ? null : account.getId())
                .requestSource(requestSource)
                .traceId(UUID.randomUUID().toString())
                .build();
    }

    private void requireWorkspaceMember(WorkspaceRequestContext context) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        requireWorkspaceMember(context.getWorkspaceId(), context.getOperatorUserId());
    }

    private void requireWorkspaceMember(Long workspaceId, Long operatorUserId) {
        if (!workspaceApplicationService.isActiveMember(workspaceId, operatorUserId)) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
    }

    private String normalizeJson(String value, String fieldName) {
        String text = blankDefault(value, "{}");
        try {
            OBJECT_MAPPER.readTree(text);
            return text;
        } catch (Exception ex) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private String storageJson(Long workspaceId, String value, String fieldName) {
        return storageText(workspaceId, normalizeJson(value, fieldName));
    }

    private String storageText(Long workspaceId, String value) {
        String source = value == null ? "" : value;
        if (workspaceId == null || workspaceId <= 0L || source.isBlank() || objectStorageService == null) {
            return source;
        }
        String normalized = objectStorageService.normalizeStorageReferences(workspaceId, source);
        return normalized == null ? source : normalized;
    }

    private String publicText(Long workspaceId, String value) {
        String source = value == null ? "" : value;
        if (workspaceId == null || workspaceId <= 0L || source.isBlank() || objectStorageService == null) {
            return source;
        }
        String resolved = objectStorageService.resolvePublicReferences(workspaceId, source);
        return resolved == null ? source : resolved;
    }

    private String classifyFailure(String message, JsonNode responseJson) {
        String text = (blank(message) + " " + (responseJson == null ? "" : PublishPayloads.toJsonString(responseJson))).toLowerCase(Locale.ROOT);
        if (text.contains("暂未推送")
                || text.contains("未推送")
                || text.contains("未配置")
                || text.contains("手动")
                || text.contains("人工")
                || text.contains("manual")
                || text.contains("handoff")
                || text.contains("manualpackage")) {
            return FAILURE_MANUAL_HANDOFF_REQUIRED;
        }
        if (text.contains("频率")
                || text.contains("限流")
                || text.contains("429")
                || text.contains("rate limit")
                || text.contains("ratelimit")
                || text.contains("too many")
                || text.contains("quota")) {
            return FAILURE_RATE_LIMITED;
        }
        if (text.contains("appid") || text.contains("secret") || text.contains("授权") || text.contains("token")) {
            return FAILURE_CREDENTIAL_INVALID;
        }
        if (text.contains("图片") || text.contains("封面") || text.contains("media")) {
            return FAILURE_MEDIA_UPLOAD_FAILED;
        }
        if (text.contains("参数") || text.contains("标题") || text.contains("正文")) {
            return FAILURE_CONTENT_RULE_VIOLATION;
        }
        if (text.contains("网络") || text.contains("timeout") || text.contains("timed out") || text.contains("connect")) {
            return FAILURE_NETWORK_ERROR;
        }
        if (text.trim().isBlank()) {
            return FAILURE_UNKNOWN;
        }
        return FAILURE_PLATFORM_API_ERROR;
    }

    private ObjectNode normalizedAttemptResponse(JsonNode responseJson, TbPublishPackage publishPackage, boolean success, String failureCategory, String message) {
        ObjectNode normalized = responseJson != null && responseJson.isObject()
                ? ((ObjectNode) responseJson).deepCopy()
                : PublishPayloads.objectNode();
        if (responseJson != null && !responseJson.isNull() && !responseJson.isMissingNode() && !responseJson.isObject()) {
            normalized.set("payload", responseJson);
        }
        normalized.put("publishPackageId", publishPackage.getId());
        normalized.put("success", success);
        if (!success) {
            normalized.put("failureCategory", failureCategory);
            normalized.put("message", blank(message));
            normalized.put("manualHandoffRequired", FAILURE_MANUAL_HANDOFF_REQUIRED.equals(failureCategory));
        }
        return normalized;
    }

    private String attemptMetaJson(TbPublishPackage publishPackage, boolean success, String failureCategory) {
        ObjectNode meta = PublishPayloads.objectNode();
        meta.put("publishPackageId", publishPackage.getId());
        meta.put("packageType", publishPackage.getPackageType());
        meta.put("platformKey", publishPackage.getPlatformKey());
        meta.put("contentType", publishPackage.getContentType());
        if (!success) {
            meta.put("failureCategory", failureCategory);
            meta.put("manualHandoffRequired", FAILURE_MANUAL_HANDOFF_REQUIRED.equals(failureCategory));
        }
        return PublishPayloads.toJsonString(meta);
    }

    private String draftMetaJson(TbPublishPackage publishPackage, TbPublishAttempt attempt) {
        ObjectNode meta = PublishPayloads.objectNode();
        meta.put("publishPackageId", publishPackage.getId());
        meta.put("publishAttemptId", attempt.getId());
        meta.put("packageType", publishPackage.getPackageType());
        meta.put("platformKey", publishPackage.getPlatformKey());
        meta.put("contentType", publishPackage.getContentType());
        return PublishPayloads.toJsonString(meta);
    }

    private String draftTitle(TbPublishPackage publishPackage, JsonNode draftJson) {
        String title = blank(publishPackage.getTitle());
        if (!title.isBlank()) {
            return title;
        }
        title = firstText(draftJson, "title");
        if (!title.isBlank()) {
            return title;
        }
        try {
            return firstText(OBJECT_MAPPER.readTree(blankDefault(publishPackage.getPackageJson(), "{}")), "title");
        } catch (Exception ignored) {
            return "";
        }
    }

    private JsonNode normalizedJsonNode(JsonNode payload) {
        return payload == null || payload.isNull() || payload.isMissingNode() ? PublishPayloads.objectNode() : payload;
    }

    private String firstText(JsonNode payload, String... keys) {
        if (payload == null || !payload.isObject()) {
            return "";
        }
        for (String key : keys) {
            String value = text(payload.get(key));
            if (!value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private Long firstLong(JsonNode payload, String... keys) {
        for (String key : keys) {
            Long value = longValue(text(payload == null ? null : payload.get(key)));
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private Object firstNotBlank(Object... values) {
        for (Object value : values) {
            if (!blank(value).isBlank()) {
                return value;
            }
        }
        return "";
    }

    private Long longValue(Object value) {
        String text = blank(value);
        if (text.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private void recordAudit(WorkspaceRequestContext context, TbPublishPackage publishPackage, String beforeStatus, String afterStatus, String action) {
        ObjectNode summary = JsonNodeFactory.instance.objectNode();
        summary.put("publishPackageId", publishPackage.getId());
        summary.put("packageType", publishPackage.getPackageType());
        summary.put("contentItemId", publishPackage.getContentItemId());
        auditLogApplicationService.recordWorkspaceAction(
                context,
                "publishPackage",
                publishPackage.getId(),
                action,
                beforeStatus,
                afterStatus,
                summary
        );
    }

    private String blankDefault(Object value, String defaultValue) {
        String text = blank(value);
        return text.isBlank() ? defaultValue : text;
    }

    private String blank(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private String text(JsonNode value) {
        if (value == null || value.isNull()) {
            return "";
        }
        return value.isValueNode() ? value.asText("").trim() : value.toString().trim();
    }
}
