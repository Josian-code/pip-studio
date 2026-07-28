package com.pip.studio.module.ai.service;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.ModelProfileSnapshot;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.external.ai.model.dto.TextModelCallRequestDTO;
import com.pip.studio.module.external.ai.model.dto.TextModelCallResultDTO;
import com.pip.studio.module.external.ai.client.TextModelClient;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 文本模型运行服务，统一处理模型角色解析和 AgentScope 文本调用。
 */
@Service
@RequiredArgsConstructor
public class TextModelRuntimeService {

    private static final JsonNodeFactory JSON_NODE_FACTORY = JsonNodeFactory.instance;

    private final WorkspaceService workspaceService;
    private final ModelProfileService modelProfileService;
    private final AuditLogService auditLogService;
    private final TextModelClient textModelClient;

    /**
     * 策略模型角色标识。
     */
    public static final String ROLE_STRATEGY = "strategy";
    /**
     * 正文执行模型角色标识。
     */
    public static final String ROLE_EXECUTOR = "executor";
    /**
     * 当前激活模型角色标识。
     */
    public static final String ROLE_ACTIVE = "active";

    /**
     * 判断指定模型角色是否具备可调用配置。
     *
     * @param user 当前用户引用
     * @param role 模型角色
     * @return 配置完整时返回 true
     */
    public boolean ready(UserRefDTO user, String role) {
        return missingRequiredFields(resolveProfilePayload(user, role)).isEmpty();
    }

    /**
     * 按模型角色解析文本模型配置。
     *
     * @param user 当前用户引用
     * @param role 模型角色
     * @return 文本模型配置
     */
    public ModelProfileSnapshot resolveProfile(UserRefDTO user, String role) {
        return modelProfileSnapshot(resolveProfilePayload(user, role));
    }

    /**
     * 将模型内部 payload 转换为公开 typed 快照。
     *
     * @param payload 模型内部 payload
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
     * 按模型角色解析文本模型内部配置 payload。
     *
     * @param user 当前用户
     * @param role 模型角色
     * @return 文本模型配置 payload
     */
    private ObjectNode resolveProfilePayload(UserRefDTO user, String role) {
        return modelProfileService.resolveTextProfilePayload(workspaceIdForUser(user), role);
    }

    /**
     * 使用指定模型角色发起非流式文本调用。
     *
     * @param user          当前用户引用
     * @param role          模型角色
     * @param systemPrompt  系统提示词
     * @param userPrompt    用户提示词
     * @param temperature   采样温度
     * @param maxTokens     最大输出 token 数
     * @param timeoutSeconds 调用超时时间秒数
     * @return 模型回复文本
     */
    public String invokeText(UserRefDTO user, String role, String systemPrompt, String userPrompt, double temperature, int maxTokens, int timeoutSeconds) {
        ObjectNode profile = resolveProfilePayload(user, role);
        List<String> missing = missingRequiredFields(profile);
        if (!missing.isEmpty()) {
            throw new BusinessException(Code.TEXT_MODEL_CONFIG_INVALID);
        }
        int safeTimeout = Math.max(timeoutSeconds, 1);
        long startedAt = System.nanoTime();
        TextModelCallResultDTO result = textModelClient.invokeText(textModelCallRequest(profile, systemPrompt, userPrompt, temperature, maxTokens, safeTimeout, false));
        String reply = ModelProfilePayloads.text(result.reply()).strip();
        if (reply.isBlank()) {
            recordTextModelRuntimeAudit(user, role, profile, result.protocol(), false, "failed", elapsedMillis(startedAt), maxTokens, safeTimeout, "emptyReply");
            throw new BusinessException(Code.TEXT_MODEL_NO_CONTENT);
        }
        recordTextModelRuntimeAudit(user, role, profile, result.protocol(), false, "succeeded", elapsedMillis(startedAt), maxTokens, safeTimeout, "");
        return reply;
    }

    /**
     * 使用指定模型角色发起流式文本调用。
     *
     * @param user           当前用户引用
     * @param role           模型角色
     * @param systemPrompt   系统提示词
     * @param userPrompt     用户提示词
     * @param temperature    采样温度
     * @param maxTokens      最大输出 token 数
     * @param timeoutSeconds 调用超时时间秒数
     * @param chunkConsumer  文本片段接收器
     */
    public void streamText(UserRefDTO user, String role, String systemPrompt, String userPrompt, double temperature, int maxTokens, int timeoutSeconds, Consumer<String> chunkConsumer) {
        ObjectNode profile = resolveProfilePayload(user, role);
        List<String> missing = missingRequiredFields(profile);
        if (!missing.isEmpty()) {
            throw new BusinessException(Code.TEXT_MODEL_CONFIG_INVALID);
        }
        int safeTimeout = Math.max(timeoutSeconds, 1);
        long startedAt = System.nanoTime();
        TextModelCallResultDTO result = textModelClient.streamText(textModelCallRequest(profile, systemPrompt, userPrompt, temperature, maxTokens, safeTimeout, true), chunkConsumer);
        if (ModelProfilePayloads.text(result.reply()).isBlank()) {
            recordTextModelRuntimeAudit(user, role, profile, result.protocol(), true, "failed", elapsedMillis(startedAt), maxTokens, safeTimeout, "emptyReply");
            throw new BusinessException(Code.TEXT_MODEL_NO_CONTENT);
        }
        recordTextModelRuntimeAudit(user, role, profile, result.protocol(), true, "succeeded", elapsedMillis(startedAt), maxTokens, safeTimeout, "");
    }

    /**
     * 校验文本模型配置缺失字段。
     *
     * @param profile 文本模型配置
     * @return 缺失字段名称
     */
    private List<String> missingRequiredFields(ObjectNode profile) {
        List<String> missing = new ArrayList<>();
        if (profile == null || ModelProfilePayloads.text(profile.get("base_url")).isBlank()) {
            missing.add("Base URL");
        }
        if (profile == null || ModelProfilePayloads.text(profile.get("model")).isBlank()) {
            missing.add("模型名称");
        }
        if (profile == null || ModelProfilePayloads.text(profile.get("api_key")).isBlank()) {
            missing.add("API Key");
        }
        return missing;
    }

    private TextModelCallRequestDTO textModelCallRequest(
            ObjectNode profile,
            String systemPrompt,
            String userPrompt,
            double temperature,
            int maxTokens,
            int timeoutSeconds,
            boolean stream
    ) {
        return new TextModelCallRequestDTO(
                ModelProviderCatalogService.resolveTextProtocol(
                        ModelProfilePayloads.blankDefault(
                                profile == null ? null : profile.get("api_format"),
                                ModelProfilePayloads.text(profile == null ? null : profile.get("provider"))
                        ),
                        ModelProfilePayloads.text(profile == null ? null : profile.get("base_url")),
                        ModelProfilePayloads.text(profile == null ? null : profile.get("model")),
                        "openai"
                ),
                ModelProfilePayloads.text(profile == null ? null : profile.get("base_url")),
                ModelProfilePayloads.text(profile == null ? null : profile.get("model")),
                ModelProfilePayloads.text(profile == null ? null : profile.get("api_key")),
                ModelProfilePayloads.valueOrEmpty(systemPrompt),
                ModelProfilePayloads.valueOrEmpty(userPrompt),
                temperature,
                maxTokens,
                timeoutSeconds,
                stream
        );
    }

    void recordTextModelRuntimeAudit(
            UserRefDTO user,
            String role,
            ObjectNode profile,
            String protocol,
            boolean stream,
            String status,
            int latencyMs,
            int maxTokens,
            int timeoutSeconds,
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
            auditLogService.recordWorkspaceAction(
                    context,
                    "modelProfile",
                    0L,
                    "ai.textModel.invoke",
                    stream ? "streaming" : "requesting",
                    ModelProfilePayloads.blankDefault(status, "recorded"),
                    textModelRuntimeAuditSummary(role, profile, protocol, stream, status, latencyMs, maxTokens, timeoutSeconds, failureReason)
            );
        } catch (Exception ignored) {
            // 模型运行审计失败不能反向影响模型调用结果。
        }
    }

    private ObjectNode textModelRuntimeAuditSummary(
            String role,
            ObjectNode profile,
            String protocol,
            boolean stream,
            String status,
            int latencyMs,
            int maxTokens,
            int timeoutSeconds,
            String failureReason
    ) {
        ObjectNode summary = JSON_NODE_FACTORY.objectNode();
        summary.put("role", ModelProfilePayloads.text(role));
        summary.put("profileId", ModelProfilePayloads.text(profile == null ? null : profile.get("id")));
        summary.put("profileName", ModelProfilePayloads.text(profile == null ? null : profile.get("name")));
        summary.put("provider", ModelProfilePayloads.text(profile == null ? null : profile.get("provider")));
        summary.put("protocol", ModelProfilePayloads.text(protocol));
        summary.put("model", ModelProfilePayloads.text(profile == null ? null : profile.get("model")));
        summary.put("stream", stream);
        summary.put("status", ModelProfilePayloads.text(status));
        summary.put("latencyMs", Math.max(latencyMs, 0));
        summary.put("maxTokens", Math.max(maxTokens, 0));
        summary.put("timeoutSeconds", Math.max(timeoutSeconds, 0));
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

    /**
     * 返回模型角色展示名称。
     *
     * @param role 模型角色
     * @return 角色名称
     */
    private String roleLabel(String role) {
        return ROLE_STRATEGY.equals(ModelProfilePayloads.text(role).toLowerCase()) ? "策略模型" : "执笔模型";
    }
}
