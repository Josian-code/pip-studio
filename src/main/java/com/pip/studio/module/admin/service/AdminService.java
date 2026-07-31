package com.pip.studio.module.admin.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.service.PlatformAccountReferenceService;
import com.pip.studio.module.admin.model.form.AdminQueueSettingsForm;
import com.pip.studio.module.admin.model.form.AdminTaskRequeueForm;
import com.pip.studio.module.admin.model.vo.AdminEventVO;
import com.pip.studio.module.admin.model.vo.AdminMetricsVO;
import com.pip.studio.module.admin.model.vo.AdminPayloadVO;
import com.pip.studio.module.admin.model.vo.AdminQueueSettingsVO;
import com.pip.studio.module.admin.model.vo.AdminQueueStatsVO;
import com.pip.studio.module.admin.model.vo.AdminTaskVO;
import com.pip.studio.module.admin.model.vo.AdminUserVO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobTaskRowDTO;
import com.pip.studio.module.execution.model.dto.QueueSettingsSnapshot;
import com.pip.studio.module.execution.model.dto.QueueSettingsUpdate;
import com.pip.studio.module.execution.model.dto.QueueStatsSnapshot;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobCenterService;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserReferenceService;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * 系统管理服务，负责后台首页和通用任务队列管理。
 */
@Service
@RequiredArgsConstructor
public class AdminService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final long SSE_TIMEOUT_MILLIS = TimeUnit.MINUTES.toMillis(30);
    private static final long POLL_INTERVAL_MILLIS = TimeUnit.SECONDS.toMillis(2);

    private final UserReferenceService userReferenceService;
    private final PlatformAccountReferenceService platformAccountReferenceService;
    private final UserService userService;
    private final JobCenterService jobCenterService;
    private final WorkspaceService workspaceService;
    private final CommandService commandService;
    private final ThreadPoolTaskExecutor mgrAsyncExecutor;

    /**
     * 查询后台首页聚合数据。
     *
     * @param userId 当前用户 ID
     * @return 后台首页响应
     */
    public AdminPayloadVO admin(Long userId) {
        return adminPayload(requireAdmin(userId), "", null);
    }

    /**
     * 保存队列配置后返回后台首页数据。
     *
     * @param userId 当前用户 ID
     * @param form   保存请求
     * @return 后台首页响应
     */
    public AdminPayloadVO saveQueueSettingsTyped(Long userId, AdminQueueSettingsForm form) {
        UserRefDTO user = requireAdmin(userId);
        QueueSettingsUpdate update = queueSettingsUpdate(form);
        CommandRefDTO command = createAdminCommand(
                user,
                "admin.update_queue_settings",
                "/admin/queue-settings",
                "queueSettings",
                OBJECT_MAPPER.valueToTree(update)
        );
        jobCenterService.saveQueueSettings(update);
        return adminPayload(user, "队列配置已更新。", command);
    }

    /**
     * 执行后台任务操作后返回后台首页数据。
     *
     * @param userId 当前用户 ID
     * @param form   操作请求
     * @return 后台首页响应
     */
    public AdminPayloadVO requeueTasksTyped(Long userId, AdminTaskRequeueForm form) {
        UserRefDTO user = requireAdmin(userId);
        String mode = form == null || form.getMode() == null ? "" : form.getMode().trim();
        ObjectNode payload = OBJECT_MAPPER.createObjectNode().put("mode", mode);
        CommandRefDTO command = createAdminCommand(
                user,
                "admin.requeue_tasks",
                "/admin/tasks/requeue",
                "mode",
                payload
        );
        return adminPayload(user, jobCenterService.requeueAdminTasks(mode), command);
    }

    /**
     * 构造后台实时事件数据。
     *
     * @return 后台实时事件
     */
    public AdminEventVO adminEvent() {
        return AdminEventVO.builder()
                .queueStats(queueStats(jobCenterService.queueStats()))
                .queueSettings(queueSettings(jobCenterService.queueSettings()))
                .tasks(taskRows())
                .build();
    }

    /**
     * 创建管理后台 SSE 事件流。
     *
     * @return 管理后台 SSE 连接
     */
    public SseEmitter adminEvents() {
        return createEmitter("admin", this::adminEvent);
    }

    private AdminPayloadVO adminPayload(UserRefDTO user, String message, CommandRefDTO command) {
        List<UserRefDTO> users = userReferenceService.listUserRefsForAdmin();
        List<AdminTaskVO> tasks = taskRows();
        return AdminPayloadVO.builder()
                .ok(true)
                .session(userService.buildSession(user.userId()))
                .metrics(AdminMetricsVO.builder()
                        .users(users.size())
                        .accounts(platformAccountReferenceService.listShellsForAdmin().size())
                        .tasks(tasks.size())
                        .build())
                .queueStats(queueStats(jobCenterService.queueStats()))
                .queueSettings(queueSettings(jobCenterService.queueSettings()))
                .users(users.stream().map(this::adminUser).toList())
                .tasks(tasks)
                .message(message)
                .commandId(command == null ? null : command.commandId())
                .commandStatus(command == null ? "" : text(command.status()))
                .traceId(command == null ? "" : text(command.traceId()))
                .build();
    }

    private UserRefDTO requireAdmin(Long userId) {
        UserRefDTO user = userReferenceService.userRef(userId);
        if (user == null || !"admin".equalsIgnoreCase(text(user.role()))) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        return user;
    }

    private List<AdminTaskVO> taskRows() {
        return jobCenterService.taskRows(jobCenterService.listQueueJobs(null)).stream()
                .map(this::adminTask)
                .toList();
    }

    private AdminTaskVO adminTask(JobTaskRowDTO row) {
        return AdminTaskVO.builder()
                .id(row.getId())
                .jobId(row.getJobId())
                .workspaceId(row.getWorkspaceId())
                .articleId(row.getArticleId())
                .type(text(row.getType()))
                .displayType(text(row.getDisplayType()))
                .status(text(row.getStatus()))
                .statusLabel(text(row.getStatusLabel()))
                .message(text(row.getMessage()))
                .updatedAt(text(row.getUpdatedAt()))
                .accountName(text(row.getAccountName()))
                .build();
    }

    private AdminUserVO adminUser(UserRefDTO user) {
        return AdminUserVO.builder()
                .id(user.userId())
                .name(text(user.name()))
                .role(text(user.role()))
                .createdAt(user.createTime() == null ? "" : DATE_TIME_FORMATTER.format(user.createTime()))
                .build();
    }

    private AdminQueueStatsVO queueStats(QueueStatsSnapshot stats) {
        QueueStatsSnapshot source = stats == null ? QueueStatsSnapshot.builder().build() : stats;
        return AdminQueueStatsVO.builder()
                .queued(source.queuedValue())
                .running(source.runningValue())
                .failed(source.failedValue())
                .canceled(source.canceledValue())
                .completed(source.completedValue())
                .build();
    }

    private AdminQueueSettingsVO queueSettings(QueueSettingsSnapshot settings) {
        QueueSettingsSnapshot source = settings == null ? QueueSettingsSnapshot.builder().build() : settings;
        return AdminQueueSettingsVO.builder()
                .dispatchEnabled(source.dispatchEnabledValue())
                .maxConcurrency(source.maxConcurrencyValue())
                .hotspotReservedPercent(source.hotspotReservedPercentValue())
                .generalReservedPercent(source.generalReservedPercentValue())
                .pollIntervalSeconds(source.pollIntervalSecondsValue())
                .defaultTimeoutSeconds(source.defaultTimeoutSecondsValue())
                .graceTimeoutSeconds(source.graceTimeoutSecondsValue())
                .build();
    }

    private QueueSettingsUpdate queueSettingsUpdate(AdminQueueSettingsForm form) {
        return QueueSettingsUpdate.builder()
                .dispatchEnabled(form == null || Boolean.TRUE.equals(form.getDispatchEnabled()))
                .maxConcurrency(form == null || form.getMaxConcurrency() == null
                        ? QueueSettingsSnapshot.DEFAULT_MAX_CONCURRENCY : form.getMaxConcurrency())
                .hotspotReservedPercent(form == null || form.getHotspotReservedPercent() == null
                        ? QueueSettingsSnapshot.DEFAULT_HOTSPOT_RESERVED_PERCENT : form.getHotspotReservedPercent())
                .generalReservedPercent(form == null || form.getGeneralReservedPercent() == null
                        ? QueueSettingsSnapshot.DEFAULT_GENERAL_RESERVED_PERCENT : form.getGeneralReservedPercent())
                .pollIntervalSeconds(form == null || form.getPollIntervalSeconds() == null ? 1 : form.getPollIntervalSeconds())
                .defaultTimeoutSeconds(form == null || form.getDefaultTimeoutSeconds() == null ? 300 : form.getDefaultTimeoutSeconds())
                .graceTimeoutSeconds(form == null || form.getGraceTimeoutSeconds() == null ? 10 : form.getGraceTimeoutSeconds())
                .build();
    }

    private CommandRefDTO createAdminCommand(
            UserRefDTO user,
            String commandType,
            String commandEntry,
            String target,
            ObjectNode payload
    ) {
        Long workspaceId = workspaceService.ensureDefaultWorkspaceId(user.userId(), user.name());
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(user.userId())
                .memberRole(WorkspaceService.ROLE_ADMIN)
                .requestSource("web")
                .traceId(UUID.randomUUID().toString())
                .build();

        ObjectNode requestJson = OBJECT_MAPPER.createObjectNode();
        requestJson.put("target", target);
        requestJson.set("payload", payload == null ? OBJECT_MAPPER.createObjectNode() : payload);
        ObjectNode metaJson = OBJECT_MAPPER.createObjectNode();
        metaJson.put("commandEntry", commandEntry);
        metaJson.put("adminAction", commandType);

        CommandCreateForm request = new CommandCreateForm();
        request.setWorkspaceId(workspaceId);
        request.setCommandType(commandType);
        request.setCommandSource("web");
        request.setIdempotencyKey("admin:" + commandType + ":" + user.userId() + ":" + context.getTraceId());
        request.setRiskLevel("normal");
        request.setRequiresConfirmation(false);
        request.setRequestJson(requestJson.toString());
        request.setPolicySnapshotJson("{}");
        request.setMetaJson(metaJson.toString());
        return commandService.createCommandRef(context, request);
    }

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

    private void streamPayloads(
            SseEmitter emitter,
            AtomicBoolean active,
            String eventName,
            Supplier<AdminEventVO> payloadSupplier
    ) {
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

    private boolean sendEvent(SseEmitter emitter, String eventName, AdminEventVO payload) {
        try {
            emitter.send(SseEmitter.event().name(eventName).data(payload));
            return true;
        } catch (IOException | IllegalStateException exception) {
            emitter.completeWithError(exception);
            return false;
        }
    }

    private String serializePayload(AdminEventVO payload) {
        try {
            return OBJECT_MAPPER.writeValueAsString(payload);
        } catch (IOException exception) {
            throw new BusinessException(Code.STATUS_ERROR, exception);
        }
    }

    private void sleepQuietly() {
        try {
            Thread.sleep(POLL_INTERVAL_MILLIS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
