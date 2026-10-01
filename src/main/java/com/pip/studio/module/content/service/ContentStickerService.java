package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.ai.model.dto.ModelProfileSnapshot;
import com.pip.studio.module.ai.service.ImageModelRuntimeService;
import com.pip.studio.module.ai.service.TextModelRuntimeService;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.model.form.StickerPostCopyRegenerateForm;
import com.pip.studio.module.content.model.form.StickerPostImageGenerateForm;
import com.pip.studio.module.content.model.form.StickerPostPlanForm;
import com.pip.studio.module.content.model.vo.StickerPostContextVO;
import com.pip.studio.module.content.model.vo.StickerPostCopyResultVO;
import com.pip.studio.module.content.model.vo.StickerPostDefaultsVO;
import com.pip.studio.module.content.model.vo.StickerPostImageResultVO;
import com.pip.studio.module.content.model.vo.StickerPostPlanResultVO;
import com.pip.studio.module.content.model.dto.WebpageReferenceDTO;
import com.pip.studio.module.material.service.MediaStorageService;
import com.pip.studio.module.material.service.MediaStorageService.StoredMedia;
import com.pip.studio.module.material.model.dto.MediaAssetRefDTO;
import com.pip.studio.module.operation.model.dto.OperatingBriefSnapshotRefDTO;
import com.pip.studio.module.operation.service.OperatingBriefService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.inspiration.model.vo.HotspotListVO;
import com.pip.studio.module.inspiration.model.vo.HotspotPaginationVO;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserReferenceService;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.user.model.vo.UserShellAccountVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 公众号贴图服务，负责贴图创建页所需的账号默认值和热点上下文。
 */
@Service
@RequiredArgsConstructor
public class ContentStickerService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    /** 浏览器能无损表示的最大整数，超过后冻结输入必须使用十进制字符串。 */
    private static final long MAX_BROWSER_SAFE_INTEGER = 9_007_199_254_740_991L;

    /**
     * 贴图文件名时间格式。
     */
    private static final DateTimeFormatter FILE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    /**
     * 文件名安全字符替换规则。
     */
    private static final Pattern SAFE_STEM_PATTERN = Pattern.compile("[^\\w\\u4e00-\\u9fff-]+");
    /**
     * JSON 代码块起始标记清理规则。
     */
    private static final Pattern JSON_FENCE_START_PATTERN = Pattern.compile("^```(?:json)?\\s*");
    /**
     * JSON 代码块结束标记清理规则。
     */
    private static final Pattern JSON_FENCE_END_PATTERN = Pattern.compile("\\s*```$");
    /**
     * 贴图话题标签匹配规则。
     */
    private static final Pattern TAG_PATTERN = Pattern.compile("(?<!\\w)#[\\w\\u4e00-\\u9fff][\\w\\u4e00-\\u9fff-]{0,31}");
    /**
     * HTML 中脚本和样式块匹配规则。
     */
    private static final Pattern HTML_SCRIPT_STYLE_PATTERN = Pattern.compile("(?is)<(script|style)[^>]*>.*?</\\1>");
    /**
     * HTML 标签清理匹配规则。
     */
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("(?is)<[^>]+>");
    /**
     * HTML 标题提取匹配规则。
     */
    private static final Pattern HTML_TITLE_PATTERN = Pattern.compile("(?is)<title[^>]*>(.*?)</title>");
    /**
     * 贴图创建页热点上下文数量。
     */
    private static final int HOTSPOT_CONTEXT_LIMIT = 10;
    /**
     * 贴图创建页热点上下文起始偏移。
     */
    private static final int HOTSPOT_CONTEXT_OFFSET = 0;
    /**
     * 贴图规划模型超时时间。
     */
    private static final int STICKER_PLAN_TIMEOUT_SECONDS = 160;
    /**
     * 贴图文案模型超时时间。
     */
    private static final int STICKER_COPY_TIMEOUT_SECONDS = 90;
    /**
     * 贴图固定图片宽度。
     */
    private static final int STICKER_IMAGE_WIDTH = 1280;
    /**
     * 贴图固定图片高度。
     */
    private static final int STICKER_IMAGE_HEIGHT = 1707;
    /**
     * 贴图固定图片比例。
     */
    private static final String FIXED_STICKER_RATIO = STICKER_IMAGE_WIDTH + ":" + STICKER_IMAGE_HEIGHT;
    /**
     * 贴图兼容图片比例。
     */
    private static final String STICKER_RATIO_ALIAS_1242_1660 = "1242:1660";
    /**
     * 贴图允许的最小图片边长。
     */
    private static final int MIN_STICKER_IMAGE_SIZE = 512;
    /**
     * 贴图允许的最大图片边长。
     */
    private static final int MAX_STICKER_IMAGE_SIZE = 4096;

    private final PlatformAccountService platformAccountService;
    private final UserService userService;
    private final UserReferenceService userReferenceService;
    private final ImageModelRuntimeService imageModelRuntimeService;
    private final TextModelRuntimeService textModelRuntimeService;
    private final ContentService contentApplicationService;
    private final OperatingBriefService operatingBriefApplicationService;
    private final WorkspaceService workspaceApplicationService;
    private final CommandService commandApplicationService;
    private final BillingService billingApplicationService;
    private final MediaStorageService mediaStorageService;
    private final WebpageReferenceService webpageReferenceService;

    /**
     * 构造贴图创建页上下文。
     *
     * @param user      当前用户引用
     * @param hotspotId 预选热点 ID
     * @return typed 贴图创建页上下文
     */
    public StickerPostContextVO context(UserRefDTO user, String hotspotId) {
        return toContext(contextPayload(user, hotspotId));
    }

    /**
     * 构造贴图创建页上下文。
     *
     * @param userId    当前用户 ID
     * @param hotspotId 预选热点 ID
     * @return typed 贴图创建页上下文
     */
    public StickerPostContextVO context(Long userId, String hotspotId) {
        return context(requireUserRef(userId), hotspotId);
    }

    /**
     * 生成公众号贴图规划。
     *
     * @param user 当前用户引用
     * @param form 规划请求
     * @return typed 规划动作结果
     */
    public StickerPostResult<StickerPostPlanResultVO> planStickerPost(UserRefDTO user, StickerPostPlanForm form) {
        return toPlanResult(planStickerPost(user, planRequest(form)));
    }

    /**
     * 生成公众号贴图规划。
     *
     * @param userId 当前用户 ID
     * @param form   规划请求
     * @return typed 规划动作结果
     */
    public StickerPostResult<StickerPostPlanResultVO> planStickerPost(Long userId, StickerPostPlanForm form) {
        UserRefDTO user = findUserRef(userId);
        return user == null
                ? toPlanResult(failure(Code.USER_NOT_FOUND))
                : planStickerPost(user, form);
    }

    /**
     * 重新生成公众号贴图标题候选或正文配文。
     *
     * @param user 当前用户引用
     * @param form 文案生成请求
     * @return typed 文案生成动作结果
     */
    public StickerPostResult<StickerPostCopyResultVO> regenerateStickerCopy(UserRefDTO user, StickerPostCopyRegenerateForm form) {
        return toCopyResult(regenerateStickerCopy(user, copyRequest(form)));
    }

    /**
     * 重新生成公众号贴图标题候选或正文配文。
     *
     * @param userId 当前用户 ID
     * @param form   文案生成请求
     * @return typed 文案生成动作结果
     */
    public StickerPostResult<StickerPostCopyResultVO> regenerateStickerCopy(Long userId, StickerPostCopyRegenerateForm form) {
        UserRefDTO user = findUserRef(userId);
        return user == null
                ? toCopyResult(failure(Code.USER_NOT_FOUND))
                : regenerateStickerCopy(user, form);
    }

    /**
     * 保存贴图图片文件并返回 typed 结果。
     *
     * @param user  当前用户引用
     * @param image 图片文件
     * @return typed 图片上传结果
     */
    public StickerPostResult<StickerPostImageResultVO> uploadStickerImage(UserRefDTO user, MultipartFile image) {
        return toImageResult(uploadStickerImageAction(user, image));
    }

    /**
     * 保存贴图图片文件并返回 typed 结果。
     *
     * @param userId 当前用户 ID
     * @param image  图片文件
     * @return typed 图片上传结果
     */
    public StickerPostResult<StickerPostImageResultVO> uploadStickerImage(Long userId, MultipartFile image) {
        UserRefDTO user = findUserRef(userId);
        return user == null
                ? toImageResult(failure(Code.USER_NOT_FOUND))
                : uploadStickerImage(user, image);
    }

    /**
     * 生成公众号贴图图片并返回 typed 结果。
     *
     * @param user 当前用户引用
     * @param form 图片生成请求
     * @return typed 图片生成结果
     */
    public StickerPostResult<StickerPostImageResultVO> generateStickerImage(UserRefDTO user, StickerPostImageGenerateForm form) {
        return toImageResult(generateStickerImage(user, imageRequest(form)));
    }

    /**
     * 生成公众号贴图图片并返回 typed 结果。
     *
     * @param userId 当前用户 ID
     * @param form   图片生成请求
     * @return typed 图片生成结果
     */
    public StickerPostResult<StickerPostImageResultVO> generateStickerImage(Long userId, StickerPostImageGenerateForm form) {
        UserRefDTO user = findUserRef(userId);
        return user == null
                ? toImageResult(failure(Code.USER_NOT_FOUND))
                : generateStickerImage(user, form);
    }

    /**
     * 构造贴图创建页上下文。
     *
     * @param user      当前用户
     * @param hotspotId 预选热点 ID
     * @return 贴图创建页上下文响应
     */
    private PayloadObject contextPayload(UserRefDTO user, String hotspotId) {
        PlatformAccountShellDTO account = platformAccountService.activeShell(user.userId());
        HotspotListVO hotspotPayload = emptyHotspotList(HOTSPOT_CONTEXT_LIMIT, HOTSPOT_CONTEXT_OFFSET);
        PayloadArray hotspots = copyArray(hotspotItemsPayload(hotspotPayload));
        int baseHotspotCount = hotspots.size();
        PayloadObject selectedHotspot = selectedHotspot(hotspotId, hotspots);
        if (selectedHotspot != null) {
            hotspots = prependUniqueHotspot(hotspots, selectedHotspot);
        }
        long hotspotTotal = 0L;

        PayloadObject result = new PayloadObject();
        result.put("ok", true);
        result.put("account", account);
        result.put("sticker_defaults", stickerDefaultsFromAccount(account));
        result.put("hotspots", hotspots);
        result.put("prefill_hotspot_id", selectedHotspot == null ? ContentPayloads.valueOrEmpty(hotspotId) : ContentPayloads.valueOrEmpty(selectedHotspot.get("id")));
        result.put("hotspot_channels", hotspotChannelsPayload(hotspotPayload));
        result.put("hotspot_pagination", hotspotPagination(baseHotspotCount, hotspotTotal));
        return result;
    }

    /**
     * 生成公众号贴图规划。
     *
     * @param user    当前用户
     * @param request 规划请求
     * @return 规划动作结果
     */
    private OperationResult planStickerPost(UserRefDTO user, StickerPlanRequest request) {
        PlatformAccountShellDTO account = platformAccountService.activeShell(user.userId());
        return planStickerPostForAccountAction(user, account, request);
    }

    /**
     * 按指定平台账号规划公众号贴图。
     *
     * @param user    当前用户引用
     * @param account 指定平台账号快照
     * @param request 规划请求
     * @return typed 规划动作结果
     */
    public StickerPostResult<StickerPostPlanResultVO> planStickerPostForAccount(UserRefDTO user, PlatformAccountShellDTO account, StickerPlanRequest request) {
        return toPlanResult(planStickerPostForAccountAction(user, account, request));
    }

    /**
     * 按指定平台账号规划公众号贴图。
     *
     * @param user    当前用户
     * @param account 指定平台账号快照
     * @param request 规划请求
     * @return 规划动作结果
     */
    private OperationResult planStickerPostForAccountAction(UserRefDTO user, PlatformAccountShellDTO account, StickerPlanRequest request) {
        StickerPlanRequest source = request == null ? StickerPlanRequest.empty() : request;
        Long workspaceId = requireStickerDefaultWorkspace(user, account);
        if (source.commandId() == null) {
            contentApplicationService.validateStickerSourceArticle(user, account, source.sourceContentItemId());
        }
        ObjectNode input = OBJECT_MAPPER.valueToTree(source);
        input.remove("commandId");
        PayloadObject payload = planPayload(source);
        Long commandId = resolveOrCreateCommandId(user, account, payload, "content.generate_sticker_post",
                "normal", "/content/sticker/plan", stickerPlanCommandRequestJson(payload, input));
        WorkspaceRequestContext commandContext = WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(user.userId())
                .activePlatformAccountId(account == null ? null : account.getId())
                .requestSource("content.sticker.plan")
                .build();
        JsonNode previous = commandApplicationService.claimLegacyStickerPlan(commandContext, commandId,
                account == null ? null : account.getId(), input);
        if (previous != null) {
            return operationResult(Code.SUCCESS, previous);
        }
        // 已完成原命令优先回放；未完成的旧请求在重新调用模型前仍须核对来源。
        if (source.commandId() != null) {
            contentApplicationService.validateStickerSourceArticle(user, account, source.sourceContentItemId());
        }
        if (commandId != null) {
            payload.put("commandId", commandId);
        }
        payload = enrichLinkReference(payload);
        payload = attachOperatingBrief(user, account, payload, "sticker.plan");
        PayloadObject fallback = fallbackPlan(payload, account);
        String rawText = null;
        PayloadObject plan = fallback;
        if (textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_STRATEGY)) {
            try {
                rawText = textModelRuntimeService.invokeText(
                    user,
                    TextModelRuntimeService.ROLE_STRATEGY,
                    stickerPlanSystemPrompt(),
                    stickerPlanUserPrompt(payload, account, fallback),
                    0.55,
                    3600,
                    STICKER_PLAN_TIMEOUT_SECONDS
                );
                PayloadObject parsed = extractJsonObject(rawText);
                if (parsed != null) {
                    plan = normalizePlan(parsed, payload, account);
                    plan.put("used_model", true);
                }
            } catch (Exception ignored) {
                // 模型结果可能已在供应商侧产生；保持原 Command 占用，使用本次兜底结果。
            }
        }
        plan.put("used_model", plan != fallback);
        TbContentItem contentItem = contentApplicationService.saveStickerPostPlan(user, account, toJsonNode(payload), toJsonNode(plan));
        Long savedContentItemId = contentItemId(contentItem);
        if (savedContentItemId == null) {
            throw new BusinessException(Code.STICKER_PLAN_FAILED);
        }
        payload.put("contentItemId", savedContentItemId);
        PayloadObject response = new PayloadObject();
        response.put("ok", true);
        response.put("plan", plan);
        response.put("commandId", commandId);
        response.put("contentItemId", savedContentItemId);
        if (rawText != null) {
            recordStickerPlanUsage(user, account, payload, commandId, rawText, plan);
        }
        commandApplicationService.completeLegacyStickerPlan(commandContext, commandId,
                account == null ? null : account.getId(), toCamelNode(response));
        return operationResult(response);
    }

    private void recordStickerPlanUsage(UserRefDTO user, PlatformAccountShellDTO account, PayloadObject request, Long commandId, String rawText, PayloadObject plan) {
        if (user == null || user.userId() == null || commandId == null) {
            return;
        }
        try {
            Long workspaceId = requireStickerDefaultWorkspace(user, account);
            ModelProfileSnapshot modelProfile = textModelRuntimeService.resolveProfile(user, TextModelRuntimeService.ROLE_STRATEGY);
            ObjectNode usagePayload = OBJECT_MAPPER.createObjectNode();
            usagePayload.put("contentItemId", longValue(firstNotBlank(request == null ? null : request.get("contentItemId"), request == null ? null : request.get("content_item_id"))));
            usagePayload.put("sourceType", text(request == null ? "" : firstNotBlank(request.get("source_type"), request.get("sourceType"))));
            usagePayload.put("imageCount", plan == null ? 0 : arrayValue(plan.get("images")).size());
            usagePayload.put("rawTextChars", text(rawText).length());
            usagePayload.put("planChars", plan == null ? 0 : plan.toJsonString().length());
            usagePayload.put("usedModel", plan != null && plan.booleanValue("used_model"));
            usagePayload.put("estimateBasis", "stickerPlanModelCall");
            BigDecimal costUnits = BigDecimal.ONE.setScale(6, RoundingMode.HALF_UP);
            billingApplicationService.recordActualUsage(
                    WorkspaceRequestContext.builder()
                            .workspaceId(workspaceId)
                            .operatorUserId(user.userId())
                            .requestSource("content.sticker.plan")
                            .activePlatformAccountId(account == null ? null : account.getId())
                            .traceId(UUID.randomUUID().toString())
                            .build(),
                    commandId,
                    0L,
                    "model",
                    "stickerPostPlanning",
                    modelProfile.provider(),
                    modelProfile.model(),
                    "modelCall",
                    BigDecimal.ONE.setScale(6, RoundingMode.HALF_UP),
                    costUnits,
                    costUnits,
                    "sticker.plan",
                    usagePayload,
                    ""
            );
        } catch (Exception ignored) {
            // 用量骨架记录不能影响当前贴图规划响应。
        }
    }

    /**
     * 重新生成公众号贴图标题候选或正文配文。
     *
     * @param user    当前用户
     * @param request 文案生成请求
     * @return 文案生成动作结果
     */
    private OperationResult regenerateStickerCopy(UserRefDTO user, StickerCopyRequest request) {
        PlatformAccountShellDTO account = platformAccountService.activeShell(user.userId());
        requireStickerDefaultWorkspace(user, account);
        PayloadObject payload = copyPayload(request);
        PayloadObject plan = objectValue(payload.get("plan"));
        String mode = ContentPayloads.blankDefault(payload.get("mode"), "all");
        PayloadObject fallback = fallbackCopy(plan);
        if (!textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_STRATEGY)) {
            fallback.put("used_model", false);
            return operationResult(copyResponse(fallback));
        }
        try {
            String rawText = textModelRuntimeService.invokeText(
                    user,
                    TextModelRuntimeService.ROLE_STRATEGY,
                    stickerCopySystemPrompt(),
                    stickerCopyUserPrompt(mode, plan, account, fallback),
                    0.72,
                    1600,
                    STICKER_COPY_TIMEOUT_SECONDS
            );
            PayloadObject parsed = extractJsonObject(rawText);
            if (parsed == null) {
                parsed = new PayloadObject();
            }
            PayloadObject result = new PayloadObject();
            result.put("title_candidates", normalizeCopyTitleCandidates(parsed.get("title_candidates"), plan));
            result.put("text_prompt", normalizeCopyTextPrompt(firstNotBlank(parsed.get("text_prompt"), fallback.get("text_prompt"))));
            result.put("caption", stripCaptionTags(firstNotBlank(parsed.get("caption"), fallback.get("caption"))));
            result.put("used_model", true);
            return operationResult(copyResponse(result));
        } catch (Exception ignored) {
            fallback.put("used_model", false);
            return operationResult(copyResponse(fallback));
        }
    }

    /**
     * 保存贴图图片文件并返回客户端可访问地址。
     *
     * @param image 图片文件
     * @return 上传结果
     */
    private OperationResult uploadStickerImageAction(UserRefDTO user, MultipartFile image) {
        if (image == null || image.isEmpty()) {
            return failure(Code.FILE_UPLOAD_INVALID);
        }
        PlatformAccountShellDTO account = platformAccountService.activeShell(user.userId());
        Long workspaceId = requireStickerDefaultWorkspace(user, account);
        try {
            String contentType = ContentPayloads.blankDefault(image.getContentType(), "");
            StoredStickerMedia stored = storeUploadedStickerMedia(workspaceId, image, "uploadedStickerImage", contentType);
            Size imageSize = imageSize(stored.bytes());
            PayloadObject payload = new PayloadObject();
            payload.put("ok", true);
            payload.put("url", stored.media().publicUrl());
            payload.put("name", ContentPayloads.blankDefault(image.getOriginalFilename(), stored.fileName()));
            MediaAssetRefDTO asset = contentApplicationService.recordStickerImageAsset(
                    user,
                    account,
                    null,
                    "uploadedStickerImage",
                    payload.string("name"),
                    contentType,
                    (long) stored.bytes().length,
                    "",
                    stored.media().storageKind(),
                    stored.media().storageKey(),
                    stored.media().checksum(),
                    imageSize.width(),
                    imageSize.height()
            );
            if (asset == null || asset.mediaAssetId() == null || asset.mediaAssetId() <= 0) {
                return failure(Code.FILE_UPLOAD_INVALID);
            }
            payload.put("mediaAssetId", asset.mediaAssetId().toString());
            return operationResult(payload);
        } catch (IOException ex) {
            return failure(Code.FILE_UPLOAD_INVALID);
        } catch (Exception ex) {
            return failure(Code.FILE_UPLOAD_INVALID);
        }
    }

    /**
     * 生成公众号贴图图片并返回客户端可访问地址。
     *
     * @param user    当前用户
     * @param request 图片生成请求
     * @return 图片生成结果
     */
    private OperationResult generateStickerImage(UserRefDTO user, StickerImageRequest request) {
        PlatformAccountShellDTO account = platformAccountService.activeShell(user.userId());
        return generateStickerImageForAccountAction(user, account, request);
    }

    /**
     * 按指定平台账号生成公众号贴图图片。
     *
     * @param user    当前用户引用
     * @param account 指定平台账号快照
     * @param request 图片生成请求
     * @return typed 图片生成结果
     */
    public StickerPostResult<StickerPostImageResultVO> generateStickerImageForAccount(UserRefDTO user, PlatformAccountShellDTO account, StickerImageRequest request) {
        return toImageResult(generateStickerImageForAccountAction(user, account, request));
    }

    /**
     * 按指定平台账号生成公众号贴图图片。
     *
     * @param user    当前用户
     * @param account 指定平台账号快照
     * @param request 图片生成请求
     * @return 图片生成结果
     */
    private OperationResult generateStickerImageForAccountAction(UserRefDTO user, PlatformAccountShellDTO account, StickerImageRequest request) {
        Long workspaceId = requireStickerDefaultWorkspace(user, account);
        PayloadObject payloadRequest = imagePayload(request);
        String prompt = ContentPayloads.text(payloadRequest.get("prompt"));
        if (prompt.isBlank()) {
            return failure(Code.STICKER_PARAM_INVALID);
        }
        String ratio = normalizeRatio(payloadRequest.get("ratio"));
        Long contentItemId = longValue(firstNotBlank(payloadRequest.get("contentItemId"), payloadRequest.get("content_item_id")));
        ObjectNode imageInput = frozenStickerImageInput(contentItemId, prompt, ratio);
        if (!imageModelRuntimeService.ready(user)) {
            if (request != null && request.commandId() != null) {
                WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                        .workspaceId(workspaceId)
                        .operatorUserId(user.userId())
                        .activePlatformAccountId(account == null ? null : account.getId())
                        .requestSource("content.sticker.image.generate")
                        .build();
                JsonNode completed = commandApplicationService.replayLegacyStickerImage(context, request.commandId(),
                        account == null ? null : account.getId(), imageInput);
                if (completed != null) {
                    return operationResult(Code.SUCCESS, completed);
                }
            }
            return failure(Code.IMAGE_MODEL_CONFIG_INVALID);
        }
        Long commandId = resolveOrCreateCommandId(user, account, payloadRequest, "content.generate_media",
                "normal", "/material/asset/stickerGenerate", stickerImageCommandRequestJson(payloadRequest, prompt, ratio, imageInput));
        WorkspaceRequestContext commandContext = WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(user.userId())
                .activePlatformAccountId(account == null ? null : account.getId())
                .requestSource("content.sticker.image.generate")
                .build();
        JsonNode previous = commandApplicationService.claimLegacyStickerImage(commandContext, commandId,
                account == null ? null : account.getId(), imageInput);
        if (previous != null) {
            return operationResult(Code.SUCCESS, previous);
        }
        try {
            String sizeLabel = sizeLabel(ratio);
            byte[] imageBytes = imageModelRuntimeService.generateStickerImage(user, stickerImagePrompt(account, prompt, ratio), sizeLabel);
            StoredStickerMedia stored = storeGeneratedStickerMedia(workspaceId, imageBytes, ratio, "generatedStickerImage");
            PayloadObject payload = new PayloadObject();
            payload.put("ok", true);
            payload.put("url", stored.media().publicUrl());
            payload.put("name", stored.fileName());
            payload.put("commandId", commandId);
            Size size = sizeFromRatio(ratio);
            MediaAssetRefDTO asset = contentApplicationService.recordStickerImageAsset(
                    user,
                    account,
                    contentItemId,
                    "generatedStickerImage",
                    payload.string("name"),
                    "image/png",
                    (long) stored.bytes().length,
                    prompt,
                    stored.media().storageKind(),
                    stored.media().storageKey(),
                    stored.media().checksum(),
                    size.width(),
                    size.height()
            );
            if (asset == null || asset.mediaAssetId() == null || asset.mediaAssetId() <= 0) {
                return failure(Code.STICKER_IMAGE_GENERATION_FAILED);
            }
            payload.put("mediaAssetId", asset.mediaAssetId().toString());
            recordStickerImageGenerationUsage(user, account, commandId, prompt, ratio, sizeLabel, contentItemId, stored.bytes().length);
            commandApplicationService.completeLegacyStickerImage(commandContext, commandId,
                    account == null ? null : account.getId(), toCamelNode(payload));
            return operationResult(payload);
        } catch (BusinessException ex) {
            throw ex;
        } catch (IllegalStateException ex) {
            return failure(Code.STICKER_IMAGE_GENERATION_FAILED);
        } catch (Exception ex) {
            return failure(Code.STICKER_IMAGE_GENERATION_FAILED);
        }
    }

    ObjectNode frozenStickerImageInput(Long contentItemId, String prompt, String ratio) {
        ObjectNode input = OBJECT_MAPPER.createObjectNode();
        if (contentItemId != null && contentItemId > MAX_BROWSER_SAFE_INTEGER) {
            input.put("contentItemId", contentItemId.toString());
        } else {
            input.put("contentItemId", contentItemId);
        }
        input.put("promptHash", DigestUtil.sha256Hex(prompt));
        input.put("ratio", ratio);
        return input;
    }

    private void recordStickerImageGenerationUsage(
            UserRefDTO user,
            PlatformAccountShellDTO account,
            Long commandId,
            String prompt,
            String ratio,
            String sizeLabel,
            Long contentItemId,
            int byteLength
    ) {
        if (user == null || user.userId() == null) {
            return;
        }
        Long workspaceId = requireStickerDefaultWorkspace(user, account);
        ModelProfileSnapshot modelProfile = imageModelRuntimeService.resolveActiveImageProfile(user);
        ObjectNode usagePayload = OBJECT_MAPPER.createObjectNode();
        usagePayload.put("contentItemId", contentItemId);
        usagePayload.put("ratio", text(ratio));
        usagePayload.put("sizeLabel", text(sizeLabel));
        usagePayload.put("byteLength", byteLength);
        usagePayload.put("promptChars", text(prompt).length());
        usagePayload.put("estimateBasis", "singleStickerImage");
        BigDecimal costUnits = BigDecimal.ONE.setScale(6, RoundingMode.HALF_UP);
        billingApplicationService.recordActualUsage(
                WorkspaceRequestContext.builder()
                        .workspaceId(workspaceId)
                        .operatorUserId(user.userId())
                        .requestSource("content.sticker.image.generate")
                        .activePlatformAccountId(account == null ? null : account.getId())
                        .traceId(UUID.randomUUID().toString())
                        .build(),
                commandId,
                0L,
                "image",
                "stickerImageGeneration",
                modelProfile.provider(),
                modelProfile.model(),
                "image",
                BigDecimal.ONE.setScale(6, RoundingMode.HALF_UP),
                costUnits,
                costUnits,
                "sticker.image.generate",
                usagePayload,
                ""
        );
    }

    /**
     * 从请求读取或创建平台 Command，并校验其属于当前 workspace。
     *
     * @param user        当前用户
     * @param account     当前平台账号快照
     * @param payload     请求 payload
     * @param commandType Command 类型
     * @param riskLevel   风险等级
     * @param commandEntry 命令入口
     * @param requestJson Command 请求 JSON
     * @return Command ID
     */
    private Long resolveOrCreateCommandId(UserRefDTO user, PlatformAccountShellDTO account, PayloadObject payload, String commandType, String riskLevel, String commandEntry, String requestJson) {
        if (user == null || user.userId() == null) {
            return null;
        }
        Long workspaceId = requireStickerDefaultWorkspace(user, account);
        Long existingCommandId = longValue(firstNotBlank(payload == null ? null : payload.get("commandId"), payload == null ? null : payload.get("command_id")));
        if (existingCommandId != null) {
            CommandRefDTO original = commandApplicationService.requireCommandRef(workspaceId, existingCommandId);
            if (!Objects.equals(original.operatorUserId(), user.userId())
                    || !Objects.equals(original.commandType(), commandType)
                    || original.activePlatformAccountId() != null
                        && !Objects.equals(original.activePlatformAccountId(), account == null ? null : account.getId())) {
                throw new BusinessException(Code.COMMAND_NOT_FOUND);
            }
            return existingCommandId;
        }
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(user.userId())
                .requestSource("web")
                .activePlatformAccountId(account == null ? null : account.getId())
                .traceId(UUID.randomUUID().toString())
                .build();
        CommandCreateForm request = new CommandCreateForm();
        request.setWorkspaceId(workspaceId);
        request.setActivePlatformAccountId(account == null ? null : account.getId());
        request.setCommandType(commandType);
        request.setCommandSource("web");
        request.setIdempotencyKey("");
        request.setRiskLevel(riskLevel);
        request.setRequiresConfirmation(false);
        request.setRequestJson(text(requestJson).isBlank() ? "{}" : requestJson);
        request.setPolicySnapshotJson("{}");
        request.setMetaJson(commandMetaJson(commandEntry));
        CommandRefDTO command = commandApplicationService.createCommandRef(context, request);
        return command == null ? null : command.commandId();
    }

    private String stickerPlanCommandRequestJson(PayloadObject payload, ObjectNode input) {
        PayloadObject request = new PayloadObject();
        request.put("sourceType", text(payload == null ? "" : payload.get("source_type")));
        request.put("hotspotTitle", text(payload == null ? "" : payload.get("hotspot_title")));
        request.put("customTitle", text(payload == null ? "" : payload.get("custom_title")));
        request.put("imageCount", payload == null ? null : firstNotBlank(payload.get("image_count"), payload.get("imageCount")));
        request.put("ratio", text(payload == null ? "" : payload.get("ratio")));
        request.put("sourceUrl", text(payload == null ? "" : payload.get("source_url")));
        request.put("stickerPlanInput", input);
        return request.toJsonString();
    }

    private String stickerImageCommandRequestJson(PayloadObject payload, String prompt, String ratio, JsonNode input) {
        PayloadObject request = new PayloadObject();
        request.put("contentItemId", payload == null ? null : firstNotBlank(payload.get("contentItemId"), payload.get("content_item_id")));
        request.put("mediaType", "stickerImage");
        request.put("ratio", text(ratio));
        request.put("promptChars", text(prompt).length());
        request.put("stickerImageInput", input);
        return request.toJsonString();
    }

    private String commandMetaJson(String commandEntry) {
        PayloadObject meta = new PayloadObject();
        meta.put("commandEntry", text(commandEntry));
        meta.put("service", "ContentStickerService");
        return meta.toJsonString();
    }

    private Long requireStickerDefaultWorkspace(UserRefDTO user, PlatformAccountShellDTO account) {
        Long workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name());
        if (account != null && account.getWorkspaceId() != null
                && !Objects.equals(workspaceId, account.getWorkspaceId())) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceApplicationService.requirePermission(workspaceId, user.userId(), WorkspacePermissionEnum.CONTENT_WRITE);
        return workspaceId;
    }

    /**
     * 从账号配置构造贴图默认值。
     *
     * @param account 平台账号快照
     * @return 贴图默认值
     */
    private PayloadObject stickerDefaultsFromAccount(PlatformAccountShellDTO account) {
        String ratio = normalizeRatio(account == null ? null : account.getStickerDefaultRatio());
        Size size = sizeFromRatio(ratio);
        PayloadObject result = new PayloadObject();
        result.put("image_count", clamp(account == null ? null : account.getStickerDefaultImageCount(), 3, 1, 9));
        result.put("ratio", ratio);
        result.put("image_width", size.width());
        result.put("image_height", size.height());
        result.put("size_label", size.width() + "x" + size.height());
        result.put("caption_words", clamp(account == null ? null : account.getStickerDefaultCaptionWords(), 120, 30, 1000));
        result.put("notes", account == null ? "" : ContentPayloads.valueOrEmpty(account.getStickerNotes()));
        return result;
    }

    /**
     * 链接素材缺少摘要时尝试读取链接正文。
     *
     * @param payload 原始规划请求
     * @return 补充后的规划请求
     */
    private PayloadObject enrichLinkReference(PayloadObject payload) {
        if (!"link".equals(text(payload.get("source_type")))) {
            return payload;
        }
        String sourceUrl = text(payload.get("source_url"));
        if (sourceUrl.isBlank()) {
            return payload;
        }
        if (!text(payload.get("link_summary")).isBlank()) {
            return payload;
        }
        try {
            if (webpageReferenceService == null) {
                return payload;
            }
            WebpageReferenceDTO fetched = webpageReferenceService.fetchReference(sourceUrl);
            String title = text(fetched == null ? "" : fetched.title());
            String markdown = clipMaterial(fetched == null ? "" : fetched.markdown(), 2600);
            if (!title.isBlank() && text(payload.get("link_title")).isBlank()) {
                payload.put("link_title", title);
            }
            if (!markdown.isBlank()) {
                payload.put("link_summary", markdown);
                payload.put("source_excerpt", markdown);
            }
        } catch (Exception ignored) {
            return payload;
        }
        return payload;
    }

    /**
     * 构造贴图规划兜底结果。
     *
     * @param payload 规划请求
     * @param account 当前账号
     * @return 兜底规划
     */
    private PayloadObject fallbackPlan(PayloadObject payload, PlatformAccountShellDTO account) {
        PayloadObject defaults = stickerDefaultsFromAccount(account);
        PayloadObject source = sourceMaterial(payload);
        int imageCount = clamp(intValue(firstNotBlank(payload.get("image_count"), defaults.get("image_count")), defaults.intValue("image_count")), 1, 9);
        PayloadArray uploadedImages = payload.array("uploaded_images");
        if ("用户上传".equals(source.string("type")) && uploadedImages != null && !uploadedImages.isEmpty()) {
            imageCount = Math.min(uploadedImages.size(), 9);
        }
        String title = shortTitle(source.get("title"), "今日贴图");
        String summary = text(source.get("summary"));
        int captionWords = clamp(intValue(firstNotBlank(payload.get("caption_words"), defaults.get("caption_words")), defaults.intValue("caption_words")), 30, 1000);
        String accountNotes = text(defaults.get("notes"));
        ArrayList<String> keyPoints = splitPoints(firstNotBlank(payload.get("key_points"), payload.get("image_points")));
        String caption = summary.isBlank() ? "围绕这个主题，用几张图把重点讲清楚。" : summary;
        if (!keyPoints.isEmpty()) {
            StringBuilder builder = new StringBuilder(caption).append("\n\n");
            for (int i = 0; i < Math.min(4, keyPoints.size()); i++) {
                builder.append("- ").append(keyPoints.get(i)).append("\n");
            }
            caption = builder.toString().trim();
        }
        if (!accountNotes.isBlank()) {
            caption += "\n\n" + accountNotes;
        }
        if (caption.length() > captionWords * 2) {
            caption = caption.substring(0, captionWords * 2).replaceAll("[，,。；; ]+$", "") + "。";
        }
        String communicationGoal = "把“" + title + "”拆成一组手机里能快速看懂的信息图片。";
        String readerTakeaway = "读者看完能理解重点，并知道下一步该关注什么。";

        PayloadObject result = new PayloadObject();
        result.put("title", title);
        result.put("title_candidates", fallbackTitleCandidates(title));
        result.put("text_prompt", normalizeTextPrompt(composeTextPrompt(title, communicationGoal, readerTakeaway, keyPoints, captionWords, accountNotes)));
        result.put("communication_goal", communicationGoal);
        result.put("reader_takeaway", readerTakeaway);
        result.put("caption", stripCaptionTags(caption));
        result.put("tags", normalizeTags(payload.get("tags"), title + " " + summary));
        result.put("thinking", thinkingForSource(source));
        result.put("operatingBriefSnapshotId", firstNotBlank(payload.get("operatingBriefSnapshotId"), payload.get("operating_brief_snapshot_id")));
        result.put("images", fallbackImages(title, payload, account, imageCount));
        return result;
    }

    /**
     * 构造模型输出后的规范化规划。
     *
     * @param raw     模型原始规划
     * @param payload 规划请求
     * @param account 当前账号
     * @return 规范化规划
     */
    private PayloadObject normalizePlan(PayloadObject raw, PayloadObject payload, PlatformAccountShellDTO account) {
        PayloadObject fallback = fallbackPlan(payload, account);
        PayloadObject defaults = stickerDefaultsFromAccount(account);
        String sourceType = text(firstNotBlank(payload.get("source_type"), "hotspot"));
        PayloadArray uploadedImages = payload.array("uploaded_images");
        int imageCount = clamp(intValue(firstNotBlank(payload.get("image_count"), defaults.get("image_count")), defaults.intValue("image_count")), 1, 9);
        if ("upload".equals(sourceType) && uploadedImages != null && !uploadedImages.isEmpty()) {
            imageCount = Math.min(uploadedImages.size(), 9);
        }
        String ratio = normalizeRatio(firstNotBlank(payload.get("ratio"), defaults.get("ratio")));
        String accountStyle = account == null ? "" : text(account.getStyleProfile());
        String title = shortTitle(raw.get("title"), fallback.string("title"));
        PayloadArray titleCandidates = titleCandidates(raw, fallback, title);
        String communicationGoal = text(firstNotBlank(raw.get("communication_goal"), raw.get("message_goal"), raw.get("core_message"), fallback.get("communication_goal")));
        String readerTakeaway = text(firstNotBlank(raw.get("reader_takeaway"), raw.get("takeaway"), raw.get("reader_gain"), fallback.get("reader_takeaway")));
        String caption = stripCaptionTags(firstNotBlank(raw.get("caption"), raw.get("content"), fallback.get("caption")));
        String textPrompt = normalizeTextPrompt(firstNotBlank(raw.get("text_prompt"), raw.get("caption_prompt"), raw.get("copy_prompt"), fallback.get("text_prompt")));
        PayloadArray thinking = normalizeThinking(raw.get("thinking") instanceof PayloadArray ? raw.array("thinking") : raw.array("planning_notes"), fallback.array("thinking"));
        PayloadArray images = normalizeImages(raw.array("images"), fallback.array("images"), uploadedImages, imageCount, title, ratio, accountStyle, sourceType);

        PayloadObject result = new PayloadObject();
        result.put("source_type", sourceType);
        result.put("title", title);
        result.put("title_candidates", titleCandidates);
        result.put("text_prompt", textPrompt);
        result.put("communication_goal", communicationGoal);
        result.put("reader_takeaway", readerTakeaway);
        result.put("caption", caption);
        result.put("tags", normalizeTags(raw.get("tags"), title + " " + caption));
        result.put("thinking", thinking);
        result.put("images", images);
        return result;
    }

    /**
     * 构造贴图规划系统提示词。
     *
     * @return 系统提示词
     */
    private String stickerPlanSystemPrompt() {
        return "你是公众号贴图的信息图片总监，不是公众号写手，也不是普通配图助手。"
                + "公众号贴图的价值是把文本信息转成可滑动、可停留、可截图传播的信息图片；"
                + "每张图都必须承担一个清晰的信息任务，而不是只做氛围插画。"
                + "公众号贴图预览区的文字固定只有三块：第一块标题、第二块正文、第三块#标签；"
                + "你必须在规划阶段把这三块分别规划清楚，不能让标签混进正文。"
                + "你只输出规划 JSON，不生成图片，不写 Markdown，不解释。";
    }

    /**
     * 构造贴图规划用户提示词。
     *
     * @param payload  规划请求
     * @param account  当前账号
     * @param fallback 兜底规划
     * @return 用户提示词
     */
    private String stickerPlanUserPrompt(PayloadObject payload, PlatformAccountShellDTO account, PayloadObject fallback) {
        PayloadObject defaults = stickerDefaultsFromAccount(account);
        String planRatio = normalizeRatio(firstNotBlank(payload.get("ratio"), defaults.get("ratio")));
        PayloadObject prompt = new PayloadObject();
        prompt.put("任务", "规划一条公众号贴图");
        prompt.put("文字区结构", PayloadArray.of(
                "第一块：title，公众号贴图标题，只放标题文本，不带#标签。",
                "第二块：caption，图片下方正文，只写正文内容，不带#标签，不重复 tags。",
                "第三块：tags，标签数组，每个标签以#开头，只在标签区展示。"
        ));
        PayloadObject output = new PayloadObject();
        output.put("title", "公众号贴图标题，32个中文字以内");
        output.put("title_candidates", PayloadArray.of("5个爆款标题候选，每个32个中文字以内，适合公众号贴图，不要标题党"));
        output.put("text_prompt", "用于后续生成第二块 caption 正文的完整中文提示词，必须说明正文不能包含#标签");
        output.put("communication_goal", "这条公众号贴图整体想传达什么内容，一句话说清楚");
        output.put("reader_takeaway", "读者看完这组图能得到什么收获，一句话说清楚");
        output.put("caption", "第二块正文，可包含换行，和图片互补，不重复图片里的所有文字，不要包含任何#标签");
        output.put("tags", PayloadArray.of("第三块标签，每个标签必须以#开头"));
        output.put("thinking", PayloadArray.of("规划思路，给用户看，中文短句，说明为什么这样切图"));
        PayloadObject imageFormat = new PayloadObject();
        imageFormat.put("order", 1);
        imageFormat.put("role", "这张图在整组中的作用，例如封面/关键结论/对比/步骤/总结");
        imageFormat.put("title", "这张图的内部主题，短句");
        imageFormat.put("content_goal", "这张图要让用户看懂的一个信息点");
        imageFormat.put("image_copy", "建议放进图片里的中文短文案，包含主标题和最多3条短要点");
        imageFormat.put("layout", "画面结构，例如上标题、中视觉、下要点/左右对比/三步流程");
        imageFormat.put("prompt", "给生图模型的完整中文提示词，必须使用中文自然语言，必须能直接生成这一张信息图片");
        imageFormat.put("notes", "这张图的设计思路，至少两句话：为什么这么表达、用户看完这一张应该理解什么、和前后图如何衔接");
        output.put("images", PayloadArray.of(imageFormat));
        prompt.put("输出格式", output);
        prompt.put("硬约束", planHardRules(planRatio));
        prompt.put("推荐切图顺序", PayloadArray.of(
                "第1张：封面钩子，用一句话说明为什么值得看。",
                "第2张：核心事实或核心判断，把信息压成一眼能懂的视觉。",
                "中间图：按对比、步骤、清单、误区、案例等结构拆分。",
                "最后一张：总结、提醒或行动建议，让用户愿意收藏或转发。"
        ));
        prompt.put("账号", accountPromptPayload(account, defaults, payload));
        prompt.put("默认值", defaults);
        prompt.put("本次输入", payload);
        prompt.put("兜底初稿", fallback);
        return prompt.toJsonString();
    }

    /**
     * 构造规划硬约束。
     *
     * @param planRatio 规划比例
     * @return 硬约束列表
     */
    private PayloadArray planHardRules(String planRatio) {
        return PayloadArray.of(
                "图片数量必须等于 image_count；如果是用户上传模式，则等于上传图片数量。",
                "文字区必须按 title、caption、tags 三块规划，不能新增第四块。",
                "title 只放标题，caption 只放正文，tags 只放#标签。",
                "caption_words 是正文目标字数，不是上限；caption 和 text_prompt 都要按目标字数写，允许上下浮动约10%。",
                "text_prompt 是给后续文本生成模型看的提示词，不是最终配文本身；必须清楚说明只生成 caption 正文，不生成标题和标签。",
                "caption 字段不要写任何#标签；标签只放在 tags 字段，不能在 caption 里重复。",
                "每张图只讲一个主要信息点，不能把一篇文章塞进一张图。",
                "图片必须是信息图片：要有清晰层级、核心视觉、少量可读中文、留白和手机阅读节奏。",
                "提示词必须写清楚：固定尺寸 " + sizeLabel(planRatio) + "、画面风格、版式结构、主视觉、图中文字、信息关系、不要出现的内容。",
                "prompt 字段必须是中文提示词，不要输出英文 prompt，不要用英文模板。",
                "每张图的 notes 不能只写一句空话，必须说明设计逻辑、信息表达方式、前后衔接。",
                "生成提示词必须要求主体和文字完整显示，四周保留安全边距，避免顶部标题或底部信息被裁掉。",
                "图中文字要短，主标题建议8-18个中文字，要点最多3条，每条不超过14个中文字。",
                "不要只写“生成一张关于某主题的图”；必须把文本信息拆成可视化表达。",
                "图片不要水印、二维码、界面截图、密集文字、无意义人物、廉价海报感。",
                "配文不要像公众号长文，不要堆概念，要和图片互补。",
                "如果素材来自热点或链接，要优先提炼事实、冲突、结论、行动建议，不要空泛鸡汤。"
        );
    }

    /**
     * 构造账号提示词对象。
     *
     * @param account  当前账号
     * @param defaults 贴图默认值
     * @param payload  规划请求
     * @return 账号提示词对象
     */
    private PayloadObject accountPromptPayload(PlatformAccountShellDTO account, PayloadObject defaults, PayloadObject payload) {
        PayloadObject result = new PayloadObject();
        result.put("名称", account == null ? "" : ContentPayloads.valueOrEmpty(account.getName()));
        result.put("主题", accountTopics(account));
        result.put("风格", account == null ? "" : ContentPayloads.valueOrEmpty(account.getStyleProfile()));
        result.put("读者", account == null ? "" : ContentPayloads.valueOrEmpty(account.getAudience()));
        result.put("公众号贴图注意点", defaults.get("notes"));
        result.put("operatingBriefSnapshotId", firstNotBlank(payload == null ? null : payload.get("operatingBriefSnapshotId"), payload == null ? null : payload.get("operating_brief_snapshot_id")));
        result.put("OperatingBrief", operatingBriefPromptBlock(payload, 1600));
        return result;
    }

    private PayloadArray accountTopics(PlatformAccountShellDTO account) {
        return account == null ? new PayloadArray() : new PayloadArray(account.getTopics());
    }

    private PayloadObject attachOperatingBrief(UserRefDTO user, PlatformAccountShellDTO account, PayloadObject payload, String snapshotReason) {
        PayloadObject next = payload == null ? new PayloadObject() : payload;
        if (next.get("operatingBriefSnapshotId") != null || next.get("operating_brief_snapshot_id") != null) {
            return next;
        }
        if (user == null || user.userId() == null) {
            return next;
        }
        Long workspaceId = requireStickerDefaultWorkspace(user, account);
        OperatingBriefSnapshotRefDTO snapshot = operatingBriefApplicationService.createSnapshotRefForContext(
                WorkspaceRequestContext.builder()
                        .workspaceId(workspaceId)
                        .operatorUserId(user.userId())
                        .requestSource("content.sticker")
                        .activePlatformAccountId(account == null ? null : account.getId())
                        .traceId(UUID.randomUUID().toString())
                        .build(),
                snapshotReason
        );
        if (snapshot == null) {
            return next;
        }
        next.put("operatingBriefSnapshotId", snapshot.operatingBriefSnapshotId());
        next.put("operating_brief_snapshot_id", snapshot.operatingBriefSnapshotId());
        next.put("operatingBrief", PayloadObject.parse(snapshot.briefJson()));
        next.put("operating_brief_prompt", operatingBriefApplicationService.briefPromptText(snapshot, 1600));
        return next;
    }

    private String operatingBriefPromptBlock(PayloadObject payload, int maxChars) {
        String value = text(payload == null ? "" : payload.get("operating_brief_prompt"));
        if (value.isBlank()) {
            return "未生成运营上下文快照；只能按当前请求和账号兜底配置规划。";
        }
        return left(value, maxChars);
    }

    /**
     * 解析规划请求中的素材信息。
     *
     * @param payload 规划请求
     * @return 素材信息
     */
    private PayloadObject sourceMaterial(PayloadObject payload) {
        String sourceType = text(firstNotBlank(payload.get("source_type"), "hotspot"));
        PayloadObject result = new PayloadObject();
        if ("hotspot".equals(sourceType)) {
            result.put("type", "热点素材");
            result.put("title", text(firstNotBlank(payload.get("hotspot_title"), payload.get("custom_title"))));
            result.put("summary", text(firstNotBlank(payload.get("hotspot_summary"), payload.get("source_summary"), payload.get("key_points"))));
            return result;
        }
        if ("link".equals(sourceType)) {
            result.put("type", "链接素材");
            result.put("title", text(firstNotBlank(payload.get("link_title"), payload.get("custom_title"), payload.get("source_url"))));
            result.put("summary", clipMaterial(firstNotBlank(payload.get("link_summary"), payload.get("source_summary"), payload.get("source_excerpt"), payload.get("key_points")), 1800));
            return result;
        }
        if ("upload".equals(sourceType)) {
            result.put("type", "用户上传");
            result.put("title", text(firstNotBlank(payload.get("upload_title"), payload.get("custom_title"), "用户上传图片")));
            result.put("summary", text(firstNotBlank(payload.get("upload_text"), payload.get("key_points"))));
            return result;
        }
        result.put("type", "主题标题");
        result.put("title", text(firstNotBlank(payload.get("image_title"), payload.get("custom_title"), payload.get("key_points"))));
        result.put("summary", text(firstNotBlank(payload.get("image_points"), payload.get("key_points"))));
        return result;
    }

    /**
     * 构造兜底标题候选。
     *
     * @param title 当前标题
     * @return 标题候选
     */
    private PayloadArray fallbackTitleCandidates(String title) {
        PayloadArray result = new PayloadArray();
        addUnique(result, title);
        addUnique(result, shortTitle(title + "，真正值得看的是这点", title));
        addUnique(result, shortTitle("别只看热闹，" + title + "背后有个信号", title));
        addUnique(result, shortTitle("一组图看懂：" + title, title));
        addUnique(result, shortTitle(title + "，普通人该关注什么", title));
        return result;
    }

    /**
     * 构造贴图文案生成兜底结果。
     *
     * @param plan 当前贴图规划
     * @return 兜底文案结果
     */
    private PayloadObject fallbackCopy(PayloadObject plan) {
        PayloadObject result = new PayloadObject();
        result.put("title_candidates", fallbackCopyTitleCandidates(plan));
        result.put("text_prompt", fallbackCopyTextPrompt(plan));
        result.put("caption", stripCaptionTags(fallbackCopyCaption(plan)));
        result.put("used_model", false);
        return result;
    }

    /**
     * 构造文案接口成功响应体。
     *
     * @param result 文案生成结果
     * @return 接口响应体
     */
    private PayloadObject copyResponse(PayloadObject result) {
        PayloadObject response = new PayloadObject();
        response.put("ok", true);
        response.put("title_candidates", result.array("title_candidates"));
        response.put("text_prompt", text(result.get("text_prompt")));
        response.put("caption", text(result.get("caption")));
        response.put("used_model", Boolean.TRUE.equals(result.booleanObject("used_model")));
        return response;
    }

    /**
     * 构造贴图文案系统提示词。
     *
     * @return 系统提示词
     */
    private String stickerCopySystemPrompt() {
        return "你是公众号贴图爆款文案编辑。"
                + "公众号贴图文字区固定三块：第一块标题、第二块正文、第三块#标签。"
                + "你的任务是为一组信息图片生成标题候选和第二块正文。"
                + "标题要有点击欲，但不能标题党；配文要像社交平台文字，不要写成公众号长文。"
                + "正文里不能出现#标签，标签只属于第三块标签区。"
                + "只输出 JSON，不要 Markdown，不要解释。";
    }

    /**
     * 构造贴图文案用户提示词。
     *
     * @param mode     生成范围
     * @param plan     当前贴图规划
     * @param account  当前账号
     * @param fallback 兜底结果
     * @return 用户提示词
     */
    private String stickerCopyUserPrompt(String mode, PayloadObject plan, PlatformAccountShellDTO account, PayloadObject fallback) {
        PayloadObject prompt = new PayloadObject();
        prompt.put("任务", "重新生成公众号贴图文案");
        prompt.put("生成范围", mode);
        prompt.put("文本提示词", fallbackCopyTextPrompt(plan));
        prompt.put("文字区结构", PayloadArray.of(
                "第一块：title 标题，由 title_candidates 供用户选择。",
                "第二块：caption 正文，本次生成 caption 时只写正文。",
                "第三块：tags 标签，来自规划和页面标签输入框，本次不要生成到 caption 里。"
        ));
        PayloadObject output = new PayloadObject();
        output.put("title_candidates", PayloadArray.of("5个爆款标题候选，每个32个中文字以内"));
        output.put("caption", "图片下方配文，适合公众号贴图，可换行，和图片互补，不要包含任何#标签");
        prompt.put("输出格式", output);
        prompt.put("硬约束", PayloadArray.of(
                "标题候选必须正好5个，不能重复。",
                "标题要具体、有信息钩子，避免空泛形容词。",
                "如果生成范围包含 caption，必须优先按“文本提示词”写，不要偏离提示词里的目标、风格和禁忌。",
                "如果文本提示词包含目标字数，必须按目标字数附近写，允许上下浮动约10%，不要按“以内”写成明显偏短。",
                "配文不要复述每张图里的全部文字，要补充背景、态度或行动建议。",
                "配文里不要写任何#标签；标签由页面底部单独维护，不能在 caption 中重复。",
                "配文要自然，适合用户手动修改，不要像营销广告。"
        ));
        PayloadObject accountPayload = new PayloadObject();
        accountPayload.put("名称", account == null ? "" : ContentPayloads.valueOrEmpty(account.getName()));
        accountPayload.put("主题", accountTopics(account));
        accountPayload.put("风格", account == null ? "" : ContentPayloads.valueOrEmpty(account.getStyleProfile()));
        accountPayload.put("读者", account == null ? "" : ContentPayloads.valueOrEmpty(account.getAudience()));
        prompt.put("当前账号", accountPayload);
        prompt.put("当前公众号贴图规划", plan);
        prompt.put("兜底结果", fallback);
        return prompt.toJsonString();
    }

    /**
     * 提取图片规划中的信息点。
     *
     * @param plan 当前贴图规划
     * @return 信息点列表
     */
    private ArrayList<String> imagePoints(PayloadObject plan) {
        ArrayList<String> result = new ArrayList<>();
        PayloadArray images = plan.array("images");
        if (images == null) {
            return result;
        }
        for (Object item : images) {
            PayloadObject image = objectValue(item);
            String point = text(firstNotBlank(image.get("content_goal"), image.get("image_copy"), image.get("title")));
            if (!point.isBlank()) {
                result.add(point);
            }
            if (result.size() >= 5) {
                break;
            }
        }
        return result;
    }

    /**
     * 构造文案生成兜底标题候选。
     *
     * @param plan 当前贴图规划
     * @return 标题候选
     */
    private PayloadArray fallbackCopyTitleCandidates(PayloadObject plan) {
        String title = shortTitle(plan.get("title"), "今日贴图");
        String goal = text(plan.get("communication_goal"));
        ArrayList<String> points = imagePoints(plan);
        String seed = points.isEmpty() ? ContentPayloads.blankDefault(goal, title) : points.get(0);
        PayloadArray result = new PayloadArray();
        addUnique(result, title);
        addUnique(result, shortTitle(title + "，真正值得看的是这点", title));
        addUnique(result, shortTitle("一组图看懂：" + seed, title));
        addUnique(result, shortTitle("别只看热闹，" + title + "背后有个信号", title));
        addUnique(result, shortTitle(title + "，普通人该关注什么", title));
        while (result.size() < 5) {
            addUnique(result, shortTitle(title + "，第" + (result.size() + 1) + "个看点", title));
        }
        return result.size() > 5 ? result.limit(5) : result;
    }

    /**
     * 构造文案生成兜底正文。
     *
     * @param plan 当前贴图规划
     * @return 正文配文
     */
    private String fallbackCopyCaption(PayloadObject plan) {
        String title = shortTitle(plan.get("title"), "今日贴图");
        String goal = text(plan.get("communication_goal"));
        String takeaway = text(plan.get("reader_takeaway"));
        ArrayList<String> points = imagePoints(plan);
        ArrayList<String> lines = new ArrayList<>();
        lines.add(goal.isBlank() ? "这组图用更直观的方式拆解“" + title + "”。" : goal);
        if (!takeaway.isBlank()) {
            lines.add(takeaway);
        }
        if (!points.isEmpty()) {
            lines.add("");
            for (int i = 0; i < Math.min(4, points.size()); i++) {
                lines.add("- " + points.get(i));
            }
        }
        lines.add("");
        lines.add("如果你也在关注这个方向，可以先收藏这组图，后面回看会更清楚。");
        return String.join("\n", lines).strip();
    }

    /**
     * 构造文案生成兜底正文提示词。
     *
     * @param plan 当前贴图规划
     * @return 正文提示词
     */
    private String fallbackCopyTextPrompt(PayloadObject plan) {
        String existing = text(firstNotBlank(plan.get("text_prompt"), plan.get("caption_prompt"), plan.get("copy_prompt")));
        if (!existing.isBlank()) {
            return normalizeCopyTextPrompt(existing);
        }
        String title = shortTitle(plan.get("title"), "今日贴图");
        String goal = ContentPayloads.blankDefault(plan.get("communication_goal"), "用几张信息图片讲清楚“" + title + "”。");
        String takeaway = ContentPayloads.blankDefault(plan.get("reader_takeaway"), "让读者看完能理解重点，并愿意收藏。");
        ArrayList<String> points = imagePoints(plan);
        String pointsText = points.isEmpty() ? "结合每张图片的信息点自然补充背景和判断" : String.join("；", points.subList(0, Math.min(5, points.size())));
        return normalizeCopyTextPrompt(
                "请为这条公众号贴图生成图片下方配文。"
                        + "公众号贴图文字区固定三块：第一块 title 标题，第二块 caption 正文，第三块 tags 标签；你只生成第二块 caption 正文。"
                        + "标题方向：《" + title + "》。"
                        + "整组想传达：" + goal + "。"
                        + "读者收获：" + takeaway + "。"
                        + "需要覆盖的要点：" + pointsText + "。"
                        + "不要写任何#标签，标签由单独的标签输入框维护。"
                        + "写法要求：像社交平台真实作者，不要公众号长文腔，不要复述每张图里的全部文字；"
                        + "补充背景、态度、风险或行动建议，让用户愿意收藏或转发。"
        );
    }

    /**
     * 构造兜底规划思路。
     *
     * @param source 素材信息
     * @return 规划思路
     */
    private PayloadArray thinkingForSource(PayloadObject source) {
        return PayloadArray.of(
                "素材类型：" + text(source.get("type")) + "。",
                "先用第一张图建立主题，再用后续图片拆重点。",
                "配文保留关键信息，不复述每张图。"
        );
    }

    /**
     * 构造兜底图片规划。
     *
     * @param title      贴图标题
     * @param payload    规划请求
     * @param account    当前账号
     * @param imageCount 图片数量
     * @return 图片规划列表
     */
    private PayloadArray fallbackImages(String title, PayloadObject payload, PlatformAccountShellDTO account, int imageCount) {
        String sourceType = text(firstNotBlank(payload.get("source_type"), "hotspot"));
        PayloadObject defaults = stickerDefaultsFromAccount(account);
        String ratio = normalizeRatio(firstNotBlank(payload.get("ratio"), defaults.get("ratio")));
        ArrayList<String> keyPoints = splitPoints(firstNotBlank(payload.get("image_points"), payload.get("key_points")));
        PayloadArray uploadedImages = payload.array("uploaded_images");
        String[] roles = {"封面", "关键事实", "场景展开", "方法拆解", "对比", "细节", "总结"};
        String accountStyle = account == null ? "" : text(account.getStyleProfile());
        PayloadArray result = new PayloadArray();
        for (int index = 0; index < imageCount; index++) {
            PayloadObject uploaded = uploadedImages != null && index < uploadedImages.size() && uploadedImages.get(index) instanceof PayloadObject
                    ? uploadedImages.object(index)
                    : new PayloadObject();
            String point = keyPoints.isEmpty() ? title : keyPoints.get(index % keyPoints.size());
            String role = index < roles.length ? roles[index] : "第 " + (index + 1) + " 张";
            String imageCopy = shortTitle(point, role);
            String contentGoal = "把“" + point + "”转成一眼能看懂的信息图片。";
            String layout = "手机竖屏信息卡：上方一句大标题，中间一个核心视觉或对比结构，下方两条短要点。";
            PayloadObject image = new PayloadObject();
            image.put("id", text(firstNotBlank(uploaded.get("id"), "img-" + (index + 1) + "-" + UUID.randomUUID().toString().substring(0, 6))));
            image.put("order", index + 1);
            image.put("role", role);
            image.put("title", imageCopy);
            image.put("content_goal", contentGoal);
            image.put("image_copy", imageCopy);
            image.put("layout", layout);
            image.put("prompt", composeChineseImagePrompt(title, index + 1, role, imageCopy, contentGoal, imageCopy, layout, ratio, accountStyle));
            image.put("notes", "这张图用“" + role + "”承担叙事节点，先把用户注意力放到“" + point + "”。画面要把文字信息转成可视化关系，和前后图片一起形成连续阅读节奏。");
            image.put("ratio", ratio);
            image.put("url", "upload".equals(sourceType) ? text(uploaded.get("url")) : "");
            image.put("name", text(uploaded.get("name")));
            result.add(image);
        }
        return result;
    }

    /**
     * 归一化图片规划列表。
     *
     * @param rawImages      模型图片规划
     * @param fallbackImages 兜底图片规划
     * @param uploadedImages 上传图片列表
     * @param imageCount     图片数量
     * @param title          贴图标题
     * @param ratio          图片比例
     * @param accountStyle   账号风格
     * @param sourceType     来源类型
     * @return 图片规划列表
     */
    private PayloadArray normalizeImages(PayloadArray rawImages, PayloadArray fallbackImages, PayloadArray uploadedImages, int imageCount, String title, String ratio, String accountStyle, String sourceType) {
        PayloadArray result = new PayloadArray();
        for (int index = 0; index < imageCount; index++) {
            PayloadObject item = rawImages != null && index < rawImages.size() && rawImages.get(index) instanceof PayloadObject ? rawImages.object(index) : new PayloadObject();
            PayloadObject backup = fallbackImages != null && index < fallbackImages.size() ? fallbackImages.object(index) : fallbackImages.object(Math.max(0, fallbackImages.size() - 1));
            PayloadObject uploaded = uploadedImages != null && index < uploadedImages.size() && uploadedImages.get(index) instanceof PayloadObject ? uploadedImages.object(index) : new PayloadObject();
            String role = text(firstNotBlank(item.get("role"), backup.get("role")));
            String imageTitle = shortTitle(item.get("title"), backup.string("title"));
            String contentGoal = text(firstNotBlank(item.get("content_goal"), item.get("goal"), backup.get("content_goal")));
            String imageCopy = text(firstNotBlank(item.get("image_copy"), item.get("visual_text"), item.get("copy"), backup.get("image_copy")));
            String layout = text(firstNotBlank(item.get("layout"), item.get("composition"), backup.get("layout")));
            String rawPrompt = text(item.get("prompt"));
            String backupPrompt = text(backup.get("prompt"));
            String prompt = isChinesePrompt(rawPrompt) ? rawPrompt : "";
            if (prompt.isBlank()) {
                prompt = isChinesePrompt(backupPrompt)
                        ? backupPrompt
                        : composeChineseImagePrompt(title, index + 1, role, imageTitle, contentGoal, imageCopy, layout, ratio, accountStyle);
            }
            PayloadObject image = new PayloadObject();
            image.put("id", text(firstNotBlank(item.get("id"), uploaded.get("id"), backup.get("id"))));
            image.put("order", index + 1);
            image.put("role", role);
            image.put("title", imageTitle);
            image.put("content_goal", contentGoal);
            image.put("image_copy", imageCopy);
            image.put("layout", layout);
            image.put("prompt", prompt);
            image.put("notes", text(firstNotBlank(item.get("notes"), backup.get("notes"))));
            image.put("ratio", ratio);
            image.put("url", "upload".equals(sourceType) ? text(uploaded.get("url")) : text(firstNotBlank(item.get("url"), backup.get("url"))));
            image.put("name", text(firstNotBlank(uploaded.get("name"), item.get("name"), backup.get("name"))));
            result.add(image);
        }
        return result;
    }

    /**
     * 构造中文生图提示词。
     *
     * @param topic        整组主题
     * @param order        图片序号
     * @param role         图片作用
     * @param imageTitle   图片标题
     * @param contentGoal  信息目标
     * @param imageCopy    图片文案
     * @param layout       版式结构
     * @param ratio        图片比例
     * @param accountStyle 账号风格
     * @return 生图提示词
     */
    private String composeChineseImagePrompt(String topic, int order, String role, String imageTitle, String contentGoal, String imageCopy, String layout, String ratio, String accountStyle) {
        return "生成一张公众号贴图信息图片，固定尺寸 " + sizeLabel(ratio) + " 像素，比例 " + normalizeRatio(ratio) + "。"
                + "整组主题《" + topic + "》，这是第 " + order + " 张，作用是“" + role + "”。"
                + "图片名称：“" + imageTitle + "”。"
                + "信息目标：" + (contentGoal.isBlank() ? imageTitle : contentGoal) + "。"
                + "图中文字必须是中文：主标题“" + (imageCopy.isBlank() ? imageTitle : imageCopy) + "”，下方最多三条短要点，每条不超过14个中文字。"
                + "版式结构：" + (layout.isBlank() ? "手机竖屏信息卡，上方大标题，中间主视觉，下方短要点" : layout) + "。"
                + "画面要用图形、场景、箭头、卡片、对比关系把信息讲清楚，重点是信息表达，不是氛围插画。"
                + "标题、主体和关键图表必须完整显示，四周保留安全边距，不要贴边，不要裁切文字或主体。"
                + "视觉风格：" + (accountStyle.isBlank() ? "干净、清晰、有信息量、适合手机阅读" : accountStyle) + "。"
                + "不要英文提示词，不要英文大段文字，不要水印、二维码、界面截图、密集文字、廉价海报感。";
    }

    /**
     * 构造贴图正文提示词。
     *
     * @param title             标题
     * @param communicationGoal 传播目标
     * @param readerTakeaway    读者收获
     * @param keyPoints         关键要点
     * @param captionWords      正文字数
     * @param accountNotes      账号注意点
     * @return 正文提示词
     */
    private String composeTextPrompt(String title, String communicationGoal, String readerTakeaway, ArrayList<String> keyPoints, int captionWords, String accountNotes) {
        String pointsText = keyPoints.isEmpty() ? "结合每张图片的信息点自然补充背景和判断" : String.join("；", keyPoints.subList(0, Math.min(5, keyPoints.size())));
        return "请为这条公众号贴图生成图片下方配文。"
                + "公众号贴图文字区固定三块：第一块 title 标题，第二块 caption 正文，第三块 tags 标签。"
                + "标题方向：《" + title + "》。"
                + "整组想传达：" + communicationGoal + "。"
                + "读者收获：" + readerTakeaway + "。"
                + "需要覆盖的要点：" + pointsText + "。"
                + "字数控制在约" + captionWords + "字左右，可以上下浮动约10%，可以换行，但不要写任何#标签。"
                + "标签由单独的 tags 字段维护，caption 里不能重复出现标签。"
                + "写法要求：像社交平台真实作者，不要公众号长文腔，不要复述每张图里的全部文字；"
                + "补充背景、态度、风险或行动建议，让用户愿意收藏或转发。"
                + (accountNotes.isBlank() ? "" : "账号注意点：" + accountNotes);
    }

    /**
     * 归一化正文提示词。
     *
     * @param value 原始提示词
     * @return 归一化提示词
     */
    private String normalizeTextPrompt(Object value) {
        String text = text(value);
        if (text.isBlank()) {
            return "";
        }
        text = text.replaceAll("字数控制在约(\\d+)字以内", "字数控制在约$1字左右");
        text = text.replaceAll("(?:可以|可|允许)带少量#?标签", "不要写任何#标签");
        text = text.replaceAll("(?:可以|可|允许)带#?标签", "不要写任何#标签");
        if (!text.contains("不要写任何#标签") && !text.contains("caption 里不能重复出现标签")) {
            text += "不要写任何#标签，标签由单独的 tags 字段维护，caption 里不能重复出现标签。";
        }
        return text;
    }

    /**
     * 归一化贴图文案提示词。
     *
     * @param value 原始提示词
     * @return 归一化提示词
     */
    private String normalizeCopyTextPrompt(Object value) {
        String text = text(value);
        if (text.isBlank()) {
            return "";
        }
        text = text.replaceAll("字数控制在约(\\d+)字以内", "字数控制在约$1字左右");
        text = text.replaceAll("(?:可以|可|允许)带少量#?标签", "不要写任何#标签");
        text = text.replaceAll("(?:可以|可|允许)带#?标签", "不要写任何#标签");
        if (!text.contains("不要写任何#标签") && !text.contains("标签输入框")) {
            text += "不要写任何#标签，标签由单独的标签输入框维护。";
        }
        return text;
    }

    /**
     * 去掉正文中的标签。
     *
     * @param value 原始正文
     * @return 清理后的正文
     */
    private String stripCaptionTags(Object value) {
        String text = text(value);
        if (text.isBlank()) {
            return "";
        }
        ArrayList<String> lines = new ArrayList<>();
        for (String line : text.split("\\R")) {
            String stripped = line.strip();
            if (stripped.isBlank()) {
                lines.add("");
                continue;
            }
            String withoutTags = TAG_PATTERN.matcher(stripped).replaceAll("").replaceAll("[ \\t]{2,}", " ").replaceAll("^[ ，,、；;]+|[ ，,、；;]+$", "");
            if (!withoutTags.isBlank()) {
                lines.add(withoutTags);
            } else if (!TAG_PATTERN.matcher(stripped).find()) {
                lines.add(stripped);
            }
        }
        return String.join("\n", lines).replaceAll("\\n{3,}", "\n\n").strip();
    }

    /**
     * 归一化标签列表。
     *
     * @param items    原始标签
     * @param seedText 兜底文本
     * @return 标签列表
     */
    private PayloadArray normalizeTags(Object items, String seedText) {
        PayloadArray result = new PayloadArray();
        if (items instanceof PayloadArray array) {
            for (Object item : array) {
                addTag(result, item);
                if (result.size() >= 5) {
                    return result;
                }
            }
        } else {
            for (String item : text(items).split("[\\s,，#]+")) {
                addTag(result, item);
                if (result.size() >= 5) {
                    return result;
                }
            }
        }
        if (result.isEmpty()) {
            for (String item : text(seedText).split("[\\s,，。；;、]+")) {
                if (text(item).length() >= 2) {
                    addTag(result, item);
                }
                if (result.size() >= 3) {
                    break;
                }
            }
        }
        return result;
    }

    /**
     * 添加单个标签。
     *
     * @param result 标签数组
     * @param value  原始标签
     */
    private void addTag(PayloadArray result, Object value) {
        String tag = text(value).replaceFirst("^#+", "").replaceAll("\\s+", "").replaceAll("[，,。；; ]+$", "");
        if (tag.isBlank()) {
            return;
        }
        String full = "#" + left(tag, 12);
        if (!result.contains(full)) {
            result.add(full);
        }
    }

    /**
     * 归一化标题候选。
     *
     * @param raw      模型规划
     * @param fallback 兜底规划
     * @param title    标题
     * @return 标题候选
     */
    private PayloadArray titleCandidates(PayloadObject raw, PayloadObject fallback, String title) {
        PayloadArray result = new PayloadArray();
        addUnique(result, title);
        PayloadArray candidates = raw.array("title_candidates");
        if (candidates == null) {
            candidates = firstArray(raw.array("headline_candidates"), raw.array("titles"));
        }
        appendShortCandidates(result, candidates, title);
        appendShortCandidates(result, fallback.array("title_candidates"), title);
        while (result.size() < 5) {
            addUnique(result, shortTitle(title + "，第" + (result.size() + 1) + "个看点", title));
        }
        return result.size() > 5 ? result.limit(5) : result;
    }

    /**
     * 归一化文案生成标题候选。
     *
     * @param items 模型返回候选
     * @param plan  当前贴图规划
     * @return 标题候选
     */
    private PayloadArray normalizeCopyTitleCandidates(Object items, PayloadObject plan) {
        PayloadArray rawItems = items instanceof PayloadArray array ? array : new PayloadArray();
        PayloadArray fallback = fallbackCopyTitleCandidates(plan);
        PayloadArray result = new PayloadArray();
        for (Object item : rawItems) {
            addUnique(result, shortTitle(item, fallback.string(0)));
            if (result.size() >= 5) {
                return result;
            }
        }
        for (Object item : fallback) {
            addUnique(result, shortTitle(item, fallback.string(0)));
            if (result.size() >= 5) {
                return result;
            }
        }
        return result;
    }

    /**
     * 追加标题候选。
     *
     * @param result     结果数组
     * @param candidates 候选数组
     * @param fallback   兜底标题
     */
    private void appendShortCandidates(PayloadArray result, PayloadArray candidates, String fallback) {
        if (candidates == null) {
            return;
        }
        for (Object item : candidates) {
            addUnique(result, shortTitle(item, fallback));
            if (result.size() >= 5) {
                return;
            }
        }
    }

    /**
     * 归一化规划思路列表。
     *
     * @param raw      原始列表
     * @param fallback 兜底列表
     * @return 规划思路列表
     */
    private PayloadArray normalizeThinking(PayloadArray raw, PayloadArray fallback) {
        PayloadArray result = new PayloadArray();
        PayloadArray source = raw == null ? fallback : raw;
        if (source != null) {
            for (Object item : source) {
                String text = text(item);
                if (!text.isBlank()) {
                    result.add(text);
                }
                if (result.size() >= 6) {
                    break;
                }
            }
        }
        return result.isEmpty() ? fallback : result;
    }

    /**
     * 判断文本是否为可用中文提示词。
     *
     * @param value 原始文本
     * @return 可用时返回 true
     */
    private boolean isChinesePrompt(Object value) {
        String text = text(value);
        if (text.isBlank()) {
            return false;
        }
        int nonSpace = text.replaceAll("\\s", "").length();
        long chinese = text.chars().filter(ch -> ch >= 0x4e00 && ch <= 0x9fff).count();
        return chinese >= 20 && ((double) chinese / Math.max(nonSpace, 1)) >= 0.12;
    }

    /**
     * 从模型文本提取 JSON 对象。
     *
     * @param value 模型返回文本
     * @return JSON 对象，无法解析时返回 null
     */
    private PayloadObject extractJsonObject(String value) {
        String clean = text(value);
        if (clean.isBlank()) {
            return null;
        }
        clean = JSON_FENCE_START_PATTERN.matcher(clean).replaceFirst("");
        clean = JSON_FENCE_END_PATTERN.matcher(clean).replaceFirst("").strip();
        try {
            return PayloadObject.parseNullable(clean);
        } catch (Exception ignored) {
            int start = clean.indexOf('{');
            int end = clean.lastIndexOf('}');
            if (start >= 0 && end > start) {
                try {
                    return PayloadObject.parseNullable(clean.substring(start, end + 1));
                } catch (Exception ignoredAgain) {
                    return null;
                }
            }
            return null;
        }
    }

    /**
     * 拆分关键要点。
     *
     * @param value 原始要点
     * @return 要点列表
     */
    private ArrayList<String> splitPoints(Object value) {
        ArrayList<String> result = new ArrayList<>();
        for (String item : text(value).split("[\\n；;]+")) {
            String clean = item.replaceAll("^[ \\t\\-•]+|[ \\t\\-•]+$", "");
            if (!clean.isBlank()) {
                result.add(clean);
            }
        }
        return result;
    }

    /**
     * 截断素材文本。
     *
     * @param value 原始素材
     * @param limit 长度上限
     * @return 截断后文本
     */
    private String clipMaterial(Object value, int limit) {
        String text = text(value).replaceAll("[ \\t]+", " ").replaceAll("\\n{3,}", "\n\n").strip();
        if (text.length() <= limit) {
            return text;
        }
        return text.substring(0, limit).replaceAll("[，,。；; \\n]+$", "") + "。";
    }

    /**
     * 提取 HTML 标题。
     *
     * @param html HTML 文本
     * @return 标题
     */
    private String extractHtmlTitle(String html) {
        java.util.regex.Matcher matcher = HTML_TITLE_PATTERN.matcher(ContentPayloads.valueOrEmpty(html));
        return matcher.find() ? decodeBasicHtml(matcher.group(1)).strip() : "";
    }

    /**
     * 将 HTML 转成可读文本。
     *
     * @param html HTML 文本
     * @return 文本内容
     */
    private String htmlToText(String html) {
        String clean = HTML_SCRIPT_STYLE_PATTERN.matcher(ContentPayloads.valueOrEmpty(html)).replaceAll(" ");
        clean = clean.replaceAll("(?i)<br\\s*/?>", "\n").replaceAll("(?i)</p>", "\n");
        clean = HTML_TAG_PATTERN.matcher(clean).replaceAll(" ");
        return decodeBasicHtml(clean).replaceAll("[ \\t]+", " ").replaceAll("\\n{3,}", "\n\n").strip();
    }

    /**
     * 解码基础 HTML 实体。
     *
     * @param value 原始文本
     * @return 解码后文本
     */
    private String decodeBasicHtml(String value) {
        return ContentPayloads.valueOrEmpty(value)
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'");
    }

    /**
     * 将任意对象转换为 JSON 对象。
     *
     * @param value 原始对象
     * @return JSON 对象
     */
    private PayloadObject objectValue(Object value) {
        if (value instanceof PayloadObject object) {
            return object;
        }
        if (value instanceof Map<?, ?> map) {
            PayloadObject result = new PayloadObject();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                result.put(String.valueOf(entry.getKey()), entry.getValue());
            }
            return result;
        }
        return new PayloadObject();
    }

    /**
     * 统一转成去空白文本。
     *
     * @param value 原始值
     * @return 去空白文本
     */
    private String text(Object value) {
        return ContentPayloads.text(value);
    }

    /**
     * 返回第一个非空值。
     *
     * @param values 候选值
     * @return 第一个非空值
     */
    private Object firstNotBlank(Object... values) {
        for (Object value : values) {
            if (!text(value).isBlank()) {
                return value;
            }
        }
        return "";
    }

    private Long contentItemId(TbContentItem contentItem) {
        return contentItem == null ? null : contentItem.getId();
    }

    private Long contentItemId(Object value) {
        return longValue(value);
    }

    private Long longValue(Object value) {
        try {
            String text = text(value);
            return text.isBlank() ? null : Long.parseLong(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * 截取短标题。
     *
     * @param value    原始标题
     * @param fallback 兜底标题
     * @return 短标题
     */
    private String shortTitle(Object value, String fallback) {
        String title = text(value).replaceAll("\\s+", " ").replaceAll("^[ \\-_，,。]+|[ \\-_，,。]+$", "");
        if (title.isBlank()) {
            title = fallback;
        }
        return left(title, 32);
    }

    /**
     * 左侧截断文本。
     *
     * @param value 原始文本
     * @param limit 最大长度
     * @return 截断文本
     */
    private String left(String value, int limit) {
        String text = ContentPayloads.valueOrEmpty(value);
        return text.length() <= limit ? text : text.substring(0, Math.max(0, limit));
    }

    /**
     * 往数组中追加不重复文本。
     *
     * @param array 数组
     * @param value 原始文本
     */
    private void addUnique(PayloadArray array, String value) {
        String text = text(value);
        if (!text.isBlank() && !array.contains(text)) {
            array.add(text);
        }
    }

    /**
     * 返回第一个非空数组。
     *
     * @param arrays 候选数组
     * @return 非空数组
     */
    private PayloadArray firstArray(PayloadArray... arrays) {
        for (PayloadArray array : arrays) {
            if (array != null && !array.isEmpty()) {
                return array;
            }
        }
        return new PayloadArray();
    }

    /**
     * 构造公众号贴图图片提示词。
     *
     * @param account     当前平台账号快照
     * @param cleanPrompt 单张图片提示词
     * @param ratio       图片比例
     * @return 完整图片提示词
     */
    private String stickerImagePrompt(PlatformAccountShellDTO account, String cleanPrompt, String ratio) {
        return cleanPrompt + "\n\n"
                + "输出尺寸：" + sizeLabel(ratio) + " 像素，比例固定为 " + normalizeRatio(ratio) + "。这是公众号贴图轮播图，画面要适合手机阅读。"
                + "账号风格：" + accountStyle(account) + "。"
                + "所有标题、图表、主体和底部文字必须完整留在画面安全区内，四周保留明显边距。"
                + "不要水印、二维码、密集文字、廉价海报感，不要和提示词无关的人物。";
    }

    /**
     * 存储上传贴图图片，不在 API 本地磁盘长期落盘。
     *
     * @param workspaceId 工作空间 ID
     * @param image       上传图片
     * @param sourceType  来源类型
     * @param contentType 内容类型
     * @return 已存储贴图媒体
     * @throws IOException 上传文件读取失败时抛出
     */
    private StoredStickerMedia storeUploadedStickerMedia(Long workspaceId, MultipartFile image, String sourceType, String contentType) throws IOException {
        byte[] bytes = image.getBytes();
        String safeStem = safeFileStem(image.getOriginalFilename());
        String fileName = FILE_TIME_FORMATTER.format(LocalDateTime.now(ZoneOffset.UTC)) + "-" + safeStem + normalizedFileSuffix(image);
        return storeStickerMediaBytes(workspaceId, sourceType, fileName, bytes, contentType);
    }

    /**
     * 存储模型生成的贴图图片，不在 API 本地磁盘长期落盘。
     *
     * @param workspaceId 工作空间 ID
     * @param imageBytes  图片二进制
     * @param ratio       图片比例
     * @param sourceType  来源类型
     * @return 已存储贴图媒体
     * @throws IOException 图片解析或编码失败时抛出
     */
    private StoredStickerMedia storeGeneratedStickerMedia(Long workspaceId, byte[] imageBytes, String ratio, String sourceType) throws IOException {
        Size size = sizeFromRatio(ratio);
        byte[] normalizedBytes = exactStickerPng(imageBytes, size.width(), size.height());
        String fileName = "sticker-" + DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSSSSS").format(LocalDateTime.now(ZoneOffset.UTC)) + "-" + java.util.UUID.randomUUID().toString().substring(0, 8) + ".png";
        return storeStickerMediaBytes(workspaceId, sourceType, fileName, normalizedBytes, "image/png");
    }

    /**
     * 存储贴图媒体字节并返回对象存储地址。
     *
     * @param workspaceId 工作空间 ID
     * @param sourceType  来源类型
     * @param fileName    文件名
     * @param bytes       图片字节
     * @param contentType 内容类型
     * @return 已存储贴图媒体
     */
    private StoredStickerMedia storeStickerMediaBytes(Long workspaceId, String sourceType, String fileName, byte[] bytes, String contentType) {
        StoredMedia storedMedia = mediaStorageService.storeMediaBytes(workspaceId, "stickers/" + sourceType, fileName, bytes, contentType);
        return new StoredStickerMedia(fileName, bytes == null ? new byte[0] : bytes, storedMedia);
    }

    private Size imageSize(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return new Size(0, 0);
        }
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image != null) {
                return new Size(image.getWidth(), image.getHeight());
            }
        } catch (Exception ignored) {
            return new Size(0, 0);
        }
        return new Size(0, 0);
    }

    /**
     * 将模型返回图片按贴图目标比例居中裁剪并缩放为固定尺寸。
     *
     * @param imageBytes  原始图片二进制
     * @param targetWidth 目标宽度
     * @param targetHeight 目标高度
     * @return 固定尺寸 PNG 二进制
     * @throws IOException 图片解析或编码失败时抛出
     */
    private byte[] exactStickerPng(byte[] imageBytes, int targetWidth, int targetHeight) throws IOException {
        if (imageBytes == null || imageBytes.length == 0) {
            throw new IOException("图片服务没有返回图片内容");
        }
        BufferedImage source = ImageIO.read(new ByteArrayInputStream(imageBytes));
        if (source == null) {
            throw new IOException("图片服务没有返回可读取的图片内容");
        }
        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();
        if (sourceWidth <= 0 || sourceHeight <= 0) {
            throw new IOException("图片服务返回的图片尺寸不合法");
        }
        double targetRatio = (double) targetWidth / targetHeight;
        double sourceRatio = (double) sourceWidth / sourceHeight;
        int cropX = 0;
        int cropY = 0;
        int cropWidth = sourceWidth;
        int cropHeight = sourceHeight;
        if (sourceRatio > targetRatio) {
            cropWidth = (int) Math.round(sourceHeight * targetRatio);
            cropX = Math.max(0, (sourceWidth - cropWidth) / 2);
        } else if (sourceRatio < targetRatio) {
            cropHeight = (int) Math.round(sourceWidth / targetRatio);
            cropY = Math.max(0, (sourceHeight - cropHeight) / 2);
        }
        int targetType = source.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage target = new BufferedImage(targetWidth, targetHeight, targetType);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.drawImage(
                    source,
                    0,
                    0,
                    targetWidth,
                    targetHeight,
                    cropX,
                    cropY,
                    cropX + Math.min(cropWidth, sourceWidth - cropX),
                    cropY + Math.min(cropHeight, sourceHeight - cropY),
                    null
            );
        } finally {
            graphics.dispose();
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(target, "png", output);
        return output.toByteArray();
    }

    /**
     * 查询需要补充到首屏的预选热点。
     *
     * @param hotspotId 热点 ID
     * @param hotspots  首屏热点列表
     * @return 预选热点，不需要补充时返回 null
     */
    private PayloadObject selectedHotspot(String hotspotId, PayloadArray hotspots) {
        String target = ContentPayloads.text(hotspotId);
        if (target.isBlank()) {
            return null;
        }
        for (Object item : hotspots) {
            if (item instanceof PayloadObject hotspot && target.equals(ContentPayloads.valueOrEmpty(hotspot.get("id")))) {
                return null;
            }
        }
        return null;
    }

    /**
     * 将预选热点放到热点列表首位并去重。
     *
     * @param hotspots        原热点列表
     * @param selectedHotspot 预选热点
     * @return 补充后的热点列表
     */
    private PayloadArray prependUniqueHotspot(PayloadArray hotspots, PayloadObject selectedHotspot) {
        PayloadArray result = new PayloadArray();
        String selectedId = ContentPayloads.valueOrEmpty(selectedHotspot.get("id"));
        result.add(selectedHotspot);
        for (Object item : hotspots) {
            if (item instanceof PayloadObject hotspot && !selectedId.equals(ContentPayloads.valueOrEmpty(hotspot.get("id")))) {
                result.add(hotspot);
            }
        }
        return result;
    }

    /**
     * 构造贴图上下文热点分页信息。
     *
     * @param loadedCount 当前首屏加载数量
     * @param total       热点总数
     * @return 热点分页信息
     */
    private PayloadObject hotspotPagination(int loadedCount, long total) {
        PayloadObject result = new PayloadObject();
        result.put("limit", HOTSPOT_CONTEXT_LIMIT);
        result.put("offset", HOTSPOT_CONTEXT_OFFSET);
        result.put("total", total);
        result.put("next_offset", loadedCount);
        result.put("has_more", loadedCount < total);
        return result;
    }

    /**
     * 归一化贴图图片比例。
     *
     * @param value 原始比例
     * @return 归一化比例
     */
    private String normalizeRatio(Object value) {
        String raw = ContentPayloads.text(value).toLowerCase().replace("×", "x");
        if (raw.isBlank() || STICKER_RATIO_ALIAS_1242_1660.equals(raw)) {
            return FIXED_STICKER_RATIO;
        }
        String separator = raw.contains(":") ? ":" : raw.contains("x") ? "x" : "";
        if (separator.isBlank()) {
            return FIXED_STICKER_RATIO;
        }
        String[] parts = raw.split(separator, 2);
        if (parts.length != 2) {
            return FIXED_STICKER_RATIO;
        }
        int width = clamp(intValue(parts[0], STICKER_IMAGE_WIDTH), MIN_STICKER_IMAGE_SIZE, MAX_STICKER_IMAGE_SIZE);
        int height = clamp(intValue(parts[1], STICKER_IMAGE_HEIGHT), MIN_STICKER_IMAGE_SIZE, MAX_STICKER_IMAGE_SIZE);
        return width + ":" + height;
    }

    /**
     * 由比例解析图片尺寸。
     *
     * @param ratio 图片比例
     * @return 图片尺寸
     */
    private Size sizeFromRatio(String ratio) {
        String[] parts = normalizeRatio(ratio).split(":", 2);
        return new Size(intValue(parts[0], STICKER_IMAGE_WIDTH), intValue(parts[1], STICKER_IMAGE_HEIGHT));
    }

    /**
     * 返回图片尺寸标签。
     *
     * @param ratio 图片比例
     * @return 图片尺寸标签
     */
    private String sizeLabel(String ratio) {
        Size size = sizeFromRatio(ratio);
        return size.width() + "x" + size.height();
    }

    /**
     * 返回当前账号贴图风格描述。
     *
     * @param account 当前平台账号快照
     * @return 风格描述
     */
    private String accountStyle(PlatformAccountShellDTO account) {
        String style = account == null ? "" : ContentPayloads.text(account.getStyleProfile());
        return style.isBlank() ? "干净、自然、有信息量" : style;
    }

    /**
     * 生成安全文件名主干。
     *
     * @param originalFilename 原始文件名
     * @return 安全文件名主干
     */
    private String safeFileStem(String originalFilename) {
        String fileName = ContentPayloads.blankDefault(originalFilename, "upload");
        int dot = fileName.lastIndexOf('.');
        String stem = dot > 0 ? fileName.substring(0, dot) : fileName;
        String safe = SAFE_STEM_PATTERN.matcher(stem.trim().toLowerCase(Locale.ROOT)).replaceAll("-");
        safe = safe.replaceAll("-{2,}", "-").replaceAll("^-+", "").replaceAll("-+$", "");
        return safe.isBlank() ? "item" : safe;
    }

    /**
     * 解析上传文件后缀。
     *
     * @param image 图片文件
     * @return 规范化后缀
     */
    private String normalizedFileSuffix(MultipartFile image) {
        String suffix = suffixFromName(image.getOriginalFilename());
        if (suffix.isBlank()) {
            suffix = suffixFromContentType(image.getContentType());
        }
        return suffix;
    }

    /**
     * 从文件名解析后缀。
     *
     * @param fileName 文件名
     * @return 文件后缀
     */
    private String suffixFromName(String fileName) {
        String text = ContentPayloads.valueOrEmpty(fileName).trim();
        int dot = text.lastIndexOf('.');
        if (dot < 0 || dot == text.length() - 1) {
            return "";
        }
        String suffix = text.substring(dot).toLowerCase(Locale.ROOT).trim();
        return suffix.matches("\\.[a-z0-9]{1,8}") ? normalizeJpegSuffix(suffix) : "";
    }

    /**
     * 从 Content-Type 推断文件后缀。
     *
     * @param contentType Content-Type
     * @return 文件后缀
     */
    private String suffixFromContentType(String contentType) {
        return switch (ContentPayloads.valueOrEmpty(contentType).toLowerCase(Locale.ROOT)) {
            case "image/jpeg", "image/jpg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/gif" -> ".gif";
            case "image/webp" -> ".webp";
            case "image/bmp" -> ".bmp";
            default -> "";
        };
    }

    /**
     * 归一化 JPEG 后缀。
     *
     * @param suffix 原始后缀
     * @return 归一化后缀
     */
    private String normalizeJpegSuffix(String suffix) {
        return ".jpe".equals(suffix) || ".jpeg".equals(suffix) ? ".jpg" : suffix;
    }

    /**
     * 复制 JSON 数组，避免修改上游响应对象。
     *
     * @param source 来源数组
     * @return 新数组
     */
    private PayloadArray copyArray(PayloadArray source) {
        PayloadArray result = new PayloadArray();
        if (source != null) {
            result.addAll(source);
        }
        return result;
    }

    private PayloadArray hotspotItemsPayload(HotspotListVO payload) {
        return PayloadNodes.array(payload == null ? List.of() : payload.getItems());
    }

    private HotspotListVO emptyHotspotList(int limit, int offset) {
        return HotspotListVO.builder()
                .ok(true)
                .items(List.of())
                .channels(List.of())
                .pagination(HotspotPaginationVO.builder()
                        .limit(limit)
                        .offset(offset)
                        .total(0)
                        .nextOffset(offset)
                        .hasMore(false)
                        .build())
                .build();
    }

    private PayloadArray hotspotChannelsPayload(HotspotListVO payload) {
        return PayloadNodes.array(payload == null ? List.of() : payload.getChannels());
    }

    /**
     * 限制可空整数范围。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @param minimum      最小值
     * @param maximum      最大值
     * @return 范围内的整数
     */
    private int clamp(Integer value, int defaultValue, int minimum, int maximum) {
        int parsed = value == null ? defaultValue : value;
        return clamp(parsed, minimum, maximum);
    }

    /**
     * 限制整数范围。
     *
     * @param value   原始值
     * @param minimum 最小值
     * @param maximum 最大值
     * @return 范围内的整数
     */
    private int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(value, maximum));
    }

    /**
     * 将对象转换为整数。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 整数
     */
    private int intValue(Object value, int defaultValue) {
        try {
            return Integer.parseInt(ContentPayloads.text(value));
        } catch (Exception ignored) {
            return defaultValue;
        }
    }

    /**
     * 将任意对象转换为 JSON 数组。
     *
     * @param value 原始对象
     * @return JSON 数组
     */
    private PayloadArray arrayValue(Object value) {
        if (value instanceof PayloadArray array) {
            return array;
        }
        PayloadArray result = new PayloadArray();
        if (value instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                result.add(item);
            }
        }
        return result;
    }

    /**
     * 转换贴图创建页上下文。
     *
     * @param payload 内部上下文 payload
     * @return typed 上下文响应
     */
    StickerPostContextVO toContext(PayloadObject payload) {
        PayloadObject source = payload == null ? new PayloadObject() : payload;
        PayloadObject pagination = firstObject(source, "hotspotPagination", "hotspot_pagination");
        return StickerPostContextVO.builder()
                .ok(boolValue(source.get("ok")))
                .account(toShellAccount(firstValue(source, "account")))
                .stickerDefaults(toDefaults(firstObject(source, "stickerDefaults", "sticker_defaults")))
                .hotspots(arrayNode(firstValue(source, "hotspots")))
                .prefillHotspotId(text(firstValue(source, "prefillHotspotId", "prefill_hotspot_id")))
                .hotspotChannels(arrayNode(firstValue(source, "hotspotChannels", "hotspot_channels")))
                .hotspotPagination(HotspotPaginationVO.builder()
                        .limit(intValue(pagination.get("limit"), 0))
                        .offset(intValue(pagination.get("offset"), 0))
                        .total(intValue(pagination.get("total"), 0))
                        .nextOffset(intValue(firstValue(pagination, "nextOffset", "next_offset"), 0))
                        .hasMore(boolValue(firstValue(pagination, "hasMore", "has_more")))
                        .build())
                .build();
    }

    private UserShellAccountVO toShellAccount(Object value) {
        if (value instanceof PlatformAccountShellDTO account) {
            return UserShellAccountVO.builder()
                    .id(account.getId())
                    .platformKey(account.getPlatformKey())
                    .platformLabel(account.getPlatformLabel())
                    .name(account.getName())
                    .externalAccountId(account.getExternalAccountId())
                    .authStatus(account.getAuthStatus())
                    .active(account.getActive())
                    .topics(account.getTopics())
                    .styleProfile(account.getStyleProfile())
                    .writingPersona(account.getWritingPersona())
                    .writingPersonaLabel(account.getWritingPersonaLabel())
                    .defaultTheme(account.getDefaultTheme())
                    .defaultThemeLabel(account.getDefaultThemeLabel())
                    .audience(account.getAudience())
                    .tone(account.getTone())
                    .notes(account.getNotes())
                    .stickerDefaultImageCount(account.getStickerDefaultImageCount())
                    .stickerDefaultRatio(account.getStickerDefaultRatio())
                    .stickerDefaultCaptionWords(account.getStickerDefaultCaptionWords())
                    .stickerNotes(account.getStickerNotes())
                    .wechatAuthor(account.getWechatAuthor())
                    .wechatAppId(account.getWechatAppId())
                    .wechatSecret(account.getWechatSecret())
                    .build();
        }
        if (value instanceof PayloadObject account) {
            return UserShellAccountVO.builder()
                    .id(longValue(account.get("id")))
                    .platformKey(text(firstValue(account, "platformKey", "platform_key")))
                    .platformLabel(text(firstValue(account, "platformLabel", "platform_label")))
                    .name(text(firstValue(account, "name")))
                    .externalAccountId(text(firstValue(account, "externalAccountId", "external_account_id")))
                    .authStatus(text(firstValue(account, "authStatus", "auth_status")))
                    .active(boolValue(account.get("active")))
                    .topics(strings(firstValue(account, "topics")))
                    .styleProfile(text(firstValue(account, "styleProfile", "style_profile")))
                    .writingPersona(text(firstValue(account, "writingPersona", "writing_persona")))
                    .writingPersonaLabel(text(firstValue(account, "writingPersonaLabel", "writing_persona_label")))
                    .defaultTheme(text(firstValue(account, "defaultTheme", "default_theme")))
                    .defaultThemeLabel(text(firstValue(account, "defaultThemeLabel", "default_theme_label")))
                    .audience(text(account.get("audience")))
                    .tone(text(account.get("tone")))
                    .notes(text(account.get("notes")))
                    .stickerDefaultImageCount(intValue(firstValue(account, "stickerDefaultImageCount", "sticker_default_image_count"), 3))
                    .stickerDefaultRatio(text(firstValue(account, "stickerDefaultRatio", "sticker_default_ratio")))
                    .stickerDefaultCaptionWords(intValue(firstValue(account, "stickerDefaultCaptionWords", "sticker_default_caption_words"), 120))
                    .stickerNotes(text(firstValue(account, "stickerNotes", "sticker_notes")))
                    .wechatAuthor(text(firstValue(account, "wechatAuthor", "wechat_author")))
                    .wechatAppId(text(firstValue(account, "wechatAppId", "wechat_appid")))
                    .wechatSecret(text(firstValue(account, "wechatSecret", "wechat_secret")))
                    .build();
        }
        return null;
    }

    /**
     * 转换贴图规划响应。
     *
     * @param result 内部动作结果
     * @return typed 动作结果
     */
    StickerPostResult<StickerPostPlanResultVO> toPlanResult(OperationResult result) {
        JsonNode source = payload(result);
        StickerPostPlanResultVO response = StickerPostPlanResultVO.builder()
                .ok(nodeBoolean(source, "ok"))
                .plan(field(source, "plan"))
                .commandId(nodeLong(source, "commandId"))
                .contentItemId(nodeLong(source, "contentItemId"))
                .message(nodeText(source, "message"))
                .build();
        return toStickerResult(result, response);
    }

    /**
     * 转换贴图图片响应。
     *
     * @param result 内部动作结果
     * @return typed 动作结果
     */
    StickerPostResult<StickerPostImageResultVO> toImageResult(OperationResult result) {
        JsonNode source = payload(result);
        Long mediaAssetId = nodeLong(source, "mediaAssetId");
        StickerPostImageResultVO response = StickerPostImageResultVO.builder()
                .ok(nodeBoolean(source, "ok"))
                .url(nodeText(source, "url"))
                .name(nodeText(source, "name"))
                .commandId(nodeLong(source, "commandId"))
                .contentItemId(nodeLong(source, "contentItemId"))
                .mediaAssetId(mediaAssetId == null ? null : mediaAssetId.toString())
                .message(nodeText(source, "message"))
                .build();
        return toStickerResult(result, response);
    }

    /**
     * 转换贴图文案响应。
     *
     * @param result 内部动作结果
     * @return typed 动作结果
     */
    StickerPostResult<StickerPostCopyResultVO> toCopyResult(OperationResult result) {
        JsonNode source = payload(result);
        StickerPostCopyResultVO response = StickerPostCopyResultVO.builder()
                .ok(nodeBoolean(source, "ok"))
                .titleCandidates(nodeStrings(source.get("titleCandidates")))
                .textPrompt(nodeText(source, "textPrompt"))
                .caption(nodeText(source, "caption"))
                .usedModel(nodeBoolean(source, "usedModel"))
                .message(nodeText(source, "message"))
                .build();
        return toStickerResult(result, response);
    }

    /**
     * 将贴图规划表单转换为当前服务内部协议。
     *
     * @param form 规划表单
     * @return 内部请求
     */
    StickerPlanRequest planRequest(StickerPostPlanForm form) {
        if (form == null) {
            return StickerPlanRequest.empty();
        }
        return new StickerPlanRequest(
                form.getSourceType(),
                form.getHotspotId(),
                form.getHotspotTitle(),
                form.getHotspotSummary(),
                form.getTags(),
                form.getSourceUrl(),
                form.getLinkTitle(),
                form.getLinkSummary(),
                form.getImageTitle(),
                form.getImagePoints(),
                form.getUploadTitle(),
                form.getUploadText(),
                form.getKeyPoints(),
                form.getRatio(),
                form.getSizeLabel(),
                form.getCaptionWords(),
                form.getImageCount(),
                form.getImageWidth(),
                form.getImageHeight(),
                form.getAutoGenerateImages(),
                form.getPendingPlan(),
                form.getCommandId(),
                form.getContentItemId(),
                form.getPublishPackageId(),
                form.getSourceContentItemId(),
                form.getUploadedImages()
        );
    }

    /**
     * 将文案再生成表单转换为当前服务内部协议。
     *
     * @param form 文案再生成表单
     * @return 内部请求
     */
    StickerCopyRequest copyRequest(StickerPostCopyRegenerateForm form) {
        if (form == null) {
            return StickerCopyRequest.empty();
        }
        return new StickerCopyRequest(form.getMode(), snakeize(form.getPlan()));
    }

    /**
     * 将图片生成表单转换为当前服务内部协议。
     *
     * @param form 图片生成表单
     * @return 内部请求
     */
    StickerImageRequest imageRequest(StickerPostImageGenerateForm form) {
        if (form == null) {
            return StickerImageRequest.empty();
        }
        return new StickerImageRequest(form.getCommandId(), form.getContentItemId(), form.getPrompt(), form.getRatio());
    }

    PayloadObject planPayload(StickerPlanRequest request) {
        StickerPlanRequest source = request == null ? StickerPlanRequest.empty() : request;
        PayloadObject result = new PayloadObject();
        putField(result, "source_type", source.sourceType());
        putField(result, "hotspot_id", source.hotspotId());
        putField(result, "hotspot_title", source.hotspotTitle());
        putField(result, "hotspot_summary", source.hotspotSummary());
        putJson(result, "tags", source.tags());
        putField(result, "source_url", source.sourceUrl());
        putField(result, "link_title", source.linkTitle());
        putField(result, "link_summary", source.linkSummary());
        putField(result, "image_title", source.imageTitle());
        putField(result, "image_points", source.imagePoints());
        putField(result, "upload_title", source.uploadTitle());
        putField(result, "upload_text", source.uploadText());
        putField(result, "key_points", source.keyPoints());
        putField(result, "ratio", source.ratio());
        putField(result, "size_label", source.sizeLabel());
        putField(result, "caption_words", source.captionWords());
        putField(result, "image_count", source.imageCount());
        putField(result, "image_width", source.imageWidth());
        putField(result, "image_height", source.imageHeight());
        putField(result, "auto_generate_images", source.autoGenerateImages());
        putField(result, "pending_plan", source.pendingPlan());
        putField(result, "commandId", source.commandId());
        putField(result, "contentItemId", source.contentItemId());
        putField(result, "publishPackageId", source.publishPackageId());
        putField(result, "sourceContentItemId", source.sourceContentItemId());
        putJson(result, "uploaded_images", source.uploadedImages());
        return result;
    }

    PayloadObject copyPayload(StickerCopyRequest request) {
        StickerCopyRequest source = request == null ? StickerCopyRequest.empty() : request;
        PayloadObject result = new PayloadObject();
        putField(result, "mode", source.mode());
        putJson(result, "plan", source.plan());
        return result;
    }

    PayloadObject imagePayload(StickerImageRequest request) {
        StickerImageRequest source = request == null ? StickerImageRequest.empty() : request;
        PayloadObject result = new PayloadObject();
        putField(result, "commandId", source.commandId());
        putField(result, "contentItemId", source.contentItemId());
        putField(result, "prompt", source.prompt());
        putField(result, "ratio", source.ratio());
        return result;
    }

    private <T> StickerPostResult<T> toStickerResult(OperationResult result, T response) {
        Code code = result == null ? Code.PARAM_VERIFY_FAILED : result.code();
        return new StickerPostResult<>(
                code,
                response,
                Code.SUCCESS.equals(code) ? actionMessage(result) : code.getMessage()
        );
    }

    private StickerPostDefaultsVO toDefaults(PayloadObject payload) {
        PayloadObject source = payload == null ? new PayloadObject() : payload;
        return StickerPostDefaultsVO.builder()
                .imageCount(intValue(firstValue(source, "imageCount", "image_count"), 0))
                .ratio(text(source.get("ratio")))
                .imageWidth(intValue(firstValue(source, "imageWidth", "image_width"), 0))
                .imageHeight(intValue(firstValue(source, "imageHeight", "image_height"), 0))
                .sizeLabel(text(firstValue(source, "sizeLabel", "size_label")))
                .captionWords(intValue(firstValue(source, "captionWords", "caption_words"), 0))
                .notes(text(source.get("notes")))
                .build();
    }

    OperationResult operationResult(PayloadObject payload) {
        return operationResult(Code.SUCCESS, payload);
    }

    OperationResult operationResult(Code code, PayloadObject payload) {
        return operationResult(code, toCamelNode(payload));
    }

    OperationResult operationResult(Code code, JsonNode payload) {
        return new OperationResult(code, payload);
    }

    private JsonNode payload(OperationResult result) {
        return result == null ? OBJECT_MAPPER.createObjectNode() : result.payload();
    }

    private String actionMessage(OperationResult result) {
        return nodeText(payload(result), "message");
    }

    private void putField(PayloadObject target, String key, Object value) {
        if (value != null) {
            target.put(key, value);
        }
    }

    private void putJson(PayloadObject target, String key, Object value) {
        if (value == null) {
            return;
        }
        target.put(key, jsonValue(value));
    }

    private Object jsonValue(Object value) {
        if (!(value instanceof JsonNode node)) {
            return value;
        }
        if (node.isNull()) {
            return null;
        }
        try {
            return node;
        } catch (Exception ignored) {
            return null;
        }
    }

    private PayloadObject firstObject(PayloadObject payload, String... keys) {
        Object value = firstValue(payload, keys);
        return value instanceof PayloadObject object ? object : new PayloadObject();
    }

    private Object firstValue(PayloadObject payload, String... keys) {
        if (payload == null || keys == null) {
            return null;
        }
        for (String key : keys) {
            if (payload.containsKey(key)) {
                return payload.get(key);
            }
        }
        return null;
    }

    private JsonNode arrayNode(Object value) {
        JsonNode node = toCamelNode(value);
        return node == null || !node.isArray() ? OBJECT_MAPPER.createArrayNode() : node;
    }

    private JsonNode field(JsonNode payload, String key) {
        if (payload == null || payload.isNull()) {
            return NullNode.getInstance();
        }
        JsonNode value = payload.get(key);
        return value == null || value.isNull() ? NullNode.getInstance() : value;
    }

    private String nodeText(JsonNode payload, String key) {
        return nodeText(field(payload, key));
    }

    private String nodeText(JsonNode value) {
        return value == null || value.isNull() ? "" : value.asText("");
    }

    private Long nodeLong(JsonNode payload, String key) {
        try {
            JsonNode value = field(payload, key);
            if (value.isNumber()) {
                return value.asLong();
            }
            String text = nodeText(value).trim();
            return text.isBlank() ? null : Long.parseLong(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private Boolean nodeBoolean(JsonNode payload, String key) {
        JsonNode value = field(payload, key);
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        String text = nodeText(value).trim().toLowerCase(Locale.ROOT);
        if (text.isBlank()) {
            return null;
        }
        return "1".equals(text) || "true".equals(text) || "yes".equals(text) || "on".equals(text);
    }

    private List<String> nodeStrings(JsonNode value) {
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

    private JsonNode toCamelNode(Object value) {
        if (value == null) {
            return NullNode.getInstance();
        }
        try {
            JsonNode source = PayloadNodes.node(value);
            return camelize(source);
        } catch (Exception ignored) {
            return NullNode.getInstance();
        }
    }

    private JsonNode toJsonNode(Object value) {
        if (value == null) {
            return NullNode.getInstance();
        }
        try {
            return PayloadNodes.node(value);
        } catch (Exception ignored) {
            return NullNode.getInstance();
        }
    }

    private JsonNode camelize(JsonNode node) {
        if (node == null || node.isNull()) {
            return node;
        }
        if (node.isArray()) {
            ArrayNode result = OBJECT_MAPPER.createArrayNode();
            node.forEach(item -> result.add(camelize(item)));
            return result;
        }
        if (node.isObject()) {
            ObjectNode result = OBJECT_MAPPER.createObjectNode();
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                result.set(camelKey(entry.getKey()), camelize(entry.getValue()));
            }
            return result;
        }
        return node;
    }

    private JsonNode snakeize(JsonNode node) {
        if (node == null || node.isNull()) {
            return node;
        }
        if (node.isArray()) {
            ArrayNode result = OBJECT_MAPPER.createArrayNode();
            node.forEach(item -> result.add(snakeize(item)));
            return result;
        }
        if (node.isObject()) {
            ObjectNode result = OBJECT_MAPPER.createObjectNode();
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                result.set(snakeKey(entry.getKey()), snakeize(entry.getValue()));
            }
            return result;
        }
        return node;
    }

    private String camelKey(String key) {
        if (key == null || !key.contains("_")) {
            return key;
        }
        StringBuilder result = new StringBuilder();
        boolean upperNext = false;
        for (int index = 0; index < key.length(); index++) {
            char current = key.charAt(index);
            if (current == '_') {
                upperNext = true;
                continue;
            }
            result.append(upperNext ? Character.toUpperCase(current) : current);
            upperNext = false;
        }
        return result.toString();
    }

    private String snakeKey(String key) {
        if (key == null || key.isBlank()) {
            return key;
        }
        StringBuilder result = new StringBuilder();
        for (int index = 0; index < key.length(); index++) {
            char current = key.charAt(index);
            if (Character.isUpperCase(current)) {
                result.append('_').append(Character.toLowerCase(current));
            } else {
                result.append(current);
            }
        }
        return result.toString();
    }

    private List<String> strings(Object value) {
        List<String> result = new ArrayList<>();
        if (value instanceof PayloadArray array) {
            for (Object item : array) {
                String text = text(item);
                if (!text.isBlank()) {
                    result.add(text);
                }
            }
        } else if (value instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                String text = text(item);
                if (!text.isBlank()) {
                    result.add(text);
                }
            }
        }
        return result;
    }

    private Boolean boolValue(Object value) {
        if (value instanceof Boolean bool) {
            return bool;
        }
        return Boolean.parseBoolean(text(value));
    }

    /**
     * 构造错误动作响应。
     *
     * @return 动作响应
     */
    private OperationResult failure(Code code) {
        Code resolved = code == null ? Code.PARAM_VERIFY_FAILED : code;
        PayloadObject payload = new PayloadObject();
        payload.put("ok", false);
        payload.put("message", resolved.getMessage());

        return operationResult(resolved, payload);
    }

    private UserRefDTO requireUserRef(Long userId) {
        UserRefDTO user = findUserRef(userId);
        if (user != null) {
            return user;
        }
        throw new BusinessException(Code.USER_NOT_FOUND);
    }

    private UserRefDTO findUserRef(Long userId) {
        return userReferenceService.userRef(userId);
    }

    /**
     * 贴图规划内部请求。
     */
    public record StickerPlanRequest(
            String sourceType,
            String hotspotId,
            String hotspotTitle,
            String hotspotSummary,
            JsonNode tags,
            String sourceUrl,
            String linkTitle,
            String linkSummary,
            String imageTitle,
            String imagePoints,
            String uploadTitle,
            String uploadText,
            String keyPoints,
            String ratio,
            String sizeLabel,
            Integer captionWords,
            Integer imageCount,
            Integer imageWidth,
            Integer imageHeight,
            Boolean autoGenerateImages,
            Boolean pendingPlan,
            Long commandId,
            Long contentItemId,
            Long publishPackageId,
            Long sourceContentItemId,
            JsonNode uploadedImages
    ) {
        public static StickerPlanRequest empty() {
            return new StickerPlanRequest(
                    null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null
            );
        }

        public static StickerPlanRequest hotspot(
                String hotspotTitle,
                String hotspotSummary,
                JsonNode tags,
                String sourceUrl,
                String keyPoints,
                String ratio,
                String sizeLabel,
                Integer captionWords,
                Integer imageCount,
                Integer imageWidth,
                Integer imageHeight
        ) {
            return new StickerPlanRequest(
                    "hotspot",
                    null,
                    hotspotTitle,
                    hotspotSummary,
                    tags,
                    sourceUrl,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    keyPoints,
                    ratio,
                    sizeLabel,
                    captionWords,
                    imageCount,
                    imageWidth,
                    imageHeight,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    OBJECT_MAPPER.createArrayNode()
            );
        }
    }

    /**
     * 贴图文案再生成内部请求。
     */
    record StickerCopyRequest(String mode, JsonNode plan) {
        public static StickerCopyRequest empty() {
            return new StickerCopyRequest(null, null);
        }
    }

    /**
     * 贴图图片生成内部请求。
     */
    public record StickerImageRequest(Long commandId, Long contentItemId, String prompt, String ratio) {
        public static StickerImageRequest empty() {
            return new StickerImageRequest(null, null, null, null);
        }

        public static StickerImageRequest of(String prompt, String ratio) {
            return new StickerImageRequest(null, null, prompt, ratio);
        }
    }

    /**
     * 动作接口响应结果。
     *
     * @param payload    业务响应数据
     * @param code       失败时使用的业务错误码
     */
    record OperationResult(Code code, JsonNode payload) {

        OperationResult {
            code = code == null ? Code.SUCCESS : code;
            if (payload == null) {
                payload = OBJECT_MAPPER.createObjectNode();
            }
        }

        boolean success() {
            return Code.SUCCESS.equals(code);
        }
    }

    /**
     * 贴图 typed 动作响应。
     *
     * @param payload      typed 业务响应
     * @param code         业务错误码
     * @param message      提示文案
     * @param <T>          VO 类型
     */
    public record StickerPostResult<T>(
            Code code,
            T payload,
            String message
    ) {
        public StickerPostResult {
            code = code == null ? Code.SUCCESS : code;
            message = ContentPayloads.valueOrEmpty(message);
        }

        public boolean success() {
            return Code.SUCCESS.equals(code);
        }
    }

    /**
     * 贴图图片尺寸。
     *
     * @param width  图片宽度
     * @param height 图片高度
     */
    private record Size(int width, int height) {
    }

    /**
     * 已存储贴图媒体。
     *
     * @param fileName 安全文件名
     * @param bytes    实际写入存储的图片字节
     * @param media    媒体存储结果
     */
    private record StoredStickerMedia(String fileName, byte[] bytes, StoredMedia media) {
    }
}

final class PayloadObject extends ObjectNode {

    PayloadObject() {
        super(JsonNodeFactory.instance);
    }

    PayloadObject(Object value) {
        this();
        PayloadObject source = PayloadNodes.object(value);
        setAll(source);
    }

    static String toJsonString(Object value) {
        return ContentPayloads.toJsonString(value);
    }

    static String toJSONString(Object value) {
        return toJsonString(value);
    }

    static PayloadObject of(Object... values) {
        PayloadObject result = new PayloadObject();
        if (values == null) {
            return result;
        }
        for (int index = 0; index + 1 < values.length; index += 2) {
            result.put(String.valueOf(values[index]), values[index + 1]);
        }
        return result;
    }

    static PayloadObject parse(String value) {
        PayloadObject parsed = parseNullable(value);
        return parsed == null ? new PayloadObject() : parsed;
    }

    static PayloadObject parseObject(String value) {
        return parse(value);
    }

    static PayloadObject parseNullable(String value) {
        try {
            JsonNode node = PayloadNodes.mapper().readTree(ContentPayloads.valueOrEmpty(value));
            return node != null && node.isObject() ? PayloadNodes.object(node) : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    PayloadObject put(String fieldName, Object value) {
        set(fieldName, PayloadNodes.node(value));
        return this;
    }

    JsonNode putIfAbsent(String fieldName, Object value) {
        JsonNode existing = get(fieldName);
        if (existing != null && !existing.isNull()) {
            return existing;
        }
        JsonNode next = PayloadNodes.node(value);
        set(fieldName, next);
        return next;
    }

    PayloadArray array(String fieldName) {
        return PayloadNodes.array(get(fieldName));
    }

    PayloadObject object(String fieldName) {
        return PayloadNodes.object(get(fieldName));
    }

    String string(String fieldName) {
        return PayloadNodes.text(get(fieldName));
    }

    Integer integer(String fieldName) {
        try {
            String text = string(fieldName);
            return text.isBlank() ? null : Integer.parseInt(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    Long longValue(String fieldName) {
        try {
            String text = string(fieldName);
            return text.isBlank() ? null : Long.parseLong(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    Boolean booleanObject(String fieldName) {
        JsonNode value = get(fieldName);
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        String text = PayloadNodes.text(value).toLowerCase(Locale.ROOT);
        if (text.isBlank()) {
            return null;
        }
        return "1".equals(text) || "true".equals(text) || "yes".equals(text) || "on".equals(text);
    }

    boolean booleanValue(String fieldName) {
        return Boolean.TRUE.equals(booleanObject(fieldName));
    }

    int intValue(String fieldName) {
        Integer value = integer(fieldName);
        return value == null ? 0 : value;
    }

    boolean containsKey(String fieldName) {
        return has(fieldName);
    }

    <T> T value(String fieldName, Class<T> type) {
        JsonNode value = get(fieldName);
        if (value == null || value.isNull() || type == null) {
            return null;
        }
        try {
            if (Boolean.class.equals(type)) {
                return type.cast(booleanObject(fieldName));
            }
            if (String.class.equals(type)) {
                return type.cast(string(fieldName));
            }
            if (Integer.class.equals(type)) {
                return type.cast(integer(fieldName));
            }
            if (Long.class.equals(type)) {
                return type.cast(longValue(fieldName));
            }
            return PayloadNodes.mapper().treeToValue(value, type);
        } catch (Exception ignored) {
            return null;
        }
    }

    Object getOrDefault(String fieldName, Object defaultValue) {
        JsonNode value = get(fieldName);
        return value == null || value.isNull() ? defaultValue : value;
    }

    Set<String> keySet() {
        Set<String> result = new LinkedHashSet<>();
        fieldNames().forEachRemaining(result::add);
        return result;
    }

    String toJsonString() {
        return ContentPayloads.toJsonString(this);
    }
}

final class PayloadArray extends ArrayNode {

    PayloadArray() {
        super(JsonNodeFactory.instance);
    }

    PayloadArray(Iterable<?> values) {
        this();
        if (values != null) {
            for (Object value : values) {
                add(value);
            }
        }
    }

    static PayloadArray of(Object... values) {
        PayloadArray result = new PayloadArray();
        if (values != null) {
            for (Object value : values) {
                result.add(value);
            }
        }
        return result;
    }

    static PayloadArray parse(String value) {
        try {
            JsonNode node = PayloadNodes.mapper().readTree(ContentPayloads.blankDefault(value, "[]"));
            return PayloadNodes.array(node);
        } catch (Exception ignored) {
            return new PayloadArray();
        }
    }

    PayloadArray add(Object value) {
        super.add(PayloadNodes.node(value));
        return this;
    }

    PayloadArray add(int index, Object value) {
        insert(Math.max(0, Math.min(index, size())), PayloadNodes.node(value));
        return this;
    }

    PayloadObject object(int index) {
        return PayloadNodes.object(get(index));
    }

    PayloadArray array(int index) {
        return PayloadNodes.array(get(index));
    }

    String string(int index) {
        return PayloadNodes.text(get(index));
    }

    boolean contains(Object value) {
        String target = PayloadNodes.text(value);
        for (JsonNode item : this) {
            if (target.equals(PayloadNodes.text(item))) {
                return true;
            }
        }
        return false;
    }

    void addValues(Iterable<?> values) {
        if (values != null) {
            for (Object value : values) {
                add(value);
            }
        }
    }

    void clear() {
        removeAll();
    }

    PayloadArray limit(int maxSize) {
        PayloadArray result = new PayloadArray();
        int limit = Math.max(0, maxSize);
        for (int index = 0; index < Math.min(size(), limit); index++) {
            result.add(get(index));
        }
        return result;
    }

    List<JsonNode> subList(int fromIndex, int toIndex) {
        List<JsonNode> result = new ArrayList<>();
        int from = Math.max(0, fromIndex);
        int to = Math.min(size(), Math.max(from, toIndex));
        for (int index = from; index < to; index++) {
            result.add(get(index));
        }
        return result;
    }

    String toJsonString() {
        return ContentPayloads.toJsonString(this);
    }
}

final class PayloadNodes {

    private static final ObjectMapper PAYLOAD_MAPPER = new ObjectMapper();

    private PayloadNodes() {
    }

    static ObjectMapper mapper() {
        return PAYLOAD_MAPPER;
    }

    static JsonNode node(Object value) {
        if (value == null) {
            return NullNode.getInstance();
        }
        if (value instanceof JsonNode node) {
            return node;
        }
        return PAYLOAD_MAPPER.valueToTree(value);
    }

    static PayloadObject object(Object value) {
        if (value instanceof PayloadObject object) {
            return object;
        }
        JsonNode node = node(value);
        PayloadObject result = new PayloadObject();
        if (node != null && node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                result.set(entry.getKey(), entry.getValue());
            }
        }
        return result;
    }

    static PayloadArray array(Object value) {
        if (value instanceof PayloadArray array) {
            return array;
        }
        PayloadArray result = new PayloadArray();
        if (value instanceof Iterable<?> iterable && !(value instanceof JsonNode)) {
            for (Object item : iterable) {
                result.add(item);
            }
            return result;
        }
        JsonNode node = node(value);
        if (node != null && node.isArray()) {
            for (JsonNode item : node) {
                result.add(item);
            }
        }
        return result;
    }

    static String text(Object value) {
        return ContentPayloads.text(value);
    }
}
