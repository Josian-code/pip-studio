package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class HotspotCollectStageExecutorTest {
    @Test
    void outerBudgetAlwaysExceedsProviderDeadlineWithParsingAllowance() {
        var executor = new HotspotCollectStageExecutor();
        var properties = new HotspotSubscriptionProviderProperties();
        executor.setProviderProperties(properties);
        assertThat(executor.fetchTimeoutSeconds()).isEqualTo(120);
        properties.setRequestTimeoutMillis(150001);
        assertThat(executor.fetchTimeoutSeconds()).isEqualTo(181);
        properties.setRequestTimeoutMillis(1000);
        assertThat(executor.fetchTimeoutSeconds()).isEqualTo(60);
    }
}
