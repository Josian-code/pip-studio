package com.pip.studio.module.ai.service;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.ModelProfileSnapshot;
import com.pip.studio.module.ai.model.dto.WorkspaceImageStepInputDTO;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.external.ai.model.dto.ImageModelGenerationRequestDTO;
import com.pip.studio.module.external.ai.client.ImageModelGenerationClient;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Locale;

/**
 * 图片模型运行服务，统一处理图片模型配置解析和同步图片生成调用。
 */
@Service
@RequiredArgsConstructor
public class ImageModelRuntimeService {

    /**
     * 文章正文插图尺寸预设。
     */
    private static final String ARTICLE_IMAGE_SIZE = "article";
    /**
     * 文章封面固定尺寸。
     */
    private static final String COVER_IMAGE_SIZE = "900x383";
    /**
     * 公众号贴图默认固定尺寸。
     */
    private static final String DEFAULT_STICKER_IMAGE_SIZE = "1280x1707";
    private final WorkspaceService workspaceService;
    private final LocalModelNetwork network;
    private final ModelProfileService modelProfileService;
    private final AuditLogService auditLogService;
    private final ImageModelGenerationClient imageModelGenerationClient;

    /**
     * 判断当前用户是否具备图片生成配置。
     *
     * @param user 当前用户引用
     * @return API Key 已配置时返回 true
     */
    public boolean ready(UserRefDTO user) {
        return !ModelProfilePayloads.text(resolveActiveImageProfilePayload(user).get("api_key")).isBlank();
    }

    /**
     * 生成文章正文插图字节。
     *
     * @param user   当前用户引用
     * @param prompt 图片提示词
     * @return 图片二进制
     */
    public byte[] generateArticleImage(UserRefDTO user, String prompt) {
        return generateImage(user, prompt, ARTICLE_IMAGE_SIZE);
    }

    /**
     * 生成文章封面图片字节。
     *
     * @param user   当前用户引用
     * @param prompt 图片提示词
     * @return 图片二进制
     */
    public byte[] generateArticleCoverImage(UserRefDTO user, String prompt) {
        return generateImage(user, prompt, COVER_IMAGE_SIZE);
    }

    /**
     * 生成公众号贴图图片字节。
     *
     * @param user   当前用户引用
     * @param prompt 图片提示词
     * @param ratio  贴图图片比例或尺寸
     * @return 图片二进制
     */
    public byte[] generateStickerImage(UserRefDTO user, String prompt, String ratio) {
        return generateImage(user, prompt, imageSizeLabel(ratio, DEFAULT_STICKER_IMAGE_SIZE));
    }

    /** 按明确空间、原配置ID及版本生成图片，复用已有供应商协议，不读取个人默认空间。 */
    public byte[] invokeFrozenImage(WorkspaceRequestContext context, WorkspaceImageStepInputDTO input) {
        if (context == null || input == null || input.model() == null)
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_WRITE);
        var model = input.model();
        var profile = modelProfileService.resolveFrozenImageProfilePayload(context.getWorkspaceId(),
                model.configurationId(), model.configurationVersion());
        if (model.protocol() == null || !model.protocol().isImage()
                || !model.protocol().getProvider().equals(ModelProfilePayloads.text(profile.get("provider")))
                || !model.model().equals(ModelProfilePayloads.text(profile.get("model"))))
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        return generateImage(context, profile, input.prompt(), input.size());
    }

    /**
     * 解析当前激活图片模型配置。
     *
     * @param user 当前用户引用
     * @return 图片模型配置
     */
    public ModelProfileSnapshot resolveActiveImageProfile(UserRefDTO user) {
        return modelProfileSnapshot(resolveActiveImageProfilePayload(user));
    }

    /**
     * 将图片模型内部 payload 转换为公开 typed 快照。
     *
     * @param payload 图片模型内部 payload
     * @return 模型配置快照
     */
    private ModelProfileSnapshot modelProfileSnapshot(ObjectNode payload) {
        ObjectNode source = payload == null ? ModelProfilePayloads.objectNode() : payload;
        return new ModelProfileSnapshot(
                ModelProfilePayloads.text(source.get("id")),
                ModelProfilePayloads.text(source.get("name")),
                ModelProfilePayloads.text(source.get("provider")),
                ModelProfilePayloads.text(source.get("base_url")),
                ModelProfilePayloads.text(source.get("model")),
                ModelProfilePayloads.text(source.get("api_key")),
                ModelProfilePayloads.text(source.get("api_secret"))
        );
    }

    /**
     * 解析当前激活图片模型内部配置 payload。
     *
     * @param user 当前用户
     * @return 图片模型配置 payload
     */
    private ObjectNode resolveActiveImageProfilePayload(UserRefDTO user) {
        return modelProfileService.resolveImageProfilePayload(workspaceIdForUser(user));
    }

    /**
     * 按当前激活配置生成图片。
     *
     * @param user   当前用户
     * @param prompt 图片提示词
     * @param size   图片尺寸预设或显式尺寸
     * @return 图片二进制
     */
    private byte[] generateImage(UserRefDTO user, String prompt, String size) {
        ObjectNode profile = resolveActiveImageProfilePayload(user);
        var context = WorkspaceRequestContext.builder().workspaceId(workspaceIdForUser(user))
                .operatorUserId(user.userId()).requestSource("ai").traceId("").build();
        return generateImage(context, profile, prompt, size);
    }

    private byte[] generateImage(WorkspaceRequestContext context, ObjectNode profile, String prompt, String size) {
        long startedAt = System.nanoTime();
        String apiKey = ModelProfilePayloads.text(profile.get("api_key"));
        if (apiKey.isBlank()) {
            recordImageModelRuntimeAudit(context, profile, size, "failed", elapsedMillis(startedAt), 0, "configInvalid");
            throw new BusinessException(Code.IMAGE_MODEL_CONFIG_INVALID);
        }
        String provider = ModelProfilePayloads.text(profile.get("provider"));
        String resolvedSize = resolveProviderSize(provider, size);
        try {
            ImageModelGenerationRequestDTO request = imageModelGenerationRequest(
                    profile,
                    provider,
                    prompt,
                    resolvedSize
            );
            byte[] image = network.call(context, () -> generateProviderImage(provider, request));
            recordImageModelRuntimeAudit(context, profile, resolvedSize, "succeeded", elapsedMillis(startedAt), image == null ? 0 : image.length, "");
            return image;
        } catch (BusinessException ex) {
            recordImageModelRuntimeAudit(context, profile, resolvedSize, "failed", elapsedMillis(startedAt), 0, String.valueOf(ex.getCodeInt()));
            throw ex;
        } catch (Exception ex) {
            recordImageModelRuntimeAudit(context, profile, resolvedSize, "failed", elapsedMillis(startedAt), 0, String.valueOf(Code.IMAGE_MODEL_REQUEST_FAILED.getCode()));
            throw new BusinessException(Code.IMAGE_MODEL_REQUEST_FAILED, ex);
        }
    }

    private byte[] generateProviderImage(
            String provider,
            ImageModelGenerationRequestDTO request
    ) {
        return switch (ModelProfilePayloads.text(provider)) {
            case "doubao" -> imageModelGenerationClient.generateDoubaoImage(request);
            case "openai" -> imageModelGenerationClient.generateOpenAiImage(request);
            case "gemini" -> imageModelGenerationClient.generateGeminiImage(request);
            case "dashscope" -> imageModelGenerationClient.generateDashScopeImage(request);
            case "minimax" -> imageModelGenerationClient.generateMiniMaxImage(request);
            case "replicate" -> imageModelGenerationClient.generateReplicateImage(request);
            case "azure_openai" -> imageModelGenerationClient.generateAzureOpenAiImage(request);
            case "openrouter" -> imageModelGenerationClient.generateOpenRouterImage(request);
            case "jimeng" -> imageModelGenerationClient.generateJimengImage(request);
            default -> throw new BusinessException(Code.IMAGE_MODEL_PROVIDER_UNSUPPORTED);
        };
    }

    private ImageModelGenerationRequestDTO imageModelGenerationRequest(ObjectNode profile, String provider, String prompt, String size) {
        return new ImageModelGenerationRequestDTO(
                provider,
                ModelProfilePayloads.text(profile.get("base_url")),
                ModelProfilePayloads.text(profile.get("model")),
                ModelProfilePayloads.blankDefault(profile.get("deployment"), ModelProfilePayloads.text(profile.get("model"))),
                ModelProfilePayloads.text(profile.get("api_key")),
                firstText(profile.get("api_secret"), profile.get("secret_key")),
                prompt,
                size
        );
    }

    /**
     * 根据 provider 和预设解析图片尺寸。
     *
     * @param provider 图片服务商
     * @param size     尺寸预设或显式尺寸
     * @return 图片接口使用的尺寸
     */
    private String resolveProviderSize(String provider, String size) {
        String normalized = ModelProfilePayloads.text(size).toLowerCase(Locale.ROOT).replace("×", "x");
        if ("cover".equals(normalized)) {
            return switch (provider) {
                case "doubao" -> "2952x1256";
                case "openai" -> COVER_IMAGE_SIZE;
                case "azure_openai" -> "1536x1024";
                default -> "1792x1024";
            };
        }
        if ("article".equals(normalized)) {
            return switch (provider) {
                case "doubao" -> "2560x1440";
                case "openai", "azure_openai" -> "1536x1024";
                default -> "1792x1024";
            };
        }
        if ("vertical".equals(normalized)) {
            return switch (provider) {
                case "doubao" -> "1088x2560";
                case "openai", "azure_openai" -> "1024x1536";
                default -> "1024x1792";
            };
        }
        if ("square".equals(normalized)) {
            return "doubao".equals(provider) ? "2048x2048" : "1024x1024";
        }
        return imageSizeLabel(normalized, DEFAULT_STICKER_IMAGE_SIZE);
    }

    /**
     * 将场景尺寸归一化为图片接口使用的 WxH。
     *
     * @param value    场景比例或尺寸
     * @param fallback 默认尺寸
     * @return WxH 尺寸
     */
    private String imageSizeLabel(String value, String fallback) {
        String[] parts = ModelProfilePayloads.valueOrEmpty(value).toLowerCase(Locale.ROOT).replace("×", "x").replace(":", "x").split("x", 2);
        if (parts.length != 2) {
            return fallback;
        }
        try {
            int width = Integer.parseInt(parts[0].trim());
            int height = Integer.parseInt(parts[1].trim());
            if (width <= 0 || height <= 0) {
                return fallback;
            }
            return width + "x" + height;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    /**
     * 返回第一个非空文本。
     *
     * @param values 候选值
     * @return 非空文本
     */
    private String firstText(Object... values) {
        for (Object value : values) {
            String text = ModelProfilePayloads.text(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    void recordImageModelRuntimeAudit(
            UserRefDTO user,
            ObjectNode profile,
            String size,
            String status,
            int latencyMs,
            int imageBytes,
            String failureReason
    ) {
        if (workspaceService == null || auditLogService == null || user == null || user.userId() == null) {
            return;
        }
        try {
            Long workspaceId = workspaceService.ensureDefaultWorkspaceId(user.userId(), user.name());
            if (workspaceId == null) {
                return;
            }
            WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                    .workspaceId(workspaceId)
                    .operatorUserId(user.userId())
                    .memberRole(WorkspaceService.ROLE_OWNER)
                    .requestSource("ai")
                    .traceId("")
                    .build();
            recordImageModelRuntimeAudit(context, profile, size, status, latencyMs, imageBytes, failureReason);
        } catch (Exception ignored) {
            // 图片模型审计失败不能反向影响生成结果。
        }
    }

    private void recordImageModelRuntimeAudit(WorkspaceRequestContext context, ObjectNode profile, String size,
            String status, int latencyMs, int imageBytes, String failureReason) {
        if (context == null || context.getWorkspaceId() == null || auditLogService == null) return;
        try {
            auditLogService.recordWorkspaceAction(
                    context,
                    "modelProfile",
                    0L,
                    "ai.imageModel.generate",
                    "requesting",
                    ModelProfilePayloads.blankDefault(status, "recorded"),
                    imageModelRuntimeAuditSummary(profile, size, status, latencyMs, imageBytes, failureReason)
            );
        } catch (Exception ignored) {
            // 图片模型审计失败不能反向影响生成结果。
        }
    }

    private ObjectNode imageModelRuntimeAuditSummary(
            ObjectNode profile,
            String size,
            String status,
            int latencyMs,
            int imageBytes,
            String failureReason
    ) {
        ObjectNode summary = ModelProfilePayloads.objectNode();
        summary.put("profileId", ModelProfilePayloads.text(profile == null ? null : profile.get("id")));
        summary.put("profileName", ModelProfilePayloads.text(profile == null ? null : profile.get("name")));
        summary.put("provider", ModelProfilePayloads.text(profile == null ? null : profile.get("provider")));
        summary.put("model", ModelProfilePayloads.text(profile == null ? null : profile.get("model")));
        summary.put("size", ModelProfilePayloads.text(size));
        summary.put("status", ModelProfilePayloads.text(status));
        summary.put("latencyMs", Math.max(latencyMs, 0));
        summary.put("imageBytes", Math.max(imageBytes, 0));
        summary.put("failureReason", safeAuditMessage(failureReason));
        return summary;
    }

    private int elapsedMillis(long startedAt) {
        return (int) ((System.nanoTime() - startedAt) / 1_000_000L);
    }

    private String safeAuditMessage(String message) {
        String text = ModelProfilePayloads.text(message);
        if (text.isBlank()) {
            return "";
        }
        String masked = text
                .replaceAll("sk-[A-Za-z0-9_\\-]{8,}", "sk-***")
                .replaceAll("(?i)(api[_-]?key|authorization|token|secret)\\s*[:=]\\s*[^\\s,;]+", "$1=***");
        return masked.length() <= 160 ? masked : masked.substring(0, 160);
    }

    private Long workspaceIdForUser(UserRefDTO user) {
        if (user == null || user.userId() == null) {
            return null;
        }
        return workspaceService.ensureDefaultWorkspaceId(user.userId(), user.name());
    }

}
