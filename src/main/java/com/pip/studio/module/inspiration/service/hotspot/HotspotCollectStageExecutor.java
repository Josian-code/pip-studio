package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * 热点采集阶段执行边界。
 *
 * <p>外部抓取与数据库持久化使用各自线程池和硬超时；测试或离线工具未注入线程池时，
 * 保持原有同步执行语义。</p>
 */
@Component
public class HotspotCollectStageExecutor {

    static final int FETCH_TIMEOUT_SECONDS = 60;
    static final int PERSISTENCE_TIMEOUT_SECONDS = 180;

    private TaskExecutor hotspotFetchExecutor;
    private TaskExecutor hotspotPersistenceExecutor;

    @Autowired(required = false)
    public void setHotspotFetchExecutor(
            @Qualifier("hotspotFetchExecutor") TaskExecutor hotspotFetchExecutor
    ) {
        this.hotspotFetchExecutor = hotspotFetchExecutor;
    }

    @Autowired(required = false)
    public void setHotspotPersistenceExecutor(
            @Qualifier("hotspotPersistenceExecutor") TaskExecutor hotspotPersistenceExecutor
    ) {
        this.hotspotPersistenceExecutor = hotspotPersistenceExecutor;
    }

    <T> T executeFetch(Supplier<T> action) {
        return executeOn(hotspotFetchExecutor, action, FETCH_TIMEOUT_SECONDS, "外部抓取");
    }

    <T> T executePersistence(Supplier<T> action) {
        return executeOn(hotspotPersistenceExecutor, action, PERSISTENCE_TIMEOUT_SECONDS, "持久化");
    }

    void executePersistence(Runnable action) {
        executeOn(hotspotPersistenceExecutor, () -> {
            action.run();
            return null;
        }, PERSISTENCE_TIMEOUT_SECONDS, "持久化");
    }

    <T> T executeOn(
            TaskExecutor executor,
            Supplier<T> action,
            int timeoutSeconds,
            String stage
    ) {
        if (executor == null) {
            return action.get();
        }
        FutureTask<T> future = new FutureTask<>(action::get);
        try {
            executor.execute(future);
            return future.get(Math.max(1, timeoutSeconds), TimeUnit.SECONDS);
        } catch (TimeoutException ex) {
            future.cancel(true);
            throw new BusinessException(
                    Code.HOTSPOT_REFRESH_FAILED,
                    "热点采集" + defaultText(stage, "执行") + "阶段执行超时",
                    ex
            );
        } catch (InterruptedException ex) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new BusinessException(Code.HOTSPOT_REFRESH_FAILED, "热点采集任务被中断", ex);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new BusinessException(Code.HOTSPOT_REFRESH_FAILED, "热点采集阶段执行失败", cause);
        }
    }

    private String defaultText(String value, String fallback) {
        String text = clean(value);
        return text.isBlank() ? clean(fallback) : text;
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }
}
