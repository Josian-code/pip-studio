package com.pip.studio.module.operation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.content.model.dto.ArticleWorkspaceRowDTO;
import com.pip.studio.module.content.model.vo.ArticleDraftQuotaVO;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.operation.model.vo.DashboardAlertsVO;
import com.pip.studio.module.operation.model.vo.DashboardContentPageVO;
import com.pip.studio.module.operation.model.vo.DashboardIdeasPageVO;
import com.pip.studio.module.operation.model.vo.DashboardPageVO;
import com.pip.studio.module.execution.model.dto.JobTaskRowDTO;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.ai.model.dto.ModelProfileSnapshot;
import com.pip.studio.module.ai.service.ImageModelRuntimeService;
import com.pip.studio.module.ai.service.TextModelRuntimeService;
import com.pip.studio.module.inspiration.model.form.HotspotListForm;
import com.pip.studio.module.inspiration.model.vo.HotspotInventoryVO;
import com.pip.studio.module.inspiration.model.vo.HotspotListVO;
import com.pip.studio.module.inspiration.model.vo.HotspotPaginationVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotLiveQueryService;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.material.model.dto.StyleLibraryItemDTO;
import com.pip.studio.module.material.model.dto.TemplateOptionDTO;
import com.pip.studio.module.material.service.TemplateOptionService;
import com.pip.studio.module.material.service.StyleLibraryService;
import com.pip.studio.module.admin.service.SystemSettingService;
import com.pip.studio.module.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 首页工作台服务，负责工作台聚合、作品分页和提醒中心。
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    /**
     * 工作台响应 JSON 转换器。
     */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * 首页作品默认返回数量。
     */
    private static final int DEFAULT_WORKS_LIMIT = 10;
    /**
     * 首页灵感默认返回数量。
     */
    private static final int DEFAULT_IDEAS_LIMIT = 10;
    private final UserService userService;
    private final ContentService contentApplicationService;
    private final JobService jobApplicationService;
    private final PlatformAccountService platformAccountService;
    private final TemplateOptionService templateOptionService;
    private final StyleLibraryService styleLibraryService;
    private final SystemSettingService systemSettingService;
    private final HotspotLiveQueryService hotspotLiveQueryService;
    private final TextModelRuntimeService textModelRuntimeService;
    private final ImageModelRuntimeService imageModelRuntimeService;
    private final WorkspaceService workspaceApplicationService;

    /**
     * 按用户 ID 读取工作台运行所需的完整用户配置。
     *
     * @param userId 当前用户 ID
     * @return Dashboard 用户上下文
     */
    private DashboardUserContext requireDashboardUser(Long userId) {
        UserRefDTO user = userService.requireUserRef(userId);
        Long workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name());
        return new DashboardUserContext(user, workspaceId);
    }

    /**
     * 查询首页工作台聚合数据。
     *
     * @param userId 当前用户 ID
     * @return typed 工作台聚合响应
     */
    public DashboardPageVO dashboard(Long userId) {
        return dashboard(requireDashboardUser(userId));
    }

    /**
     * 查询首页工作台聚合数据。
     *
     * @param user 当前用户
     * @return typed 工作台聚合响应
     */
    DashboardPageVO dashboard(DashboardUserContext user) {
        return toDashboard(dashboardPayload(user));
    }

    /**
     * 构造首页工作台聚合数据。
     *
     * @param context 当前用户上下文
     * @return 工作台聚合响应
     */
    private ObjectNode dashboardPayload(DashboardUserContext context) {
        Long userId = context.userId();
        Long workspaceId = context.workspaceId();
        PlatformAccountShellDTO account = platformAccountService.activeShell(userId);
        HotspotListVO ideaPayload = hotspotLiveQueryService.listHotspots(hotspotListForm(DEFAULT_IDEAS_LIMIT, 0, ""));
        ArrayNode ideas = hotspotItemsPayload(ideaPayload);
        List<ArticleWorkspaceRowDTO> works = contentApplicationService.listWorkspaceResultRows(workspaceId, null, DEFAULT_WORKS_LIMIT, 0);
        long worksTotal = contentApplicationService.countWorkspaceResults(workspaceId, null);

        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        result.put("ok", true);
        result.set("session", toNode(userService.buildSession(userId)));
        result.set("account", toNode(accountPayload(account, userId)));
        result.set("accounts", toNode(accountListPayload(userId)));
        result.set("hotspots", ideas);
        result.set("ideas", ideas.deepCopy());
        result.set("works", articleRowsPayload(works));
        result.set("drafts", articleRowsPayload(contentApplicationService.listWorkspaceDraftRows(workspaceId, null, 5)));
        result.set("records", articleRowsPayload(contentApplicationService.listWorkspacePublishedRows(workspaceId, null, 5)));
        result.set("recent_tasks", taskRowsPayload(jobApplicationService.listWorkspaceTaskRows(workspaceId, null, 8)));
        result.set("themes", templateOptionArray(templateOptionService.themeOptions()));
        result.set("styles", styleArray(styleLibraryService.listStyles(workspaceId, null)));
        result.set("personas", templateOptionArray(templateOptionService.personaOptions()));
        result.set("readiness", accountReadiness(account, context.user()));
        result.set("draft_quota", draftQuotaPayload(draftQuotaStatus(workspaceId)));
        result.set("alerts", arrayField(alertsPayload(context), "items"));
        result.set("hotspot_status", hotspotStatus(account));
        result.set("hotspot_inventory", hotspotInventoryPayload(ideaPayload.getHotspotInventory()));
        result.set("hotspot_settings", hotspotSettingsPayload());
        result.set("pagination", dashboardPagination(works, worksTotal, ideaPayload.getPagination()));
        return result;
    }

    /**
     * 查询工作台灵感热点分页数据。
     *
     * @param userId 当前用户 ID
     * @param limit  请求数量
     * @param offset 起始偏移
     * @param source 来源过滤
     * @return typed 灵感分页响应
     */
    public DashboardIdeasPageVO ideas(Long userId, Integer limit, Integer offset, String source) {
        return ideas(requireDashboardUser(userId), limit, offset, source);
    }

    /**
     * 查询工作台灵感热点分页数据。
     *
     * @param user   当前用户
     * @param limit  请求数量
     * @param offset 起始偏移
     * @param source 来源过滤
     * @return typed 灵感分页响应
     */
    DashboardIdeasPageVO ideas(DashboardUserContext user, Integer limit, Integer offset, String source) {
        return toIdeasPage(hotspotLiveQueryService.listHotspots(hotspotListForm(limit, offset, source)));
    }

    /**
     * 查询作品分页数据。
     *
     * @param userId 当前用户 ID
     * @param limit  请求数量
     * @param offset 起始偏移
     * @return typed 作品分页响应
     */
    public DashboardContentPageVO works(Long userId, Integer limit, Integer offset) {
        return works(requireDashboardUser(userId), limit, offset);
    }

    /**
     * 查询作品分页数据。
     *
     * @param user   当前用户
     * @param limit  请求数量
     * @param offset 起始偏移
     * @return typed 作品分页响应
     */
    DashboardContentPageVO works(DashboardUserContext user, Integer limit, Integer offset) {
        return toContentPage(worksPayload(user, limit, offset));
    }

    /**
     * 构造作品分页数据。
     *
     * @param context 当前用户上下文
     * @param limit  请求数量
     * @param offset 起始偏移
     * @return 作品分页响应
     */
    private ObjectNode worksPayload(DashboardUserContext context, Integer limit, Integer offset) {
        Long workspaceId = context.workspaceId();
        int safeLimit = clamp(limit == null ? DEFAULT_WORKS_LIMIT : limit, 1, 20);
        int safeOffset = Math.max(0, offset == null ? 0 : offset);
        List<ArticleWorkspaceRowDTO> rows = contentApplicationService.listWorkspaceResultRows(workspaceId, null, safeLimit, safeOffset);
        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        result.put("ok", true);
        result.set("items", articleRowsPayload(rows));
        result.set("pagination", paginationPayload(rows.size(), safeLimit, safeOffset, contentApplicationService.countWorkspaceResults(workspaceId, null)));
        return result;
    }

    /**
     * 查询工作台提醒中心。
     *
     * @param userId 当前用户 ID
     * @return typed 提醒中心响应
     */
    public DashboardAlertsVO alerts(Long userId) {
        return alerts(requireDashboardUser(userId));
    }

    /**
     * 查询工作台提醒中心。
     *
     * @param user 当前用户
     * @return typed 提醒中心响应
     */
    DashboardAlertsVO alerts(DashboardUserContext user) {
        return toAlerts(alertsPayload(user));
    }

    /**
     * 构造提醒中心数据。
     *
     * @param context 当前用户上下文
     * @return 提醒中心响应
     */
    private ObjectNode alertsPayload(DashboardUserContext context) {
        Long userId = context.userId();
        Long workspaceId = context.workspaceId();
        PlatformAccountShellDTO account = platformAccountService.activeShell(userId);
        List<PlatformAccountShellDTO> accounts = platformAccountService.shellList(userId);
        ObjectNode readiness = accountReadiness(account, context.user());
        JsonNode missing = field(readiness, "missing");
        List<JobTaskRowDTO> tasks = jobApplicationService.listWorkspaceTaskRows(workspaceId, null, 8);
        ArrayNode alerts = OBJECT_MAPPER.createArrayNode();

        if (accounts.isEmpty()) {
            alerts.add(alert("missing-account", "amber", List.of("配置授权"), "还没有接入内容账号", "先接入一个发布账号，后续可继续扩展更多平台。", "去配置", "openSettings"));
        }
        if (booleanValue(missing.get("llm"))) {
            alerts.add(alert("missing-llm", "amber", List.of("配置授权"), "正文模型未配置", "创作、改写和热点理解会受影响。", "去配置", "openSettings"));
        }
        if (booleanValue(missing.get("wechat"))) {
            alerts.add(alert("missing-publish-auth", "amber", List.of("配置授权"), "发布授权未完成", "内容可以生成，暂不能发送到对应平台。", "去配置", "openSettings"));
        }
        appendTaskAlerts(alerts, tasks);
        appendReadyWorkAlert(alerts, workspaceId);
        appendFailedChannelAlert(alerts, accounts);
        appendDraftQuotaAlert(alerts, workspaceId);

        ArrayNode visibleAlerts = filterDismissedAlerts(userId, alerts);
        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        result.put("ok", true);
        result.set("items", visibleAlerts);
        result.put("count", visibleAlerts.size());
        result.set("user", toNode(userService.buildShellUser(userId)));
        result.set("account", toNode(accountPayload(account, userId)));
        return result;
    }

    /**
     * 关闭指定提醒并返回 typed 提醒中心响应。
     *
     * @param userId  当前用户 ID
     * @param alertId 提醒 ID
     * @return typed 提醒中心响应
     */
    @Transactional(rollbackFor = Exception.class)
    public DashboardAlertsVO dismissAlertTyped(Long userId, String alertId) {
        return dismissAlertTyped(requireDashboardUser(userId), alertId);
    }

    /**
     * 关闭指定提醒并返回 typed 提醒中心响应。
     *
     * @param user    当前用户
     * @param alertId 提醒 ID
     * @return typed 提醒中心响应
     */
    DashboardAlertsVO dismissAlertTyped(DashboardUserContext user, String alertId) {
        return toAlerts(dismissAlert(user, alertId));
    }

    /**
     * 关闭指定提醒并返回刷新后的提醒中心数据。
     *
     * @param context 当前用户上下文
     * @param alertId 提醒 ID
     * @return 提醒中心响应
     */
    private ObjectNode dismissAlert(DashboardUserContext context, String alertId) {
        String cleanId = OperationPayloads.text(alertId);
        if (cleanId.isBlank()) {
            return alertsPayload(context);
        }
        String key = dismissedAlertKey(context.userId());
        LinkedHashSet<String> dismissed = new LinkedHashSet<>();
        for (String item : systemSettingService.getStringList(key, List.of())) {
            String value = OperationPayloads.text(item);
            if (!value.isBlank()) {
                dismissed.add(value);
            }
        }
        dismissed.add(cleanId);
        List<String> tail = dismissed.stream().skip(Math.max(0, dismissed.size() - 80L)).toList();
        systemSettingService.saveStringList(key, tail);
        return alertsPayload(context);
    }

    /**
     * 转换首页聚合响应。
     *
     * @param payload 内部首页 payload
     * @return typed 首页响应
     */
    private DashboardPageVO toDashboard(JsonNode payload) {
        JsonNode root = toCamelNode(payload);
        return DashboardPageVO.builder()
                .ok(booleanValue(root.get("ok")))
                .session(field(root, "session"))
                .account(field(root, "account"))
                .accounts(arrayField(root, "accounts"))
                .hotspots(arrayField(root, "hotspots"))
                .ideas(arrayField(root, "ideas"))
                .works(arrayField(root, "works"))
                .drafts(arrayField(root, "drafts"))
                .records(arrayField(root, "records"))
                .recentTasks(arrayField(root, "recentTasks"))
                .themes(arrayField(root, "themes"))
                .styles(arrayField(root, "styles"))
                .personas(arrayField(root, "personas"))
                .readiness(field(root, "readiness"))
                .draftQuota(field(root, "draftQuota"))
                .alerts(arrayField(root, "alerts"))
                .hotspotStatus(field(root, "hotspotStatus"))
                .hotspotInventory(field(root, "hotspotInventory"))
                .hotspotSettings(field(root, "hotspotSettings"))
                .pagination(field(root, "pagination"))
                .build();
    }

    /**
     * 转换作品分页响应。
     *
     * @param payload 内部作品 payload
     * @return typed 作品分页响应
     */
    private DashboardContentPageVO toContentPage(JsonNode payload) {
        JsonNode root = toCamelNode(payload);
        return DashboardContentPageVO.builder()
                .ok(booleanValue(root.get("ok")))
                .items(arrayField(root, "items"))
                .pagination(field(root, "pagination"))
                .build();
    }

    /**
     * 转换 typed 热点分页响应。
     *
     * @param payload 热点 typed payload
     * @return typed 灵感分页响应
     */
    private DashboardIdeasPageVO toIdeasPage(HotspotListVO payload) {
        return toIdeasPage(toNode(payload));
    }

    /**
     * 转换灵感分页响应。
     *
     * @param root camelCase JSON 节点
     * @return typed 灵感分页响应
     */
    private DashboardIdeasPageVO toIdeasPage(JsonNode root) {
        JsonNode items = firstArray(root, "items", "ideas", "hotspots");
        JsonNode hotspots = firstArray(root, "hotspots", "items", "ideas");
        JsonNode ideas = firstArray(root, "ideas", "items", "hotspots");
        return DashboardIdeasPageVO.builder()
                .ok(booleanValue(root.get("ok")))
                .items(items)
                .hotspots(hotspots)
                .ideas(ideas)
                .channels(arrayField(root, "channels"))
                .hotspotInventory(field(root, "hotspotInventory"))
                .pagination(field(root, "pagination"))
                .build();
    }

    /**
     * 转换提醒中心响应。
     *
     * @param payload 内部提醒 payload
     * @return typed 提醒响应
     */
    private DashboardAlertsVO toAlerts(JsonNode payload) {
        JsonNode root = toCamelNode(payload);
        return DashboardAlertsVO.builder()
                .ok(booleanValue(root.get("ok")))
                .items(arrayField(root, "items"))
                .count(integerValue(root.get("count")))
                .user(field(root, "user"))
                .account(field(root, "account"))
                .build();
    }

    /**
     * 构造工作台账号快照。
     *
     * @param account 当前账号
     * @param userId  用户 ID
     * @return typed 账号快照
     */
    private PlatformAccountShellDTO accountPayload(PlatformAccountShellDTO account, Long userId) {
        return account;
    }

    /**
     * 构造工作台账号列表快照。
     *
     * @param userId 用户 ID
     * @return typed 账号快照列表
     */
    private List<PlatformAccountShellDTO> accountListPayload(Long userId) {
        return platformAccountService.shellList(userId);
    }

    /**
     * 计算当前 Workspace 的草稿额度快照。
     *
     * @param workspaceId 工作空间 ID
     * @return 草稿额度快照
     */
    private ArticleDraftQuotaVO draftQuotaStatus(Long workspaceId) {
        long openDrafts = contentApplicationService.countWorkspaceOpenDrafts(workspaceId);
        long pendingGenerations = jobApplicationService.countWorkspaceActiveArticleGenerationJobs(workspaceId);
        return ArticleDraftQuotaVO.builder()
                .limit(null)
                .unlimited(true)
                .openDrafts(openDrafts)
                .pendingGenerations(pendingGenerations)
                .used(openDrafts + pendingGenerations)
                .remaining(null)
                .build();
    }

    /**
     * 构造账号就绪状态。
     *
     * @param account 当前账号
     * @param user    当前用户
     * @return 就绪状态
     */
    private ObjectNode accountReadiness(PlatformAccountShellDTO account, UserRefDTO user) {
        List<String> topics = account == null || account.getTopics() == null ? List.of() : account.getTopics();
        ModelProfileSnapshot llmProfile = textModelRuntimeService.resolveProfile(user, TextModelRuntimeService.ROLE_EXECUTOR);
        ModelProfileSnapshot imageProfile = imageModelRuntimeService.resolveActiveImageProfile(user);
        boolean writingReady = user != null
                && !OperationPayloads.text(llmProfile.baseUrl()).isBlank()
                && !OperationPayloads.text(llmProfile.model()).isBlank()
                && !OperationPayloads.text(llmProfile.apiKey()).isBlank()
                && account != null
                && !OperationPayloads.text(account.getName()).isBlank()
                && !topics.isEmpty();
        boolean publishReady = account != null
                && !OperationPayloads.text(account.getWechatAppId()).isBlank()
                && !OperationPayloads.text(account.getWechatSecret()).isBlank();
        boolean imageReady = user != null
                && !OperationPayloads.text(imageProfile.baseUrl()).isBlank()
                && !OperationPayloads.text(imageProfile.model()).isBlank()
                && !OperationPayloads.text(imageProfile.apiKey()).isBlank();

        ObjectNode missing = OBJECT_MAPPER.createObjectNode();
        missing.put("topics", topics.isEmpty());
        missing.put("llm", !(user != null
                && !OperationPayloads.text(llmProfile.apiKey()).isBlank()
                && !OperationPayloads.text(llmProfile.model()).isBlank()
                && !OperationPayloads.text(llmProfile.baseUrl()).isBlank()));
        missing.put("wechat", !publishReady);
        missing.put("image", !imageReady);

        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        result.put("writing_ready", writingReady);
        result.put("publish_ready", publishReady);
        result.put("image_ready", imageReady);
        result.set("missing", missing);
        return result;
    }

    /**
     * 追加任务相关提醒。
     *
     * @param alerts 提醒列表
     * @param tasks  任务列表
     */
    private void appendTaskAlerts(ArrayNode alerts, List<JobTaskRowDTO> tasks) {
        long failedCount = tasks.stream().filter(item -> Set.of("failed", "error").contains(OperationPayloads.text(item.getStatus()))).count();
        long activeCount = tasks.stream().filter(item -> Set.of("queued", "running").contains(OperationPayloads.text(item.getStatus()))).count();
        if (failedCount > 0) {
            alerts.add(alert("failed-tasks", "rose", List.of("异常任务"), failedCount + " 个任务异常", "可以重试，也可以回到任务页查看日志。", "查看任务", "openTasks"));
        }
        if (activeCount > 0) {
            alerts.add(alert("active-tasks", "blue", List.of("处理中"), activeCount + " 个任务正在执行", "生成、排版或发布任务正在队列里处理。", "看进度", "openTasks"));
        }
    }

    /**
     * 追加待确认作品提醒。
     *
     * @param alerts 提醒列表
     * @param userId 用户 ID
     */
    private void appendReadyWorkAlert(ArrayNode alerts, Long workspaceId) {
        long readyCount = contentApplicationService.listWorkspaceResultRows(workspaceId, null, 20, 0).stream()
                .filter(item -> "ready_to_publish".equals(OperationPayloads.text(item.getStatus())))
                .count();
        if (readyCount > 0) {
            alerts.add(alert("ready-to-publish", "green", List.of("等待发布"), readyCount + " 篇内容待确认", "确认标题、摘要和封面后可进入发布流程。", "去确认", "openRecords"));
        }
    }

    /**
     * 追加热点源失败提醒。
     *
     * @param alerts   提醒列表
     * @param accounts 账号列表
     */
    private void appendFailedChannelAlert(ArrayNode alerts, List<PlatformAccountShellDTO> accounts) {
        ArrayNode failedChannels = OBJECT_MAPPER.createArrayNode();
        for (PlatformAccountShellDTO account : accounts) {
            JsonNode channels = arrayField(systemSettingObject("hotspot_status:" + account.getId(), defaultHotspotStatus()), "failed_channels");
            for (JsonNode channel : channels) {
                failedChannels.add(channel);
            }
        }
        if (!failedChannels.isEmpty()) {
            alerts.add(alert("failed-hotspot-channel", "rose", List.of("异常任务"), "部分热点源抓取失败", joinFirst(failedChannels, 3), "看热点", "openIdeas"));
        }
    }

    /**
     * 追加草稿额度提醒。
     *
     * @param alerts 提醒列表
     * @param userId 用户 ID
     */
    private void appendDraftQuotaAlert(ArrayNode alerts, Long workspaceId) {
        ArticleDraftQuotaVO quota = draftQuotaStatus(workspaceId);
        boolean unlimited = quota == null || Boolean.TRUE.equals(quota.getUnlimited());
        long remaining = quota == null || quota.getRemaining() == null ? 1L : quota.getRemaining();
        if (!unlimited && remaining <= 0) {
            alerts.add(alert("draft-quota", "amber", List.of("草稿"), "草稿空间已满", "清理旧草稿后再创建新的生成任务。", "清理草稿", "openDrafts"));
        }
    }

    private ObjectNode draftQuotaPayload(ArticleDraftQuotaVO quota) {
        ArticleDraftQuotaVO source = quota == null ? ArticleDraftQuotaVO.builder().unlimited(true).build() : quota;
        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        result.put("limit", source.getLimit());
        result.put("unlimited", Boolean.TRUE.equals(source.getUnlimited()));
        result.put("open_drafts", source.getOpenDrafts() == null ? 0L : source.getOpenDrafts());
        result.put("pending_generations", source.getPendingGenerations() == null ? 0L : source.getPendingGenerations());
        result.put("used", source.getUsed() == null ? 0L : source.getUsed());
        result.put("remaining", source.getRemaining());
        return result;
    }

    private ObjectNode hotspotSettingsPayload() {
        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        result.put("batch_size", DEFAULT_IDEAS_LIMIT);
        result.put("domestic_limit", DEFAULT_IDEAS_LIMIT);
        result.put("international_limit", DEFAULT_IDEAS_LIMIT);
        return result;
    }

    private HotspotListForm hotspotListForm(Integer limit, Integer offset, String source) {
        HotspotListForm form = new HotspotListForm();
        form.setLimit(limit == null ? DEFAULT_IDEAS_LIMIT : limit);
        form.setOffset(offset == null ? 0 : offset);
        form.setChannelKey(source == null ? "" : source);
        return form;
    }

    /**
     * 过滤已经关闭的提醒。
     *
     * @param userId 用户 ID
     * @param alerts 原始提醒列表
     * @return 可见提醒列表
     */
    private ArrayNode filterDismissedAlerts(Long userId, ArrayNode alerts) {
        Set<String> dismissedIds = new LinkedHashSet<>();
        for (String item : systemSettingService.getStringList(dismissedAlertKey(userId), List.of())) {
            String value = OperationPayloads.text(item);
            if (!value.isBlank()) {
                dismissedIds.add(value);
            }
        }
        ArrayNode result = OBJECT_MAPPER.createArrayNode();
        for (JsonNode item : alerts) {
            if (result.size() >= 8) {
                break;
            }
            if (item.isObject() && !dismissedIds.contains(OperationPayloads.text(item.get("id")))) {
                result.add(item);
            }
        }
        return result;
    }

    /**
     * 构造提醒对象。
     *
     * @param id          提醒 ID
     * @param tone        提醒色调
     * @param tags        标签列表
     * @param title       标题
     * @param desc        描述
     * @param actionLabel 动作文案
     * @return 提醒对象
     */
    private ObjectNode alert(String id, String tone, List<String> tags, String title, String desc, String actionLabel, String actionKey) {
        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        result.put("id", id);
        result.put("tone", tone);
        result.set("tags", toNode(tags));
        result.put("title", title);
        result.put("desc", desc);
        result.put("actionLabel", actionLabel);
        result.put("actionKey", actionKey);
        return result;
    }

    /**
     * 构造首页分页对象。
     *
     * @param works      作品列表
     * @param worksTotal 作品总数
     * @param ideasPagination 灵感分页对象
     * @return 首页分页对象
     */
    private ObjectNode dashboardPagination(List<ArticleWorkspaceRowDTO> works, long worksTotal, HotspotPaginationVO ideasPagination) {
        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        result.set("works", paginationPayload(works.size(), DEFAULT_WORKS_LIMIT, 0, worksTotal));
        result.set("ideas", ideasPagination == null ? paginationPayload(0, DEFAULT_IDEAS_LIMIT, 0, 0) : hotspotPaginationPayload(ideasPagination));
        return result;
    }

    private ArrayNode hotspotItemsPayload(HotspotListVO payload) {
        return jsonArray(payload == null ? List.of() : payload.getItems());
    }

    private ArrayNode articleRowsPayload(List<ArticleWorkspaceRowDTO> articles) {
        return jsonArray(articles == null ? List.of() : articles);
    }

    private ObjectNode hotspotInventoryPayload(HotspotInventoryVO payload) {
        return jsonObject(payload == null ? Map.of() : payload);
    }

    private ObjectNode hotspotPaginationPayload(HotspotPaginationVO payload) {
        return jsonObject(payload == null ? Map.of() : payload);
    }

    /**
     * 将内部 payload 转为 camelCase Jackson 节点。
     *
     * @param payload 原始 payload
     * @return camelCase JSON 节点
     */
    private JsonNode toCamelNode(JsonNode payload) {
        try {
            return camelize(payload == null ? OBJECT_MAPPER.createObjectNode() : payload);
        } catch (Exception ignored) {
            return OBJECT_MAPPER.createObjectNode();
        }
    }

    /**
     * 将普通对象转为 Jackson 节点。
     *
     * @param payload 原始对象
     * @return JSON 节点
     */
    private JsonNode toNode(Object payload) {
        if (payload == null) {
            return OBJECT_MAPPER.createObjectNode();
        }
        return OBJECT_MAPPER.valueToTree(payload);
    }

    /**
     * 递归将 JSON 字段名转为 lowerCamelCase。
     *
     * @param node 原始节点
     * @return lowerCamelCase 节点
     */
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

    /**
     * 将 snake_case 字段名转为 lowerCamelCase。
     *
     * @param key 原始字段名
     * @return lowerCamelCase 字段名
     */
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
            if (upperNext) {
                result.append(Character.toUpperCase(current));
                upperNext = false;
            } else {
                result.append(current);
            }
        }
        return result.toString();
    }

    /**
     * 读取对象字段。
     *
     * @param root 根节点
     * @param key  字段名
     * @return 字段值，不存在时返回空对象
     */
    private JsonNode field(JsonNode root, String key) {
        if (root == null || root.isNull()) {
            return OBJECT_MAPPER.createObjectNode();
        }
        JsonNode value = root.get(key);
        return value == null ? OBJECT_MAPPER.createObjectNode() : value;
    }

    /**
     * 读取数组字段。
     *
     * @param root 根节点
     * @param key  字段名
     * @return 数组字段，不存在时返回空数组
     */
    private JsonNode arrayField(JsonNode root, String key) {
        if (root == null || root.isNull()) {
            return OBJECT_MAPPER.createArrayNode();
        }
        JsonNode value = root.get(key);
        return value == null || !value.isArray() ? OBJECT_MAPPER.createArrayNode() : value;
    }

    /**
     * 读取第一个非空数组字段。
     *
     * @param root 根节点
     * @param keys 候选字段名
     * @return 数组字段
     */
    private JsonNode firstArray(JsonNode root, String... keys) {
        if (keys == null) {
            return OBJECT_MAPPER.createArrayNode();
        }
        for (String key : keys) {
            JsonNode value = arrayField(root, key);
            if (value.isArray() && !value.isEmpty()) {
                return value;
            }
        }
        return keys.length == 0 ? OBJECT_MAPPER.createArrayNode() : arrayField(root, keys[0]);
    }

    /**
     * 读取布尔值。
     *
     * @param value 原始节点
     * @return 布尔值
     */
    private Boolean booleanValue(JsonNode value) {
        if (value == null || value.isNull()) {
            return false;
        }
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        return Boolean.parseBoolean(value.asText(""));
    }

    /**
     * 读取整数值。
     *
     * @param value 原始节点
     * @return 整数值
     */
    private Integer integerValue(JsonNode value) {
        if (value == null || value.isNull()) {
            return 0;
        }
        if (value.isNumber()) {
            return value.asInt();
        }
        try {
            return Integer.parseInt(value.asText("0"));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    /**
     * 构造分页响应对象。
     *
     * @param itemCount 当前页数量
     * @param limit     每页数量
     * @param offset    起始偏移
     * @param total     总数
     * @return 分页响应
     */
    private ObjectNode paginationPayload(int itemCount, int limit, int offset, long total) {
        int nextOffset = offset + itemCount;
        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        result.put("limit", limit);
        result.put("offset", offset);
        result.put("total", total);
        result.put("next_offset", nextOffset);
        result.put("has_more", nextOffset < total);
        return result;
    }

    private ArrayNode templateOptionArray(Collection<TemplateOptionDTO> items) {
        ArrayNode result = OBJECT_MAPPER.createArrayNode();
        if (items == null) {
            return result;
        }
        for (TemplateOptionDTO item : items) {
            if (item == null) {
                continue;
            }
            ObjectNode payload = OBJECT_MAPPER.createObjectNode();
            payload.put("name", OperationPayloads.valueOrEmpty(item.getName()));
            payload.put("label", OperationPayloads.valueOrEmpty(item.getLabel()));
            payload.put("value", OperationPayloads.valueOrEmpty(item.getValue()));
            payload.put("description", OperationPayloads.valueOrEmpty(item.getDescription()));
            payload.put("summary", OperationPayloads.valueOrEmpty(item.getSummary()));
            payload.set("colors", toNode(item.getColors() == null ? Map.of() : item.getColors()));
            payload.put("voiceLabel", OperationPayloads.valueOrEmpty(item.getVoiceLabel()));
            payload.put("boundaryLabel", OperationPayloads.valueOrEmpty(item.getBoundaryLabel()));
            payload.put("openingLabel", OperationPayloads.valueOrEmpty(item.getOpeningLabel()));
            payload.put("dataLabel", OperationPayloads.valueOrEmpty(item.getDataLabel()));
            payload.put("rhythmLabel", OperationPayloads.valueOrEmpty(item.getRhythmLabel()));
            payload.put("closingLabel", OperationPayloads.valueOrEmpty(item.getClosingLabel()));
            payload.set("avoid", toNode(item.getAvoid() == null ? List.of() : item.getAvoid()));
            result.add(payload);
        }
        return result;
    }

    private ArrayNode styleArray(Collection<StyleLibraryItemDTO> items) {
        ArrayNode result = OBJECT_MAPPER.createArrayNode();
        if (items == null) {
            return result;
        }
        for (StyleLibraryItemDTO item : items) {
            if (item == null) {
                continue;
            }
            ObjectNode payload = OBJECT_MAPPER.createObjectNode();
            payload.put("id", item.getId());
            payload.put("name", OperationPayloads.valueOrEmpty(item.getName()));
            payload.put("status", OperationPayloads.valueOrEmpty(item.getStatus()));
            payload.put("status_label", OperationPayloads.valueOrEmpty(item.getStatusLabel()));
            payload.put("source_type_label", OperationPayloads.valueOrEmpty(item.getSourceTypeLabel()));
            payload.put("theme_key", OperationPayloads.valueOrEmpty(item.getThemeKey()));
            payload.put("notes", OperationPayloads.valueOrEmpty(item.getNotes()));
            payload.put("source_value", OperationPayloads.valueOrEmpty(item.getSourceValue()));
            payload.put("updated_at", OperationPayloads.valueOrEmpty(item.getUpdatedAt()));
            payload.put("preview_kind", OperationPayloads.valueOrEmpty(item.getPreviewKind()));
            payload.put("preview_key", OperationPayloads.valueOrEmpty(item.getPreviewKey()));
            payload.put("description", OperationPayloads.valueOrEmpty(item.getDescription()));
            payload.put("template_type", OperationPayloads.valueOrEmpty(item.getTemplateType()));
            payload.set("manifest", OBJECT_MAPPER.createObjectNode());
            payload.put("source_type", OperationPayloads.valueOrEmpty(item.getSourceType()));
            result.add(payload);
        }
        return result;
    }

    private ArrayNode taskRowsPayload(List<JobTaskRowDTO> rows) {
        return jsonArray(rows);
    }

    /**
     * 返回热点状态。
     *
     * @param account 当前账号
     * @return 热点状态
     */
    private ObjectNode hotspotStatus(PlatformAccountShellDTO account) {
        if (account == null) {
            return defaultHotspotStatus();
        }
        return systemSettingObject("hotspot_status:" + account.getId(), defaultHotspotStatus());
    }

    /**
     * 读取系统配置对象并按业务默认值兜底。
     *
     * @param key          配置键
     * @param defaultValue 默认配置
     * @return 配置对象
     */
    private ObjectNode systemSettingObject(String key, ObjectNode defaultValue) {
        JsonNode parsed = OperationPayloads.parseJsonNode(systemSettingService.getValueJson(key));
        if ((parsed == null || !parsed.isObject() || parsed.isEmpty()) && defaultValue != null) {
            return defaultValue.deepCopy();
        }
        return jsonObject(parsed);
    }

    /**
     * 构造默认热点状态。
     *
     * @return 默认热点状态
     */
    private ObjectNode defaultHotspotStatus() {
        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        result.put("fetched_at", "");
        result.put("count", 0);
        result.set("enabled_channels", OBJECT_MAPPER.createArrayNode());
        result.set("failed_channels", OBJECT_MAPPER.createArrayNode());
        result.put("all_failed", false);
        return result;
    }

    private ObjectNode jsonObject(JsonNode node) {
        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        if (node == null || !node.isObject()) {
            return result;
        }
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            result.set(field.getKey(), field.getValue().deepCopy());
        }
        return result;
    }

    private ObjectNode jsonObject(Object value) {
        return jsonObject(OBJECT_MAPPER.valueToTree(value == null ? Map.of() : value));
    }

    private ArrayNode jsonArray(Object value) {
        JsonNode node = OBJECT_MAPPER.valueToTree(value == null ? List.of() : value);
        ArrayNode result = OBJECT_MAPPER.createArrayNode();
        if (node == null || !node.isArray()) {
            return result;
        }
        for (JsonNode item : node) {
            result.add(item.deepCopy());
        }
        return result;
    }

    /**
     * 生成关闭提醒配置键。
     *
     * @param userId 用户 ID
     * @return 配置键
     */
    private String dismissedAlertKey(Long userId) {
        return "dashboard_alerts_dismissed:" + userId;
    }

    /**
     * 将对象转为整数。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 整数
     */
    private int intValue(Object value, int defaultValue) {
        try {
            return value == null ? defaultValue : Integer.parseInt(OperationPayloads.text(value));
        } catch (Exception ignored) {
            return defaultValue;
        }
    }

    /**
     * 限制整数范围。
     *
     * @param value 原始值
     * @param min   最小值
     * @param max   最大值
     * @return 范围内的整数
     */
    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /**
     * 拼接数组前几项。
     *
     * @param values 数组
     * @param limit  数量限制
     * @return 拼接文本
     */
    private String joinFirst(ArrayNode values, int limit) {
        StringBuilder builder = new StringBuilder();
        int count = Math.min(limit, values.size());
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                builder.append(" / ");
            }
            builder.append(OperationPayloads.text(values.get(i)));
        }
        return builder.toString();
    }

    /**
     * Dashboard 内部使用的当前用户上下文。
     *
     * @param user        用户引用快照
     * @param workspaceId 默认工作空间 ID
     */
    record DashboardUserContext(UserRefDTO user, Long workspaceId) {

        Long userId() {
            return user == null ? null : user.userId();
        }
    }
}
