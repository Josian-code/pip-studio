package com.pip.studio.module.execution.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.admin.service.SystemSettingService;
import com.pip.studio.module.execution.mapper.TaskFeedMapper;
import com.pip.studio.module.execution.model.dto.JobTaskRowDTO;
import com.pip.studio.module.execution.model.dto.JobTaskRowJobDTO;
import com.pip.studio.module.execution.model.dto.TaskFeedQueryDTO;
import com.pip.studio.module.execution.model.dto.TaskFeedRowDTO;
import com.pip.studio.module.execution.model.vo.TaskOverviewVO;
import com.pip.studio.module.execution.model.vo.WorkspaceTaskPageVO;
import com.pip.studio.module.execution.model.vo.WorkspaceTaskVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** 聚合已受理的本人任务，不调用模型、平台、恢复器或队列。 */
@Service
@RequiredArgsConstructor
public class TaskFeedService {
    /** 默认与最大每页组数。 */
    private static final int DEFAULT_LIMIT = 20, MAX_LIMIT = 50;
    /** 标题和账号关键字的最大长度。 */
    private static final int MAX_KEYWORD = 100;
    /** 仅接受任务中心定义的历史视图。 */
    private static final Set<String> BUCKETS = Set.of("active", "attention", "ended");
    /** 与工作台消息相同，偏好按工作空间和操作者独立保存。 */
    private static final String PREFERENCE_PREFIX = "task.failures.dismissed:";
    /** 无标题时供用户区分相同动作的提交时间。 */
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private final TaskFeedMapper mapper;
    private final WorkspaceContextService contexts;
    private final SystemSettingService settings;

    /**
     * 读取当前空间的本人任务计数及有界速览；since 为上次同一上下文的服务端快照时间。
     * @return 同一个数据库快照的计数、在途标记、速览和短消息线索，不补发历史。
     */
    @Transactional(readOnly = true)
    public TaskOverviewVO overview(Long workspaceId, Long userId, String since) {
        var ctx = context(workspaceId, userId);
        LocalDateTime previous = null;
        if (since != null && !since.isBlank()) {
            try {
                previous = LocalDateTime.parse(since);
            } catch (DateTimeParseException invalid) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
        }
        var rows = select(ctx, null, null, null, null, null, DEFAULT_LIMIT, true, previous);
        var header = rows.getFirst();
        var attention = new ArrayList<WorkspaceTaskVO>();
        var active = new ArrayList<WorkspaceTaskVO>();
        var recent = new ArrayList<WorkspaceTaskVO>();
        var changes = new ArrayList<TaskOverviewVO.Change>();
        var related = new ArrayList<TaskOverviewVO.Reference>();
        for (var group : groups(rows)) {
            var first = group.getFirst();
            var item = present(ctx, group);
            if (first.isPreview()) {
                switch (first.getBucket()) {
                    case "attention" -> attention.add(item);
                    case "active" -> active.add(item);
                    default -> recent.add(item);
                }
            }
            if (!"ended".equals(item.bucket()) && (item.locator().itemId() != null
                    || item.type().startsWith("content.") && item.locator().commandId() != null)) {
                related.add(new TaskOverviewVO.Reference(item.locator().itemId(), item.locator().commandId(),
                        item.jobId(), item.bucket(), item.stageLabel()));
            }
            if (first.isNotifyChange()) changes.add(new TaskOverviewVO.Change(item.groupKey(), item.version(),
                    item.bucket(), item.category(), item.jobId(), group.stream().map(row -> id(row.getJobId())).toList(),
                    item.locator()));
        }
        return new TaskOverviewVO(workspaceId.toString(), header.getRevision(), header.getAsOf().toString(),
                counts(header), header.isAnyInFlight(), attention, active, recent, changes, List.copyOf(related));
    }

    /**
     * 按工作空间、操作者、分组、业务类别和字面关键词查询历史。cursor 为上一页最后一个组的排序 ID。
     * @return 授权范围内的物理分页结果，无外部副作用。
     */
    @Transactional(readOnly = true)
    public WorkspaceTaskPageVO page(Long workspaceId, Long userId, String bucket, String category,
                                    String keyword, Long cursor, Integer limit) {
        var ctx = context(workspaceId, userId);
        String filter = clean(bucket);
        String search = clean(keyword);
        int size = limit == null ? DEFAULT_LIMIT : limit;
        if (size < 1 || size > MAX_LIMIT || cursor != null && cursor <= 0
                || filter != null && !BUCKETS.contains(filter) || search != null && search.length() > MAX_KEYWORD)
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        var rows = select(ctx, filter, clean(category), search, null, cursor, size, false, null);
        var items = groups(rows).stream().map(group -> present(ctx, group)).toList();
        var last = rows.getLast();
        return new WorkspaceTaskPageVO(workspaceId.toString(), items, counts(rows.getFirst()),
                last.isHasNext() ? last.getSortId().toString() : null);
    }

    /** 按本人权限和分组口径给首页提供最近 limit 项，保留首页既有任务行字段，不驱动执行。 */
    @Transactional(readOnly = true)
    public List<JobTaskRowDTO> recentRows(Long workspaceId, Long userId, int limit) {
        return page(workspaceId, userId, null, null, null, null, limit).tasks().stream().map(item -> {
            Long jobId = Long.valueOf(item.jobId());
            return JobTaskRowDTO.builder().id(jobId).jobId(jobId).workspaceId(workspaceId)
                    .type(item.type()).displayType(item.displayType()).status(item.status()).statusLabel(item.stageLabel())
                    .message(item.stageLabel()).updatedAt(item.changedAt()).accountName(item.accountName())
                    .articleTitle(item.title()).job(JobTaskRowJobDTO.builder().workspaceId(workspaceId)
                            .jobId(jobId).eventCount(0L).build()).build();
        }).toList();
    }

    /**
     * 按当前成员与 jobId 重新读取同一次提交的组，供速览和详情回查迟到回执。
     * @return 业务摘要及允许的动作，缺失和无权统一为任务不存在。
     */
    @Transactional(readOnly = true)
    public WorkspaceTaskVO group(Long workspaceId, Long userId, Long jobId) {
        return group(context(workspaceId, userId), jobId);
    }

    /**
     * 只忽略当前成员选择的这一版普通失败，不操作 Job、费用、投递占用或待核对事实。
     * @return 当前版本是否已写入偏好。版本变化时拒绝，调用方应刷新。
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean dismiss(Long workspaceId, Long userId, Long jobId, String version) {
        var ctx = context(workspaceId, userId);
        String key = preferenceKey(ctx);
        mapper.lockPreferences(key);
        var group = loadGroup(ctx, jobId);
        if (!Objects.equals(version, group.getFirst().getResultVersion()) || !dismissible(group))
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        var preferences = new ArrayList<>(settings.getStringList(key, List.of()));
        for (var item : group) {
            if ("failed".equals(item.getResultStatus()) && !preferences.contains(item.getFailureKey()))
                preferences.add(item.getFailureKey());
        }
        settings.saveStringList(key, preferences);
        return true;
    }

    private WorkspaceRequestContext context(Long workspaceId, Long userId) {
        if (workspaceId == null || workspaceId <= 0 || userId == null) throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        return contexts.resolveExecution(workspaceId, userId, "web", null, WorkspacePermissionEnum.EXECUTION_READ);
    }

    private List<TaskFeedRowDTO> select(WorkspaceRequestContext ctx, String bucket, String category, String keyword,
                                        Long jobId, Long cursor, int size, boolean overview, LocalDateTime since) {
        var types = TaskAccess.visibleTypes(ctx, category);
        if (types.isEmpty()) throw new BusinessException(category == null ? Code.WORKSPACE_FORBIDDEN : Code.PARAM_VERIFY_FAILED);
        var ignored = settings.getStringList(preferenceKey(ctx), List.of());
        return mapper.selectFeed(new TaskFeedQueryDTO(ctx.getWorkspaceId(), ctx.getOperatorUserId(), types,
                ignored, bucket, keyword, jobId, cursor, size, overview, since));
    }

    private String preferenceKey(WorkspaceRequestContext ctx) {
        return PREFERENCE_PREFIX + ctx.getWorkspaceId() + ":" + ctx.getOperatorUserId();
    }

    private WorkspaceTaskVO group(WorkspaceRequestContext ctx, Long jobId) {
        return present(ctx, loadGroup(ctx, jobId));
    }

    private List<TaskFeedRowDTO> loadGroup(WorkspaceRequestContext ctx, Long jobId) {
        if (jobId == null || jobId <= 0) throw new BusinessException(Code.TASK_NOT_FOUND);
        var rows = select(ctx, null, null, null, jobId, null, 1, false, null);
        if (rows.stream().noneMatch(row -> jobId.equals(row.getJobId()))) throw new BusinessException(Code.TASK_NOT_FOUND);
        return rows;
    }

    private List<List<TaskFeedRowDTO>> groups(List<TaskFeedRowDTO> rows) {
        var grouped = rows.stream().filter(row -> row.getJobId() != null)
                .collect(Collectors.groupingBy(TaskFeedRowDTO::getGroupKey, LinkedHashMap::new, Collectors.toList()));
        return List.copyOf(grouped.values());
    }

    private TaskOverviewVO.Counts counts(TaskFeedRowDTO row) {
        return new TaskOverviewVO.Counts(row.getAllCount(), row.getAttentionCount(), row.getActiveCount(),
                row.getAllCount() - row.getAttentionCount() - row.getActiveCount(), row.getRecentCount());
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String id(Long value) {
        return value == null ? null : value.toString();
    }

    /** 查询已按同组中最需介入的目标排序。即便代表目标改变，组身份和各个 Job 仍稳定。 */
    static WorkspaceTaskVO present(WorkspaceRequestContext ctx, List<TaskFeedRowDTO> rows) {
        var first = rows.getFirst();
        String type = first.getType();
        String label = JobCenterService.localizeTaskType(type);
        String category = TaskAccess.category(type);
        String title = rows.stream().map(row -> clean(row.getTitle())).filter(Objects::nonNull).findFirst()
                .orElseGet(() -> label + " · " + SHORT_DATE.format(first.getCreatedAt()));
        var progress = progress(first);
        var targets = rows.stream().filter(row -> row.getTargetId() != null)
                .map(row -> new WorkspaceTaskVO.Target(id(row.getTargetId()), id(row.getJobId()), row.getPlatformName(),
                        id(row.getAccountId()), row.getAccountName(), row.getDeliveryAction(),
                        deliveryLabel(row.getDeliveryAction()), row.getResultStatus(),
                        stage(row, null), row.getChangedAt().toString(),
                        row.isReleased() && "failed".equals(row.getResultStatus())
                                && !List.of("queued", "running").contains(row.getStatus())
                                && ctx.hasPermission(WorkspacePermissionEnum.PUBLISH_WRITE.getValue()))).toList();
        var actions = new ArrayList<String>();
        boolean writable = ctx.hasPermission(TaskAccess.write(type).getValue());
        if (first.getPlanId() != null) actions.add("plan");
        if ("source".equals(category) || first.getCommandId() != null &&
                ("article".equals(category) || "image".equals(category)) && type.startsWith("content."))
            actions.add("creation");
        if (writable && !"publish".equals(category) && !first.isCancelRequested()
                && List.of("queued","running").contains(first.getStatus()) && !"billing".equals(first.getResultStatus()))
            actions.add("cancel");
        if (writable && first.isRetryAllowed() && "attention".equals(first.getBucket())) actions.add("retry");
        if (dismissible(rows)) actions.add("dismiss");
        var locator = new WorkspaceTaskVO.Locator(id(first.getCommandId()), first.getItemId(), first.getCandidateBodyId(),
                id(first.getPlanId()), id(first.getTargetId()), first.getRetryOfCommandId());
        return new WorkspaceTaskVO(first.getGroupKey(), id(ctx.getWorkspaceId()), id(first.getJobId()), type,
                category, label, title, first.getAccountName(), first.getBucket(), first.getStatus(),
                first.getResultStatus(), targets.size() > 1 ? batchLabel(targets) : stage(first, progress),
                first.getCreatedAt().toString(), rows.stream().map(TaskFeedRowDTO::getChangedAt)
                        .max(Comparator.naturalOrder()).orElseThrow().toString(), first.getResultVersion(),
                first.isInFlight(), progress, locator, targets, List.copyOf(actions));
    }

    /** 任何未知、核对、部分结果或仍在执行的目标都不允许通过隐藏提醒跳过。 */
    private static boolean dismissible(List<TaskFeedRowDTO> group) {
        return "attention".equals(group.getFirst().getBucket()) && !group.getFirst().isInFlight()
                && group.stream().noneMatch(row -> row.getPlanId() != null && "failed".equals(row.getResultStatus())
                        && !row.isReleased())
                && group.stream().anyMatch(row -> "failed".equals(row.getResultStatus()))
                && group.stream().noneMatch(row -> Set.of("unknown","billing","partial","needsAttention","handoffReady")
                    .contains(row.getResultStatus()));
    }

    private static WorkspaceTaskVO.Progress progress(TaskFeedRowDTO row) {
        if (row.getImageTotal() == null || row.getImageTotal() < 1) return null;
        var positions = row.getImagePositions() == null ? List.<Integer>of()
                : Arrays.stream(row.getImagePositions().split(",")).map(Integer::valueOf).toList();
        return new WorkspaceTaskVO.Progress(positions.size(), row.getImageTotal(), positions);
    }

    private static String deliveryLabel(String code) {
        return Arrays.stream(PlatformDeliveryActionEnum.values()).filter(action -> action.getValue().equals(code))
                .map(PlatformDeliveryActionEnum::getDesc).findFirst().orElse("发布");
    }

    private static String batchLabel(List<WorkspaceTaskVO.Target> targets) {
        return targets.stream().collect(Collectors.groupingBy(WorkspaceTaskVO.Target::stageLabel,
                LinkedHashMap::new, Collectors.counting())).entrySet().stream()
                .map(entry -> entry.getValue() + " 个" + entry.getKey()).collect(Collectors.joining("，"));
    }

    /** 仅陈述已获得的业务证据；任务完成但投递无回执时继续等待。 */
    private static String stage(TaskFeedRowDTO row, WorkspaceTaskVO.Progress progress) {
        String images = progress == null ? null : "已生成 " + progress.done() + "/" + progress.total() + " 张";
        if (row.isCancelRequested() && List.of("queued","running").contains(row.getStatus())
                && !"billing".equals(row.getResultStatus())) return "已请求取消";
        return switch (row.getResultStatus()) {
            case "billing" -> "费用待核对";
            case "unknown" -> "结果待核对";
            case "needsAttention" -> "回执与执行记录不一致";
            case "draftSaved" -> "wechat_mp".equals(row.getPlatformKey()) ? "已存入微信草稿箱" : "已存入平台草稿箱";
            case "accepted" -> "平台已受理";
            case "underReview" -> "审核中";
            case "public" -> "已公开";
            case "rejected" -> "审核未通过";
            case "withdrawn" -> "已撤回";
            case "handoffReady" -> "等待接力";
            case "handedOff" -> "已报告交接";
            case "exported" -> "已导出";
            case "effectConfirmed" -> "人工已核对";
            case "succeeded" -> "已确认交付";
            case "failed" -> row.getPlanId() == null ? "执行失败" : "投递失败";
            case "canceled" -> "已取消";
            case "partial" -> images == null ? "部分图片未完成" : images + "，仍有图片未完成";
            case "completed" -> row.getCandidateBodyId() != null ? "候选稿已生成" : "已完成";
            case "queued" -> "已排队";
            case "running", "pending" -> {
                if ("completed".equals(row.getStatus())) yield "正在确认结果";
                if ("queued".equals(row.getStatus())) yield "已排队";
                if (images != null) yield images;
                if (row.getPlanId() != null) yield switch (Objects.toString(row.getDeliveryAction(), "")) {
                    case "saveDraft" -> "正在保存草稿";
                    case "export" -> "正在导出";
                    case "handoff" -> "正在准备交接";
                    default -> "正在提交平台";
                };
                yield switch (row.getType()) {
                    case "content.article.generate", "article_generate" -> "正在生成图文";
                    case "content.image.generate" -> "正在生成图片";
                    case "content.source.resolve" -> "正在读取资料";
                    default -> "执行中";
                };
            }
            default -> "正在确认状态";
        };
    }
}
