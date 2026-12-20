package com.pip.studio.module.ai.service;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.enums.WorkspaceRoleEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.ai.model.dto.ModelProfileSnapshot;
import com.pip.studio.module.ai.model.dto.TextModelInvocationDTO;
import com.pip.studio.module.ai.model.dto.WorkspaceTextStepInputDTO;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.external.ai.model.dto.TextModelCallRequestDTO;
import com.pip.studio.module.external.ai.model.dto.TextModelCallResultDTO;
import com.pip.studio.module.external.ai.model.dto.TextModelCallEvidenceDTO;
import com.pip.studio.module.external.ai.client.TextModelClient;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceMemberRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceShellDTO;
import com.pip.studio.module.workspace.model.dto.RequestActor;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * 文本模型运行服务，统一处理模型角色解析和 AgentScope 文本调用。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TextModelRuntimeService {

    /** 脱敏调用摘要的 JSON 节点工厂。 */
    private static final JsonNodeFactory JSON_NODE_FACTORY = JsonNodeFactory.instance;
    /** 文本调用最小等待时间，单位秒。 */
    private static final int MIN_TIMEOUT_SECONDS = 1;
    /** 纳秒转毫秒的换算系数。 */
    private static final long NANOS_PER_MILLISECOND = 1_000_000L;
    /** 调用审计动作；不保存提示词、回复和供应商原始错误。 */
    private static final String AUDIT_ACTION = "ai.textModel.invoke";
    /** 模型审计资源类型；旧配置键不是数据库资源 ID。 */
    private static final String AUDIT_RESOURCE = "modelProfile";
    /** 无持久化配置 ID 时的审计资源占位，不能作为供应商请求证据。 */
    private static final long UNSPECIFIED_RESOURCE_ID = 0L;
    /** 旧用户签名调用的服务端来源。 */
    private static final String REQUEST_SOURCE = "ai";
    /** 本次文本调用已返回可消费正文。 */
    private static final String STATUS_SUCCEEDED = "succeeded";
    /** 本次文本调用失败；不能由此推断供应商未收费。 */
    private static final String STATUS_FAILED = "failed";
    /** 正常返回但缺少正文的本地失败原因。 */
    private static final String FAILURE_EMPTY_REPLY = "emptyReply";
    /** 审计失败原因字段最大字符数。 */
    private static final int MAX_AUDIT_MESSAGE_LENGTH = 160;

    private final WorkspaceService workspaceService;
    private final ModelProfileService modelProfileService;
    private final AuditLogService auditLogService;
    private final TextModelClient textModelClient;
    private final LocalModelNetwork network;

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
        return ready(defaultContext(user), role);
    }

    /**
     * 在显式空间检查现有自带文本配置；只读当前成员关系，不创建空间，不调用供应商。
     *
     * @param context 调用方确认的空间和操作者
     * @param role 现有文本角色
     * @return 必要配置完整时为 true；不代表托管能力、额度或供应商可用
     */
    public boolean ready(WorkspaceRequestContext context, String role) {
        return missingRequiredFields(resolveProfilePayload(requireContext(context, false), role)).isEmpty();
    }

    /**
     * 按模型角色解析文本模型配置。
     *
     * @param user 当前用户引用
     * @param role 模型角色
     * @return 文本模型配置
     */
    public ModelProfileSnapshot resolveProfile(UserRefDTO user, String role) {
        return resolveProfile(defaultContext(user), role);
    }

    /**
     * 读取显式空间的现有自带文本配置，不使用用户的默认空间替代。
     *
     * @param context 明确空间和操作者
     * @param role 现有文本角色
     * @return 后端内部配置快照，含秘密，禁止直接返回浏览器或写日志
     */
    public ModelProfileSnapshot resolveProfile(WorkspaceRequestContext context, String role) {
        return modelProfileSnapshot(resolveProfilePayload(requireContext(context, false), role));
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
     * @param context 已核验的空间上下文
     * @param role 模型角色
     * @return 文本模型配置 payload
     */
    private ObjectNode resolveProfilePayload(WorkspaceRequestContext context, String role) {
        return modelProfileService.resolveTextProfilePayload(context.getWorkspaceId(), role);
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
        return invokeText(defaultContext(user), role, systemPrompt, userPrompt, temperature, maxTokens, timeoutSeconds).reply();
    }

    /**
     * 在显式空间发起文本调用，实时校验创作权限并使用本次读取的同一配置完成请求和审计。
     *
     * @param context 明确空间、操作者和链路标识；不信任传入的角色
     * @param role 现有自带文本模型角色，不启用托管默认或跨来源回退
     * @param systemPrompt 系统提示词，不进入审计
     * @param userPrompt 用户提示词，不进入审计
     * @param temperature 采样温度
     * @param maxTokens 输出 token 上限
     * @param timeoutSeconds 调用超时秒数
     * @return 正文及单次调用证据；模型失败仍抛业务异常，失败证据进入尽力审计
     */
    public TextModelInvocationDTO invokeText(WorkspaceRequestContext context, String role, String systemPrompt,
                                              String userPrompt, double temperature, int maxTokens, int timeoutSeconds) {
        return executeText(context, role, systemPrompt, userPrompt, temperature, maxTokens, timeoutSeconds, false, null);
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
        streamText(defaultContext(user), role, systemPrompt, userPrompt, temperature, maxTokens, timeoutSeconds, chunkConsumer);
    }

    /**
     * 在显式空间流式调用现有自带模型，原样保留文本回调；取消和超时不丢弃已观察到的证据。
     *
     * @param context 明确空间、操作者和链路标识
     * @param role 现有模型角色
     * @param systemPrompt 系统提示词，不进入审计
     * @param userPrompt 用户提示词，不进入审计
     * @param temperature 采样温度
     * @param maxTokens 输出 token 上限
     * @param timeoutSeconds 调用超时秒数
     * @param chunkConsumer 新增文本片段接收器，不增加前台流事件
     * @return 累计文本及单次证据；此入口尚未接入新创作预算
     */
    public TextModelInvocationDTO streamText(WorkspaceRequestContext context, String role, String systemPrompt,
                                              String userPrompt, double temperature, int maxTokens, int timeoutSeconds,
                                              Consumer<String> chunkConsumer) {
        return executeText(context, role, systemPrompt, userPrompt, temperature, maxTokens, timeoutSeconds, true, chunkConsumer);
    }

    private TextModelInvocationDTO executeText(WorkspaceRequestContext context, String role, String systemPrompt,
                                               String userPrompt, double temperature, int maxTokens, int timeoutSeconds,
                                               boolean stream, Consumer<String> chunkConsumer) {
        WorkspaceRequestContext checked = requireContext(context, true);
        ObjectNode profile = resolveProfilePayload(checked, role);
        return executeProfile(checked, role, profile, systemPrompt, userPrompt, temperature, maxTokens,
                timeoutSeconds, stream, chunkConsumer);
    }

    /** 执行已经确认的空间模型版本，不读取后来变更的角色默认，不回退托管服务。 */
    public TextModelInvocationDTO invokeFrozenText(WorkspaceRequestContext context, WorkspaceTextStepInputDTO input) {
        return invokeFrozenText(context, input, null);
    }

    /** 助手可在固定配置版本上增量输出，复用相同的调用观测与审计。 */
    public TextModelInvocationDTO invokeFrozenText(WorkspaceRequestContext context, WorkspaceTextStepInputDTO input,
                                                   Consumer<String> chunks) {
        WorkspaceRequestContext checked = requireContext(context, true);
        var model = input.model();
        var profile = modelProfileService.resolveFrozenTextProfilePayload(checked.getWorkspaceId(),
                model.configurationId(), model.configurationVersion());
        return executeProfile(checked, model.role().getValue(), profile, input.systemPrompt(), input.userPrompt(),
                input.temperature(), input.maxOutputTokens(), input.timeoutSeconds(), chunks != null, chunks, Boolean.TRUE.equals(input.webSearch()));
    }

    private TextModelInvocationDTO executeProfile(WorkspaceRequestContext checked, String role, ObjectNode profile,
            String systemPrompt, String userPrompt, double temperature, int maxTokens, int timeoutSeconds,
            boolean stream, Consumer<String> chunkConsumer) {
        return executeProfile(checked, role, profile, systemPrompt, userPrompt, temperature, maxTokens, timeoutSeconds,
                stream, chunkConsumer, false);
    }

    private TextModelInvocationDTO executeProfile(WorkspaceRequestContext checked, String role, ObjectNode profile,
            String systemPrompt, String userPrompt, double temperature, int maxTokens, int timeoutSeconds,
            boolean stream, Consumer<String> chunkConsumer, boolean webSearch) {
        List<String> missing = missingRequiredFields(profile);
        if (!missing.isEmpty()) {
            throw new BusinessException(Code.TEXT_MODEL_CONFIG_INVALID);
        }
        int safeTimeout = Math.max(timeoutSeconds, MIN_TIMEOUT_SECONDS);
        TextModelCallRequestDTO request = textModelCallRequest(profile, systemPrompt, userPrompt, temperature, maxTokens, safeTimeout, stream)
                .withWebSearch(webSearch);
        AtomicReference<TextModelCallEvidenceDTO> evidence = new AtomicReference<>();
        long startedAt = System.nanoTime();
        String failureReason = "";
        String status = STATUS_FAILED;
        try {
            TextModelCallResultDTO result = network.call(checked, () -> stream
                    ? textModelClient.streamText(request, chunkConsumer, evidence::set)
                    : textModelClient.invokeText(request, evidence::set));
            evidence.set(result.evidence());
            String reply = stream ? result.reply() : ModelProfilePayloads.text(result.reply()).strip();
            if (reply == null || reply.isBlank()) {
                failureReason = FAILURE_EMPTY_REPLY;
                throw new BusinessException(Code.TEXT_MODEL_NO_CONTENT);
            }
            status = STATUS_SUCCEEDED;
            return new TextModelInvocationDTO(result.protocol(), reply, result.evidence(), result.webSearch());
        } catch (BusinessException ex) {
            if (failureReason.isEmpty()) {
                failureReason = String.valueOf(ex.getCodeInt());
            }
            throw ex;
        } catch (RuntimeException ex) {
            failureReason = String.valueOf(Code.TEXT_MODEL_REQUEST_FAILED.getCode());
            throw ex;
        } finally {
            recordTextModelRuntimeAudit(checked, role, profile, request.protocol(), stream, status,
                    elapsedMillis(startedAt), maxTokens, safeTimeout, failureReason, evidence.get());
        }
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
        try {
            recordTextModelRuntimeAudit(requireContext(defaultContext(user), false), role, profile, protocol, stream,
                    status, latencyMs, maxTokens, timeoutSeconds, failureReason, null);
        } catch (Exception ignored) {
            log.warn("Text model audit context unavailable");
        }
    }

    private void recordTextModelRuntimeAudit(WorkspaceRequestContext context, String role, ObjectNode profile,
                                              String protocol, boolean stream, String status, int latencyMs,
                                              int maxTokens, int timeoutSeconds, String failureReason,
                                              TextModelCallEvidenceDTO evidence) {
        if (auditLogService == null) {
            return;
        }
        try {
            ObjectNode summary = textModelRuntimeAuditSummary(role, profile, protocol, stream, status,
                    latencyMs, maxTokens, timeoutSeconds, failureReason);
            if (evidence != null) {
                summary.set("evidence", JsonPayloads.toJsonNode(evidence));
            }
            auditLogService.recordWorkspaceActionResult(
                    context,
                    AUDIT_RESOURCE,
                    UNSPECIFIED_RESOURCE_ID,
                    AUDIT_ACTION,
                    stream ? "streaming" : "requesting",
                    ModelProfilePayloads.blankDefault(status, STATUS_FAILED),
                    ModelProfilePayloads.blankDefault(status, STATUS_FAILED),
                    auditResultCode(status, failureReason),
                    summary
            );
        } catch (Exception ignored) {
            // 旧 Runtime 审计仍是尽力写入，不能被用作可靠账本或失败后重试模型的依据。
            log.warn("Text model audit write failed");
        }
    }

    private String auditResultCode(String status, String failureReason) {
        if (STATUS_SUCCEEDED.equals(status)) {
            return String.valueOf(Code.SUCCESS.getCode());
        }
        if (FAILURE_EMPTY_REPLY.equals(failureReason)) {
            return String.valueOf(Code.TEXT_MODEL_NO_CONTENT.getCode());
        }
        String reason = ModelProfilePayloads.text(failureReason);
        return reason.matches("[0-9]+") ? reason : String.valueOf(Code.TEXT_MODEL_REQUEST_FAILED.getCode());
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
        return (int) Math.min((System.nanoTime() - startedAt) / NANOS_PER_MILLISECOND, Integer.MAX_VALUE);
    }

    private String safeAuditMessage(String message) {
        String text = ModelProfilePayloads.text(message);
        if (text.isBlank()) {
            return "";
        }
        String masked = text
                .replaceAll("sk-[A-Za-z0-9_\\-]{8,}", "sk-***")
                .replaceAll("(?i)(api[_-]?key|authorization|token|secret)\\s*[:=]\\s*[^\\s,;]+", "$1=***");
        return masked.length() <= MAX_AUDIT_MESSAGE_LENGTH ? masked : masked.substring(0, MAX_AUDIT_MESSAGE_LENGTH);
    }

    private WorkspaceRequestContext defaultContext(UserRefDTO user) {
        if (user == null || user.userId() == null) {
            throw new BusinessException(Code.USER_NOT_FOUND);
        }
        WorkspaceShellDTO workspace = workspaceService.findDefaultWorkspaceShell(user.userId());
        if (workspace == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        return WorkspaceRequestContext.builder()
                .workspaceId(workspace.id())
                .operatorUserId(user.userId())
                .requestSource(REQUEST_SOURCE)
                .build();
    }

    // 角色和权限重新读取数据库；不将旧默认空间初始化方法作为运行时鉴权。
    private WorkspaceRequestContext requireContext(WorkspaceRequestContext context, boolean invoking) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        WorkspaceMemberRefDTO member = invoking
                ? workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_WRITE)
                : workspaceService.requireWorkspaceMember(context.getWorkspaceId(), context.getOperatorUserId());
        return context.toBuilder()
                .actor(RequestActor.builder().userId(context.getOperatorUserId()).build())
                .memberRole(member.role())
                .permissions(WorkspaceRoleEnum.fromValue(member.role()).orElseThrow().getPermissions().stream()
                        .map(WorkspacePermissionEnum::getValue).toList())
                .traceId(context.getTraceId() == null || context.getTraceId().isBlank() ? UUID.randomUUID().toString() : context.getTraceId())
                .build();
    }
}
