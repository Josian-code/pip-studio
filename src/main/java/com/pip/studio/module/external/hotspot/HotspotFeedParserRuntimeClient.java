package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.config.HotspotFeedParserWorkerProperties;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFeedParserRuntimeDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Feedparser Worker 运行配置查询客户端，不执行网络探测。
 */
@Component
@RequiredArgsConstructor
public class HotspotFeedParserRuntimeClient {

    private final HotspotFeedParserWorker worker;
    private final HotspotFeedParserWorkerProperties properties;

    /**
     * 查询当前应用实例的 Feedparser Worker 配置可用性。
     *
     * @return 脱敏运行配置快照
     */
    public HotspotFeedParserRuntimeDTO snapshot() {
        boolean enabled = properties.isEnabled();
        boolean baseUrlConfigured = !JsonPayloads.text(properties.getBaseUrl()).isBlank();
        boolean available = worker.available();
        String status = !enabled
                ? "disabled"
                : available ? "available" : "misconfigured";
        return new HotspotFeedParserRuntimeDTO(
                enabled,
                available,
                status,
                baseUrlConfigured,
                Math.max(1, properties.getMaxConcurrentRequests()),
                Math.max(1, properties.getAcquireTimeoutMillis()),
                Math.max(1, properties.getResponseTimeoutMillis()),
                Math.max(1, properties.getDailyRequestBudget()),
                properties.isLegacyEmergencyFallbackEnabled()
        );
    }
}
