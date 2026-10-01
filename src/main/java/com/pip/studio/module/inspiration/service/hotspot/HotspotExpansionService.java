package com.pip.studio.module.inspiration.service.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotCacheStatusEnum;
import com.pip.studio.common.enums.HotspotExpansionStatusEnum;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.enums.HotspotRateLimitReasonEnum;
import com.pip.studio.common.enums.HotspotTrendStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.ai.service.TextModelRuntimeService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.model.dto.EvidenceContext;
import com.pip.studio.module.inspiration.model.dto.HotspotSourceContext;
import com.pip.studio.module.inspiration.model.dto.HotspotAdoptionSelectionDTO;
import com.pip.studio.module.inspiration.model.form.HotspotExpansionGenerateForm;
import com.pip.studio.module.inspiration.model.form.HotspotExpansionListForm;
import com.pip.studio.module.inspiration.model.form.HotspotExpansionSelectForm;
import com.pip.studio.module.inspiration.model.vo.HotspotExpansionCreatePayloadVO;
import com.pip.studio.module.inspiration.model.vo.HotspotExpansionItemVO;
import com.pip.studio.module.inspiration.model.vo.HotspotExpansionVO;
import com.pip.studio.module.inspiration.model.vo.HotspotItemVO;
import com.pip.studio.module.inspiration.service.ops.HotspotRateLimitService;
import com.pip.studio.module.inspiration.service.content.ContentEvidenceResolver;
import com.pip.studio.module.inspiration.service.content.OriginalContentFetchService;
import com.pip.studio.module.inspiration.service.ops.HotspotUtcTimeCodec;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 热点个性化拓展服务，负责提交拓展任务、维护 Redis session，并生成进入创作的选题引用参数。
 */
@Service
public class HotspotExpansionService {

    // 热点拓展临时状态序列化使用的 JSON Mapper。
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    /**
     * 拓展 Job 类型。
     */
    public static final String JOB_TYPE_HOTSPOT_EXPANSION_GENERATE = HotspotJobTypeEnum.EXPANSION_GENERATE.getValue();
    /**
     * 拓展 Command 类型。
     */
    private static final String COMMAND_TYPE_HOTSPOT_EXPANSION_GENERATE = "inspiration.hotspot_expansion.generate";
    /**
     * 拓展请求来源类型。
     */
    private static final String SOURCE_TYPE_HOTSPOT_EXPANSION = "hotspot_expansion";
    /**
     * 默认生成选题数量。
     */
    private static final int DEFAULT_ANGLE_COUNT = 6;
    /**
     * 最少生成选题数量。
     */
    private static final int MIN_ANGLE_COUNT = 6;
    /**
     * 最大生成选题数量。
     */
    private static final int MAX_ANGLE_COUNT = 12;
    /**
     * 拓展模型调用温度。
     */
    private static final double EXPANSION_TEMPERATURE = 0.4D;
    /**
     * 拓展模型最大输出 token 数。
     */
    private static final int EXPANSION_MAX_TOKENS = 1800;
    /**
     * 拓展模型超时时间，单位秒。
     */
    private static final int EXPANSION_TIMEOUT_SECONDS = 90;
    /**
     * 拓展 Job 超时时间，单位秒。
     */
    private static final int EXPANSION_JOB_TIMEOUT_SECONDS = 300;
    private final TbHotspotItemMapper itemMapper;
    private final HotspotSourceContextQueryService sourceContextQueryService;
    private final PlatformAccountService platformAccountService;
    private final CommandService commandService;
    private final JobService jobService;
    private final HotspotExpansionSessionService expansionSessionService;
    private final HotspotRateLimitService rateLimitService;
    private final HotspotItemIdentityService itemIdentityService;
    private final ContentEvidenceResolver contentEvidenceResolver;
    private final OriginalContentFetchService originalContentFetchService;
    private final HotspotExpansionPreferenceSnapshotService preferenceSnapshotService;
    private final HotspotExpansionPromptBuilder promptBuilder;
    private final WorkspaceContextService workspaceContextService;
    private final ObjectProvider<TextModelRuntimeService> textModelRuntimeServiceProvider;
    private final HotspotExpansionResultParser resultParser = new HotspotExpansionResultParser();

    @Autowired
    public HotspotExpansionService(
            TbHotspotItemMapper itemMapper,
            HotspotSourceContextQueryService sourceContextQueryService,
            PlatformAccountService platformAccountService,
            CommandService commandService,
            JobService jobService,
            HotspotExpansionSessionService expansionSessionService,
            HotspotRateLimitService rateLimitService,
            HotspotItemIdentityService itemIdentityService,
            ContentEvidenceResolver contentEvidenceResolver,
            OriginalContentFetchService originalContentFetchService,
            HotspotExpansionPreferenceSnapshotService preferenceSnapshotService,
            HotspotExpansionPromptBuilder promptBuilder,
            WorkspaceContextService workspaceContextService,
            ObjectProvider<TextModelRuntimeService> textModelRuntimeServiceProvider
    ) {
        this.itemMapper = itemMapper;
        this.sourceContextQueryService = sourceContextQueryService;
        this.platformAccountService = platformAccountService;
        this.commandService = commandService;
        this.jobService = jobService;
        this.expansionSessionService = expansionSessionService;
        this.rateLimitService = rateLimitService;
        this.itemIdentityService = itemIdentityService;
        this.contentEvidenceResolver = contentEvidenceResolver;
        this.originalContentFetchService = originalContentFetchService;
        this.preferenceSnapshotService = preferenceSnapshotService;
        this.promptBuilder = promptBuilder;
        this.workspaceContextService = workspaceContextService;
        this.textModelRuntimeServiceProvider = textModelRuntimeServiceProvider;
    }

    /**
     * 查询当前用户针对某条热点的历史拓展结果。
     *
     * @param context 当前工作空间上下文
     * @param user    当前用户
     * @param itemId  热点条目 ID
     * @return 拓展结果列表
     */
    public List<HotspotExpansionVO> listExpansions(WorkspaceRequestContext context, UserRefDTO user, Long itemId) {
        WorkspaceRequestContext safeContext = requireContext(context, WorkspacePermissionEnum.CONTENT_READ);
        requireUser(safeContext, user);
        if (itemId == null || itemId <= 0) {
            throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        }
        return List.of();
    }

    /**
     * 查询当前用户针对某条热点的历史拓展结果，支持用户侧稳定业务身份解析。
     *
     * @param context 当前工作空间上下文
     * @param user    当前用户
     * @param form    查询参数
     * @return 拓展结果列表
     */
    public List<HotspotExpansionVO> listExpansions(WorkspaceRequestContext context, UserRefDTO user, HotspotExpansionListForm form) {
        HotspotExpansionListForm request = form == null ? new HotspotExpansionListForm() : form;
        TbHotspotItem item = itemIdentityService.resolveRequired(
                request.getItemId(),
                request.getHotspotKey(),
                request.getChannelKey(),
                request.getUrl()
        );
        return listExpansions(context, user, item.getId());
    }

    /**
     * 查询当前用户的一次 Redis 热点发散 session。该方法只读取 Redis 和热点轻量索引，不固化临时 AI 输出。
     *
     * @param context   当前工作空间上下文
     * @param user      当前用户
     * @param sessionId 发散 session ID
     * @return 发散 session 响应
     */
    public HotspotExpansionVO sessionExpansion(WorkspaceRequestContext context, UserRefDTO user, String sessionId) {
        WorkspaceRequestContext safeContext = requireContext(context, WorkspacePermissionEnum.CONTENT_READ);
        UserRefDTO safeUser = requireUser(safeContext, user);
        HotspotExpansionSessionService.ExpansionSessionPayload session = expansionSessionService.require(
                safeContext.getWorkspaceId(),
                safeUser.userId(),
                sessionId
        );
        return toSessionVO(session, requireItem(session.itemId()));
    }

    /**
     * 提交热点个性化拓展生成任务。该方法只创建 Command、Job 和 Redis session，不把未选择的临时结果写入 PostgreSQL。
     *
     * @param context 当前工作空间上下文
     * @param user    当前用户
     * @param form    生成请求
     * @return 拓展任务响应
     */
    @Transactional(rollbackFor = Exception.class)
    public HotspotExpansionVO submitGeneration(WorkspaceRequestContext context, UserRefDTO user, HotspotExpansionGenerateForm form) {
        WorkspaceRequestContext safeContext = requireContext(context, WorkspacePermissionEnum.CONTENT_WRITE);
        UserRefDTO safeUser = requireUser(safeContext, user);
        HotspotExpansionGenerateForm request = form == null ? new HotspotExpansionGenerateForm() : form;
        TbHotspotItem item = itemIdentityService.resolveRequired(
                request.getItemId(),
                request.getHotspotKey(),
                request.getChannelKey(),
                request.getUrl()
        );
        HotspotSourceContext sourceContext = sourceContext(item);
        PlatformAccountShellDTO account = resolveAccount(safeContext, request.getTargetAccountId());
        String targetPlatformKey = targetPlatformKey(request, account, safeContext, sourceContext);
        int angleCount = angleCount(request.getAngleCount());
        String hotspotRateLimitKey = hotspotRateLimitKey(item);
        String sessionId = expansionSessionService.newSessionId();
        HotspotRateLimitService.ExpansionRateLimitResult rateLimit = rateLimitService == null
                ? null
                : rateLimitService.reserveExpansion(safeContext.getWorkspaceId(), safeUser.userId(), hotspotRateLimitKey, sessionId);
        if (rateLimit != null && !rateLimit.allowed()) {
            return rateLimitedExpansionVO(item, targetPlatformKey, rateLimit);
        }
        try {
            String traceId = firstNotBlank(safeContext.getTraceId(), UUID.randomUUID().toString());
            WorkspaceRequestContext jobContext = safeContext.toBuilder()
                    .requestSource(JsonPayloads.blankDefault(safeContext.getRequestSource(), "web"))
                    .activePlatformAccountId(request.getTargetAccountId())
                    .activePlatformKey(targetPlatformKey)
                    .traceId(traceId)
                    .build();
            ExpansionRequestState expansion = new ExpansionRequestState(
                    safeContext.getWorkspaceId(),
                    safeUser.userId(),
                    item.getId(),
                    request.getTargetAccountId(),
                    targetPlatformKey,
                    firstNotBlank(request.getContentForm(), "图文"),
                    preferenceSnapshotService.personaSnapshot(account, targetPlatformKey),
                    preferenceSnapshotService.preferenceSnapshot(
                            safeContext,
                            safeUser,
                            request.getTargetAccountId(),
                            targetPlatformKey,
                            angleCount
                    ),
                    requestJson(request, item, sourceContext, angleCount, targetPlatformKey)
            );

            CommandRefDTO command = commandService.createCommandRef(jobContext, expansionCommandForm(jobContext, sessionId, expansion, item, angleCount));
            JobRefDTO job = jobService.createJobRef(jobContext, expansionJobForm(jobContext, command, sessionId, expansion, angleCount));
            HotspotExpansionSessionService.ExpansionSessionPayload session = new HotspotExpansionSessionService.ExpansionSessionPayload(
                    sessionId,
                    expansion.workspaceId(),
                    expansion.userId(),
                    expansion.itemId(),
                    expansion.targetAccountId(),
                    expansion.targetPlatformKey(),
                    expansion.contentForm(),
                    expansion.personaSnapshotJson(),
                    expansion.preferenceSnapshotJson(),
                    expansion.requestJson(),
                    HotspotExpansionStatusEnum.QUEUED.getValue(),
                    command == null ? null : command.commandId(),
                    job == null ? null : job.jobId(),
                    LocalDateTime.now().toString(),
                    expansionSessionService.defaultExpiresAt(),
                    "",
                    "",
                    List.of()
            );
            expansionSessionService.save(session);
            if (rateLimitService != null) {
                rateLimitService.bindExpansionSession(safeContext.getWorkspaceId(), safeUser.userId(), hotspotRateLimitKey, sessionId);
            }
            return toSessionVO(session, item);
        } catch (RuntimeException ex) {
            releaseGenerationSlot(safeContext.getWorkspaceId());
            throw ex;
        }
    }

    /**
     * 执行已提交的热点拓展生成任务，调用文本模型并把临时选题包写入 Redis session。
     *
     * @param context     由实际 Job 行构造的空间、操作者及 trace 上下文，不读取 HTTP 默认空间
     * @param jobId       已认领 Job ID，必须与 session 所属 Job 一致
     * @param sessionId   发散 session ID
     * @return 生成完成后的拓展响应
     */
    public HotspotExpansionVO executeGeneration(WorkspaceRequestContext context, Long jobId, String sessionId) {
        WorkspaceRequestContext safeContext = requireContext(context, WorkspacePermissionEnum.CONTENT_WRITE);
        Long workspaceId = safeContext.getWorkspaceId();
        Long userId = safeContext.getOperatorUserId();
        HotspotExpansionSessionService.ExpansionSessionPayload session = expansionSessionService.require(workspaceId, userId, sessionId);
        if (!userId.equals(session.userId()) || !workspaceId.equals(session.workspaceId())
                || jobId == null || !jobId.equals(session.jobId())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        if (HotspotExpansionStatusEnum.isCompleted(session.generationStatus())) {
            return toSessionVO(session, requireItem(session.itemId()));
        }
        try {
            TbHotspotItem item = requireItem(session.itemId());
            resolveAccount(safeContext, session.targetAccountId());
            EvidenceContext evidence = contentEvidenceResolver.resolve(item);
            TextModelRuntimeService textModelRuntimeService = textModelRuntimeService();
            HotspotSourceContext sourceContext = sourceContext(item);
            String reply = textModelRuntimeService.invokeText(
                    safeContext,
                    TextModelRuntimeService.ROLE_STRATEGY,
                    promptBuilder.systemPrompt(),
                    promptBuilder.userPrompt(
                            item,
                            sourceContext,
                            session.targetPlatformKey(),
                            session.contentForm(),
                            requestedAngleCount(session.requestJson()),
                            session.personaSnapshotJson(),
                            session.preferenceSnapshotJson(),
                            evidence
                    ),
                    EXPANSION_TEMPERATURE,
                    EXPANSION_MAX_TOKENS,
                    EXPANSION_TIMEOUT_SECONDS
            ).reply();
            List<HotspotExpansionSessionService.ExpansionSessionItemPayload> sessionItems = resultParser.parse(
                    reply,
                    item,
                    session.targetPlatformKey(),
                    session.contentForm(),
                    requestedAngleCount(session.requestJson()),
                    primaryUrl(sourceContext)
            );
            HotspotExpansionSessionService.ExpansionSessionPayload completed = updateSession(
                    session,
                    HotspotExpansionStatusEnum.COMPLETED.getValue(),
                    "",
                    "",
                    sessionItems
            );
            expansionSessionService.save(completed);
            return toSessionVO(completed, item);
        } catch (BusinessException ex) {
            markGenerationFailed(workspaceId, userId, sessionId, String.valueOf(ex.getCodeInt()), ex.getMessage());
            throw ex;
        } catch (Exception ex) {
            markGenerationFailed(workspaceId, userId, sessionId, String.valueOf(Code.TEXT_MODEL_NO_CONTENT.getCode()), JsonPayloads.valueOrEmpty(ex.getMessage()));
            throw new BusinessException(Code.TEXT_MODEL_NO_CONTENT);
        }
    }

    /**
     * 选择一个热点拓展选题包并返回选题引用参数。
     *
     * @param context 当前工作空间上下文
     * @param user    当前用户
     * @param form    选择请求
     * @return 选题引用参数
     */
    @Transactional(rollbackFor = Exception.class)
    public HotspotExpansionCreatePayloadVO selectExpansionItem(WorkspaceRequestContext context, UserRefDTO user, HotspotExpansionSelectForm form) {
        WorkspaceRequestContext safeContext = requireContext(context, WorkspacePermissionEnum.CONTENT_WRITE);
        UserRefDTO safeUser = requireUser(safeContext, user);
        if (form == null || clean(form.getSessionId()).isBlank()) {
            throw new BusinessException(Code.HOTSPOT_EXPANSION_INVALID);
        }
        return selectSessionExpansionItem(safeContext, safeUser, form);
    }

    /**
     * 采用前复核本人会话、完整候选及原始来源；不保存未采用候选或启动模型。
     *
     * @param context 当前空间和操作者
     * @param sessionId 发散会话 ID
     * @param candidateId 本次选中的候选 ID
     * @return 当前可读来源与选中方向的服务端快照
     */
    public HotspotAdoptionSelectionDTO adoptionCandidate(WorkspaceRequestContext context,
            String sessionId, Long candidateId) {
        var safe = requireContext(context, WorkspacePermissionEnum.CONTENT_WRITE);
        if (candidateId == null || candidateId <= 0) {
            throw new BusinessException(Code.HOTSPOT_EXPANSION_INVALID);
        }
        var session = expansionSessionService.require(safe.getWorkspaceId(), safe.getOperatorUserId(), sessionId);
        if (!HotspotExpansionStatusEnum.isCompleted(session.generationStatus())) {
            throw new BusinessException(Code.HOTSPOT_EXPANSION_INVALID);
        }
        var selected = safeList(session.items()).stream()
                .filter(item -> candidateId.equals(item.sessionItemId())).findFirst()
                .orElseThrow(() -> new BusinessException(Code.HOTSPOT_EXPANSION_NOT_FOUND));
        var source = adoptionSource(safe, session.itemId());
        return new HotspotAdoptionSelectionDTO(source.hotspotItemId(), source.channelItemId(),
                source.sourceTitle(), sessionId, candidateId, selected.topicTitle(), selected.coreViewpoint(),
                List.copyOf(safeList(selected.outline())), List.copyOf(safeList(selected.referenceLinks())),
                List.copyOf(safeList(selected.riskTips())), selected.targetAudience(), selected.angleType());
    }

    /**
     * 不发散时直采原始热点来源；仍核实当前成员可读性，不创建空 Job。
     *
     * @param context 当前空间和操作者
     * @param hotspotItemId 已存在的归一热点
     * @return 来源身份快照
     */
    public HotspotAdoptionSelectionDTO adoptionSource(WorkspaceRequestContext context, Long hotspotItemId) {
        var safe = requireContext(context, WorkspacePermissionEnum.CONTENT_WRITE);
        var item = requireItem(hotspotItemId);
        // 直采只把用户选择的归一热点交给 content；渠道事实由读取服务按热点关系解析。
        var source = originalContentFetchService.creationReference(safe, item.getId(), null);
        return new HotspotAdoptionSelectionDTO(item.getId(), source.channelItemId(), source.title(),
                null, null, null, null, List.of(), List.of(), List.of(), null, null);
    }

    private HotspotExpansionCreatePayloadVO selectSessionExpansionItem(WorkspaceRequestContext context, UserRefDTO user, HotspotExpansionSelectForm form) {
        if (form.getSessionItemId() == null || form.getSessionItemId() <= 0) {
            throw new BusinessException(Code.HOTSPOT_EXPANSION_INVALID);
        }
        HotspotExpansionSessionService.ExpansionSessionPayload session = expansionSessionService.require(
                context.getWorkspaceId(),
                user.userId(),
                form.getSessionId()
        );
        if (!HotspotExpansionStatusEnum.isCompleted(session.generationStatus())) {
            throw new BusinessException(Code.HOTSPOT_EXPANSION_INVALID);
        }
        HotspotExpansionSessionService.ExpansionSessionItemPayload selected = safeList(session.items()).stream()
                .filter(item -> form.getSessionItemId().equals(item.sessionItemId()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(Code.HOTSPOT_EXPANSION_NOT_FOUND));
        return sessionCreatePayload(selected, session);
    }

    /**
     * 记录 Redis session 拓展生成失败状态。
     *
     * @param workspaceId  工作空间 ID
     * @param userId       用户 ID
     * @param sessionId    session ID
     * @param errorCode    错误码
     * @param errorMessage 错误信息
     */
    public void markGenerationFailed(Long workspaceId, Long userId, String sessionId, String errorCode, String errorMessage) {
        HotspotExpansionSessionService.ExpansionSessionPayload session = expansionSessionService.require(workspaceId, userId, sessionId);
        expansionSessionService.save(updateSession(
                session,
                HotspotExpansionStatusEnum.FAILED.getValue(),
                limit(errorCode, 64),
                limit(errorMessage, 500),
                safeList(session.items())
        ));
    }

    /**
     * 释放 Workspace 热点发散生成并发槽位。Job 完成、失败或提交阶段异常时调用。
     *
     * @param workspaceId Workspace ID
     */
    public void releaseGenerationSlot(Long workspaceId) {
        if (rateLimitService != null) {
            rateLimitService.releaseExpansionWorkspaceSlot(workspaceId);
        }
    }

    private HotspotExpansionVO toSessionVO(HotspotExpansionSessionService.ExpansionSessionPayload session, TbHotspotItem item) {
        if (session == null) {
            return null;
        }
        return HotspotExpansionVO.builder()
                .sessionId(session.sessionId())
                .generationStatus(HotspotExpansionStatusEnum.normalizeOrDefault(session.generationStatus(), HotspotExpansionStatusEnum.FAILED.getValue()))
                .status(HotspotExpansionStatusEnum.normalizeOrDefault(session.generationStatus(), HotspotExpansionStatusEnum.FAILED.getValue()))
                .commandId(session.commandId())
                .jobId(session.jobId())
                .expiresAt(JsonPayloads.valueOrEmpty(session.expiresAt()))
                .cacheStatus(HotspotCacheStatusEnum.SESSION.getValue())
                .hotspot(toHotspotItemVO(item))
                .context(contextSnapshot(
                        session.personaSnapshotJson(),
                        session.preferenceSnapshotJson(),
                        session.requestJson()
                ))
                .items(safeList(session.items()).stream().map(option -> toSessionItemVO(option, session)).toList())
                .errorCode(JsonPayloads.valueOrEmpty(session.errorCode()))
                .errorMessage(JsonPayloads.valueOrEmpty(session.errorMessage()))
                .rateLimited(false)
                .cooldownSeconds(0)
                .retryAfterAt("")
                .quotaStatus("ok")
                .build();
    }

    private HotspotExpansionVO rateLimitedExpansionVO(
            TbHotspotItem item,
            String targetPlatformKey,
            HotspotRateLimitService.ExpansionRateLimitResult rateLimit
    ) {
        return HotspotExpansionVO.builder()
                .sessionId(JsonPayloads.valueOrEmpty(rateLimit.existingSessionId()))
                .generationStatus(HotspotExpansionStatusEnum.RATE_LIMITED.getValue())
                .status(HotspotExpansionStatusEnum.RATE_LIMITED.getValue())
                .commandId(null)
                .jobId(null)
                .expiresAt("")
                .cacheStatus(HotspotCacheStatusEnum.RATE_LIMITED.getValue())
                .hotspot(toHotspotItemVO(item))
                .context(rateLimitedContext(targetPlatformKey, rateLimit.reason()))
                .items(List.of())
                .errorCode("")
                .errorMessage("")
                .rateLimited(true)
                .cooldownSeconds(rateLimit.cooldownSeconds())
                .retryAfterAt(rateLimit.retryAfterAt())
                .quotaStatus(HotspotRateLimitReasonEnum.isWorkspaceGenerationConcurrency(rateLimit.reason()) ? "busy" : "cooldown")
                .build();
    }

    private ObjectNode rateLimitedContext(String targetPlatformKey) {
        return rateLimitedContext(targetPlatformKey, HotspotRateLimitReasonEnum.SAME_HOTSPOT_COOLDOWN.getValue());
    }

    private ObjectNode rateLimitedContext(String targetPlatformKey, String reason) {
        ObjectNode root = OBJECT_MAPPER.createObjectNode();
        root.put("targetPlatformKey", JsonPayloads.valueOrEmpty(targetPlatformKey));
        root.put(
                "rateLimitReason",
                HotspotRateLimitReasonEnum.normalizeOrDefault(reason, HotspotRateLimitReasonEnum.SAME_HOTSPOT_COOLDOWN.getValue())
        );
        return root;
    }

    private HotspotExpansionItemVO toSessionItemVO(
            HotspotExpansionSessionService.ExpansionSessionItemPayload row,
            HotspotExpansionSessionService.ExpansionSessionPayload session
    ) {
        return HotspotExpansionItemVO.builder()
                .id(row.sessionItemId())
                .sessionItemId(row.sessionItemId())
                .topicTitle(JsonPayloads.valueOrEmpty(row.topicTitle()))
                .angleType(JsonPayloads.valueOrEmpty(row.angleType()))
                .recommendedPlatformKey(JsonPayloads.valueOrEmpty(row.recommendedPlatformKey()))
                .contentForm(JsonPayloads.valueOrEmpty(row.contentForm()))
                .targetAudience(JsonPayloads.valueOrEmpty(row.targetAudience()))
                .coreViewpoint(JsonPayloads.valueOrEmpty(row.coreViewpoint()))
                .outline(safeList(row.outline()))
                .reference(referenceObject(safeList(row.referenceLinks())))
                .riskTips(safeList(row.riskTips()))
                .createPayload(sessionCreatePayload(row, session))
                .sortWeight(row.sortWeight())
                .selected(false)
                .build();
    }

    private HotspotExpansionCreatePayloadVO sessionCreatePayload(
            HotspotExpansionSessionService.ExpansionSessionItemPayload row,
            HotspotExpansionSessionService.ExpansionSessionPayload session
    ) {
        return HotspotExpansionCreatePayloadVO.builder()
                .sourceType(SOURCE_TYPE_HOTSPOT_EXPANSION)
                .hotspotItemId(session.itemId())
                .title(JsonPayloads.valueOrEmpty(row.topicTitle()))
                .contentForm(JsonPayloads.valueOrEmpty(row.contentForm()))
                .outline(safeList(row.outline()))
                .coreViewpoint(JsonPayloads.valueOrEmpty(row.coreViewpoint()))
                .referenceLinks(safeList(row.referenceLinks()))
                .riskTips(safeList(row.riskTips()))
                .targetAccountId(session.targetAccountId())
                .targetPlatformKey(JsonPayloads.valueOrEmpty(session.targetPlatformKey()))
                .build();
    }

    private HotspotExpansionSessionService.ExpansionSessionPayload updateSession(
            HotspotExpansionSessionService.ExpansionSessionPayload session,
            String status,
            String errorCode,
            String errorMessage,
            List<HotspotExpansionSessionService.ExpansionSessionItemPayload> items
    ) {
        return new HotspotExpansionSessionService.ExpansionSessionPayload(
                session.sessionId(),
                session.workspaceId(),
                session.userId(),
                session.itemId(),
                session.targetAccountId(),
                session.targetPlatformKey(),
                session.contentForm(),
                session.personaSnapshotJson(),
                session.preferenceSnapshotJson(),
                session.requestJson(),
                status,
                session.commandId(),
                session.jobId(),
                session.createdAt(),
                session.expiresAt(),
                errorCode,
                errorMessage,
                safeList(items)
        );
    }

    private CommandCreateForm expansionCommandForm(WorkspaceRequestContext context, String sessionId, ExpansionRequestState expansion, TbHotspotItem item, int angleCount) {
        ObjectNode requestJson = OBJECT_MAPPER.createObjectNode();
        requestJson.put("action", "generateHotspotExpansion");
        requestJson.put("workspaceId", context.getWorkspaceId());
        requestJson.put("userId", context.getOperatorUserId());
        requestJson.put("itemId", item.getId());
        requestJson.put("sessionId", sessionId);
        requestJson.put("targetPlatformKey", JsonPayloads.valueOrEmpty(expansion.targetPlatformKey()));
        requestJson.put("angleCount", angleCount);

        ObjectNode metaJson = OBJECT_MAPPER.createObjectNode();
        metaJson.put("commandEntry", "/inspiration/hotspot/expansion/generate");
        metaJson.put("businessModule", "inspiration");
        metaJson.put("businessUseCase", "hotspot.expansion.generate");

        CommandCreateForm request = new CommandCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setActivePlatformAccountId(expansion.targetAccountId());
        request.setCommandType(COMMAND_TYPE_HOTSPOT_EXPANSION_GENERATE);
        request.setCommandSource(JsonPayloads.blankDefault(context.getRequestSource(), "web"));
        request.setIdempotencyKey(expansionKey(expansion));
        request.setRiskLevel("normal");
        request.setRequiresConfirmation(false);
        request.setRequestJson(requestJson.toString());
        request.setPolicySnapshotJson("{}");
        request.setMetaJson(metaJson.toString());
        return request;
    }

    private JobCreateForm expansionJobForm(WorkspaceRequestContext context, CommandRefDTO command, String sessionId, ExpansionRequestState expansion, int angleCount) {
        ObjectNode inputJson = OBJECT_MAPPER.createObjectNode();
        inputJson.put("action", "generateHotspotExpansion");
        inputJson.put("workspace_id", context.getWorkspaceId());
        inputJson.put("user_id", context.getOperatorUserId());
        inputJson.put("session_id", sessionId);
        inputJson.put("item_id", expansion.itemId());
        inputJson.put("target_account_id", expansion.targetAccountId());
        inputJson.put("target_platform_key", JsonPayloads.valueOrEmpty(expansion.targetPlatformKey()));
        inputJson.put("angle_count", angleCount);

        JobCreateForm request = new JobCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setCommandId(command == null ? null : command.commandId());
        request.setAccountId(expansion.targetAccountId());
        request.setJobKey(expansionKey(expansion));
        request.setJobType(JOB_TYPE_HOTSPOT_EXPANSION_GENERATE);
        request.setInputJson(inputJson.toString());
        request.setMessage("热点拓展任务已提交");
        request.setTimeoutSeconds(EXPANSION_JOB_TIMEOUT_SECONDS);
        request.setMaxAttempts(1);
        return request;
    }

    private String expansionKey(ExpansionRequestState expansion) {
        return "hotspot-expansion:"
                + expansion.workspaceId()
                + ":"
                + expansion.userId()
                + ":"
                + expansion.itemId()
                + ":"
                + (expansion.targetAccountId() == null ? 0 : expansion.targetAccountId())
                + ":"
                + JsonPayloads.valueOrEmpty(expansion.targetPlatformKey());
    }

    private TbHotspotItem requireItem(Long itemId) {
        if (itemId == null || itemId <= 0) {
            throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        }
        TbHotspotItem item = itemMapper.selectById(itemId);
        if (item == null) {
            throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        }
        return item;
    }

    private HotspotSourceContext sourceContext(TbHotspotItem item) {
        if (sourceContextQueryService == null) {
            return HotspotSourceContext.empty();
        }
        HotspotSourceContext context = sourceContextQueryService.findPrimarySource(item);
        return context == null ? HotspotSourceContext.empty() : context;
    }

    private String primaryUrl(HotspotSourceContext sourceContext) {
        return firstNotBlank(
                sourceContext.canonicalUrl(),
                sourceContext.sourceUrl()
        );
    }

    private WorkspaceRequestContext requireContext(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        WorkspaceRequestContext checked = workspaceContextService.resolveExecution(
                context.getWorkspaceId(), context.getOperatorUserId(), context.getRequestSource(), context.getTraceId(), permission);
        return checked.toBuilder()
                .activePlatformAccountId(context.getActivePlatformAccountId())
                .activePlatformKey(context.getActivePlatformKey())
                .build();
    }

    private UserRefDTO requireUser(WorkspaceRequestContext context, UserRefDTO user) {
        if (user == null || user.userId() == null) {
            throw new BusinessException(Code.USER_NOT_FOUND);
        }
        if (!user.userId().equals(context.getOperatorUserId())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        return user;
    }

    private PlatformAccountShellDTO resolveAccount(WorkspaceRequestContext context, Long accountId) {
        if (accountId == null) {
            return null;
        }
        PlatformAccountShellDTO account = platformAccountService.shellForContext(context, accountId);
        if (account == null) {
            throw new BusinessException(Code.PLATFORM_ACCOUNT_NOT_FOUND);
        }
        return account;
    }

    private TextModelRuntimeService textModelRuntimeService() {
        TextModelRuntimeService service = textModelRuntimeServiceProvider == null ? null : textModelRuntimeServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BusinessException(Code.TEXT_MODEL_CONFIG_INVALID);
        }
        return service;
    }

    private String targetPlatformKey(
            HotspotExpansionGenerateForm request,
            PlatformAccountShellDTO account,
            WorkspaceRequestContext context,
            HotspotSourceContext sourceContext
    ) {
        return firstNotBlank(
                request.getTargetPlatformKey(),
                account == null ? "" : account.getPlatformKey(),
                context.getActivePlatformKey(),
                sourceContext.platformKey(),
                "wechat_mp"
        );
    }

    private String hotspotRateLimitKey(TbHotspotItem item) {
        HotspotSourceContext sourceContext = sourceContext(item);
        String raw = firstNotBlank(
                item == null ? "" : item.getItemFingerprint(),
                primaryUrl(sourceContext),
                item == null ? "" : item.getTitle(),
                item == null || item.getId() == null ? "" : String.valueOf(item.getId())
        );
        return raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "-").replaceAll("-+", "-");
    }

    private int angleCount(Integer value) {
        int count = value == null ? DEFAULT_ANGLE_COUNT : value;
        return Math.max(MIN_ANGLE_COUNT, Math.min(MAX_ANGLE_COUNT, count));
    }

    private int requestedAngleCount(String requestJson) {
        JsonNode request = JsonPayloads.parseJson(requestJson);
        return angleCount(JsonPayloads.intField(request, "angleCount"));
    }

    private String requestJson(
            HotspotExpansionGenerateForm request,
            TbHotspotItem item,
            HotspotSourceContext sourceContext,
            int angleCount,
            String targetPlatformKey
    ) {
        ObjectNode root = OBJECT_MAPPER.createObjectNode();
        root.put("itemId", item.getId());
        root.put("hotspotKey", firstNotBlank(request.getHotspotKey(), item.getHotspotKey(), item.getItemFingerprint()));
        root.put(
                "channelKey",
                firstNotBlank(
                        request.getChannelKey(),
                        sourceContext.channelKey()
                )
        );
        root.put("url", firstNotBlank(request.getUrl(), primaryUrl(sourceContext)));
        if (request.getTargetAccountId() == null) {
            root.putNull("targetAccountId");
        } else {
            root.put("targetAccountId", request.getTargetAccountId());
        }
        root.put("targetPlatformKey", targetPlatformKey);
        root.put("contentForm", firstNotBlank(request.getContentForm(), "图文"));
        root.put("angleCount", angleCount);
        root.put("force", Boolean.TRUE.equals(request.getForce()));
        return root.toString();
    }

    private JsonNode contextSnapshot(
            String personaSnapshotJson,
            String preferenceSnapshotJson,
            String requestJson
    ) {
        ObjectNode root = OBJECT_MAPPER.createObjectNode();
        root.set("persona", parseObject(personaSnapshotJson));
        root.set("preference", parseObject(preferenceSnapshotJson));
        root.set("request", parseObject(requestJson));
        return root;
    }

    private HotspotItemVO toHotspotItemVO(TbHotspotItem item) {
        if (item == null) {
            return null;
        }
        HotspotSourceContext sourceContext = sourceContext(item);
        String channelKey = clean(sourceContext.channelKey());
        String channelName = firstNotBlank(
                sourceContext.channelName(),
                channelKey
        );
        String platformKey = clean(sourceContext.platformKey());
        String platformName = firstNotBlank(
                sourceContext.platformName(),
                platformKey
        );
        String url = primaryUrl(sourceContext);
        String region = clean(sourceContext.regionOverride());
        String language = firstNotBlank(
                sourceContext.contentLanguage(),
                sourceContext.languageOverride()
        );
        Double heatScore = doubleValue(item.getHeatScore());
        return HotspotItemVO.builder()
                .id(item.getId())
                .hotspotKey(firstNotBlank(item.getHotspotKey(), item.getItemFingerprint()))
                .channelItemKey(sourceContext.channelItemKey())
                .title(JsonPayloads.valueOrEmpty(item.getTitle()))
                .translatedTitle(JsonPayloads.valueOrEmpty(item.getTitle()))
                .displayTitle(JsonPayloads.valueOrEmpty(item.getTitle()))
                .summary(JsonPayloads.valueOrEmpty(item.getSummary()))
                .source(channelName)
                .platformKey(platformKey)
                .platformName(platformName)
                .channelKey(channelKey)
                .channelName(channelName)
                .region(region)
                .language(language)
                .contentType(clean(sourceContext.platformType()))
                .regionLabel(region)
                .sourceHost(sourceHost(url))
                .url(url)
                .clickUrl(url)
                .mobileUrl(url)
                .imageUrl(firstNotBlank(
                        sourceContext.coverSourceUrl(),
                        sourceContext.coverStorageKey()
                ))
                .tags(List.of())
                .fitLabel("")
                .rawHeatText(sourceContext.currentRawHeatText())
                .rawHeatValue(doubleValue(sourceContext.currentRawHeatValue()))
                .rankNo(sourceContext.currentRankNo())
                .heatScore(heatScore)
                .sourceWeight(1D)
                .heatConfidence(1D)
                .heatReason("observation")
                .trendStatus(HotspotTrendStatusEnum.normalizeOrDefault(item.getTrendStatus(), HotspotTrendStatusEnum.UNKNOWN.getValue()))
                .channelCoverageCount(item.getChannelCoverageCount())
                .timeLabel(HotspotUtcTimeCodec.format(sourceContext.publishedTime()))
                .publishedAt(HotspotUtcTimeCodec.format(sourceContext.publishedTime()))
                .firstSeenAt(HotspotUtcTimeCodec.format(item.getFirstSeenTime()))
                .lastSeenAt(HotspotUtcTimeCodec.format(item.getLastSeenTime()))
                .build();
    }

    private Double doubleValue(BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }

    private String sourceHost(String url) {
        try {
            return clean(java.net.URI.create(clean(url)).getHost());
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private ObjectNode parseObject(String json) {
        JsonNode root = JsonPayloads.parseJson(json);
        return root != null && root.isObject() ? root.deepCopy() : OBJECT_MAPPER.createObjectNode();
    }

    private ObjectNode referenceObject(List<String> links) {
        ObjectNode root = OBJECT_MAPPER.createObjectNode();
        root.set("links", arrayNode(safeList(links)));
        return root;
    }

    private ArrayNode arrayNode(List<String> values) {
        ArrayNode result = OBJECT_MAPPER.createArrayNode();
        if (values != null) {
            for (String value : values) {
                String text = clean(value);
                if (!text.isBlank()) {
                    result.add(text);
                }
            }
        }
        return result;
    }

    private String limit(String value, int maxLength) {
        String text = clean(value);
        if (text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength);
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private String firstNotBlank(Object... values) {
        if (values == null) {
            return "";
        }
        for (Object value : values) {
            String text = JsonPayloads.text(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }

    private record ExpansionRequestState(
            Long workspaceId,
            Long userId,
            Long itemId,
            Long targetAccountId,
            String targetPlatformKey,
            String contentForm,
            String personaSnapshotJson,
            String preferenceSnapshotJson,
            String requestJson
    ) {
    }

}
