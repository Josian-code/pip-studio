package com.pip.studio.common.telemetry;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.handler.DefaultTracingObservationHandler;
import io.micrometer.tracing.otel.bridge.OtelCurrentTraceContext;
import io.micrometer.tracing.otel.bridge.OtelTracer;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import io.opentelemetry.sdk.trace.samplers.Sampler;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HotspotCollectionTelemetryTest {

    @Test
    void springContextCreatesTelemetryBeanWithOptionalRegistries() {
        new ApplicationContextRunner()
                .withBean(HotspotCollectionTelemetry.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(HotspotCollectionTelemetry.class);
                });
    }

    @Test
    void recordsOnlyNormalizedLowCardinalityTags() {
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        HotspotCollectionTelemetry telemetry = new HotspotCollectionTelemetry(
                meterRegistry,
                ObservationRegistry.create()
        );

        String result = telemetry.observe(
                HotspotCollectionTelemetry.FETCH,
                "RSS",
                "schedule",
                () -> "ok"
        );
        telemetry.record(
                HotspotCollectionTelemetry.OBSERVE,
                "adapter",
                "viewing",
                "success",
                12L
        );

        assertThat(result).isEqualTo("ok");
        assertThat(meterRegistry.get("hotspot.fetch")
                .tags("mode", "rss", "trigger", "schedule", "result", "success")
                .timer()
                .count()).isEqualTo(1L);
        assertThat(meterRegistry.get("hotspot.observe.items")
                .tags("mode", "adapter", "trigger", "viewing", "result", "success")
                .summary()
                .totalAmount()).isEqualTo(12D);
    }

    @Test
    void recordsFailureWithoutUsingExceptionTextAsTag() {
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        HotspotCollectionTelemetry telemetry = new HotspotCollectionTelemetry(
                meterRegistry,
                ObservationRegistry.create()
        );

        assertThatThrownBy(() -> telemetry.observe(
                HotspotCollectionTelemetry.PARSE,
                "private-channel-301",
                "unexpected-trigger",
                () -> {
                    throw new IllegalStateException("secret url https://example.com/private");
                }
        )).isInstanceOf(IllegalStateException.class);

        assertThat(meterRegistry.get("hotspot.parse")
                .tags("mode", "unknown", "trigger", "unknown", "result", "failure")
                .timer()
                .count()).isEqualTo(1L);
        assertThat(meterRegistry.getMeters().stream()
                .flatMap(meter -> meter.getId().getTags().stream())
                .map(tag -> tag.getValue())
                .noneMatch(value -> value.contains("example.com"))).isTrue();
    }

    @Test
    void recordsHeatTaskCountsAndPhaseTimings() {
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        HotspotCollectionTelemetry telemetry = new HotspotCollectionTelemetry(
                meterRegistry,
                ObservationRegistry.create()
        );

        telemetry.recordHeatTask(
                HotspotCollectionTelemetry.HEAT_RECALCULATION,
                "success",
                100L,
                5L,
                5L,
                3L,
                1L,
                0L,
                1L,
                42L,
                10L,
                20L,
                30L
        );

        assertThat(meterRegistry.get(HotspotCollectionTelemetry.HEAT_RECALCULATION)
                .tag("result", "success")
                .timer()
                .count()).isEqualTo(1L);
        assertThat(meterRegistry.get(HotspotCollectionTelemetry.HEAT_RECALCULATION + ".updated")
                .tag("result", "success")
                .counter()
                .count()).isEqualTo(3D);
        assertThat(meterRegistry.get(HotspotCollectionTelemetry.HEAT_RECALCULATION
                        + ".oldest_dirty_age_seconds")
                .tag("result", "success")
                .summary()
                .totalAmount()).isEqualTo(42D);
    }

    @Test
    void createsOpenTelemetrySpanThroughMicrometerObservationBridge() {
        CollectingSpanExporter exporter = new CollectingSpanExporter();
        SdkTracerProvider tracerProvider = SdkTracerProvider.builder()
                .setSampler(Sampler.alwaysOn())
                .addSpanProcessor(SimpleSpanProcessor.create(exporter))
                .build();
        OpenTelemetrySdk openTelemetry = OpenTelemetrySdk.builder()
                .setTracerProvider(tracerProvider)
                .build();
        OtelCurrentTraceContext currentTraceContext = new OtelCurrentTraceContext();
        OtelTracer tracer = new OtelTracer(
                openTelemetry.getTracer("hotspot-telemetry-test"),
                currentTraceContext,
                event -> {
                }
        );
        ObservationRegistry observationRegistry = ObservationRegistry.create();
        observationRegistry.observationConfig()
                .observationHandler(new DefaultTracingObservationHandler(tracer));
        HotspotCollectionTelemetry telemetry = new HotspotCollectionTelemetry(
                new SimpleMeterRegistry(),
                observationRegistry
        );

        telemetry.observe(
                HotspotCollectionTelemetry.FETCH,
                "rss",
                "schedule",
                () -> "ok"
        );

        assertThat(exporter.spans).hasSize(1);
        SpanData span = exporter.spans.getFirst();
        assertThat(span.getName()).isEqualTo("hotspot.fetch");
        assertThat(span.getAttributes().get(AttributeKey.stringKey("mode"))).isEqualTo("rss");
        assertThat(span.getAttributes().get(AttributeKey.stringKey("trigger"))).isEqualTo("schedule");
        assertThat(span.getAttributes().get(AttributeKey.stringKey("result"))).isEqualTo("success");
        tracerProvider.shutdown().join(5, java.util.concurrent.TimeUnit.SECONDS);
    }

    private static final class CollectingSpanExporter implements SpanExporter {

        private final List<SpanData> spans = new CopyOnWriteArrayList<>();

        @Override
        public CompletableResultCode export(Collection<SpanData> spans) {
            this.spans.addAll(spans);
            return CompletableResultCode.ofSuccess();
        }

        @Override
        public CompletableResultCode flush() {
            return CompletableResultCode.ofSuccess();
        }

        @Override
        public CompletableResultCode shutdown() {
            return CompletableResultCode.ofSuccess();
        }
    }
}
