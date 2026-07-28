package com.pip.studio.common.telemetry;

import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.autoconfigure.tracing.otlp.OtlpTracingConnectionDetails;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotTracingConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(HotspotTracingConfiguration.class);

    @Test
    void tracingDisabledDoesNotRequireCollectorEndpoint() {
        contextRunner
                .withPropertyValues("management.tracing.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(OtlpTracingConnectionDetails.class);
                });
    }

    @Test
    void tracingEnabledRequiresCollectorEndpoint() {
        contextRunner
                .withPropertyValues("management.tracing.enabled=true")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseMessage(
                                    "HOTSPOT_OTLP_TRACES_ENDPOINT is required when HOTSPOT_TRACING_ENABLED=true"
                            );
                });
    }

    @Test
    void tracingEnabledPublishesValidatedCollectorConnectionDetails() {
        contextRunner
                .withPropertyValues(
                        "management.tracing.enabled=true",
                        "management.otlp.tracing.endpoint=https://otel.internal.example/v1/traces"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(OtlpTracingConnectionDetails.class).getUrl())
                            .isEqualTo("https://otel.internal.example/v1/traces");
                });
    }
}
