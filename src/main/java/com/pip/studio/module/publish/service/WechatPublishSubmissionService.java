package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountPublishCredentialDTO;
import com.pip.studio.module.external.account.model.dto.PlatformCredentialContextDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountCredentialReadinessDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.content.model.dto.StickerPostPublishPayloadSnapshot;
import com.pip.studio.module.content.model.dto.StickerPostPublishPayloadResult;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatNewspicDraftRequest;
import com.pip.studio.module.external.publish.wechat.client.PublishClient;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatDraftCreationResult;
import com.pip.studio.module.material.service.MediaReferenceService;
import com.pip.studio.module.publish.entity.TbPublishAttempt;
import com.pip.studio.module.publish.entity.TbPublishPackage;
import com.pip.studio.module.publish.model.form.WechatStickerPostDraftForm;
import com.pip.studio.module.publish.model.form.WechatStickerPostDraftImageForm;
import com.pip.studio.module.publish.model.vo.WechatPublishActionVO;
import com.pip.studio.module.publish.model.vo.WechatPublishRequirementsVO;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 旧微信提交入口拒绝与存量贴图任务执行服务。
 */
@Service
@RequiredArgsConstructor
public class WechatPublishSubmissionService {

    /** 旧贴图草稿的稳定微信场景身份。 */
    private static final String NEWSPIC_SCENE_KEY = "wechat_mp.newspic.draft";
    private static final List<String> FAILED_IMAGE_STATUSES = List.of("failed", "error", "partial_failed");
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final UserService userApplicationService;
    private final PlatformAccountService platformAccountService;
    private final ContentService contentApplicationService;
    private final PublishService publishApplicationService;
    private final LegacyPublishDistributionGuardService legacyDistributionGuard;
    private final WorkspaceService workspaceApplicationService;
    private final CommandService commandApplicationService;
    private final MediaReferenceService mediaReferenceService;
    private final PublishClient publishClient;

    /**
     * 提交公众号文章草稿创建任务并返回 typed HTTP 边界响应。
     *
     * @param user      当前用户引用
     * @param articleId 文章 ID
     * @param title     发布标题
     * @param summary   发布摘要
     * @param coverFile 封面文件
     * @param commandId Command ID
     * @return 提交结果
     */
    @Transactional(rollbackFor = Exception.class)
    public WechatPublishResult submitArticleDraftAction(UserRefDTO user, Long articleId, String title, String summary, MultipartFile coverFile, Long commandId) {
        throw new BusinessException(Code.PUBLISH_LEGACY_ENTRY_RETIRED);
    }

    /**
     * 提交公众号文章草稿创建任务并返回 typed HTTP 边界响应。
     *
     * @param userId    当前用户 ID
     * @param articleId 文章 ID
     * @param title     发布标题
     * @param summary   发布摘要
     * @param coverFile 封面文件
     * @param commandId Command ID
     * @return 提交结果
     */
    @Transactional(rollbackFor = Exception.class)
    public WechatPublishResult submitArticleDraftAction(Long userId, Long articleId, String title, String summary, MultipartFile coverFile, Long commandId) {
        throw new BusinessException(Code.PUBLISH_LEGACY_ENTRY_RETIRED);
    }

    /**
     * 提交公众号贴图草稿创建请求并返回 typed HTTP 边界响应。
     *
     * @param user    当前用户引用
     * @param request 草稿创建请求
     * @return 提交结果
     */
    @Transactional(rollbackFor = Exception.class)
    public WechatPublishResult submitStickerPostDraftAction(UserRefDTO user, WechatStickerPostDraftForm request) {
        throw new BusinessException(Code.PUBLISH_LEGACY_ENTRY_RETIRED);
    }

    /**
     * 提交公众号贴图草稿创建请求并返回 typed HTTP 边界响应。
     *
     * @param userId  当前用户 ID
     * @param request 草稿创建请求
     * @return 提交结果
     */
    @Transactional(rollbackFor = Exception.class)
    public WechatPublishResult submitStickerPostDraftAction(Long userId, WechatStickerPostDraftForm request) {
        throw new BusinessException(Code.PUBLISH_LEGACY_ENTRY_RETIRED);
    }

    /**
     * 按指定公众号账号提交公众号贴图草稿创建请求。
     *
     * @param user            当前用户引用
     * @param platformAccount 指定平台账号快照
     * @param request         草稿创建请求
     * @return 提交结果
     */
    @Transactional(rollbackFor = Exception.class)
    public WechatPublishResult submitStickerPostDraftForAccount(UserRefDTO user, PlatformAccountShellDTO platformAccount, StickerDraftRequest request) {
        throw new BusinessException(Code.PUBLISH_LEGACY_ENTRY_RETIRED);
    }

    /**
     * 执行已入队的公众号贴图草稿 Job，真实调用微信并写回发布事实。
     *
     * @param task 已认领的 Job
     * @return 发布执行结果
     */
    public StickerDraftPublishResult executeStickerPostDraftJob(JobRefDTO task) {
        if (task == null || task.jobId() == null) {
            return stickerPublishFailure(null, null, null, null, null, null, "公众号贴图发布任务不存在。");
        }
        workspaceApplicationService.requirePermission(task.workspaceId(), task.userId(), WorkspacePermissionEnum.PUBLISH_WRITE);
        if (task.accountId() == null) {
            throw new BusinessException(Code.ACCOUNT_CONFIG_INVALID);
        }
        UserRefDTO user = findUserRef(task.userId());
        if (user == null) {
            return stickerPublishFailure(null, null, null, task, null, null, "公众号贴图发布任务对应的用户不存在。");
        }
        ObjectNode payload = parseObjectPayload(task.inputJson());
        if (task.commandId() != null && firstLong(payload, "commandId", "command_id") == null) {
            payload.put("commandId", task.commandId());
        }
        PlatformAccountShellDTO platformAccount = platformAccountService.shellForContext(
                WorkspaceRequestContext.builder().workspaceId(task.workspaceId()).operatorUserId(task.userId()).build(),
                task.accountId());
        if (platformAccount == null) {
            throw new BusinessException(Code.ACCOUNT_NOT_FOUND);
        }
        return executeStickerPostDraftPayload(user, platformAccount, payload, task);
    }

    private StickerDraftPublishResult executeStickerPostDraftPayload(UserRefDTO user, PlatformAccountShellDTO platformAccount, ObjectNode payload, JobRefDTO task) {
        TbPublishPackage publishPackage = null;
        boolean dispatchStarted = false;
        WechatDraftCreationResult draft = null;
        Long commandId = firstLong(payload, "commandId", "command_id");
        if (commandId == null && task != null) {
            commandId = task.commandId();
        }
        try {
            if (user == null || platformAccount == null || platformAccount.getWorkspaceId() == null
                    || (task != null && (!java.util.Objects.equals(task.workspaceId(), platformAccount.getWorkspaceId())
                    || !java.util.Objects.equals(task.userId(), user.userId())
                    || !java.util.Objects.equals(task.accountId(), platformAccount.getId())))) {
                throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
            }
            WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                    .workspaceId(platformAccount.getWorkspaceId()).operatorUserId(user.userId()).build();
            PlatformAccountPublishCredentialDTO credential = platformAccountService
                    .wechatPublishCredentialForContext(context, platformAccount.getId());
            publishPackage = resolvePublishPackage(context, firstLong(payload, "publishPackageId", "publish_package_id"));
            legacyDistributionGuard.requireLegacyExecutionAllowed(task,
                    publishPackage == null ? null : publishPackage.getId(),
                    PublishService.PACKAGE_TYPE_WECHAT_NEWSPIC_DRAFT);
            JsonNode requirements = buildPublishRequirements(platformAccount,
                    platformAccountService.wechatCredentialReadinessForContext(context, platformAccount.getId()));
            if (!Boolean.TRUE.equals(booleanValue(requirements, "ready"))) {
                throw new BusinessException(Code.ACCOUNT_CONFIG_INVALID);
            }
            if (commandId != null) {
                payload.put("commandId", commandId);
                PublishResult commandGate = requireApprovedPublishCommand(user, commandId);
                if (commandGate != null) {
                    throw new BusinessException(Code.COMMAND_STATUS_INVALID);
                }
            }
            String title = firstText(payload, "title");
            if (title.isBlank()) {
                throw new BusinessException(Code.STICKER_PARAM_INVALID);
            }
            if (title.length() > 32) {
                throw new BusinessException(Code.STICKER_PARAM_INVALID);
            }
            String content = firstText(payload, "content", "caption");
            StickerPostPublishPayloadResult contentResult = contentApplicationService.saveStickerPostPublishPayload(user, platformAccount, stickerPublishSnapshot(payload, null));
            mergeStickerPublishPayload(payload, contentResult);
            Long contentItemId = contentResult == null ? null : contentResult.contentItemId();
            if (contentItemId != null) {
                payload.put("contentItemId", contentItemId);
            }
            if (!java.util.Objects.equals(contentItemId, publishPackage.getContentItemId())) {
                throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED, "旧任务的内容关联已变化，请核对原发布包");
            }
            if (publishPackage != null) {
                payload.put("publishPackageId", publishPackage.getId());
                payload.put("publish_package_id", publishPackage.getId());
                if (task != null) {
                    publishApplicationService.markPackageSubmitted(user, platformAccount, publishPackage.getId(), task.jobId());
                }
            }
            ArrayList<String> imageValues = stickerImageValuesOrRaise(payload.get("images"));
            ArrayList<Path> mediaPaths = new ArrayList<>();
            for (String imageValue : imageValues) {
                mediaPaths.add(mediaReferenceService.resolveMediaPath(imageValue));
            }
            try {
                platformAccountService.requireLegacyWechatSubmissionAllowed(NEWSPIC_SCENE_KEY);
                legacyDistributionGuard.startLegacyDispatch(task, publishPackage.getId(),
                        PublishService.PACKAGE_TYPE_WECHAT_NEWSPIC_DRAFT);
                dispatchStarted = true;
                draft = publishClient.createNewspicDraft(new WechatNewspicDraftRequest(
                        credential.getWechatAppId(),
                        credential.getWechatSecret(),
                        title,
                        mediaPaths,
                        content,
                        new PlatformCredentialContextDTO(credential.getWorkspaceId(), credential.getPlatformAccountId(),
                                credential.getIdentityVersion(), credential.getAuthVersion())
                ));
            } finally {
                deleteTemporaryObjectFiles(mediaPaths);
            }
            if (draft == null || draft.mediaId() == null || draft.mediaId().isBlank()) {
                return stickerPublishUnknown(publishPackage, payload, task, commandId, draft);
            }
            ObjectNode response = objectNode();
            response.put("ok", true);
            response.put("message", "公众号贴图草稿已发送到微信草稿箱。");
            response.put("media_id", draft.mediaId());
            response.put("image_count", draft.imageCount());
            response.put("draftSaved", true);
            response.put("successMeaning", "draftSaved");
            if (publishPackage != null) {
                response.put("publishPackageId", publishPackage.getId());
            }
            if (commandId != null) {
                response.put("commandId", commandId);
            }
            if (task != null) {
                response.put("taskId", task.jobId());
            }
            StickerPostPublishPayloadResult publishedContentResult = contentApplicationService.saveStickerPostPublishPayload(user, platformAccount, stickerPublishSnapshot(payload, response));
            mergeStickerPublishPayload(payload, publishedContentResult);
            Long publishedContentItemId = publishedContentResult == null ? null : publishedContentResult.contentItemId();
            response.put("contentItemId", publishedContentItemId);
            TbPublishAttempt attempt = recordStickerPublishAttempt(user, platformAccount, publishPackage, true, firstText(response, "message"), response);
            if (attempt == null) {
                return stickerPublishUnknown(publishPackage, payload, task, commandId, draft);
            }
            return new StickerDraftPublishResult(true, firstText(response, "message"), new StickerDraftPublishOutput(
                    publishedContentItemId,
                    publishPackage == null ? null : publishPackage.getId(),
                    attempt == null ? null : attempt.getId(),
                    draft.mediaId(),
                    draft.imageCount(),
                    "",
                    commandId
            ));
        } catch (BusinessException ex) {
            if (dispatchStarted) {
                return stickerPublishUnknown(publishPackage, payload, task, commandId, draft);
            }
            return stickerPublishFailure(user, platformAccount, publishPackage, task, commandId, Code.getCodeByCodeInt(ex.getCodeInt()), ex.getMessage());
        } catch (IllegalArgumentException ex) {
            if (dispatchStarted) {
                return stickerPublishUnknown(publishPackage, payload, task, commandId, draft);
            }
            return stickerPublishFailure(user, platformAccount, publishPackage, task, commandId, Code.STICKER_PARAM_INVALID, ex.getMessage());
        } catch (Exception ex) {
            if (dispatchStarted) {
                return stickerPublishUnknown(publishPackage, payload, task, commandId, draft);
            }
            return stickerPublishFailure(user, platformAccount, publishPackage, task, commandId, Code.STICKER_PUBLISH_FAILED, "公众号贴图草稿发送失败：" + ex.getMessage());
        }
    }

    private StickerDraftPublishResult stickerPublishUnknown(TbPublishPackage publishPackage, ObjectNode payload,
                                                            JobRefDTO task, Long commandId, WechatDraftCreationResult draft) {
        String message = draft == null || draft.mediaId() == null || draft.mediaId().isBlank()
                ? "微信草稿调用已开始，平台结果待核对；禁止自动重发。"
                : "微信已返回草稿 ID，但本地结果未完整保存；请核对原草稿，禁止重发。";
        return new StickerDraftPublishResult(false, true, message, new StickerDraftPublishOutput(
                publishPackage == null ? firstLong(payload, "contentItemId", "content_item_id") : publishPackage.getContentItemId(),
                publishPackage == null ? null : publishPackage.getId(),
                null,
                draft == null ? "" : draft.mediaId(),
                draft == null ? null : draft.imageCount(),
                message,
                commandId == null && task != null ? task.commandId() : commandId
        ));
    }

    StickerDraftRequest stickerDraftRequest(WechatStickerPostDraftForm form) {
        if (form == null) {
            return StickerDraftRequest.empty();
        }
        return new StickerDraftRequest(
                form.getCommandId(),
                form.getContentItemId(),
                form.getTitle(),
                form.getContent(),
                form.getCaption(),
                form.getSourceType(),
                form.getHotspotId(),
                form.getHotspotTitle(),
                form.getHotspotSummary(),
                form.getSourceUrl(),
                form.getSourceContentItemId(),
                form.getLinkTitle(),
                form.getLinkSummary(),
                form.getImageTitle(),
                form.getImagePoints(),
                form.getUploadTitle(),
                form.getUploadText(),
                form.getKeyPoints(),
                stickerDraftImageRequests(form.getImages())
        );
    }

    WechatPublishActionVO toWechatPublishActionVO(JsonNode source) {
        return WechatPublishActionVO.builder()
                .ok(booleanValue(source, "ok"))
                .message(firstText(source, "message"))
                .taskId(firstLong(source, "taskId", "task_id"))
                .publishPackageId(firstLong(source, "publishPackageId", "publish_package_id"))
                .commandId(firstLong(source, "commandId", "command_id"))
                .commandStatus(firstText(source, "commandStatus"))
                .requiresConfirmation(booleanValue(source, "requiresConfirmation"))
                .riskLevel(firstText(source, "riskLevel"))
                .nextAction(firstText(source, "nextAction"))
                .publishRequirements(toWechatPublishRequirementsVO(firstObject(source, "publishRequirements", "publish_requirements")))
                .mediaId(firstText(source, "mediaId", "media_id"))
                .imageCount(firstInteger(source, "imageCount", "image_count"))
                .contentItemId(firstLong(source, "contentItemId", "content_item_id"))
                .build();
    }

    ObjectNode stickerDraftPayload(StickerDraftRequest request) {
        StickerDraftRequest source = request == null ? StickerDraftRequest.empty() : request;
        ObjectNode payload = objectNode();
        putIfPresent(payload, "commandId", source.commandId());
        putIfPresent(payload, "contentItemId", source.contentItemId());
        putIfPresent(payload, "title", source.title());
        putIfPresent(payload, "content", source.content());
        putIfPresent(payload, "caption", source.caption());
        putIfPresent(payload, "sourceType", source.sourceType());
        putIfPresent(payload, "hotspotId", source.hotspotId());
        putIfPresent(payload, "hotspotTitle", source.hotspotTitle());
        putIfPresent(payload, "hotspotSummary", source.hotspotSummary());
        putIfPresent(payload, "sourceUrl", source.sourceUrl());
        putIfPresent(payload, "sourceContentItemId", source.sourceContentItemId());
        putIfPresent(payload, "linkTitle", source.linkTitle());
        putIfPresent(payload, "linkSummary", source.linkSummary());
        putIfPresent(payload, "imageTitle", source.imageTitle());
        putIfPresent(payload, "imagePoints", source.imagePoints());
        putIfPresent(payload, "uploadTitle", source.uploadTitle());
        putIfPresent(payload, "uploadText", source.uploadText());
        putIfPresent(payload, "keyPoints", source.keyPoints());
        payload.set("images", stickerDraftImages(source.images()));
        return payload;
    }

    private List<StickerDraftImageRequest> stickerDraftImageRequests(List<WechatStickerPostDraftImageForm> images) {
        ArrayList<StickerDraftImageRequest> result = new ArrayList<>();
        if (images == null) {
            return result;
        }
        for (WechatStickerPostDraftImageForm image : images) {
            if (image == null) {
                continue;
            }
            result.add(new StickerDraftImageRequest(
                    image.getUrl(),
                    image.getPath(),
                    image.getName(),
                    image.getStatus(),
                    image.getError(),
                    image.getMessage()
            ));
        }
        return result;
    }

    private ArrayNode stickerDraftImages(List<StickerDraftImageRequest> images) {
        ArrayNode result = arrayNode();
        if (images == null) {
            return result;
        }
        for (StickerDraftImageRequest image : images) {
            if (image == null) {
                continue;
            }
            ObjectNode item = objectNode();
            putIfPresent(item, "url", image.url());
            putIfPresent(item, "path", image.path());
            putIfPresent(item, "name", image.name());
            putIfPresent(item, "status", image.status());
            putIfPresent(item, "error", image.error());
            putIfPresent(item, "message", image.message());
            result.add(item);
        }
        return result;
    }

    private WechatPublishRequirementsVO toWechatPublishRequirementsVO(JsonNode payload) {
        if (payload == null || payload.isEmpty()) {
            return null;
        }
        return WechatPublishRequirementsVO.builder()
                .ready(booleanValue(payload, "ready"))
                .blockers(stringList(payload.get("blockers")))
                .message(firstText(payload, "message"))
                .accountName(firstText(payload, "accountName", "account_name"))
                .accountId(longValue(firstNotBlank(payload.get("accountId"), payload.get("account_id"))))
                .build();
    }

    private JsonNode firstObject(JsonNode payload, String... keys) {
        if (payload == null || !payload.isObject()) {
            return null;
        }
        for (String key : keys) {
            JsonNode value = payload.get(key);
            if (value != null && value.isObject()) {
                return value;
            }
        }
        return null;
    }

    private List<String> stringList(JsonNode value) {
        List<String> result = new ArrayList<>();
        if (value == null || !value.isArray()) {
            return result;
        }
        for (JsonNode item : value) {
            String text = nodeText(item);
            if (!text.isBlank()) {
                result.add(text);
            }
        }
        return result;
    }

    private String firstText(JsonNode payload, String... keys) {
        for (String key : keys) {
            String value = nodeText(field(payload, key));
            if (!value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private Long firstLong(JsonNode payload, String... keys) {
        for (String key : keys) {
            Long value = nodeLong(field(payload, key));
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private Integer firstInteger(JsonNode payload, String... keys) {
        Long value = firstLong(payload, keys);
        return value == null ? null : value.intValue();
    }

    private Boolean booleanValue(JsonNode payload, String key) {
        JsonNode value = field(payload, key);
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        String text = nodeText(value).trim().toLowerCase(Locale.ROOT);
        if (text.isBlank()) {
            return null;
        }
        return "1".equals(text) || "true".equals(text) || "yes".equals(text) || "on".equals(text);
    }

    private JsonNode field(JsonNode payload, String key) {
        return payload == null || payload.isNull() ? null : payload.get(key);
    }

    private String nodeText(JsonNode value) {
        return value == null || value.isNull() ? "" : value.asText("");
    }

    private Long nodeLong(JsonNode value) {
        try {
            if (value == null || value.isNull()) {
                return null;
            }
            if (value.isNumber()) {
                return value.asLong();
            }
            String text = nodeText(value).trim();
            return text.isBlank() ? null : Long.parseLong(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private void putIfPresent(ObjectNode payload, String key, Object value) {
        if (value == null) {
            return;
        }
        if (value instanceof String text && text.isBlank()) {
            return;
        }
        if (value instanceof Long longValue) {
            payload.put(key, longValue);
        } else if (value instanceof Integer intValue) {
            payload.put(key, intValue);
        } else if (value instanceof Boolean booleanValue) {
            payload.put(key, booleanValue);
        } else if (value instanceof JsonNode node) {
            payload.set(key, node);
        } else {
            payload.put(key, String.valueOf(value));
        }
    }

    private PublishResult requireApprovedPublishCommand(CommandRefDTO command) {
        if (command == null) {
            return null;
        }
        if (CommandService.STATUS_APPROVED.equals(command.status())) {
            return null;
        }
        String message = commandApplicationService.isAwaitingConfirmation(command)
                ? "发布 Command 已创建，请确认后再发送到微信草稿箱。"
                : "发布 Command 状态不允许执行。";
        ObjectNode payload = objectNode();
        payload.put("commandId", command.commandId());
        payload.put("commandStatus", command.status());
        payload.put("requiresConfirmation", command.requiresConfirmation());
        payload.put("riskLevel", command.riskLevel());
        payload.put("nextAction", commandApplicationService.isAwaitingConfirmation(command) ? "confirmCommand" : "none");
        return publishResult(Code.COMMAND_STATUS_INVALID, payload);
    }

    private PublishResult requireApprovedPublishCommand(UserRefDTO user, Long commandId) {
        if (user == null || user.userId() == null || commandId == null) {
            return null;
        }
        Long workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name());
        CommandRefDTO command = commandApplicationService.requireCommandRef(workspaceId, commandId);
        return requireApprovedPublishCommand(command);
    }

    private ObjectNode buildPublishRequirements(PlatformAccountShellDTO account, PlatformAccountCredentialReadinessDTO credential) {
        ArrayNode blockers = arrayNode();
        if (account == null) {
            blockers.add("当前 Workspace 还没有选择平台账号");
        } else {
            if (credential == null || PublishPayloads.valueOrEmpty(credential.wechatAppId()).isBlank()) {
                blockers.add("当前平台账号缺少 AppID");
            }
            if (credential == null || !credential.secretAvailable()) {
                blockers.add(credential == null ? "当前平台账号缺少 Secret" : credential.secretBlocker());
            }
        }
        String accountName = account == null ? "未选择平台账号" : PublishPayloads.blankDefault(account.getName(), "未选择平台账号");
        List<String> blockerTexts = stringList(blockers);
        String message = blockers.isEmpty()
                ? "当前平台账号已经具备草稿箱发布条件。"
                : "《" + accountName + "》还没补全微信发布配置，先去完成 " + String.join("、", blockerTexts) + "。";
        ObjectNode result = objectNode();
        result.put("ready", blockers.isEmpty());
        result.set("blockers", blockers);
        result.put("message", message);
        result.put("account_name", accountName);
        if (account != null && account.getId() != null) {
            result.put("account_id", account.getId());
            result.put("platformAccountId", account.getId());
        }
        if (account != null) {
            result.put("platformKey", PublishPayloads.valueOrEmpty(account.getPlatformKey()));
        }
        return result;
    }

    private ArrayList<String> stickerImageValuesOrRaise(JsonNode images) {
        ArrayNode imageItems = arrayValue(images);
        if (imageItems.isEmpty()) {
            throw new BusinessException(Code.STICKER_IMAGE_COUNT_INVALID);
        }
        if (imageItems.size() > 20) {
            throw new BusinessException(Code.STICKER_IMAGE_COUNT_INVALID);
        }
        ArrayList<String> imageValues = new ArrayList<>();
        int failedCount = 0;
        int missingCount = 0;
        for (JsonNode item : imageItems) {
            String value;
            if (item != null && item.isObject()) {
                String status = firstText(item, "status", "image_status").toLowerCase(Locale.ROOT);
                value = firstText(item, "url", "path");
                boolean hasFailureMessage = !firstText(item, "error").isBlank()
                        || (!firstText(item, "message").isBlank() && value.isBlank());
                if (FAILED_IMAGE_STATUSES.contains(status) || hasFailureMessage) {
                    failedCount++;
                    continue;
                }
            } else {
                value = text(item);
            }
            if (value.isBlank()) {
                missingCount++;
                continue;
            }
            imageValues.add(value);
        }
        if (failedCount > 0) {
            throw new BusinessException(Code.STICKER_IMAGE_GENERATION_FAILED);
        }
        if (missingCount > 0) {
            throw new BusinessException(Code.STICKER_IMAGE_COUNT_INVALID);
        }
        return imageValues;
    }

    private TbPublishAttempt recordStickerPublishAttempt(UserRefDTO user, PlatformAccountShellDTO account, TbPublishPackage publishPackage, boolean success, String message, JsonNode response) {
        try {
            return publishApplicationService.recordStickerDraftAttempt(user, account, publishPackage, success, message, response);
        } catch (Exception ignored) {
            // Publish 骨架记录不能影响当前贴图发布响应。
            return null;
        }
    }

    private TbPublishPackage resolvePublishPackage(WorkspaceRequestContext context, Long publishPackageId) {
        if (publishPackageId == null) {
            return null;
        }
        return publishApplicationService.requirePublishPackage(context.getWorkspaceId(), publishPackageId);
    }

    private StickerDraftPublishResult stickerPublishFailure(
            UserRefDTO user,
            PlatformAccountShellDTO account,
            TbPublishPackage publishPackage,
            JobRefDTO task,
            Long commandId,
            Code code,
            String message
    ) {
        ObjectNode response = stickerPublishFailurePayload(message);
        if (task != null && task.jobId() != null) {
            response.put("taskId", task.jobId());
        }
        if (publishPackage != null && publishPackage.getId() != null) {
            response.put("publishPackageId", publishPackage.getId());
        }
        if (commandId != null) {
            response.put("commandId", commandId);
        }
        Code safeCode = code == null ? Code.STICKER_PUBLISH_FAILED : code;
        response.put("errorCode", safeCode.getCode());
        TbPublishAttempt attempt = recordStickerPublishAttempt(user, account, publishPackage, false, message, response);
        return new StickerDraftPublishResult(false, text(message), new StickerDraftPublishOutput(
                publishPackage == null ? null : publishPackage.getContentItemId(),
                publishPackage == null ? null : publishPackage.getId(),
                attempt == null ? null : attempt.getId(),
                "",
                null,
                text(message),
                commandId
        ));
    }

    private void deleteTemporaryObjectFiles(List<Path> mediaPaths) {
        if (mediaPaths == null || mediaPaths.isEmpty()) {
            return;
        }
        for (Path mediaPath : mediaPaths) {
            mediaReferenceService.deleteTemporaryObjectFile(mediaPath);
        }
    }

    private ObjectNode stickerPublishFailurePayload(String message) {
        ObjectNode payload = objectNode();
        payload.put("ok", false);
        payload.put("message", text(message));
        return payload;
    }

    private StickerPostPublishPayloadSnapshot stickerPublishSnapshot(JsonNode requestPayload, JsonNode publishResult) {
        return new StickerPostPublishPayloadSnapshot(requestPayload, publishResult);
    }

    private void mergeStickerPublishPayload(ObjectNode payload, StickerPostPublishPayloadResult result) {
        if (payload == null || result == null || result.requestPayload() == null || result.requestPayload().isNull()) {
            return;
        }
        if (result.requestPayload().isObject()) {
            payload.setAll((ObjectNode) result.requestPayload());
        }
    }

    private PublishResult publishResult(Code code, JsonNode payload) {
        return new PublishResult(code, payload == null ? objectNode() : payload);
    }

    private UserRefDTO findUserRef(Long userId) {
        UserRefDTO user = userApplicationService == null ? null : userApplicationService.userRef(userId);
        return user == null || user.userId() == null ? null : user;
    }

    private ObjectNode parseObjectPayload(String json) {
        try {
            JsonNode parsed = OBJECT_MAPPER.readTree(PublishPayloads.blankDefault(json, "{}"));
            if (parsed != null && parsed.isObject()) {
                return ((ObjectNode) parsed).deepCopy();
            }
        } catch (Exception ignored) {
            // Invalid job input is handled as empty payload and then fails normal business validation.
        }
        return objectNode();
    }

    private ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    private ArrayNode arrayNode() {
        return OBJECT_MAPPER.createArrayNode();
    }

    private ArrayNode arrayValue(JsonNode value) {
        ArrayNode result = arrayNode();
        if (value == null || !value.isArray()) {
            return result;
        }
        result.addAll((ArrayNode) value);
        return result;
    }

    private Object firstNotBlank(Object... values) {
        for (Object value : values) {
            if (!text(value).isBlank()) {
                return value;
            }
        }
        return "";
    }

    private Long longValue(Object value) {
        try {
            String text = text(value);
            return text.isBlank() ? null : Long.parseLong(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String text(Object value) {
        return PublishPayloads.text(value);
    }

    private String text(JsonNode value) {
        if (value == null || value.isNull()) {
            return "";
        }
        return value.isValueNode() ? value.asText("").trim() : value.toString().trim();
    }

    /**
     * 公众号贴图草稿内部请求。
     */
    public record StickerDraftRequest(
            Long commandId,
            Long contentItemId,
            String title,
            String content,
            String caption,
            String sourceType,
            String hotspotId,
            String hotspotTitle,
            String hotspotSummary,
            String sourceUrl,
            Long sourceContentItemId,
            String linkTitle,
            String linkSummary,
            String imageTitle,
            String imagePoints,
            String uploadTitle,
            String uploadText,
            String keyPoints,
            List<StickerDraftImageRequest> images
    ) {
        public StickerDraftRequest {
            images = images == null ? List.of() : List.copyOf(images);
        }

        public static StickerDraftRequest empty() {
            return new StickerDraftRequest(
                    null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, List.of()
            );
        }

        public static StickerDraftRequest scheduled(
                Long commandId,
                Long contentItemId,
                String title,
                String content,
                List<StickerDraftImageRequest> images
        ) {
            return new StickerDraftRequest(
                    commandId,
                    contentItemId,
                    title,
                    content,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    images
            );
        }
    }

    /**
     * 公众号贴图草稿图片内部请求。
     */
    public record StickerDraftImageRequest(String url, String path, String name, String status, String error, String message) {
        public static StickerDraftImageRequest ready(String url, String name) {
            return new StickerDraftImageRequest(url, null, name, "ready", null, null);
        }
    }

    /**
     * 公众号贴图草稿发布执行结果。
     *
     * @param success 是否成功
     * @param message 结果消息
     * @param output  执行输出
     */
    public record StickerDraftPublishResult(boolean success, boolean externalEffectUnknown, String message,
                                            StickerDraftPublishOutput output) {
        public StickerDraftPublishResult(boolean success, String message, StickerDraftPublishOutput output) {
            this(success, false, message, output);
        }

        public StickerDraftPublishResult {
            message = PublishPayloads.valueOrEmpty(message);
            output = output == null ? StickerDraftPublishOutput.empty() : output;
        }
    }

    /**
     * 公众号贴图草稿发布 Job 输出。
     *
     * @param contentItemId     内容资产 ID
     * @param publishPackageId  发布包 ID
     * @param publishAttemptId  发布尝试 ID
     * @param mediaId           微信 media_id
     * @param imageCount        图片数量
     * @param error             错误消息
     * @param commandId         Command ID
     */
    public record StickerDraftPublishOutput(
            Long contentItemId,
            Long publishPackageId,
            Long publishAttemptId,
            String mediaId,
            Integer imageCount,
            String error,
            Long commandId
    ) {
        public StickerDraftPublishOutput {
            mediaId = PublishPayloads.valueOrEmpty(mediaId);
            error = PublishPayloads.valueOrEmpty(error);
        }

        public static StickerDraftPublishOutput empty() {
            return new StickerDraftPublishOutput(null, null, null, "", null, "", null);
        }
    }

    /**
     * 微信发布提交 typed 动作结果。
     *
     * @param payload    typed 响应数据
     * @param code       失败时使用的业务错误码
     * @param message    失败提示文案
     */
    public record WechatPublishResult(WechatPublishActionVO payload, Code code, String message) {
        public WechatPublishResult {
            code = code == null ? Code.SUCCESS : code;
            message = PublishPayloads.valueOrEmpty(message);
        }

        public boolean success() {
            return Code.SUCCESS.equals(code);
        }
    }

    private record PublishResult(Code code, JsonNode payload) {

        private PublishResult {
            code = code == null ? Code.SUCCESS : code;
            if (payload == null) {
                payload = OBJECT_MAPPER.createObjectNode();
            }
        }
    }

}
