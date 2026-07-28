package com.pip.studio.module.ai.service;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.form.ModelConnectionTestForm;
import com.pip.studio.module.ai.model.form.ModelProfileTestForm;
import com.pip.studio.module.ai.model.vo.ModelConnectionTestVO;
import com.pip.studio.module.ai.model.vo.ModelProfileTestVO;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.external.ai.model.dto.TextModelConnectionProbeRequestDTO;
import com.pip.studio.module.external.ai.model.dto.TextModelConnectionProbeResultDTO;
import com.pip.studio.module.external.ai.client.TextModelConnectionProbeClient;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 模型连通测试服务，负责用当前模型配置发起最小文本调用。
 */
@Service
@RequiredArgsConstructor
public class ModelConnectionTestService {

    private final UserService userService;
    private final WorkspaceService workspaceService;
    private final ModelProfileService modelProfileService;
    private final AuditLogService auditLogService;
    private final TextModelConnectionProbeClient textModelConnectionProbeClient;

    /**
     * 模型连通性测试超时时间。
     */
    private static final int MODEL_TEST_TIMEOUT_SECONDS = 20;
    /**
     * 模型连通性测试降级阈值，单位毫秒；超过该值表示可用但较慢。
     */
    private static final int MODEL_TEST_DEGRADED_THRESHOLD_MS = 6000;
    /**
     * 模型连通性测试默认重试次数；当前后端测试只做单次真实调用。
     */
    private static final int MODEL_TEST_RETRY_COUNT = 0;
    /**
     * 对外展示的模型错误文案最大长度，避免第三方 HTML 或网关错误撑大响应。
     */
    private static final int MODEL_ERROR_MESSAGE_LIMIT = 1200;
    /**
     * 模型连通性测试正常状态。
     */
    private static final String MODEL_TEST_STATUS_OPERATIONAL = "operational";
    /**
     * 模型连通性测试降级状态。
     */
    private static final String MODEL_TEST_STATUS_DEGRADED = "degraded";
    /**
     * 模型连通性测试失败状态。
     */
    private static final String MODEL_TEST_STATUS_FAILED = "failed";
    private static final JsonNodeFactory JSON_NODE_FACTORY = JsonNodeFactory.instance;

    /**
     * 测试当前用户文本模型连通性，返回规范化 VO。
     *
     * @param userId 当前用户 ID
     * @param form   测试请求
     * @return 连通测试响应
     */
    public ModelConnectionTestVO testTextModelConnection(Long userId, ModelConnectionTestForm form) {
        if (userId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        UserRefDTO user = userService.requireUserRef(userId);
        return testTextModelConnection(user, form);
    }

    /**
     * 测试文本模型连通性，返回规范化 VO。
     *
     * @param user 当前用户引用
     * @param form 测试请求
     * @return 连通测试响应
     */
    ModelConnectionTestVO testTextModelConnection(UserRefDTO user, ModelConnectionTestForm form) {
        return toVO(testTextModelConnection(user, formToPayload(form)));
    }

    /**
     * 测试文本模型连通性，返回设置能力需要的业务结果。
     *
     * @param user    当前用户引用
     * @param payload 测试请求内容
     * @return 连通测试结果
     */
    private ObjectNode testTextModelConnection(UserRefDTO user, ObjectNode payload) {
        ObjectNode safePayload = payload == null ? ModelProfilePayloads.objectNode() : payload;
        ObjectNode profile = modelProfileService.resolveTestTextProfilePayload(safeWorkspaceIdForUser(user), safePayload);
        List<String> missingFields = missingRequiredFields(profile);
        if (!missingFields.isEmpty()) {
            ObjectNode result = failedResult("测试失败：" + String.join("、", missingFields) + " 未填写。", profile);
            recordModelTestAudit(user, profile, result, "notStarted");
            return result;
        }

        long startedAt = System.nanoTime();
        TextModelConnectionProbeResultDTO probeResult = textModelConnectionProbeClient.probe(textModelProbeRequest(profile));
        int latencyMs = elapsedMillis(startedAt);
        if (probeResult.ok()) {
            ObjectNode result = ModelProfilePayloads.objectNode();
            String status = latencyMs > MODEL_TEST_DEGRADED_THRESHOLD_MS ? MODEL_TEST_STATUS_DEGRADED : MODEL_TEST_STATUS_OPERATIONAL;
            result.put("ok", true);
            result.put("status", status);
            result.put("message", successMessage(status, latencyMs));
            result.put("latency_ms", latencyMs);
            result.put("model_used", ModelProfilePayloads.text(profile.get("model")));
            result.put("retry_count", probeResult.retryCount());
            result.put("reply", safeUserMessage(probeResult.responsePreview()));
            result.set("profile", profileSummary(profile));
            recordModelTestAudit(user, profile, result, "completed");
            return result;
        }
        String providerResponse = safeUserMessage(probeResult.message());
        ObjectNode result = failedResult("测试失败：" + providerResponse, profile, providerResponse);
        result.put("latency_ms", latencyMs);
        result.put("retry_count", probeResult.retryCount());
        recordModelTestAudit(user, profile, result, "failed");
        return result;
    }

    private void recordModelTestAudit(UserRefDTO user, ObjectNode profile, ObjectNode result, String beforeStatus) {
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
                    .requestSource("web")
                    .traceId("")
                    .build();
            auditLogService.recordWorkspaceAction(
                    context,
                    "modelProfile",
                    0L,
                    "ai.modelConnection.test",
                    beforeStatus,
                    result.path("ok").asBoolean(false) ? "succeeded" : "failed",
                    modelTestAuditSummary(profile, result)
            );
        } catch (Exception ignored) {
            // 模型连通测试审计失败不能反向影响用户看到的测试结果。
        }
    }

    private ObjectNode modelTestAuditSummary(ObjectNode profile, ObjectNode result) {
        ObjectNode summary = JSON_NODE_FACTORY.objectNode();
        summary.put("profileId", ModelProfilePayloads.text(profile == null ? null : profile.get("id")));
        summary.put("profileName", ModelProfilePayloads.text(profile == null ? null : profile.get("name")));
        summary.put("provider", ModelProfilePayloads.text(profile == null ? null : profile.get("provider")));
        summary.put("model", ModelProfilePayloads.text(profile == null ? null : profile.get("model")));
        summary.put("ok", result != null && result.path("ok").asBoolean(false));
        summary.put("latencyMs", result == null || !result.has("latency_ms") ? 0 : result.path("latency_ms").asInt(0));
        summary.put("message", safeAuditMessage(ModelProfilePayloads.text(result == null ? null : result.get("message"))));
        return summary;
    }

    /**
     * 将规范 Form 转换成内部兼容 payload。
     *
     * @param form 测试请求
     * @return 内部 payload
     */
    private ObjectNode formToPayload(ModelConnectionTestForm form) {
        if (form == null) {
            return ModelProfilePayloads.objectNode();
        }
        ObjectNode payload = ModelProfilePayloads.objectNode();
        payload.put("type", ModelProfilePayloads.text(form.getType()));
        payload.put("profile_id", ModelProfilePayloads.text(form.getProfileId()));
        payload.put("role", ModelProfilePayloads.text(form.getRole()));
        payload.set("profile", profileFormToPayload(form.getProfile()));
        return payload;
    }

    private ObjectNode profileFormToPayload(ModelProfileTestForm form) {
        ObjectNode profile = ModelProfilePayloads.objectNode();
        if (form == null) {
            return profile;
        }
        profile.put("id", ModelProfilePayloads.text(form.getId()));
        profile.put("name", ModelProfilePayloads.text(form.getName()));
        profile.put("provider", ModelProfilePayloads.text(form.getProvider()));
        profile.put("base_url", ModelProfilePayloads.text(form.getBaseUrl()));
        profile.put("website_url", ModelProfilePayloads.text(form.getWebsiteUrl()));
        profile.put("api_format", ModelProfilePayloads.text(form.getApiFormat()));
        profile.put("model", ModelProfilePayloads.text(form.getModel()));
        profile.put("api_key", ModelProfilePayloads.text(form.getApiKey()));
        return profile;
    }

    private ModelConnectionTestVO toVO(ObjectNode result) {
        ObjectNode safeResult = result == null ? ModelProfilePayloads.objectNode() : result;
        ObjectNode profile = ModelProfilePayloads.objectValue(safeResult.get("profile"));
        return ModelConnectionTestVO.builder()
                .ok(safeResult.path("ok").asBoolean(false))
                .message(ModelProfilePayloads.text(safeResult.get("message")))
                .status(ModelProfilePayloads.text(safeResult.get("status")))
                .latencyMs(safeResult.has("latency_ms") ? safeResult.path("latency_ms").asInt() : null)
                .modelUsed(ModelProfilePayloads.text(safeResult.get("model_used")))
                .retryCount(safeResult.has("retry_count") ? safeResult.path("retry_count").asInt() : null)
                .reply(ModelProfilePayloads.text(safeResult.get("reply")))
                .providerResponse(ModelProfilePayloads.text(safeResult.get("provider_response")))
                .profile(ModelProfileTestVO.builder()
                        .id(ModelProfilePayloads.text(profile.get("id")))
                        .name(ModelProfilePayloads.text(profile.get("name")))
                        .model(ModelProfilePayloads.text(profile.get("model")))
                        .build())
                .build();
    }

    /**
     * 校验模型测试必填字段。
     *
     * @param profile 文本模型配置
     * @return 缺失字段中文名称
     */
    private List<String> missingRequiredFields(ObjectNode profile) {
        List<String> missing = new ArrayList<>();
        if (ModelProfilePayloads.text(profile.get("base_url")).isBlank()) {
            missing.add("Base URL");
        }
        if (ModelProfilePayloads.text(profile.get("model")).isBlank()) {
            missing.add("模型名称");
        }
        if (ModelProfilePayloads.text(profile.get("api_key")).isBlank()) {
            missing.add("API Key");
        }
        return missing;
    }

    private TextModelConnectionProbeRequestDTO textModelProbeRequest(ObjectNode profile) {
        return new TextModelConnectionProbeRequestDTO(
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
                MODEL_TEST_TIMEOUT_SECONDS
        );
    }

    private String successMessage(String status, int latencyMs) {
        if (MODEL_TEST_STATUS_DEGRADED.equals(status)) {
            return "测试成功，模型可用但响应较慢，耗时 " + latencyMs + "ms。";
        }
        return "测试成功，响应耗时 " + latencyMs + "ms。";
    }

    /**
     * 构造失败响应。
     *
     * @param message 错误文案
     * @param profile 文本模型配置
     * @return 失败响应
     */
    private ObjectNode failedResult(String message, ObjectNode profile) {
        return failedResult(message, profile, "");
    }

    private ObjectNode failedResult(String message, ObjectNode profile, String providerResponse) {
        ObjectNode result = ModelProfilePayloads.objectNode();
        result.put("ok", false);
        result.put("status", MODEL_TEST_STATUS_FAILED);
        result.put("message", message);
        result.put("model_used", ModelProfilePayloads.text(profile == null ? null : profile.get("model")));
        result.put("retry_count", MODEL_TEST_RETRY_COUNT);
        result.put("provider_response", safeUserMessage(providerResponse));
        result.set("profile", profileSummary(profile));
        return result;
    }

    /**
     * 构造展示用的模型摘要。
     *
     * @param profile 文本模型配置
     * @return 模型摘要
     */
    private ObjectNode profileSummary(ObjectNode profile) {
        ObjectNode summary = ModelProfilePayloads.objectNode();
        summary.put("id", ModelProfilePayloads.text(profile.get("id")));
        summary.put("name", ModelProfilePayloads.text(profile.get("name")));
        summary.put("model", ModelProfilePayloads.text(profile.get("model")));
        return summary;
    }

    private Long safeWorkspaceIdForUser(UserRefDTO user) {
        if (user == null || user.userId() == null) {
            return null;
        }
        if (workspaceService == null) {
            return null;
        }
        try {
            return workspaceService.ensureDefaultWorkspaceId(user.userId(), user.name());
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * 返回耗时毫秒数。
     *
     * @param startedAt 开始时间纳秒
     * @return 耗时毫秒
     */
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

    private String safeUserMessage(String message) {
        String text = ModelProfilePayloads.text(message);
        if (text.isBlank()) {
            return "";
        }
        String masked = text
                .replaceAll("sk-[A-Za-z0-9_\\-]{8,}", "sk-***")
                .replaceAll("(?i)(api[_-]?key|authorization|token|secret)\\s*[:=]\\s*[^\\s,;]+", "$1=***");
        return masked.length() <= MODEL_ERROR_MESSAGE_LIMIT ? masked : masked.substring(0, MODEL_ERROR_MESSAGE_LIMIT);
    }

}
