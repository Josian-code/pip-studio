package com.pip.studio.module.admin.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.POJONode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountReferenceService;
import com.pip.studio.module.admin.model.form.AdminHotspotIndustryCorrectionForm;
import com.pip.studio.module.admin.model.form.AdminHotspotChannelRecoveryForm;
import com.pip.studio.module.admin.model.form.AdminHotspotFailureReplayForm;
import com.pip.studio.module.admin.model.form.AdminHotspotParserPolicyForm;
import com.pip.studio.module.admin.model.form.AdminHotspotParserRollbackForm;
import com.pip.studio.module.admin.model.form.AdminInspirationNewsConfigProfileForm;
import com.pip.studio.module.admin.model.form.AdminInspirationNewsConfigRollbackForm;
import com.pip.studio.module.admin.model.form.AdminQueueSettingsForm;
import com.pip.studio.module.admin.model.form.AdminTaskRequeueForm;
import com.pip.studio.module.admin.model.vo.AdminChannelVO;
import com.pip.studio.module.admin.model.vo.AdminEventVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotAuditListVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotAuditVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotChannelRecoveryVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotFailureReplayVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotParserPolicyVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotParserRuntimeVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotSettingsVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotIndustryCorrectionVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotChannelListVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotChannelVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsConfigActionVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsConfigImpactPreviewVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsConfigProfileListVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsConfigProfileVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsPlatformItemListVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsPlatformItemVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsPlatformListVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsPlatformVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsPlatformRunListVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsPlatformRunVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsSettingsVO;
import com.pip.studio.module.admin.model.vo.AdminMetricsVO;
import com.pip.studio.module.admin.model.vo.AdminPayloadVO;
import com.pip.studio.module.admin.model.vo.AdminQueueSettingsVO;
import com.pip.studio.module.admin.model.vo.AdminQueueStatsVO;
import com.pip.studio.module.admin.model.vo.AdminTaskVO;
import com.pip.studio.module.admin.model.vo.AdminUserVO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.model.dto.JobTaskRowDTO;
import com.pip.studio.module.execution.model.dto.QueueSettingsSnapshot;
import com.pip.studio.module.execution.model.dto.QueueSettingsUpdate;
import com.pip.studio.module.execution.model.dto.QueueStatsSnapshot;
import com.pip.studio.module.execution.service.CommandReferenceService;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.external.hotspot.HotspotFeedParserRuntimeClient;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFeedParserRuntimeDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotItemIndustryCorrectionDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotItemIndustryCorrectionUpdate;
import com.pip.studio.module.inspiration.model.dto.HotspotFailureReplayDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminListDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminQuery;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelParserPolicyDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsConfigImpactPreviewDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsConfigProfileDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsConfigProfileUpdate;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformItemDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformItemListDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformListDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformQuery;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformRunDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformRunListDTO;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.model.vo.UserSessionVO;
import com.pip.studio.module.inspiration.service.industry.HotspotIndustryCorrectionService;
import com.pip.studio.module.inspiration.service.collect.HotspotFailureReplayService;
import com.pip.studio.module.inspiration.service.collect.HotspotRefreshOrchestrationService;
import com.pip.studio.module.execution.service.JobCenterService;
import com.pip.studio.module.user.service.UserReferenceService;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.inspiration.service.config.InspirationNewsConfigService;
import com.pip.studio.module.inspiration.service.channel.HotspotChannelParserPolicyService;
import com.pip.studio.module.inspiration.service.query.HotspotChannelGovernanceQueryService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * 系统管理服务，负责后台首页聚合、热点渠道和队列管理。
 */
@Service
@RequiredArgsConstructor
public class AdminService {

    /**
     * 管理后台 payload 转换器。
     */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    /**
     * 后台管理时间展示格式。
     */
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /**
     * 后台事件 SSE 连接超时时间。
     */
    private static final long SSE_TIMEOUT_MILLIS = TimeUnit.MINUTES.toMillis(30);
    /**
     * 后台事件轮询间隔。
     */
    private static final long POLL_INTERVAL_MILLIS = TimeUnit.SECONDS.toMillis(2);
    /**
     * 热点审计列表默认返回数量。
     */
    private static final int DEFAULT_HOTSPOT_AUDIT_LIMIT = 20;
    /**
     * 热点审计列表最大返回数量，避免后台一次拉取过多 Command 明细。
     */
    private static final int MAX_HOTSPOT_AUDIT_LIMIT = 100;
    /**
     * 热点审计请求摘要最大长度。
     */
    private static final int HOTSPOT_AUDIT_SUMMARY_MAX_LENGTH = 600;
    /**
     * 当前版本热点、RSS、采集记录和观测历史的统一保留天数。
     */
    private static final int HOTSPOT_RETENTION_PUBLIC_ITEM_DAYS = 7;
    /**
     * 管理后台热点审计可展示的 Command 类型。
     */
    private static final Set<String> HOTSPOT_AUDIT_COMMAND_TYPES = Set.of(
            "admin.inspiration.news.config.draft.save",
            "admin.inspiration.news.config.impact.preview",
            "admin.inspiration.news.config.publish",
            "admin.inspiration.news.config.rollback",
            "admin.inspiration.news.channel.parser_policy.update",
            "admin.inspiration.news.channel.parser_policy.rollback",
            "admin.correct_hotspot_item_industries",
            "inspiration.collect_hotspots",
            "inspiration.hotspot_expansion.generate"
    );
    /**
     * 灵感管理资讯选题基础配置草稿保存 Command 类型。
     */
    private static final String COMMAND_TYPE_INSPIRATION_NEWS_CONFIG_DRAFT_SAVE = "admin.inspiration.news.config.draft.save";
    /**
     * 灵感管理资讯选题基础配置影响预览 Command 类型。
     */
    private static final String COMMAND_TYPE_INSPIRATION_NEWS_CONFIG_IMPACT_PREVIEW = "admin.inspiration.news.config.impact.preview";
    /**
     * 灵感管理资讯选题基础配置发布 Command 类型。
     */
    private static final String COMMAND_TYPE_INSPIRATION_NEWS_CONFIG_PUBLISH = "admin.inspiration.news.config.publish";
    /**
     * 灵感管理资讯选题基础配置回滚 Command 类型。
     */
    private static final String COMMAND_TYPE_INSPIRATION_NEWS_CONFIG_ROLLBACK = "admin.inspiration.news.config.rollback";
    /**
     * 热点渠道 Feed 解析策略更新 Command 类型。
     */
    private static final String COMMAND_TYPE_HOTSPOT_PARSER_POLICY_UPDATE = "admin.inspiration.news.channel.parser_policy.update";
    /**
     * 热点渠道 Feed 解析策略回退 Command 类型。
     */
    private static final String COMMAND_TYPE_HOTSPOT_PARSER_POLICY_ROLLBACK = "admin.inspiration.news.channel.parser_policy.rollback";
    /**
     * 灵感管理资讯选题基础配置草稿保存入口。
     */
    private static final String ENTRY_INSPIRATION_NEWS_CONFIG_DRAFT_SAVE = "/admin/inspiration/news/config/draft";
    /**
     * 灵感管理资讯选题基础配置影响预览入口。
     */
    private static final String ENTRY_INSPIRATION_NEWS_CONFIG_IMPACT_PREVIEW = "/admin/inspiration/news/config/impact-preview";
    /**
     * 灵感管理资讯选题基础配置发布入口。
     */
    private static final String ENTRY_INSPIRATION_NEWS_CONFIG_PUBLISH = "/admin/inspiration/news/config/publish";
    /**
     * 灵感管理资讯选题基础配置回滚入口。
     */
    private static final String ENTRY_INSPIRATION_NEWS_CONFIG_ROLLBACK = "/admin/inspiration/news/config/rollback";
    /**
     * 热点渠道 Feed 解析策略更新入口。
     */
    private static final String ENTRY_HOTSPOT_PARSER_POLICY_UPDATE = "/admin/inspiration/news/channel/parser-policy";
    /**
     * 热点渠道 Feed 解析策略回退入口。
     */
    private static final String ENTRY_HOTSPOT_PARSER_POLICY_ROLLBACK = "/admin/inspiration/news/channel/parser-rollback";
    /**
     * 灵感管理资讯选题基础配置当前生效版本。
     */
    private static final String INSPIRATION_NEWS_SETTINGS_ACTIVE_VERSION = "news-settings-v1";
    /**
     * 灵感管理资讯选题基础配置当前生效状态。
     */
    private static final String INSPIRATION_NEWS_SETTINGS_STATUS = "published";
    /**
     * 当前热点热度算法版本，需与热点持久化和前台展示字段保持一致。
     */
    private static final String INSPIRATION_NEWS_HEAT_VERSION = "heat-v8";
    /**
     * 热点来源调度扫描默认周期，单位秒，对齐 HotspotGlobalRefreshSchedulerService scan-interval-ms 默认值。
     */
    private static final int INSPIRATION_NEWS_SOURCE_SCAN_INTERVAL_SECONDS = 60;
    /**
     * 热点渠道默认采集间隔，单位秒。
     */
    private static final int INSPIRATION_NEWS_SOURCE_DEFAULT_REFRESH_INTERVAL_SECONDS = 1800;
    /**
     * 单渠道默认榜单容量，单位条。
     */
    private static final int INSPIRATION_NEWS_SOURCE_TOP_N_DEFAULT = 30;
    /**
     * 单渠道首版最大榜单容量，单位条。
     */
    private static final int INSPIRATION_NEWS_SOURCE_TOP_N_MAX = 30;
    /**
     * 渠道人工权重最小值，10 表示 0.10 倍。
     */
    private static final int INSPIRATION_NEWS_SOURCE_WEIGHT_MIN = 10;
    /**
     * 渠道人工权重最大值，200 表示 2.00 倍。
     */
    private static final int INSPIRATION_NEWS_SOURCE_WEIGHT_MAX = 200;
    private final UserReferenceService userReferenceService;
    private final PlatformAccountReferenceService platformAccountReferenceService;
    private final UserService userService;
    private final HotspotIndustryCorrectionService hotspotIndustryCorrectionService;
    private final InspirationNewsConfigService inspirationNewsConfigService;
    private final HotspotChannelGovernanceQueryService hotspotChannelGovernanceQueryService;
    private final HotspotChannelParserPolicyService hotspotChannelParserPolicyService;
    private final HotspotRefreshOrchestrationService hotspotRefreshOrchestrationService;
    private final HotspotFailureReplayService hotspotFailureReplayService;
    private final HotspotFeedParserRuntimeClient hotspotFeedParserRuntimeClient;
    private final JobCenterService jobCenterService;
    private final WorkspaceService workspaceApplicationService;
    private final CommandService commandApplicationService;
    private final CommandReferenceService commandReferenceService;
    private final ThreadPoolTaskExecutor mgrAsyncExecutor;

    /**
     * 查询后台首页 typed 聚合数据。
     *
     * @param user 当前用户引用快照
     * @return typed 后台首页响应
     */
    public AdminPayloadVO admin(UserRefDTO user) {
        return toPayload(adminPayload(user));
    }

    /**
     * 查询后台首页 typed 聚合数据。
     *
     * @param userId 当前用户 ID
     * @return typed 后台首页响应
     */
    public AdminPayloadVO admin(Long userId) {
        return admin(requireUser(userId));
    }

    /**
     * 构造后台首页聚合数据。
     *
     * @param user 当前用户引用快照
     * @return 后台首页数据；非管理员返回 null
     */
    private ObjectNode adminPayload(UserRefDTO user) {
        if (!isAdmin(user)) {
            return null;
        }
        List<UserRefDTO> users = listUsers();
        List<PlatformAccountShellDTO> accounts = listAccounts();
        List<JobTaskRowDTO> tasks = jobCenterService.taskRows(jobCenterService.listQueueJobs(null));
        ObjectNode result = objectNode();
        result.put("ok", true);
        result.set("session", new POJONode(userService.buildSession(user.userId())));
        result.set("metrics", metrics(users.size(), accounts.size(), tasks.size()));
        result.set("queue_stats", queueStatsPayload(jobCenterService.queueStats()));
        result.set("queue_settings", queueSettingsPayload(jobCenterService.queueSettings()));
        result.set("hotspot_settings", objectNode());
        result.set("channels", arrayNode());
        result.set("users", serializeAdminUsers(users));
        result.set("tasks", taskRowsPayload(tasks));
        return result;
    }

    /**
     * 查询后台热点渠道管理列表。
     *
     * @param user        当前用户引用快照
     * @param platformKey 平台 key
     * @param status      渠道状态
     * @param region      区域
     * @param collectMode 采集模式
     * @param keyword     搜索关键词
     * @param limit       返回数量
     * @param offset      起始偏移
     * @return 后台热点渠道列表
     */
    public AdminHotspotChannelListVO listHotspotChannelsTyped(
            UserRefDTO user,
            String platformKey,
            String status,
            String region,
            String collectMode,
            String keyword,
            Integer limit,
            Integer offset
    ) {
        assertAdmin(user);
        HotspotChannelAdminListDTO result = hotspotChannelGovernanceQueryService.listAdminChannels(HotspotChannelAdminQuery.builder()
                .platformKey(valueOrEmpty(platformKey))
                .status(valueOrEmpty(status))
                .region(valueOrEmpty(region))
                .collectMode(valueOrEmpty(collectMode))
                .keyword(valueOrEmpty(keyword))
                .limit(limit)
                .offset(offset)
                .build());
        return AdminHotspotChannelListVO.builder()
                .items(result.getItems() == null ? List.of() : result.getItems().stream().map(this::toAdminHotspotChannel).toList())
                .total(result.getTotal())
                .limit(result.getLimit())
                .offset(result.getOffset())
                .build();
    }

    /**
     * 查询后台热点渠道管理列表。
     *
     * @param userId      当前用户 ID
     * @param platformKey 平台 key
     * @param status      渠道状态
     * @param region      区域
     * @param collectMode 采集模式
     * @param keyword     搜索关键词
     * @param limit       返回数量
     * @param offset      起始偏移
     * @return 后台热点渠道列表
     */
    public AdminHotspotChannelListVO listHotspotChannelsTyped(
            Long userId,
            String platformKey,
            String status,
            String region,
            String collectMode,
            String keyword,
            Integer limit,
            Integer offset
    ) {
        return listHotspotChannelsTyped(requireUser(userId), platformKey, status, region, collectMode, keyword, limit, offset);
    }

    /**
     * 更新一个热点渠道的 Feed 解析策略，并记录管理员 Command 审计。
     *
     * @param user 当前管理员
     * @param form 解析策略更新请求
     * @return 更新后的解析策略和审计信息
     */
    public AdminHotspotParserPolicyVO updateHotspotParserPolicyTyped(
            UserRefDTO user,
            AdminHotspotParserPolicyForm form
    ) {
        assertAdmin(user);
        if (form == null || form.getChannelId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        ObjectNode payload = hotspotParserPolicyPayload(
                form.getChannelId(),
                form.getPrimaryEngine(),
                form.getFallbackEngine(),
                form.getShadowEngine()
        );
        CommandRefDTO command = createAdminCommand(
                user,
                COMMAND_TYPE_HOTSPOT_PARSER_POLICY_UPDATE,
                ENTRY_HOTSPOT_PARSER_POLICY_UPDATE,
                adminRequestJson("channelId", form.getChannelId(), payload)
        );
        HotspotChannelParserPolicyDTO policy = hotspotChannelParserPolicyService.updatePolicy(
                form.getChannelId(),
                form.getPrimaryEngine(),
                form.getFallbackEngine(),
                form.getShadowEngine(),
                user.userId()
        );
        return toAdminHotspotParserPolicy("Feed 解析策略已更新。", policy, command);
    }

    /**
     * 更新一个热点渠道的 Feed 解析策略。
     *
     * @param userId 当前管理员用户 ID
     * @param form   解析策略更新请求
     * @return 更新后的解析策略和审计信息
     */
    public AdminHotspotParserPolicyVO updateHotspotParserPolicyTyped(
            Long userId,
            AdminHotspotParserPolicyForm form
    ) {
        return updateHotspotParserPolicyTyped(requireUser(userId), form);
    }

    /**
     * 把一个热点渠道回退到 ROME 单引擎解析策略，并记录管理员 Command 审计。
     *
     * @param user 当前管理员
     * @param form 解析策略回退请求
     * @return 回退后的解析策略和审计信息
     */
    public AdminHotspotParserPolicyVO rollbackHotspotParserPolicyTyped(
            UserRefDTO user,
            AdminHotspotParserRollbackForm form
    ) {
        assertAdmin(user);
        if (form == null || form.getChannelId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        ObjectNode payload = hotspotParserPolicyPayload(
                form.getChannelId(),
                "rome",
                "none",
                "none"
        );
        CommandRefDTO command = createAdminCommand(
                user,
                COMMAND_TYPE_HOTSPOT_PARSER_POLICY_ROLLBACK,
                ENTRY_HOTSPOT_PARSER_POLICY_ROLLBACK,
                adminRequestJson("channelId", form.getChannelId(), payload)
        );
        HotspotChannelParserPolicyDTO policy = hotspotChannelParserPolicyService.rollbackToRome(
                form.getChannelId(),
                user.userId()
        );
        return toAdminHotspotParserPolicy("Feed 解析策略已回退到 ROME。", policy, command);
    }

    /**
     * 把一个热点渠道回退到 ROME 单引擎解析策略。
     *
     * @param userId 当前管理员用户 ID
     * @param form   解析策略回退请求
     * @return 回退后的解析策略和审计信息
     */
    public AdminHotspotParserPolicyVO rollbackHotspotParserPolicyTyped(
            Long userId,
            AdminHotspotParserRollbackForm form
    ) {
        return rollbackHotspotParserPolicyTyped(requireUser(userId), form);
    }

    /**
     * 查询当前应用实例的 Feedparser Worker 配置可用性。
     *
     * @param user 当前管理员
     * @return 脱敏运行配置
     */
    public AdminHotspotParserRuntimeVO hotspotParserRuntimeTyped(UserRefDTO user) {
        assertAdmin(user);
        HotspotFeedParserRuntimeDTO runtime = hotspotFeedParserRuntimeClient.snapshot();
        return AdminHotspotParserRuntimeVO.builder()
                .enabled(runtime.enabled())
                .available(runtime.available())
                .configurationStatus(valueOrEmpty(runtime.configurationStatus()))
                .baseUrlConfigured(runtime.baseUrlConfigured())
                .maxConcurrentRequests(runtime.maxConcurrentRequests())
                .acquireTimeoutMillis(runtime.acquireTimeoutMillis())
                .responseTimeoutMillis(runtime.responseTimeoutMillis())
                .dailyRequestBudget(runtime.dailyRequestBudget())
                .legacyEmergencyFallbackEnabled(runtime.legacyEmergencyFallbackEnabled())
                .build();
    }

    /**
     * 查询当前应用实例的 Feedparser Worker 配置可用性。
     *
     * @param userId 当前管理员用户 ID
     * @return 脱敏运行配置
     */
    public AdminHotspotParserRuntimeVO hotspotParserRuntimeTyped(Long userId) {
        return hotspotParserRuntimeTyped(requireUser(userId));
    }

    /**
     * 恢复一个进入人工介入状态的热点渠道，并通过标准 retry Command/Job 链路重新采集。
     *
     * @param user 当前管理员
     * @param form 渠道恢复请求
     * @return 恢复任务提交结果
     */
    public AdminHotspotChannelRecoveryVO recoverHotspotChannelTyped(
            UserRefDTO user,
            AdminHotspotChannelRecoveryForm form
    ) {
        assertAdmin(user);
        String channelKey = form == null ? "" : valueOrEmpty(form.getChannelKey()).trim();
        if (channelKey.isBlank()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        WorkspaceRequestContext context = adminWorkspaceContext(user).toBuilder()
                .requestSource("retry")
                .build();
        var result = hotspotRefreshOrchestrationService.submitAdminSourceRecoveryJob(context, channelKey);
        return AdminHotspotChannelRecoveryVO.builder()
                .message(valueOrEmpty(result == null ? "" : result.getMessage()))
                .channelKey(channelKey)
                .commandId(result == null ? null : result.getCommandId())
                .commandStatus(valueOrEmpty(result == null ? "" : result.getCommandStatus()))
                .jobId(result == null ? null : result.getJobId())
                .jobStatus(valueOrEmpty(result == null ? "" : result.getJobStatus()))
                .traceId(valueOrEmpty(result == null ? "" : result.getTraceId()))
                .build();
    }

    /**
     * 恢复一个进入人工介入状态的热点渠道。
     *
     * @param userId 当前管理员用户 ID
     * @param form   渠道恢复请求
     * @return 恢复任务提交结果
     */
    public AdminHotspotChannelRecoveryVO recoverHotspotChannelTyped(
            Long userId,
            AdminHotspotChannelRecoveryForm form
    ) {
        return recoverHotspotChannelTyped(requireUser(userId), form);
    }

    /**
     * 使用最近失败采集记录的短期证据执行完全离线回放。
     *
     * @param user 当前管理员
     * @param form 失败证据回放请求
     * @return 离线回放结果
     */
    public AdminHotspotFailureReplayVO replayHotspotFailureTyped(
            UserRefDTO user,
            AdminHotspotFailureReplayForm form
    ) {
        assertAdmin(user);
        if (form == null || form.getCollectRecordId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        HotspotFailureReplayDTO result = hotspotFailureReplayService.replayCollectRecord(
                form.getCollectRecordId(),
                form.getParserVersion()
        );
        return AdminHotspotFailureReplayVO.builder()
                .collectRecordId(result.getCollectRecordId())
                .channelKey(valueOrEmpty(result.getChannelKey()))
                .collectMode(valueOrEmpty(result.getCollectMode()))
                .parserVersion(valueOrEmpty(result.getParserVersion()))
                .success(Boolean.TRUE.equals(result.getSuccess()))
                .itemCount(result.getItemCount())
                .sampleTitles(result.getSampleTitles() == null ? List.of() : result.getSampleTitles())
                .diagnosticJson(valueOrEmpty(result.getDiagnosticJson()))
                .errorCode(result.getErrorCode())
                .errorMessage(valueOrEmpty(result.getErrorMessage()))
                .networkAccessed(Boolean.TRUE.equals(result.getNetworkAccessed()))
                .build();
    }

    /**
     * 使用短期失败证据执行完全离线回放。
     *
     * @param userId 当前管理员用户 ID
     * @param form   失败证据回放请求
     * @return 离线回放结果
     */
    public AdminHotspotFailureReplayVO replayHotspotFailureTyped(
            Long userId,
            AdminHotspotFailureReplayForm form
    ) {
        return replayHotspotFailureTyped(requireUser(userId), form);
    }

    /**
     * 查询灵感管理资讯选题平台聚合列表。
     *
     * @param user        当前用户引用快照
     * @param status      来源状态
     * @param region      区域
     * @param contentType 资讯来源类型
     * @param collectMode 采集模式
     * @param collectionStatus 聚合采集状态
     * @param keyword     搜索关键词
     * @param limit       返回数量
     * @param offset      起始偏移
     * @return 资讯平台聚合列表
     */
    public AdminInspirationNewsPlatformListVO listInspirationNewsPlatformsTyped(
            UserRefDTO user,
            String status,
            String region,
            String contentType,
            String collectMode,
            String collectionStatus,
            String keyword,
            Integer limit,
            Integer offset
    ) {
        assertAdmin(user);
        InspirationNewsPlatformListDTO result = hotspotChannelGovernanceQueryService.listAdminPlatforms(InspirationNewsPlatformQuery.builder()
                .status(valueOrEmpty(status))
                .region(valueOrEmpty(region))
                .contentType(valueOrEmpty(contentType))
                .collectMode(valueOrEmpty(collectMode))
                .collectionStatus(valueOrEmpty(collectionStatus))
                .keyword(valueOrEmpty(keyword))
                .limit(limit)
                .offset(offset)
                .build());
        return AdminInspirationNewsPlatformListVO.builder()
                .items(result.getItems() == null ? List.of() : result.getItems().stream().map(this::toAdminInspirationNewsPlatform).toList())
                .total(result.getTotal())
                .limit(result.getLimit())
                .offset(result.getOffset())
                .build();
    }

    /**
     * 查询灵感管理资讯选题平台聚合列表。
     *
     * @param userId      当前用户 ID
     * @param status      来源状态
     * @param region      区域
     * @param contentType 资讯来源类型
     * @param collectMode 采集模式
     * @param collectionStatus 聚合采集状态
     * @param keyword     搜索关键词
     * @param limit       返回数量
     * @param offset      起始偏移
     * @return 资讯平台聚合列表
     */
    public AdminInspirationNewsPlatformListVO listInspirationNewsPlatformsTyped(
            Long userId,
            String status,
            String region,
            String contentType,
            String collectMode,
            String collectionStatus,
            String keyword,
            Integer limit,
            Integer offset
    ) {
        return listInspirationNewsPlatformsTyped(requireUser(userId), status, region, contentType, collectMode, collectionStatus, keyword, limit, offset);
    }

    /**
     * 查询灵感管理资讯选题某平台热点数据。
     *
     * @param user        当前用户引用快照
     * @param platformKey 平台 key
     * @param limit       返回数量
     * @param offset      起始偏移
     * @return 平台热点数据列表
     */
    public AdminInspirationNewsPlatformItemListVO listInspirationNewsPlatformItemsTyped(
            UserRefDTO user,
            String platformKey,
            Integer limit,
            Integer offset
    ) {
        assertAdmin(user);
        InspirationNewsPlatformItemListDTO result = hotspotChannelGovernanceQueryService.listAdminPlatformItems(platformKey, limit, offset);
        return AdminInspirationNewsPlatformItemListVO.builder()
                .items(result.getItems() == null ? List.of() : result.getItems().stream().map(this::toAdminInspirationNewsPlatformItem).toList())
                .total(result.getTotal())
                .limit(result.getLimit())
                .offset(result.getOffset())
                .build();
    }

    /**
     * 查询灵感管理资讯选题某平台热点数据。
     *
     * @param userId      当前用户 ID
     * @param platformKey 平台 key
     * @param limit       返回数量
     * @param offset      起始偏移
     * @return 平台热点数据列表
     */
    public AdminInspirationNewsPlatformItemListVO listInspirationNewsPlatformItemsTyped(
            Long userId,
            String platformKey,
            Integer limit,
            Integer offset
    ) {
        return listInspirationNewsPlatformItemsTyped(requireUser(userId), platformKey, limit, offset);
    }

    /**
     * 查询灵感管理资讯选题某平台采集记录。
     *
     * @param user        当前用户引用快照
     * @param platformKey 平台 key
     * @param limit       返回数量
     * @param offset      起始偏移
     * @return 平台采集记录列表
     */
    public AdminInspirationNewsPlatformRunListVO listInspirationNewsPlatformRunsTyped(
            UserRefDTO user,
            String platformKey,
            Integer limit,
            Integer offset
    ) {
        assertAdmin(user);
        InspirationNewsPlatformRunListDTO result = hotspotChannelGovernanceQueryService.listAdminPlatformRuns(platformKey, limit, offset);
        return AdminInspirationNewsPlatformRunListVO.builder()
                .items(result.getItems() == null ? List.of() : result.getItems().stream().map(this::toAdminInspirationNewsPlatformRun).toList())
                .total(result.getTotal())
                .limit(result.getLimit())
                .offset(result.getOffset())
                .build();
    }

    /**
     * 查询灵感管理资讯选题某平台采集记录。
     *
     * @param userId      当前用户 ID
     * @param platformKey 平台 key
     * @param limit       返回数量
     * @param offset      起始偏移
     * @return 平台采集记录列表
     */
    public AdminInspirationNewsPlatformRunListVO listInspirationNewsPlatformRunsTyped(
            Long userId,
            String platformKey,
            Integer limit,
            Integer offset
    ) {
        return listInspirationNewsPlatformRunsTyped(requireUser(userId), platformKey, limit, offset);
    }

    /**
     * 查询灵感管理资讯选题当前生效的基础配置快照。该方法只暴露代码和运行配置已生效的只读口径，不创建草稿、不发布配置、不触发采集。
     *
     * @param user 当前用户引用快照
     * @return 当前资讯选题基础配置快照
     */
    public AdminInspirationNewsSettingsVO inspirationNewsSettingsTyped(UserRefDTO user) {
        assertAdmin(user);
        return AdminInspirationNewsSettingsVO.builder()
                .activeVersion(INSPIRATION_NEWS_SETTINGS_ACTIVE_VERSION)
                .status(INSPIRATION_NEWS_SETTINGS_STATUS)
                .heatVersion(INSPIRATION_NEWS_HEAT_VERSION)
                .publicHotspotRetentionDays(HOTSPOT_RETENTION_PUBLIC_ITEM_DAYS)
                .sourceTopNDefault(INSPIRATION_NEWS_SOURCE_TOP_N_DEFAULT)
                .lifecycleActions(inspirationNewsSettingsLifecycleActions())
                .sections(inspirationNewsSettingsSections())
                .build();
    }

    /**
     * 查询灵感管理资讯选题当前生效的基础配置快照。该方法只暴露代码和运行配置已生效的只读口径，不创建草稿、不发布配置、不触发采集。
     *
     * @param userId 当前用户 ID
     * @return 当前资讯选题基础配置快照
     */
    public AdminInspirationNewsSettingsVO inspirationNewsSettingsTyped(Long userId) {
        return inspirationNewsSettingsTyped(requireUser(userId));
    }

    /**
     * 查询灵感管理资讯选题基础配置版本列表。
     *
     * @param user 当前用户引用快照
     * @return 基础配置版本列表
     */
    public AdminInspirationNewsConfigProfileListVO listInspirationNewsConfigProfilesTyped(UserRefDTO user) {
        assertAdmin(user);
        List<AdminInspirationNewsConfigProfileVO> items = inspirationNewsConfigService.listProfiles()
                .stream()
                .map(this::toAdminInspirationNewsConfigProfile)
                .toList();
        return AdminInspirationNewsConfigProfileListVO.builder()
                .items(items)
                .total(items.size())
                .publishedCount((int) items.stream().filter(item -> InspirationNewsConfigService.STATUS_PUBLISHED.equals(item.getStatus())).count())
                .draftCount((int) items.stream().filter(item -> InspirationNewsConfigService.STATUS_DRAFT.equals(item.getStatus())).count())
                .archivedCount((int) items.stream().filter(item -> InspirationNewsConfigService.STATUS_ARCHIVED.equals(item.getStatus())).count())
                .build();
    }

    /**
     * 查询灵感管理资讯选题基础配置版本列表。
     *
     * @param userId 当前用户 ID
     * @return 基础配置版本列表
     */
    public AdminInspirationNewsConfigProfileListVO listInspirationNewsConfigProfilesTyped(Long userId) {
        return listInspirationNewsConfigProfilesTyped(requireUser(userId));
    }

    /**
     * 保存灵感管理资讯选题基础配置草稿。该方法先记录管理员 Command，再写入 inspiration 配置版本事实。
     *
     * @param user 当前用户引用快照
     * @param form 草稿保存请求
     * @return 配置写操作响应
     */
    public AdminInspirationNewsConfigActionVO saveInspirationNewsConfigDraftTyped(UserRefDTO user, AdminInspirationNewsConfigProfileForm form) {
        assertAdmin(user);
        InspirationNewsConfigProfileUpdate update = inspirationNewsConfigProfileUpdate(user, form);
        CommandRefDTO command = createAdminCommand(
                user,
                COMMAND_TYPE_INSPIRATION_NEWS_CONFIG_DRAFT_SAVE,
                ENTRY_INSPIRATION_NEWS_CONFIG_DRAFT_SAVE,
                adminRequestJson("configType", update.getConfigType(), inspirationNewsConfigPayload(update))
        );
        InspirationNewsConfigProfileDTO profile = inspirationNewsConfigService.saveConfigDraft(update);
        return toAdminInspirationNewsConfigAction("基础配置草稿已保存。", profile, command);
    }

    /**
     * 保存灵感管理资讯选题基础配置草稿。
     *
     * @param userId 当前用户 ID
     * @param form   草稿保存请求
     * @return 配置写操作响应
     */
    public AdminInspirationNewsConfigActionVO saveInspirationNewsConfigDraftTyped(Long userId, AdminInspirationNewsConfigProfileForm form) {
        return saveInspirationNewsConfigDraftTyped(requireUser(userId), form);
    }

    /**
     * 预览灵感管理资讯选题基础配置影响。该方法只校验配置并生成影响摘要，不发布配置。
     *
     * @param user 当前用户引用快照
     * @param form 影响预览请求
     * @return 配置影响预览响应
     */
    public AdminInspirationNewsConfigImpactPreviewVO previewInspirationNewsConfigImpactTyped(UserRefDTO user, AdminInspirationNewsConfigProfileForm form) {
        assertAdmin(user);
        InspirationNewsConfigProfileUpdate update = inspirationNewsConfigProfileUpdate(user, form);
        InspirationNewsConfigImpactPreviewDTO preview = inspirationNewsConfigService.previewImpact(update);
        CommandRefDTO command = createAdminCommand(
                user,
                COMMAND_TYPE_INSPIRATION_NEWS_CONFIG_IMPACT_PREVIEW,
                ENTRY_INSPIRATION_NEWS_CONFIG_IMPACT_PREVIEW,
                adminRequestJson("configType", update.getConfigType(), inspirationNewsConfigPayload(update))
        );
        return AdminInspirationNewsConfigImpactPreviewVO.builder()
                .configType(preview.getConfigType())
                .riskLevel(preview.getRiskLevel())
                .impactPreviewJson(preview.getImpactPreviewJson())
                .commandId(command == null ? null : command.commandId())
                .commandStatus(command == null ? "" : valueOrEmpty(command.status()))
                .traceId(command == null ? "" : valueOrEmpty(command.traceId()))
                .build();
    }

    /**
     * 预览灵感管理资讯选题基础配置影响。
     *
     * @param userId 当前用户 ID
     * @param form   影响预览请求
     * @return 配置影响预览响应
     */
    public AdminInspirationNewsConfigImpactPreviewVO previewInspirationNewsConfigImpactTyped(Long userId, AdminInspirationNewsConfigProfileForm form) {
        return previewInspirationNewsConfigImpactTyped(requireUser(userId), form);
    }

    /**
     * 发布灵感管理资讯选题基础配置草稿。该方法先记录管理员 Command，再归档同类当前发布版本并发布草稿。
     *
     * @param user      当前用户引用快照
     * @param profileId 草稿配置版本 ID
     * @return 配置写操作响应
     */
    public AdminInspirationNewsConfigActionVO publishInspirationNewsConfigProfileTyped(UserRefDTO user, Long profileId) {
        assertAdmin(user);
        ObjectNode payload = objectNode();
        putIfPresent(payload, "profileId", profileId);
        CommandRefDTO command = createAdminCommand(
                user,
                COMMAND_TYPE_INSPIRATION_NEWS_CONFIG_PUBLISH,
                ENTRY_INSPIRATION_NEWS_CONFIG_PUBLISH,
                adminRequestJson("profileId", profileId, payload)
        );
        InspirationNewsConfigProfileDTO profile = inspirationNewsConfigService.publishDraft(profileId, user.userId());
        return toAdminInspirationNewsConfigAction("基础配置已发布。", profile, command);
    }

    /**
     * 发布灵感管理资讯选题基础配置草稿。
     *
     * @param userId    当前用户 ID
     * @param profileId 草稿配置版本 ID
     * @return 配置写操作响应
     */
    public AdminInspirationNewsConfigActionVO publishInspirationNewsConfigProfileTyped(Long userId, Long profileId) {
        return publishInspirationNewsConfigProfileTyped(requireUser(userId), profileId);
    }

    /**
     * 回滚灵感管理资讯选题基础配置。该方法复制目标历史版本生成新的已发布版本，不直接修改历史行。
     *
     * @param user 当前用户引用快照
     * @param form 回滚请求
     * @return 配置写操作响应
     */
    public AdminInspirationNewsConfigActionVO rollbackInspirationNewsConfigProfileTyped(UserRefDTO user, AdminInspirationNewsConfigRollbackForm form) {
        assertAdmin(user);
        Long targetProfileId = form == null ? null : form.getTargetProfileId();
        ObjectNode payload = objectNode();
        putIfPresent(payload, "targetProfileId", targetProfileId);
        putIfPresent(payload, "reason", form == null ? "" : form.getReason());
        CommandRefDTO command = createAdminCommand(
                user,
                COMMAND_TYPE_INSPIRATION_NEWS_CONFIG_ROLLBACK,
                ENTRY_INSPIRATION_NEWS_CONFIG_ROLLBACK,
                adminRequestJson("targetProfileId", targetProfileId, payload)
        );
        InspirationNewsConfigProfileDTO profile = inspirationNewsConfigService.rollbackToProfile(
                targetProfileId,
                user.userId(),
                form == null ? "" : form.getReason()
        );
        return toAdminInspirationNewsConfigAction("基础配置已回滚并重新发布。", profile, command);
    }

    /**
     * 回滚灵感管理资讯选题基础配置。
     *
     * @param userId 当前用户 ID
     * @param form   回滚请求
     * @return 配置写操作响应
     */
    public AdminInspirationNewsConfigActionVO rollbackInspirationNewsConfigProfileTyped(Long userId, AdminInspirationNewsConfigRollbackForm form) {
        return rollbackInspirationNewsConfigProfileTyped(requireUser(userId), form);
    }

    /**
     * 查询后台热点审计明细。该方法只读取热点相关 Command 事实，不创建新的审计存储。
     *
     * @param user        当前用户引用快照
     * @param commandType Command 类型筛选
     * @param status      Command 状态筛选
     * @param keyword     关键词筛选
     * @param limit       返回数量
     * @param offset      起始偏移
     * @return 后台热点审计列表
     */
    public AdminHotspotAuditListVO listHotspotAuditsTyped(
            UserRefDTO user,
            String commandType,
            String status,
            String keyword,
            Integer limit,
            Integer offset
    ) {
        assertAdmin(user);
        WorkspaceRequestContext context = adminWorkspaceContext(user);
        int safeLimit = clampInt(limit, DEFAULT_HOTSPOT_AUDIT_LIMIT, 1, MAX_HOTSPOT_AUDIT_LIMIT);
        int safeOffset = Math.max(offset == null ? 0 : offset, 0);
        long total = commandReferenceService.countCommandRefs(
                context.getWorkspaceId(),
                HOTSPOT_AUDIT_COMMAND_TYPES,
                commandType,
                status,
                keyword
        );
        List<CommandRefDTO> rows = commandReferenceService.listCommandRefs(
                context.getWorkspaceId(),
                HOTSPOT_AUDIT_COMMAND_TYPES,
                commandType,
                status,
                keyword,
                safeLimit,
                safeOffset
        );
        return AdminHotspotAuditListVO.builder()
                .items(rows == null ? List.of() : rows.stream().map(row -> toAdminHotspotAudit(row, false)).toList())
                .total(total)
                .limit(safeLimit)
                .offset(safeOffset)
                .build();
    }

    /**
     * 查询后台热点审计明细。该方法只读取热点相关 Command 事实，不创建新的审计存储。
     *
     * @param userId      当前用户 ID
     * @param commandType Command 类型筛选
     * @param status      Command 状态筛选
     * @param keyword     关键词筛选
     * @param limit       返回数量
     * @param offset      起始偏移
     * @return 后台热点审计列表
     */
    public AdminHotspotAuditListVO listHotspotAuditsTyped(
            Long userId,
            String commandType,
            String status,
            String keyword,
            Integer limit,
            Integer offset
    ) {
        return listHotspotAuditsTyped(requireUser(userId), commandType, status, keyword, limit, offset);
    }

    /**
     * 查询后台热点审计详情。该方法只读取热点相关 Command 事实，用于管理员钻取排查完整请求、结果和策略快照。
     *
     * @param user      当前用户引用快照
     * @param commandId Command ID
     * @return 后台热点审计详情
     */
    public AdminHotspotAuditVO getHotspotAuditDetailTyped(UserRefDTO user, Long commandId) {
        assertAdmin(user);
        if (commandId == null || commandId <= 0) {
            throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        }
        WorkspaceRequestContext context = adminWorkspaceContext(user);
        CommandRefDTO command = commandReferenceService.findCommandRef(context.getWorkspaceId(), commandId, HOTSPOT_AUDIT_COMMAND_TYPES);
        if (command == null) {
            throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        }
        return toAdminHotspotAudit(command, true);
    }

    /**
     * 查询后台热点审计详情。该方法只读取热点相关 Command 事实，用于管理员钻取排查完整请求、结果和策略快照。
     *
     * @param userId    当前用户 ID
     * @param commandId Command ID
     * @return 后台热点审计详情
     */
    public AdminHotspotAuditVO getHotspotAuditDetailTyped(Long userId, Long commandId) {
        return getHotspotAuditDetailTyped(requireUser(userId), commandId);
    }

    /**
     * 保存热点行业人工修正。
     *
     * @param user   当前用户引用快照
     * @param itemId 热点条目 ID
     * @param form   修正请求
     * @return 行业修正响应
     */
    public AdminHotspotIndustryCorrectionVO correctHotspotItemIndustriesTyped(
            UserRefDTO user,
            Long itemId,
            AdminHotspotIndustryCorrectionForm form
    ) {
        assertAdmin(user);
        HotspotItemIndustryCorrectionUpdate update = hotspotIndustryCorrectionUpdate(user, form);
        CommandRefDTO command = createAdminCommand(
                user,
                "admin.correct_hotspot_item_industries",
                "/admin/inspiration/news/items/industry-correction",
                adminRequestJson("itemId", itemId, hotspotIndustryCorrectionPayload(update))
        );
        HotspotItemIndustryCorrectionDTO result = hotspotIndustryCorrectionService.correctItemIndustries(itemId, update);
        return toAdminHotspotIndustryCorrection(result, command);
    }

    /**
     * 保存热点行业人工修正。
     *
     * @param userId 当前用户 ID
     * @param itemId 热点条目 ID
     * @param form   修正请求
     * @return 行业修正响应
     */
    public AdminHotspotIndustryCorrectionVO correctHotspotItemIndustriesTyped(
            Long userId,
            Long itemId,
            AdminHotspotIndustryCorrectionForm form
    ) {
        return correctHotspotItemIndustriesTyped(requireUser(userId), itemId, form);
    }

    /**
     * 保存队列配置后返回后台首页数据。
     *
     * @param user    当前用户引用快照
     * @param form 保存请求
     * @return 后台首页数据
     */
    private ObjectNode saveQueueSettings(UserRefDTO user, AdminQueueSettingsForm form) {
        QueueSettingsUpdate update = queueSettingsUpdate(form);
        CommandRefDTO command = createAdminCommand(user, "admin.update_queue_settings", "/admin/queue-settings", adminRequestJson("queueSettings", null, queueRequestPayload(update)));
        jobCenterService.saveQueueSettings(update);
        ObjectNode result = adminPayload(user);
        result.put("message", "队列配置已更新。");
        appendCommandMeta(result, command);
        return result;
    }

    /**
     * 保存队列配置后返回 typed 后台首页数据。
     *
     * @param user 当前用户引用快照
     * @param form 保存请求
     * @return typed 后台首页响应
     */
    public AdminPayloadVO saveQueueSettingsTyped(UserRefDTO user, AdminQueueSettingsForm form) {
        return toPayload(saveQueueSettings(user, form));
    }

    /**
     * 保存队列配置后返回 typed 后台首页数据。
     *
     * @param userId 当前用户 ID
     * @param form   保存请求
     * @return typed 后台首页响应
     */
    public AdminPayloadVO saveQueueSettingsTyped(Long userId, AdminQueueSettingsForm form) {
        return saveQueueSettingsTyped(requireUser(userId), form);
    }

    /**
     * 执行后台任务操作后返回后台首页数据。
     *
     * @param user    当前用户引用快照
     * @param form 操作请求
     * @return 后台首页数据
     */
    private ObjectNode requeueTasks(UserRefDTO user, AdminTaskRequeueForm form) {
        String mode = form == null ? "" : valueOrEmpty(form.getMode());
        ObjectNode payload = objectNode();
        payload.put("mode", mode);
        CommandRefDTO command = createAdminCommand(user, "admin.requeue_tasks", "/admin/tasks/requeue", adminRequestJson("mode", mode, payload));
        String message = jobCenterService.requeueAdminTasks(mode);
        ObjectNode result = adminPayload(user);
        result.put("message", message);
        appendCommandMeta(result, command);
        return result;
    }

    /**
     * 执行后台任务操作后返回 typed 后台首页数据。
     *
     * @param user 当前用户引用快照
     * @param form 操作请求
     * @return typed 后台首页响应
     */
    public AdminPayloadVO requeueTasksTyped(UserRefDTO user, AdminTaskRequeueForm form) {
        return toPayload(requeueTasks(user, form));
    }

    /**
     * 执行后台任务操作后返回 typed 后台首页数据。
     *
     * @param userId 当前用户 ID
     * @param form   操作请求
     * @return typed 后台首页响应
     */
    public AdminPayloadVO requeueTasksTyped(Long userId, AdminTaskRequeueForm form) {
        return requeueTasksTyped(requireUser(userId), form);
    }

    /**
     * 构造后台实时事件数据。
     *
     * @return 后台实时事件数据
     */
    private ObjectNode adminEventPayload() {
        ObjectNode result = objectNode();
        result.set("queue_stats", queueStatsPayload(jobCenterService.queueStats()));
        result.set("tasks", taskRowsPayload(jobCenterService.taskRows(jobCenterService.listQueueJobs(null))));
        result.set("queue_settings", queueSettingsPayload(jobCenterService.queueSettings()));
        return result;
    }

    /**
     * 构造后台 typed 实时事件数据。
     *
     * @return typed 后台实时事件
     */
    public AdminEventVO adminEvent() {
        return toEvent(adminEventPayload());
    }

    /**
     * 创建管理后台 SSE 事件流，持续推送队列统计、队列配置和任务列表变化。
     *
     * @return 管理后台 SSE 连接
     */
    public SseEmitter adminEvents() {
        return createEmitter("admin", this::adminEvent);
    }

    /**
     * 判断用户是否为管理员。
     *
     * @param user 当前用户引用快照
     * @return 是否为管理员
     */
    public boolean isAdmin(UserRefDTO user) {
        return user != null && "admin".equals(text(user.role()));
    }

    private void assertAdmin(UserRefDTO user) {
        if (!isAdmin(user)) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
    }

    private UserRefDTO requireUser(Long userId) {
        return userReferenceService.userRef(userId);
    }

    private AdminHotspotAuditVO toAdminHotspotAudit(CommandRefDTO command, boolean includeDetail) {
        ObjectNode requestJson = parseObject(command == null ? "" : command.requestJson());
        ObjectNode metaJson = parseObject(command == null ? "" : command.metaJson());
        String target = hotspotAuditTarget(requestJson);
        return AdminHotspotAuditVO.builder()
                .commandId(command == null ? null : command.commandId())
                .workspaceId(command == null ? null : command.workspaceId())
                .operatorUserId(command == null ? null : command.operatorUserId())
                .commandType(command == null ? "" : valueOrEmpty(command.commandType()))
                .actionLabel(hotspotAuditActionLabel(command == null ? "" : command.commandType()))
                .commandSource(command == null ? "" : valueOrEmpty(command.commandSource()))
                .idempotencyKey(includeDetail && command != null ? valueOrEmpty(command.idempotencyKey()) : "")
                .status(command == null ? "" : valueOrEmpty(command.status()))
                .riskLevel(command == null ? "" : valueOrEmpty(command.riskLevel()))
                .requiresConfirmation(includeDetail && command != null ? command.requiresConfirmation() : null)
                .confirmedTime(includeDetail && command != null ? command.confirmedTime() : null)
                .activePlatformAccountId(includeDetail && command != null ? command.activePlatformAccountId() : null)
                .operatingBriefSnapshotId(includeDetail && command != null ? command.operatingBriefSnapshotId() : null)
                .quotaReservationId(includeDetail && command != null ? command.quotaReservationId() : null)
                .target(target)
                .targetValue(hotspotAuditTargetValue(requestJson, target))
                .requestSummary(hotspotAuditRequestSummary(requestJson))
                .requestJson(includeDetail && command != null ? valueOrEmpty(command.requestJson()) : "")
                .resultJson(includeDetail && command != null ? valueOrEmpty(command.resultJson()) : "")
                .policySnapshotJson(includeDetail && command != null ? valueOrEmpty(command.policySnapshotJson()) : "")
                .metaJson(includeDetail && command != null ? valueOrEmpty(command.metaJson()) : "")
                .commandEntry(text(metaJson.path("commandEntry")))
                .errorCode(command == null ? "" : valueOrEmpty(command.errorCode()))
                .errorMessage(command == null ? "" : valueOrEmpty(command.errorMessage()))
                .traceId(command == null ? "" : valueOrEmpty(command.traceId()))
                .createTime(command == null ? null : command.createTime())
                .updateTime(command == null ? null : command.updateTime())
                .build();
    }

    private String hotspotAuditTarget(ObjectNode requestJson) {
        String explicitTarget = text(requestJson.path("target"));
        if (!explicitTarget.isBlank()) {
            return explicitTarget;
        }
        if (!text(requestJson.path("channelKey")).isBlank()) {
            return "channelKey";
        }
        if (!text(requestJson.path("itemId")).isBlank()) {
            return "itemId";
        }
        if (!text(requestJson.path("action")).isBlank()) {
            return "action";
        }
        return "";
    }

    private String hotspotAuditTargetValue(ObjectNode requestJson, String target) {
        String explicitValue = text(requestJson.path("targetValue"));
        if (!explicitValue.isBlank()) {
            return explicitValue;
        }
        String targetText = valueOrEmpty(target);
        if (!targetText.isBlank()) {
            String fieldValue = text(requestJson.path(targetText));
            if (!fieldValue.isBlank()) {
                return fieldValue;
            }
        }
        for (String fallback : List.of("channelKey", "itemId", "action")) {
            String fieldValue = text(requestJson.path(fallback));
            if (!fieldValue.isBlank()) {
                return fieldValue;
            }
        }
        return "";
    }

    private String hotspotAuditRequestSummary(ObjectNode requestJson) {
        JsonNode payload = requestJson.path("payload");
        JsonNode summaryNode = !payload.isMissingNode() && !payload.isNull() && payload.size() > 0
                ? payload
                : requestJson;
        return compactJson(summaryNode, HOTSPOT_AUDIT_SUMMARY_MAX_LENGTH);
    }

    private String hotspotAuditActionLabel(String commandType) {
        return switch (valueOrEmpty(commandType)) {
            case "admin.inspiration.news.config.draft.save" -> "保存资讯选题配置草稿";
            case "admin.inspiration.news.config.impact.preview" -> "预览资讯选题配置影响";
            case "admin.inspiration.news.config.publish" -> "发布资讯选题配置";
            case "admin.inspiration.news.config.rollback" -> "回滚资讯选题配置";
            case "admin.inspiration.news.channel.parser_policy.update" -> "更新渠道解析策略";
            case "admin.inspiration.news.channel.parser_policy.rollback" -> "回退渠道解析策略";
            case "admin.correct_hotspot_item_industries" -> "修正热点行业";
            case "inspiration.collect_hotspots" -> "资讯渠道采集";
            case "inspiration.hotspot_expansion.generate" -> "生成热点拓展";
            default -> valueOrEmpty(commandType);
        };
    }

    private ObjectNode parseObject(String json) {
        String payload = valueOrEmpty(json).trim();
        if (payload.isBlank()) {
            return objectNode();
        }
        try {
            JsonNode node = OBJECT_MAPPER.readTree(payload);
            return node instanceof ObjectNode object ? object : objectNode();
        } catch (Exception ignored) {
            return objectNode();
        }
    }

    private String compactJson(JsonNode node, int maxLength) {
        String value = toJsonString(node);
        if (value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength) + "...";
    }

    private int clampInt(Integer value, int defaultValue, int minValue, int maxValue) {
        int current = value == null ? defaultValue : value;
        return Math.max(minValue, Math.min(current, maxValue));
    }

    /**
     * 转换管理后台首页聚合响应。
     *
     * @param payload 内部聚合 payload
     * @return typed 管理后台响应
     */
    private AdminPayloadVO toPayload(ObjectNode payload) {
        ObjectNode source = payload == null ? objectNode() : payload;
        return AdminPayloadVO.builder()
                .ok(boolValue(source.get("ok")))
                .session(sessionValue(source.get("session")))
                .metrics(toMetrics(firstObject(source, "metrics")))
                .queueStats(toQueueStats(firstObject(source, "queueStats", "queue_stats")))
                .queueSettings(toQueueSettings(firstObject(source, "queueSettings", "queue_settings")))
                .hotspotSettings(toHotspotSettings(firstObject(source, "hotspotSettings", "hotspot_settings")))
                .channels(toChannels(firstArray(source, "channels")))
                .users(toUsers(firstArray(source, "users")))
                .tasks(toTasks(firstArray(source, "tasks")))
                .message(text(firstValue(source, "message")))
                .commandId(longValue(firstValue(source, "commandId", "command_id")))
                .commandStatus(text(firstValue(source, "commandStatus", "command_status")))
                .traceId(text(firstValue(source, "traceId", "trace_id")))
                .build();
    }

    private UserSessionVO sessionValue(Object value) {
        if (value instanceof UserSessionVO session) {
            return session;
        }
        if (value instanceof POJONode pojoNode && pojoNode.getPojo() instanceof UserSessionVO session) {
            return session;
        }
        return null;
    }

    /**
     * 转换管理后台 SSE 事件响应。
     *
     * @param payload 内部事件 payload
     * @return typed SSE 事件
     */
    private AdminEventVO toEvent(ObjectNode payload) {
        ObjectNode source = payload == null ? objectNode() : payload;
        return AdminEventVO.builder()
                .queueStats(toQueueStats(firstObject(source, "queueStats", "queue_stats")))
                .queueSettings(toQueueSettings(firstObject(source, "queueSettings", "queue_settings")))
                .tasks(toTasks(firstArray(source, "tasks")))
                .build();
    }

    /**
     * 创建后台 SSE 推送器。
     *
     * @param eventName       事件名称
     * @param payloadSupplier 事件数据供应器
     * @return SSE 推送器
     */
    private SseEmitter createEmitter(String eventName, Supplier<AdminEventVO> payloadSupplier) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MILLIS);
        AtomicBoolean active = new AtomicBoolean(true);
        emitter.onCompletion(() -> active.set(false));
        emitter.onTimeout(() -> {
            active.set(false);
            emitter.complete();
        });
        emitter.onError(error -> active.set(false));
        mgrAsyncExecutor.execute(() -> streamPayloads(emitter, active, eventName, payloadSupplier));
        return emitter;
    }

    /**
     * 持续比对后台事件数据并在变化时推送。
     *
     * @param emitter         SSE 推送器
     * @param active          连接是否可继续发送
     * @param eventName       事件名称
     * @param payloadSupplier 事件数据供应器
     */
    private void streamPayloads(SseEmitter emitter, AtomicBoolean active, String eventName, Supplier<AdminEventVO> payloadSupplier) {
        String lastPayload = "";
        while (active.get() && !Thread.currentThread().isInterrupted()) {
            AdminEventVO payload = payloadSupplier.get();
            String currentPayload = serializePayload(payload);
            if (!currentPayload.equals(lastPayload)) {
                lastPayload = currentPayload;
                if (!sendEvent(emitter, eventName, payload)) {
                    active.set(false);
                    break;
                }
            }
            sleepQuietly();
        }
    }

    /**
     * 发送后台 SSE 事件。
     *
     * @param emitter   SSE 推送器
     * @param eventName 事件名称
     * @param payload   事件数据
     * @return 是否发送成功
     */
    private boolean sendEvent(SseEmitter emitter, String eventName, AdminEventVO payload) {
        try {
            emitter.send(SseEmitter.event().name(eventName).data(payload));
            return true;
        } catch (IOException | IllegalStateException exception) {
            emitter.completeWithError(exception);
            return false;
        }
    }

    /**
     * 按轮询间隔休眠。
     */
    private void sleepQuietly() {
        try {
            Thread.sleep(POLL_INTERVAL_MILLIS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private String serializePayload(AdminEventVO payload) {
        try {
            return OBJECT_MAPPER.writeValueAsString(payload);
        } catch (IOException exception) {
            throw new BusinessException(Code.STATUS_ERROR, exception);
        }
    }

    private AdminMetricsVO toMetrics(ObjectNode payload) {
        ObjectNode source = payload == null ? objectNode() : payload;
        return AdminMetricsVO.builder()
                .users(intValue(source.get("users")))
                .accounts(intValue(source.get("accounts")))
                .tasks(intValue(source.get("tasks")))
                .build();
    }

    private AdminQueueStatsVO toQueueStats(ObjectNode payload) {
        ObjectNode source = payload == null ? objectNode() : payload;
        return AdminQueueStatsVO.builder()
                .queued(longValue(source.get("queued")))
                .running(longValue(source.get("running")))
                .failed(longValue(source.get("failed")))
                .canceled(longValue(source.get("canceled")))
                .completed(longValue(source.get("completed")))
                .build();
    }

    private ObjectNode queueStatsPayload(QueueStatsSnapshot stats) {
        QueueStatsSnapshot source = stats == null ? QueueStatsSnapshot.builder().build() : stats;
        ObjectNode result = objectNode();
        result.put("queued", source.queuedValue());
        result.put("running", source.runningValue());
        result.put("failed", source.failedValue());
        result.put("canceled", source.canceledValue());
        result.put("completed", source.completedValue());
        return result;
    }

    private AdminQueueSettingsVO toQueueSettings(ObjectNode payload) {
        ObjectNode source = payload == null ? objectNode() : payload;
        return AdminQueueSettingsVO.builder()
                .dispatchEnabled(boolValue(firstValue(source, "dispatchEnabled", "dispatch_enabled")))
                .maxConcurrency(intValue(firstValue(source, "maxConcurrency", "max_concurrency")))
                .hotspotReservedPercent(intValue(firstValue(
                        source,
                        "hotspotReservedPercent",
                        "hotspot_reserved_percent"
                )))
                .generalReservedPercent(intValue(firstValue(
                        source,
                        "generalReservedPercent",
                        "general_reserved_percent"
                )))
                .pollIntervalSeconds(intValue(firstValue(source, "pollIntervalSeconds", "poll_interval_seconds")))
                .defaultTimeoutSeconds(intValue(firstValue(source, "defaultTimeoutSeconds", "default_timeout_seconds")))
                .graceTimeoutSeconds(intValue(firstValue(source, "graceTimeoutSeconds", "grace_timeout_seconds")))
                .build();
    }

    private ObjectNode queueSettingsPayload(QueueSettingsSnapshot settings) {
        QueueSettingsSnapshot source = settings == null ? QueueSettingsSnapshot.builder().build() : settings;
        ObjectNode result = objectNode();
        result.put("dispatch_enabled", source.dispatchEnabledValue());
        result.put("max_concurrency", source.maxConcurrencyValue());
        result.put("hotspot_reserved_percent", source.hotspotReservedPercentValue());
        result.put("general_reserved_percent", source.generalReservedPercentValue());
        result.put("poll_interval_seconds", source.pollIntervalSecondsValue());
        result.put("default_timeout_seconds", source.defaultTimeoutSecondsValue());
        result.put("grace_timeout_seconds", source.graceTimeoutSecondsValue());
        return result;
    }

    private AdminHotspotSettingsVO toHotspotSettings(ObjectNode payload) {
        ObjectNode source = payload == null ? objectNode() : payload;
        return AdminHotspotSettingsVO.builder()
                .batchSize(intValue(firstValue(source, "batchSize", "batch_size")))
                .domesticLimit(intValue(firstValue(source, "domesticLimit", "domestic_limit")))
                .internationalLimit(intValue(firstValue(source, "internationalLimit", "international_limit")))
                .build();
    }

    private List<AdminInspirationNewsSettingsVO.LifecycleAction> inspirationNewsSettingsLifecycleActions() {
        return List.of(
                settingsLifecycleAction("draft", "新建草稿", false, "首版仅展示当前生效口径；在线草稿会在配置版本表落地后开放。"),
                settingsLifecycleAction("publish", "发布配置", false, "发布前需要影响预览、回放和回滚点；当前不允许直接改线上热度算法。"),
                settingsLifecycleAction("rollback", "回滚配置", false, "回滚依赖历史版本和配置变更记录；本版先保留入口语义。")
        );
    }

    private List<AdminInspirationNewsSettingsVO.Section> inspirationNewsSettingsSections() {
        return List.of(
                settingsSection(
                        "version",
                        "配置版本",
                        INSPIRATION_NEWS_SETTINGS_ACTIVE_VERSION,
                        INSPIRATION_NEWS_SETTINGS_STATUS,
                        "当前展示随代码和运行配置生效的只读快照，后续再接草稿、发布、回滚。",
                        List.of(
                                settingsEntry("active_version", "当前版本", INSPIRATION_NEWS_SETTINGS_ACTIVE_VERSION, "资讯选题基础配置的当前生效版本。"),
                                settingsEntry("status", "状态", INSPIRATION_NEWS_SETTINGS_STATUS, "published 表示当前配置随服务启动和代码策略生效。"),
                                settingsEntry("change_mode", "变更方式", "只读快照", "本版不在页面直接改算法和采集保留策略，避免绕过回放和影响预览。")
                        ),
                        List.of("配置版本先解释当前线上口径，不能伪造成可在线编辑。", "后续发布配置必须有影响预览、灰度和回滚记录。")
                ),
                settingsSection(
                        "heat",
                        "热度算法",
                        INSPIRATION_NEWS_HEAT_VERSION,
                        INSPIRATION_NEWS_SETTINGS_STATUS,
                        "统一热度由来源排名、平台与渠道权重、可信度、掉榜新鲜度和跨平台共振共同计算，最终始终为 0-100 分。",
                        List.of(
                                settingsEntry("rank_curve", "原始排名", "排名分 = 100 × exp(-0.08 × (排名 - 1))", "固定指数曲线保证同一渠道内统一热度顺序与来源榜单顺序一致。"),
                                settingsEntry("source_weight", "平台与渠道权重", "渠道分 = 排名分 × clamp(平台权重 × 渠道权重, 0.25, 1.00)", "平台和渠道权重表达榜单类型与来源质量，但同一渠道内不会打乱原始排名。"),
                                settingsEntry("confidence", "证据可信度", "排名 65% + 原始指标 20% + 热度信号 15%；跨平台聚合保留系数 0.75-1.00", "可信度用于校准跨平台证据，不直接改变单渠道原始排名顺序。"),
                                settingsEntry("resonance_bonus", "跨平台共振", "热度 = 基础热度 + (100 - 基础热度) × 共振比例 × 合并可信度 × 时间重合度", "同平台多个渠道先取最佳证据，不重复加分；只有不同平台同时命中才产生共振。"),
                                settingsEntry("off_board_decay", "掉榜新鲜度", "持续在榜不衰减；权威采集确认掉榜后，按渠道采集间隔计算宽限期和半衰期", "偶发失败、非权威采集和采集延迟不会错误触发掉榜衰减。")
                        ),
                        List.of("列表排序、热点卡片和详情趋势统一读取同一个 0-100 热度分。", "持续霸榜的旧热点不会仅因发布时间较早被扣分。", "底层来源事实保留，展示层聚合不删除来源记录。")
                ),
                settingsSection(
                        "dedup",
                        "聚合去重",
                        "display-aggregation-v1",
                        INSPIRATION_NEWS_SETTINGS_STATUS,
                        "展示层可聚合同一热点，source occurrence 和平台来源事实不能删除。",
                        List.of(
                                settingsEntry("title_normalize", "标题归一化", "去标点、空白、平台后缀和弱模板词", "降低同一事件不同标题写法造成的漏合并。"),
                                settingsEntry("url_canonical", "URL 归一化", "canonicalUrl / finalUrl / sourceUrl 分层比对", "同链接或跳转链一致时优先识别为同一来源事实。"),
                                settingsEntry("time_window", "时间窗口", "短窗口内相似标题优先候选合并", "避免旧事件和新进展被标题相似误合并。"),
                                settingsEntry("platform_facts", "平台事实", "展示可去重；来源明细不去重", "支持后续按平台展示、平台贡献和来源证据展开。"),
                                settingsEntry("manual_governance", "人工治理", "合并 / 拆分保留证据链", "误合并和漏合并通过数据治理修正，不直接改掉原始来源事实。")
                        ),
                        List.of("聚合是展示策略，不是数据清洗删除策略。", "同一热点跨平台共振需要来源事实作为证据。")
                ),
                settingsSection(
                        "industry",
                        "行业分类",
                        "industry-rule-v1",
                        INSPIRATION_NEWS_SETTINGS_STATUS,
                        "规则分类必须支持排除词、歧义词和人工修正兜底。",
                        List.of(
                                settingsEntry("positive_keywords", "正向关键词", "行业字典命中作为候选证据", "例如 AI、财经、汽车、医疗等词会进入对应行业候选。"),
                                settingsEntry("negative_keywords", "排除关键词", "排除词优先消解歧义", "例如“汽车健康度”不能因“健康”直接归到医疗。"),
                                settingsEntry("source_default", "来源默认行业", "弱证据", "平台或渠道默认行业只能补充，不覆盖标题正文更强证据。"),
                                settingsEntry("manual_override", "人工修正", "最高优先级", "管理员修正后的行业关系优先于自动规则。"),
                                settingsEntry("classifier_evidence", "分类证据", "保留命中词、置信度、分类器版本", "前台和后台都应能解释为什么归到某个行业。")
                        ),
                        List.of("行业分类不能只靠包含词。", "歧义项先进入可解释证据，再由人工治理沉淀规则。")
                ),
                settingsSection(
                        "collection_retention",
                        "采集与保留",
                        "collection-retention-v1",
                        INSPIRATION_NEWS_SETTINGS_STATUS,
                        "系统按渠道独立节奏扫描到期渠道，用户刷新只读数据库或缓存。",
                        List.of(
                                settingsEntry("scan_interval", "扫描器周期", INSPIRATION_NEWS_SOURCE_SCAN_INTERVAL_SECONDS + " 秒", "全局扫描线程只判断哪些渠道到期，不代表所有平台同时采集。"),
                                settingsEntry("default_refresh_interval", "默认采集间隔", INSPIRATION_NEWS_SOURCE_DEFAULT_REFRESH_INTERVAL_SECONDS + " 秒", "每个渠道可独立配置 refreshIntervalSeconds。"),
                                settingsEntry("source_top_n", "单渠道 TopN", "默认 " + INSPIRATION_NEWS_SOURCE_TOP_N_DEFAULT + "，最大 " + INSPIRATION_NEWS_SOURCE_TOP_N_MAX, "首版限制单渠道最多 30 条热点，避免采集量失控。"),
                                settingsEntry("source_weight_range", "渠道权重范围", INSPIRATION_NEWS_SOURCE_WEIGHT_MIN + "-" + INSPIRATION_NEWS_SOURCE_WEIGHT_MAX, "100 表示 1.00 倍；只用于渠道可信度边界，不替代排名主算法。"),
                                settingsEntry("public_retention", "公共热点保留", HOTSPOT_RETENTION_PUBLIC_ITEM_DAYS + " 天", "公共热点过期且持续未出现后清理。"),
                                settingsEntry("collect_record_retention", "采集记录保留", HOTSPOT_RETENTION_PUBLIC_ITEM_DAYS + " 天", "采集记录、诊断摘要和风险事实统一滚动保留 7 天。"),
                                settingsEntry("observation_retention", "观测记录保留", HOTSPOT_RETENTION_PUBLIC_ITEM_DAYS + " 天", "原始观测按日期分区保留 7 天，不维护未实现的分层聚合口径。")
                        ),
                        List.of("用户刷新列表不会访问外部平台。", "管理员补采和验证必须走受控 Command / Job 链路。")
                ),
                settingsSection(
                        "quality",
                        "质量规则",
                        "collect-record-quality-v1",
                        INSPIRATION_NEWS_SETTINGS_STATUS,
                        "渠道健康按采集状态、字段覆盖、错误摘要、风险等级和最近采集记录综合判断。",
                        List.of(
                                settingsEntry("coverage_fields", "字段覆盖", "封面、发布时间、热度证据、URL", "后台平台列表展示覆盖率，解释前台为什么缺封面或时间。"),
                                settingsEntry("record_health", "采集健康", "成功、失败、部分失败、跳过、延迟", "用于判断渠道是否健康、降级或失败。"),
                                settingsEntry("risk_summary", "异常风险", "反爬、授权、条款、解析漂移、依赖缺失", "渠道异常合入采集记录诊断，不再维护独立风险台账。"),
                                settingsEntry("validation", "渠道验证", "样例验证只写采集记录", "管理员验证渠道不直接写热点事实。")
                        ),
                        List.of("质量指标服务于排障和解释，不作为用户侧噪音入口。", "渠道故障必须可定位到来源、阶段和下一步动作。")
                )
        );
    }

    private AdminInspirationNewsSettingsVO.LifecycleAction settingsLifecycleAction(String key, String label, boolean enabled, String description) {
        return AdminInspirationNewsSettingsVO.LifecycleAction.builder()
                .key(key)
                .label(label)
                .enabled(enabled)
                .description(description)
                .build();
    }

    private AdminInspirationNewsSettingsVO.Section settingsSection(
            String key,
            String title,
            String version,
            String status,
            String summary,
            List<AdminInspirationNewsSettingsVO.Entry> entries,
            List<String> principles
    ) {
        return AdminInspirationNewsSettingsVO.Section.builder()
                .key(key)
                .title(title)
                .version(version)
                .status(status)
                .summary(summary)
                .entries(entries)
                .principles(principles)
                .build();
    }

    private AdminInspirationNewsSettingsVO.Entry settingsEntry(String key, String label, String value, String description) {
        return AdminInspirationNewsSettingsVO.Entry.builder()
                .key(key)
                .label(label)
                .value(value)
                .description(description)
                .build();
    }

    private List<AdminChannelVO> toChannels(ArrayNode payload) {
        List<AdminChannelVO> result = new ArrayList<>();
        ArrayNode source = payload == null ? arrayNode() : payload;
        for (JsonNode item : source) {
            if (item instanceof ObjectNode object) {
                result.add(AdminChannelVO.builder()
                        .id(longValue(object.get("id")))
                        .name(text(object.get("name")))
                        .sourceKey(text(firstValue(object, "sourceKey", "source_key")))
                        .enabled(boolValue(object.get("enabled")))
                        .weight(intValue(object.get("weight")))
                        .description(text(object.get("description")))
                        .build());
            }
        }
        return result;
    }

    private List<AdminUserVO> toUsers(ArrayNode payload) {
        List<AdminUserVO> result = new ArrayList<>();
        ArrayNode source = payload == null ? arrayNode() : payload;
        for (JsonNode item : source) {
            if (item instanceof ObjectNode object) {
                result.add(AdminUserVO.builder()
                        .id(longValue(object.get("id")))
                        .name(text(object.get("name")))
                        .role(text(object.get("role")))
                        .createdAt(text(firstValue(object, "createdAt", "created_at")))
                        .build());
            }
        }
        return result;
    }

    private List<AdminTaskVO> toTasks(ArrayNode payload) {
        List<AdminTaskVO> result = new ArrayList<>();
        ArrayNode source = payload == null ? arrayNode() : payload;
        for (JsonNode item : source) {
            if (item instanceof ObjectNode object) {
                result.add(toTask(object));
            }
        }
        return result;
    }

    private AdminTaskVO toTask(ObjectNode task) {
        return AdminTaskVO.builder()
                .id(longValue(task.get("id")))
                .jobId(longValue(firstValue(task, "jobId", "job_id")))
                .workspaceId(longValue(firstValue(task, "workspaceId", "workspace_id")))
                .commandId(longValue(firstValue(task, "commandId", "command_id")))
                .userId(longValue(firstValue(task, "userId", "user_id")))
                .accountId(longValue(firstValue(task, "accountId", "account_id")))
                .articleId(longValue(firstValue(task, "articleId", "article_id")))
                .type(text(task.get("type")))
                .displayType(text(firstValue(task, "displayType", "display_type")))
                .status(text(task.get("status")))
                .statusLabel(text(firstValue(task, "statusLabel", "status_label")))
                .input(toCamelNode(task.get("input")))
                .output(toCamelNode(task.get("output")))
                .message(text(task.get("message")))
                .attempts(intValue(task.get("attempts")))
                .maxAttempts(intValue(firstValue(task, "maxAttempts", "max_attempts")))
                .timeoutSeconds(intValue(firstValue(task, "timeoutSeconds", "timeout_seconds")))
                .cancelRequested(boolValue(firstValue(task, "cancelRequested", "cancel_requested")))
                .cancelRequestedAt(text(firstValue(task, "cancelRequestedAt", "cancel_requested_at")))
                .startedAt(text(firstValue(task, "startedAt", "started_at")))
                .finishedAt(text(firstValue(task, "finishedAt", "finished_at")))
                .workerId(text(firstValue(task, "workerId", "worker_id")))
                .leaseExpiresAt(text(firstValue(task, "leaseExpiresAt", "lease_expires_at")))
                .leaseOwner(text(firstValue(task, "leaseOwner", "lease_owner")))
                .leaseExpireTime(text(firstValue(task, "leaseExpireTime", "lease_expire_time")))
                .lastHeartbeatTime(text(firstValue(task, "lastHeartbeatTime", "last_heartbeat_time")))
                .createdAt(text(firstValue(task, "createdAt", "created_at")))
                .updatedAt(text(firstValue(task, "updatedAt", "updated_at")))
                .accountName(text(firstValue(task, "accountName", "account_name")))
                .build();
    }

    private ObjectNode firstObject(ObjectNode payload, String... keys) {
        Object value = firstValue(payload, keys);
        return value instanceof ObjectNode object ? object : objectNode();
    }

    private ArrayNode firstArray(ObjectNode payload, String... keys) {
        Object value = firstValue(payload, keys);
        return value instanceof ArrayNode array ? array : arrayNode();
    }

    private Object firstValue(ObjectNode payload, String... keys) {
        if (payload == null || keys == null) {
            return null;
        }
        for (String key : keys) {
            if (payload.has(key)) {
                return payload.get(key);
            }
        }
        return null;
    }

    private ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    private ArrayNode arrayNode() {
        return OBJECT_MAPPER.createArrayNode();
    }

    private String toJsonString(JsonNode value) {
        try {
            return OBJECT_MAPPER.writeValueAsString(value == null ? objectNode() : value);
        } catch (Exception ignored) {
            return "{}";
        }
    }

    private JsonNode toCamelNode(Object value) {
        if (value == null) {
            return NullNode.getInstance();
        }
        try {
            JsonNode source = value instanceof JsonNode node ? node : OBJECT_MAPPER.valueToTree(value);
            return camelize(source);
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

    private Boolean boolValue(Object value) {
        if (value instanceof Boolean bool) {
            return bool;
        }
        return Boolean.parseBoolean(text(value));
    }

    private Integer intValue(Object value) {
        Long parsed = longValue(value);
        return parsed == null ? 0 : parsed.intValue();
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
        if (value instanceof JsonNode node) {
            if (node.isMissingNode() || node.isNull()) {
                return "";
            }
            if (node instanceof POJONode pojoNode) {
                Object pojo = pojoNode.getPojo();
                return pojo == null ? "" : String.valueOf(pojo).trim();
            }
            return node.isValueNode() ? node.asText() : node.toString();
        }
        return String.valueOf(value == null ? "" : value).trim();
    }

    private String valueOrEmpty(Object value) {
        if (value instanceof JsonNode node) {
            if (node.isMissingNode() || node.isNull()) {
                return "";
            }
            if (node instanceof POJONode pojoNode) {
                Object pojo = pojoNode.getPojo();
                return pojo == null ? "" : String.valueOf(pojo);
            }
            return node.isValueNode() ? node.asText() : node.toString();
        }
        return value == null ? "" : String.valueOf(value);
    }

    private WorkspaceRequestContext adminWorkspaceContext(UserRefDTO user) {
        Long workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name());
        return WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(user.userId())
                .memberRole(WorkspaceService.ROLE_ADMIN)
                .requestSource("web")
                .traceId(UUID.randomUUID().toString())
                .build();
    }

    private CommandRefDTO createAdminCommand(UserRefDTO user, String commandType, String commandEntry, ObjectNode requestJson) {
        WorkspaceRequestContext context = adminWorkspaceContext(user);
        ObjectNode metaJson = objectNode();
        metaJson.put("commandEntry", valueOrEmpty(commandEntry));
        metaJson.put("adminAction", valueOrEmpty(commandType));

        CommandCreateForm request = new CommandCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setCommandType(commandType);
        request.setCommandSource("web");
        request.setIdempotencyKey("admin:" + commandType + ":" + user.userId() + ":" + context.getTraceId());
        request.setRiskLevel("normal");
        request.setRequiresConfirmation(false);
        request.setRequestJson(toJsonString(requestJson));
        request.setPolicySnapshotJson("{}");
        request.setMetaJson(toJsonString(metaJson));
        return commandApplicationService.createCommandRef(context, request);
    }

    private ObjectNode adminRequestJson(String targetKey, Object targetValue, ObjectNode payload) {
        ObjectNode result = objectNode();
        result.put("target", valueOrEmpty(targetKey));
        if (targetValue != null) {
            result.set("targetValue", OBJECT_MAPPER.valueToTree(targetValue));
        }
        result.set("payload", payload == null ? objectNode() : payload);
        return result;
    }

    private InspirationNewsConfigProfileUpdate inspirationNewsConfigProfileUpdate(UserRefDTO user, AdminInspirationNewsConfigProfileForm form) {
        return InspirationNewsConfigProfileUpdate.builder()
                .profileId(form == null ? null : form.getProfileId())
                .configType(form == null ? null : form.getConfigType())
                .configVersion(form == null ? null : form.getConfigVersion())
                .title(form == null ? null : form.getTitle())
                .summary(form == null ? null : form.getSummary())
                .configJson(form == null ? null : form.getConfigJson())
                .changeReason(form == null ? null : form.getChangeReason())
                .operatorUserId(user == null ? null : user.userId())
                .build();
    }

    private ObjectNode inspirationNewsConfigPayload(InspirationNewsConfigProfileUpdate update) {
        ObjectNode result = objectNode();
        if (update == null) {
            return result;
        }
        putIfPresent(result, "profileId", update.getProfileId());
        putIfPresent(result, "configType", update.getConfigType());
        putIfPresent(result, "configVersion", update.getConfigVersion());
        putIfPresent(result, "title", update.getTitle());
        putIfPresent(result, "summary", update.getSummary());
        putIfPresent(result, "configJson", update.getConfigJson());
        putIfPresent(result, "changeReason", update.getChangeReason());
        putIfPresent(result, "operatorUserId", update.getOperatorUserId());
        return result;
    }

    private ObjectNode hotspotParserPolicyPayload(
            Long channelId,
            String primaryEngine,
            String fallbackEngine,
            String shadowEngine
    ) {
        ObjectNode result = objectNode();
        putIfPresent(result, "channelId", channelId);
        putIfPresent(result, "primaryEngine", primaryEngine);
        putIfPresent(result, "fallbackEngine", fallbackEngine);
        putIfPresent(result, "shadowEngine", shadowEngine);
        return result;
    }

    private HotspotItemIndustryCorrectionUpdate hotspotIndustryCorrectionUpdate(UserRefDTO user, AdminHotspotIndustryCorrectionForm form) {
        return HotspotItemIndustryCorrectionUpdate.builder()
                .industryKeys(form == null || form.getIndustryKeys() == null ? List.of() : form.getIndustryKeys())
                .operatorUserId(user == null ? null : user.userId())
                .build();
    }

    private ObjectNode hotspotIndustryCorrectionPayload(HotspotItemIndustryCorrectionUpdate update) {
        ObjectNode result = objectNode();
        result.set("industryKeys", OBJECT_MAPPER.valueToTree(update == null || update.getIndustryKeys() == null ? List.of() : update.getIndustryKeys()));
        putIfPresent(result, "operatorUserId", update == null ? null : update.getOperatorUserId());
        return result;
    }

    private void putIfPresent(ObjectNode node, String field, Object value) {
        if (value != null) {
            node.set(field, OBJECT_MAPPER.valueToTree(value));
        }
    }

    private AdminInspirationNewsConfigProfileVO toAdminInspirationNewsConfigProfile(InspirationNewsConfigProfileDTO profile) {
        if (profile == null) {
            return null;
        }
        return AdminInspirationNewsConfigProfileVO.builder()
                .profileId(profile.getProfileId())
                .configType(valueOrEmpty(profile.getConfigType()))
                .configVersion(valueOrEmpty(profile.getConfigVersion()))
                .status(valueOrEmpty(profile.getStatus()))
                .title(valueOrEmpty(profile.getTitle()))
                .summary(valueOrEmpty(profile.getSummary()))
                .configJson(valueOrEmpty(profile.getConfigJson()))
                .impactPreviewJson(valueOrEmpty(profile.getImpactPreviewJson()))
                .changeReason(valueOrEmpty(profile.getChangeReason()))
                .publishedTime(profile.getPublishedTime())
                .archivedTime(profile.getArchivedTime())
                .operatorUserId(profile.getOperatorUserId())
                .createTime(profile.getCreateTime())
                .updateTime(profile.getUpdateTime())
                .build();
    }

    private AdminInspirationNewsConfigActionVO toAdminInspirationNewsConfigAction(String message, InspirationNewsConfigProfileDTO profile, CommandRefDTO command) {
        return AdminInspirationNewsConfigActionVO.builder()
                .message(valueOrEmpty(message))
                .profile(toAdminInspirationNewsConfigProfile(profile))
                .commandId(command == null ? null : command.commandId())
                .commandStatus(command == null ? "" : valueOrEmpty(command.status()))
                .traceId(command == null ? "" : valueOrEmpty(command.traceId()))
                .build();
    }

    private AdminHotspotParserPolicyVO toAdminHotspotParserPolicy(
            String message,
            HotspotChannelParserPolicyDTO policy,
            CommandRefDTO command
    ) {
        HotspotChannelParserPolicyDTO source = policy == null
                ? HotspotChannelParserPolicyDTO.builder().build()
                : policy;
        return AdminHotspotParserPolicyVO.builder()
                .message(valueOrEmpty(message))
                .channelId(source.getChannelId())
                .channelKey(valueOrEmpty(source.getChannelKey()))
                .channelName(valueOrEmpty(source.getChannelName()))
                .collectMode(valueOrEmpty(source.getCollectMode()))
                .primaryEngine(valueOrEmpty(source.getPrimaryEngine()))
                .fallbackEngine(valueOrEmpty(source.getFallbackEngine()))
                .shadowEngine(valueOrEmpty(source.getShadowEngine()))
                .configJson(valueOrEmpty(source.getConfigJson()))
                .operatorUserId(source.getOperatorUserId())
                .updateTime(source.getUpdateTime())
                .commandId(command == null ? null : command.commandId())
                .commandStatus(command == null ? "" : valueOrEmpty(command.status()))
                .traceId(command == null ? "" : valueOrEmpty(command.traceId()))
                .build();
    }

    private AdminHotspotChannelVO toAdminHotspotChannel(HotspotChannelAdminDTO channel) {
        if (channel == null) {
            return null;
        }
        return AdminHotspotChannelVO.builder()
                .channelId(channel.getChannelId())
                .channelKey(valueOrEmpty(channel.getChannelKey()))
                .channelName(valueOrEmpty(channel.getChannelName()))
                .sourceKind(valueOrEmpty(channel.getSourceKind()))
                .hotlistEnabled(Boolean.TRUE.equals(channel.getHotlistEnabled()))
                .subscriptionEnabled(Boolean.TRUE.equals(channel.getSubscriptionEnabled()))
                .channelProjectRefs(channel.getChannelProjectRefs() == null ? List.of() : channel.getChannelProjectRefs())
                .channelProjectRefsJson(valueOrEmpty(channel.getChannelProjectRefsJson()))
                .collectMode(valueOrEmpty(channel.getCollectMode()))
                .authMode(valueOrEmpty(channel.getAuthMode()))
                .priority(channel.getPriority())
                .platformKey(valueOrEmpty(channel.getPlatformKey()))
                .platformName(valueOrEmpty(channel.getPlatformName()))
                .region(valueOrEmpty(channel.getRegion()))
                .language(valueOrEmpty(channel.getLanguage()))
                .contentType(valueOrEmpty(channel.getContentType()))
                .defaultIndustry(valueOrEmpty(channel.getDefaultIndustry()))
                .profileVersion(valueOrEmpty(channel.getProfileVersion()))
                .profileJson(valueOrEmpty(channel.getProfileJson()))
                .boardKey(valueOrEmpty(channel.getBoardKey()))
                .collectionMode(valueOrEmpty(channel.getCollectionMode()))
                .timeWindow(valueOrEmpty(channel.getTimeWindow()))
                .mediaType(valueOrEmpty(channel.getMediaType()))
                .sourceTopN(channel.getSourceTopN())
                .sourceTimezone(valueOrEmpty(channel.getSourceTimezone()))
                .catalogStatus(valueOrEmpty(channel.getCatalogStatus()))
                .runtimeStatus(valueOrEmpty(channel.getRuntimeStatus()))
                .collectionAllowed(channel.getCollectionAllowed())
                .robotsPolicy(valueOrEmpty(channel.getRobotsPolicy()))
                .termsRisk(valueOrEmpty(channel.getTermsRisk()))
                .commercialUseAllowed(channel.getCommercialUseAllowed())
                .legalBlocked(channel.getLegalBlocked())
                .allowedCollectionModesJson(valueOrEmpty(channel.getAllowedCollectionModesJson()))
                .runtimeBudgetJson(valueOrEmpty(channel.getRuntimeBudgetJson()))
                .refreshIntervalSeconds(channel.getRefreshIntervalSeconds())
                .adaptiveRefreshAlgorithmVersion(valueOrEmpty(channel.getAdaptiveRefreshAlgorithmVersion()))
                .refreshReasonCode(valueOrEmpty(channel.getRefreshReasonCode()))
                .effectiveRefreshIntervalSeconds(channel.getEffectiveRefreshIntervalSeconds())
                .previousRefreshIntervalSeconds(channel.getPreviousRefreshIntervalSeconds())
                .changeIntervalEwmaSeconds(channel.getChangeIntervalEwmaSeconds())
                .unchangedStreak(channel.getUnchangedStreak())
                .sourceHintSeconds(channel.getSourceHintSeconds())
                .refreshDecisionTime(channel.getRefreshDecisionTime())
                .nextCollectTime(channel.getNextCollectTime())
                .dataStalenessSeconds(channel.getDataStalenessSeconds())
                .maxStalenessSeconds(channel.getMaxStalenessSeconds())
                .dataStalenessStatus(valueOrEmpty(channel.getDataStalenessStatus()))
                .dataFreshnessTime(channel.getDataFreshnessTime())
                .activationStatus(valueOrEmpty(channel.getActivationStatus()))
                .manualRequired(channel.getManualRequired())
                .manualRequiredReason(valueOrEmpty(channel.getManualRequiredReason()))
                .manualRequiredTime(channel.getManualRequiredTime())
                .lastCollectRecordId(channel.getLastCollectRecordId())
                .failureEvidenceAvailable(channel.getFailureEvidenceAvailable())
                .failureEvidenceContentType(valueOrEmpty(channel.getFailureEvidenceContentType()))
                .failureEvidenceSizeBytes(channel.getFailureEvidenceSizeBytes())
                .failureEvidenceExpiresTime(channel.getFailureEvidenceExpiresTime())
                .recoveryAvailable(channel.getRecoveryAvailable())
                .manualWeight(channel.getManualWeight())
                .authRequired(channel.getAuthRequired())
                .antiBotLevel(valueOrEmpty(channel.getAntiBotLevel()))
                .status(valueOrEmpty(channel.getStatus()))
                .licenseRisk(valueOrEmpty(channel.getLicenseRisk()))
                .healthStatus(valueOrEmpty(channel.getHealthStatus()))
                .homeUrl(valueOrEmpty(channel.getHomeUrl()))
                .rawConfigJson(valueOrEmpty(channel.getRawConfigJson()))
                .parserPrimaryEngine(valueOrEmpty(channel.getParserPrimaryEngine()))
                .parserFallbackEngine(valueOrEmpty(channel.getParserFallbackEngine()))
                .parserShadowEngine(valueOrEmpty(channel.getParserShadowEngine()))
                .parserSelectedEngine(valueOrEmpty(channel.getParserSelectedEngine()))
                .parserSelectedEngineVersion(valueOrEmpty(channel.getParserSelectedEngineVersion()))
                .parserFallbackAttempted(channel.getParserFallbackAttempted())
                .parserFallbackSucceeded(channel.getParserFallbackSucceeded())
                .parserShadowAttempted(channel.getParserShadowAttempted())
                .parserShadowSucceeded(channel.getParserShadowSucceeded())
                .parserShadowDifferenceCount(channel.getParserShadowDifferenceCount())
                .parserShadowSevereDifferenceCount(channel.getParserShadowSevereDifferenceCount())
                .parserCandidateReady(channel.getParserCandidateReady())
                .parserRollbackRecommended(channel.getParserRollbackRecommended())
                .parserDiagnosticJson(valueOrEmpty(channel.getParserDiagnosticJson()))
                .collectable(channel.getCollectable())
                .collectBlockReason(valueOrEmpty(channel.getCollectBlockReason()))
                .consecutiveSuccessCount(channel.getConsecutiveSuccessCount())
                .consecutiveFailureCount(channel.getConsecutiveFailureCount())
                .lastSuccessTime(channel.getLastSuccessTime())
                .lastFailureTime(channel.getLastFailureTime())
                .lastErrorCode(valueOrEmpty(channel.getLastErrorCode()))
                .lastErrorMessage(valueOrEmpty(channel.getLastErrorMessage()))
                .avgLatencyMillis(channel.getAvgLatencyMillis())
                .lastRunTriggerType(valueOrEmpty(channel.getLastRunTriggerType()))
                .lastRunStatus(valueOrEmpty(channel.getLastRunStatus()))
                .lastRunStartedTime(channel.getLastRunStartedTime())
                .lastRunFinishedTime(channel.getLastRunFinishedTime())
                .lastFetchedCount(channel.getLastFetchedCount())
                .lastInsertedCount(channel.getLastInsertedCount())
                .lastUpdatedCount(channel.getLastUpdatedCount())
                .lastFailedCount(channel.getLastFailedCount())
                .lastRunErrorCode(valueOrEmpty(channel.getLastRunErrorCode()))
                .lastRunErrorMessage(valueOrEmpty(channel.getLastRunErrorMessage()))
                .lastRunLatencyMillis(channel.getLastRunLatencyMillis())
                .qualityScore(channel.getQualityScore())
                .qualityLevel(valueOrEmpty(channel.getQualityLevel()))
                .qualityReason(valueOrEmpty(channel.getQualityReason()))
                .build();
    }

    private AdminInspirationNewsPlatformVO toAdminInspirationNewsPlatform(InspirationNewsPlatformDTO platform) {
        if (platform == null) {
            return null;
        }
        return AdminInspirationNewsPlatformVO.builder()
                .platformKey(valueOrEmpty(platform.getPlatformKey()))
                .platformName(valueOrEmpty(platform.getPlatformName()))
                .region(valueOrEmpty(platform.getRegion()))
                .language(valueOrEmpty(platform.getLanguage()))
                .contentType(valueOrEmpty(platform.getContentType()))
                .defaultIndustry(valueOrEmpty(platform.getDefaultIndustry()))
                .channelKeys(platform.getChannelKeys() == null ? List.of() : platform.getChannelKeys())
                .collectModes(platform.getCollectModes() == null ? List.of() : platform.getCollectModes())
                .channelTypes(platform.getChannelTypes() == null ? List.of() : platform.getChannelTypes())
                .defaultIndustries(platform.getDefaultIndustries() == null ? List.of() : platform.getDefaultIndustries())
                .channelCount(platform.getChannelCount())
                .activeChannelCount(platform.getActiveChannelCount())
                .pausedChannelCount(platform.getPausedChannelCount())
                .restrictedChannelCount(platform.getRestrictedChannelCount())
                .authRequiredChannelCount(platform.getAuthRequiredChannelCount())
                .disabledChannelCount(platform.getDisabledChannelCount())
                .collectableChannelCount(platform.getCollectableChannelCount())
                .healthStatus(valueOrEmpty(platform.getHealthStatus()))
                .qualityScore(platform.getQualityScore())
                .qualityLevel(valueOrEmpty(platform.getQualityLevel()))
                .qualityReason(valueOrEmpty(platform.getQualityReason()))
                .collectionStatus(valueOrEmpty(platform.getCollectionStatus()))
                .lastRunTriggerType(valueOrEmpty(platform.getLastRunTriggerType()))
                .lastRunStatus(valueOrEmpty(platform.getLastRunStatus()))
                .lastRunStartedTime(platform.getLastRunStartedTime())
                .lastRunFinishedTime(platform.getLastRunFinishedTime())
                .nextCollectTime(platform.getNextCollectTime())
                .fetchedCount24h(platform.getFetchedCount24h())
                .insertedCount24h(platform.getInsertedCount24h())
                .updatedCount24h(platform.getUpdatedCount24h())
                .failedCount24h(platform.getFailedCount24h())
                .activeHotspotCount(platform.getActiveHotspotCount())
                .coverCoverageRate(platform.getCoverCoverageRate())
                .publishedAtCoverageRate(platform.getPublishedAtCoverageRate())
                .heatEvidenceCoverageRate(platform.getHeatEvidenceCoverageRate())
                .hasRankEvidence(platform.getHasRankEvidence())
                .hasMetricEvidence(platform.getHasMetricEvidence())
                .heatVersion(valueOrEmpty(platform.getHeatVersion()))
                .openRiskCount(platform.getOpenRiskCount())
                .highestRiskLevel(valueOrEmpty(platform.getHighestRiskLevel()))
                .latestErrorCode(valueOrEmpty(platform.getLatestErrorCode()))
                .latestErrorMessage(valueOrEmpty(platform.getLatestErrorMessage()))
                .build();
    }

    private AdminInspirationNewsPlatformItemVO toAdminInspirationNewsPlatformItem(InspirationNewsPlatformItemDTO item) {
        if (item == null) {
            return null;
        }
        return AdminInspirationNewsPlatformItemVO.builder()
                .channelItemId(item.getChannelItemId())
                .itemId(item.getItemId())
                .platformKey(valueOrEmpty(item.getPlatformKey()))
                .channelKey(valueOrEmpty(item.getChannelKey()))
                .title(valueOrEmpty(item.getTitle()))
                .author(valueOrEmpty(item.getAuthor()))
                .sourceUrl(valueOrEmpty(item.getSourceUrl()))
                .coverUrl(valueOrEmpty(item.getCoverUrl()))
                .latestRank(item.getLatestRank())
                .latestRawHotText(valueOrEmpty(item.getLatestRawHotText()))
                .latestRawHotValue(item.getLatestRawHotValue())
                .heatScore(item.getHeatScore())
                .metricType(valueOrEmpty(item.getMetricType()))
                .metricUnit(valueOrEmpty(item.getMetricUnit()))
                .heatVersion(valueOrEmpty(item.getHeatVersion()))
                .heatReason(valueOrEmpty(item.getHeatReason()))
                .publishedAt(valueOrEmpty(item.getPublishedAt()))
                .publishedTime(item.getPublishedTime())
                .firstSeenTime(item.getFirstSeenTime())
                .lastSeenTime(item.getLastSeenTime())
                .build();
    }

    private AdminInspirationNewsPlatformRunVO toAdminInspirationNewsPlatformRun(InspirationNewsPlatformRunDTO run) {
        if (run == null) {
            return null;
        }
        return AdminInspirationNewsPlatformRunVO.builder()
                .runId(run.getRunId())
                .channelId(run.getChannelId())
                .channelKey(valueOrEmpty(run.getChannelKey()))
                .triggerType(valueOrEmpty(run.getTriggerType()))
                .batchId(valueOrEmpty(run.getBatchId()))
                .status(valueOrEmpty(run.getStatus()))
                .startedTime(run.getStartedTime())
                .finishedTime(run.getFinishedTime())
                .fetchedCount(run.getFetchedCount())
                .insertedCount(run.getInsertedCount())
                .updatedCount(run.getUpdatedCount())
                .failedCount(run.getFailedCount())
                .errorCode(valueOrEmpty(run.getErrorCode()))
                .errorMessage(valueOrEmpty(run.getErrorMessage()))
                .latencyMillis(run.getLatencyMillis())
                .operatorUserId(run.getOperatorUserId())
                .build();
    }

    private AdminHotspotIndustryCorrectionVO toAdminHotspotIndustryCorrection(HotspotItemIndustryCorrectionDTO result, CommandRefDTO command) {
        HotspotItemIndustryCorrectionDTO source = result == null
                ? HotspotItemIndustryCorrectionDTO.builder().industries(List.of()).build()
                : result;
        return AdminHotspotIndustryCorrectionVO.builder()
                .message("热点行业修正已保存。")
                .itemId(source.getItemId())
                .industries(source.getIndustries() == null
                        ? List.of()
                        : source.getIndustries().stream().map(this::toAdminHotspotIndustryCorrectionIndustry).toList())
                .commandId(command == null ? null : command.commandId())
                .commandStatus(command == null ? "" : valueOrEmpty(command.status()))
                .traceId(command == null ? "" : valueOrEmpty(command.traceId()))
                .build();
    }

    private AdminHotspotIndustryCorrectionVO.Industry toAdminHotspotIndustryCorrectionIndustry(HotspotItemIndustryCorrectionDTO.Industry industry) {
        if (industry == null) {
            return null;
        }
        return AdminHotspotIndustryCorrectionVO.Industry.builder()
                .key(valueOrEmpty(industry.getKey()))
                .label(valueOrEmpty(industry.getLabel()))
                .confidence(industry.getConfidence() == null ? null : industry.getConfidence().doubleValue())
                .evidence(valueOrEmpty(industry.getEvidence()))
                .classifierVersion(valueOrEmpty(industry.getClassifierVersion()))
                .classifiedBy(valueOrEmpty(industry.getClassifiedBy()))
                .manualCorrected(Boolean.TRUE.equals(industry.getManualCorrected()))
                .build();
    }

    private ArrayNode taskRowsPayload(List<JobTaskRowDTO> rows) {
        if (rows == null || rows.isEmpty()) {
            return arrayNode();
        }
        return OBJECT_MAPPER.valueToTree(rows);
    }

    private QueueSettingsUpdate queueSettingsUpdate(AdminQueueSettingsForm form) {
        return QueueSettingsUpdate.builder()
                .dispatchEnabled(form == null || Boolean.TRUE.equals(form.getDispatchEnabled()))
                .maxConcurrency(form == null || form.getMaxConcurrency() == null
                        ? QueueSettingsSnapshot.DEFAULT_MAX_CONCURRENCY
                        : form.getMaxConcurrency())
                .hotspotReservedPercent(form == null || form.getHotspotReservedPercent() == null
                        ? QueueSettingsSnapshot.DEFAULT_HOTSPOT_RESERVED_PERCENT
                        : form.getHotspotReservedPercent())
                .generalReservedPercent(form == null || form.getGeneralReservedPercent() == null
                        ? QueueSettingsSnapshot.DEFAULT_GENERAL_RESERVED_PERCENT
                        : form.getGeneralReservedPercent())
                .pollIntervalSeconds(form == null || form.getPollIntervalSeconds() == null ? 1 : form.getPollIntervalSeconds())
                .defaultTimeoutSeconds(form == null || form.getDefaultTimeoutSeconds() == null ? 300 : form.getDefaultTimeoutSeconds())
                .graceTimeoutSeconds(form == null || form.getGraceTimeoutSeconds() == null ? 10 : form.getGraceTimeoutSeconds())
                .build();
    }

    private ObjectNode queueRequestPayload(QueueSettingsUpdate update) {
        ObjectNode result = objectNode();
        result.put("dispatchEnabled", update != null && Boolean.TRUE.equals(update.getDispatchEnabled()));
        result.put(
                "maxConcurrency",
                update == null || update.getMaxConcurrency() == null
                        ? QueueSettingsSnapshot.DEFAULT_MAX_CONCURRENCY
                        : update.getMaxConcurrency()
        );
        result.put(
                "hotspotReservedPercent",
                update == null || update.getHotspotReservedPercent() == null
                        ? QueueSettingsSnapshot.DEFAULT_HOTSPOT_RESERVED_PERCENT
                        : update.getHotspotReservedPercent()
        );
        result.put(
                "generalReservedPercent",
                update == null || update.getGeneralReservedPercent() == null
                        ? QueueSettingsSnapshot.DEFAULT_GENERAL_RESERVED_PERCENT
                        : update.getGeneralReservedPercent()
        );
        result.put("pollIntervalSeconds", update == null || update.getPollIntervalSeconds() == null ? 1 : update.getPollIntervalSeconds());
        result.put("defaultTimeoutSeconds", update == null || update.getDefaultTimeoutSeconds() == null ? 300 : update.getDefaultTimeoutSeconds());
        result.put("graceTimeoutSeconds", update == null || update.getGraceTimeoutSeconds() == null ? 10 : update.getGraceTimeoutSeconds());
        return result;
    }

    private void appendCommandMeta(ObjectNode result, CommandRefDTO command) {
        if (result == null || command == null) {
            return;
        }
        result.put("commandId", command.commandId());
        result.put("commandStatus", valueOrEmpty(command.status()));
        result.put("traceId", valueOrEmpty(command.traceId()));
    }

    /**
     * 查询后台用户列表。
     *
     * @return 用户列表
     */
    private List<UserRefDTO> listUsers() {
        return userReferenceService.listUserRefsForAdmin();
    }

    /**
     * 查询后台账号列表。
     *
     * @return 账号列表
     */
    private List<PlatformAccountShellDTO> listAccounts() {
        return platformAccountReferenceService.listShellsForAdmin();
    }

    /**
     * 构造后台指标对象。
     *
     * @param users    用户数量
     * @param accounts 账号数量
     * @param tasks    任务数量
     * @return 指标对象
     */
    private ObjectNode metrics(int users, int accounts, int tasks) {
        ObjectNode result = objectNode();
        result.put("users", users);
        result.put("accounts", accounts);
        result.put("tasks", tasks);
        return result;
    }

    /**
     * 序列化后台用户列表。
     *
     * @param users 用户引用快照列表
     * @return 用户响应列表
     */
    private ArrayNode serializeAdminUsers(List<UserRefDTO> users) {
        ArrayNode result = arrayNode();
        for (UserRefDTO user : users) {
            result.add(serializeAdminUser(user));
        }
        return result;
    }

    /**
     * 序列化后台用户。
     *
     * @param user 用户引用快照
     * @return 用户响应
     */
    private ObjectNode serializeAdminUser(UserRefDTO user) {
        ObjectNode result = objectNode();
        result.put("id", user.userId());
        result.put("name", valueOrEmpty(user.name()));
        result.put("role", valueOrEmpty(user.role()));
        result.put("created_at", formatDateTime(user.createTime()));
        return result;
    }

    /**
     * 格式化时间。
     *
     * @param value 时间值
     * @return 时间文本
     */
    private String formatDateTime(LocalDateTime value) {
        return value == null ? "" : DATE_TIME_FORMATTER.format(value);
    }
}
