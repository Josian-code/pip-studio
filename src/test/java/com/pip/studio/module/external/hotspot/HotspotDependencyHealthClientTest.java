package com.pip.studio.module.external.hotspot;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotDependencyHealthClientTest {

    private final HotspotDependencyHealthClient client = new HotspotDependencyHealthClient();

    @Test
    void configuredProbeDistinguishesHealthyAndDegradedWithEvidenceExpiry() {
        var healthy = client.configured(true, "config_ready");
        var degraded = client.configured(false, "config_incomplete");

        assertThat(healthy.status()).isEqualTo("healthy");
        assertThat(healthy.probeType()).isEqualTo("config");
        assertThat(Duration.between(healthy.checkedTime(), healthy.expiresTime()))
                .isEqualTo(Duration.ofSeconds(20));
        assertThat(degraded.status()).isEqualTo("degraded");
        assertThat(degraded.reasonCode()).isEqualTo("config_incomplete");
    }

    @Test
    void missingAndUnsupportedTargetsRemainUnknown() {
        assertThat(client.probeHttp("", "").status()).isEqualTo("unknown");
        assertThat(client.probeHttp("unsupported", "file:///tmp/health").status()).isEqualTo("unknown");
        assertThat(client.probeTcp("proxy", "", 0).status()).isEqualTo("unknown");
    }

    @Test
    void unreachableTcpTargetProducesFaultEvidence() {
        var result = client.probeTcp("closed-local-port", "127.0.0.1", 1);

        assertThat(result.status()).isEqualTo("fault");
        assertThat(result.reasonCode()).isIn("probe_connection_failed", "probe_timeout");
        assertThat(result.probeType()).isEqualTo("tcp");
        assertThat(result.responseTimeMillis()).isNotNull();
    }
}
