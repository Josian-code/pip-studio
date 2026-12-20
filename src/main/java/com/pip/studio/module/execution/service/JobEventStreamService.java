package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.execution.model.vo.JobTaskDetailVO;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * 任务事件流服务，负责 SSE 连接、轮询和线程生命周期。
 */
@Service
@RequiredArgsConstructor
public class JobEventStreamService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * 任务事件 SSE 连接超时时间。
     */
    private static final long SSE_TIMEOUT_MILLIS = TimeUnit.MINUTES.toMillis(30);
    /**
     * 任务事件轮询间隔。
     */
    private static final long POLL_INTERVAL_MILLIS = TimeUnit.SECONDS.toMillis(2);

    private final JobCenterService jobCenterService;
    private final ThreadPoolTaskExecutor mgrAsyncExecutor;

    /**
     * 推送当前用户任务列表变化。
     *
     * @param userId   当前用户 ID
     * @param userRole 当前用户角色
     * @return 已登录时返回 SSE 连接
     */
    public SseEmitter tasks(Long userId, String userRole) {
        return createEmitter("tasks", () -> jobCenterService.jobListEvent(userId, userRole), false);
    }

    /**
     * 推送指定任务详情变化。
     *
     * @param userId       当前用户 ID
     * @param userRole     当前用户角色
     * @param taskId       任务 ID
     * @param lastEventSeq 最近已接收事件序号
     * @return 已登录且任务存在时返回 SSE 连接；任务不存在时返回 null
     */
    public SseEmitter jobDetail(Long userId, String userRole, Long taskId, Long lastEventSeq) {
        return jobDetail(userId, userRole, taskId, lastEventSeq, null);
    }

    /** 按操作者、空间和最末事件序号订阅指定 Job；每次推送仍复查原业务读取权限。 */
    public SseEmitter jobDetail(Long userId, String userRole, Long taskId, Long lastEventSeq, Long workspaceId) {
        if (!jobCenterService.canSubscribe(userId, userRole, taskId, workspaceId)) {
            return null;
        }
        AtomicLong cursor = new AtomicLong(normalizeLastEventSeq(lastEventSeq));
        return createEmitter(
                "task",
                () -> {
                    JobTaskDetailVO response = jobCenterService.jobDetailEvent(userId, userRole, taskId, cursor.get(), workspaceId);
                    if (response == null) {
                        return null;
                    }
                    Long latestEventSeq = eventSeq(response);
                    if (latestEventSeq != null && latestEventSeq > cursor.get()) {
                        cursor.set(latestEventSeq);
                    }
                    return response;
                },
                workspaceId != null
        );
    }

    /**
     * 创建 SSE 推送器。
     *
     * @param eventName            事件名称
     * @param payloadSupplier      事件数据供应器
     * @param completeWhenNoPayload 数据为空时是否结束连接
     * @return SSE 推送器
     */
    private SseEmitter createEmitter(String eventName, Supplier<Object> payloadSupplier, boolean completeWhenNoPayload) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MILLIS);
        AtomicBoolean active = new AtomicBoolean(true);
        emitter.onCompletion(() -> active.set(false));
        emitter.onTimeout(() -> {
            active.set(false);
            emitter.complete();
        });
        emitter.onError(error -> active.set(false));
        mgrAsyncExecutor.execute(() -> streamPayloads(emitter, active, eventName, payloadSupplier, completeWhenNoPayload));
        return emitter;
    }

    /**
     * 持续比对事件数据并在变化时推送。
     *
     * @param emitter               SSE 推送器
     * @param active                连接是否可继续发送
     * @param eventName             事件名称
     * @param payloadSupplier       事件数据供应器
     * @param completeWhenNoPayload 数据为空时是否结束连接
     */
    private void streamPayloads(
            SseEmitter emitter,
            AtomicBoolean active,
            String eventName,
            Supplier<Object> payloadSupplier,
            boolean completeWhenNoPayload
    ) {
        String lastPayload = "";
        long lastSent = System.nanoTime();
        while (active.get() && !Thread.currentThread().isInterrupted()) {
            Object payload = payloadSupplier.get();
            if (payload == null) {
                if (completeWhenNoPayload) {
                    emitter.complete();
                    active.set(false);
                    break;
                }
            } else {
                // 个人任务按实际状态收敛，空闲时用 SSE 注释检测已经离开的页面。
                String currentPayload = payloadSnapshot(payload);
                if (!currentPayload.equals(lastPayload)) {
                    lastPayload = currentPayload;
                    if (!sendEvent(emitter, eventName, payload)) break;
                    lastSent = System.nanoTime();
                    if (completeWhenNoPayload && payload instanceof JobTaskDetailVO detail && detail.getTask() != null
                            && !"running".equals(detail.getTask().getStatus()) && !"queued".equals(detail.getTask().getStatus())) {
                        emitter.complete();
                        break;
                    }
                }
            }
            if (System.nanoTime() - lastSent >= TimeUnit.SECONDS.toNanos(15)) {
                try {
                    emitter.send(SseEmitter.event().comment("keepalive"));
                    lastSent = System.nanoTime();
                } catch (IOException | IllegalStateException disconnected) {
                    break;
                }
            }
            sleepQuietly();
        }
    }

    private String payloadSnapshot(Object payload) {
        try {
            return OBJECT_MAPPER.writeValueAsString(payload);
        } catch (Exception ignored) {
            return String.valueOf(payload);
        }
    }

    /**
     * 发送单条 SSE 事件。
     *
     * @param emitter   SSE 推送器
     * @param eventName 事件名称
     * @param payload   事件数据
     * @return 是否发送成功
     */
    private boolean sendEvent(SseEmitter emitter, String eventName, Object payload) {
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

    private long normalizeLastEventSeq(Long lastEventSeq) {
        return lastEventSeq == null || lastEventSeq < 0 ? 0L : lastEventSeq;
    }

    private Long eventSeq(JobTaskDetailVO payload) {
        if (payload == null) {
            return null;
        }
        if (payload.getJob() == null) {
            return null;
        }
        return payload.getJob().getLastEventSeq();
    }

}
