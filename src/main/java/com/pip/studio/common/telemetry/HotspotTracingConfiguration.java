package com.pip.studio.common.telemetry;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.autoconfigure.tracing.otlp.OtlpTracingConnectionDetails;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

/**
 * 热点采集 OpenTelemetry 导出边界。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "management.tracing", name = "enabled", havingValue = "true")
public class HotspotTracingConfiguration {

    private static final Set<String> ALLOWED_SCHEMES = Set.of("http", "https");

    @Bean
    OtlpTracingConnectionDetails hotspotOtlpTracingConnectionDetails(
            @Value("${management.otlp.tracing.endpoint:}") String configuredEndpoint
    ) {
        String endpoint = configuredEndpoint == null ? "" : configuredEndpoint.trim();
        if (endpoint.isEmpty()) {
            throw new IllegalStateException(
                    "HOTSPOT_OTLP_TRACES_ENDPOINT is required when HOTSPOT_TRACING_ENABLED=true"
            );
        }
        URI uri;
        try {
            uri = URI.create(endpoint);
        } catch (IllegalArgumentException ex) {
            throw invalidEndpoint(ex);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String path = uri.getPath() == null ? "" : uri.getPath();
        if (!ALLOWED_SCHEMES.contains(scheme)
                || uri.getHost() == null
                || !path.endsWith("/v1/traces")) {
            throw invalidEndpoint(null);
        }
        return transport -> endpoint;
    }

    private IllegalStateException invalidEndpoint(Exception cause) {
        String message = "HOTSPOT_OTLP_TRACES_ENDPOINT must be an HTTP(S) OTLP /v1/traces endpoint";
        return cause == null ? new IllegalStateException(message) : new IllegalStateException(message, cause);
    }
}
