package com.pip.studio.module.publish.service;

import com.pip.studio.module.publish.config.PublishAdapterRuntimeProperties;
import com.pip.studio.module.publish.mapper.TbPublishAttemptMapper;
import com.pip.studio.module.publish.model.dto.PublishAdapterAttemptMetricsDTO;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutorRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * 当前进程的发布 Worker 就绪心跳。
 *
 * <p>它只报告本进程是否加载了已注册适配器执行器，不把静态适配器声明
 * 伪装成平台授权或真实平台健康。多实例部署时每个实例独立上报。</p>
 */
@Component
@RequiredArgsConstructor
public class PublishAdapterWorkerHeartbeat {
    /** 进入熔断前至少需要的最近窗口尝试数，避免单次失败误触发。 */
    private static final long CIRCUIT_MIN_ATTEMPTS = 5;
    /** 最近窗口失败率达到该值时打开熔断。 */
    private static final BigDecimal CIRCUIT_OPEN_FAILURE_RATE = new BigDecimal("0.80");
    /** 熔断冷却后允许恢复的最高失败率。 */
    private static final BigDecimal CIRCUIT_CLOSE_FAILURE_RATE = new BigDecimal("0.20");
    /** 熔断打开后等待再次探测的时间，单位：秒。 */
    private static final long CIRCUIT_COOLDOWN_SECONDS = 120;

    private final PublishAdapterRegistry adapters;
    private final PublishDeliveryExecutorRegistry executors;
    private final PublishAdapterRuntimeStatusService statuses;
    private final PublishAdapterRuntimeProperties properties;
    private final TbPublishAttemptMapper attempts;

    @Scheduled(
            initialDelayString = "${pip-studio.publish.adapter-heartbeat-initial-delay-ms:1000}",
            fixedDelayString = "${pip-studio.publish.adapter-heartbeat-ms:60000}")
    public void publish() {
        adapters.descriptors().forEach(descriptor -> {
            boolean ready = executors.hasAdapter(descriptor.adapterKey());
            PublishAdapterAttemptMetricsDTO metrics = attempts.recentAdapterMetrics(
                    descriptor.adapterKey(), LocalDateTime.now(ZoneOffset.UTC).minusMinutes(5));
            var previous = statuses.current(properties.getInstanceId(), descriptor.adapterKey());
            String circuitState = circuitState(previous, metrics, ready);
            statuses.heartbeat(properties.getInstanceId(), descriptor.adapterKey(), descriptor.version(),
                    properties.getAdapterDeployVersion(), ready,
                    ready ? healthStatus(metrics, circuitState) : "missingExecutor", circuitState,
                    metrics == null || metrics.getFailureRate() == null ? BigDecimal.ZERO : metrics.getFailureRate(),
                    metrics == null || metrics.getAverageLatencyMs() == null ? 0L : metrics.getAverageLatencyMs());
        });
    }

    private String healthStatus(PublishAdapterAttemptMetricsDTO metrics, String circuitState) {
        if ("open".equals(circuitState)) return "down";
        if (metrics == null || metrics.getTotalAttempts() == 0) return "ready";
        if (metrics.getFailureRate() != null && metrics.getFailureRate().compareTo(new BigDecimal("0.50")) >= 0) {
            return "degraded";
        }
        return "ready";
    }

    private String circuitState(com.pip.studio.module.publish.model.dto.PublishAdapterRuntimeStatusDTO previous,
            PublishAdapterAttemptMetricsDTO metrics, boolean ready) {
        if (!ready) return "closed";
        long total = metrics == null ? 0 : metrics.getTotalAttempts();
        BigDecimal failureRate = metrics == null || metrics.getFailureRate() == null
                ? BigDecimal.ZERO : metrics.getFailureRate();
        String previousState = previous == null ? null : previous.circuitState();
        if ("open".equals(previousState)) {
            LocalDateTime heartbeat = previous.heartbeatTime();
            if (heartbeat != null
                    && heartbeat.isAfter(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(CIRCUIT_COOLDOWN_SECONDS))) {
                return "open";
            }
            if (total >= CIRCUIT_MIN_ATTEMPTS && failureRate.compareTo(CIRCUIT_CLOSE_FAILURE_RATE) <= 0) {
                return "closed";
            }
            return "halfOpen";
        }
        if ("halfOpen".equals(previousState)) {
            if (total >= CIRCUIT_MIN_ATTEMPTS && failureRate.compareTo(CIRCUIT_OPEN_FAILURE_RATE) >= 0) {
                return "open";
            }
            if (total >= CIRCUIT_MIN_ATTEMPTS && failureRate.compareTo(CIRCUIT_CLOSE_FAILURE_RATE) <= 0) {
                return "closed";
            }
            return "halfOpen";
        }
        return total >= CIRCUIT_MIN_ATTEMPTS && failureRate.compareTo(CIRCUIT_OPEN_FAILURE_RATE) >= 0
                ? "open" : "closed";
    }
}
