package com.pip.studio.module.external.ai.client;

import io.agentscope.core.model.transport.*;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.function.Supplier;

/** 仅在一次同步的自备模型调用中设置客户端代理，不修改 JVM 默认代理。 */
public final class ModelNetworkScope implements AutoCloseable {
    private static final ThreadLocal<ModelNetworkScope> CURRENT = new ThreadLocal<>();
    private final ProxyConfig config;
    private HttpClient http;
    private OkHttpTransport transport;

    private ModelNetworkScope(ProxyConfig config) { this.config = config; }

    public static <T> T call(ProxyConfig config, Supplier<T> operation) {
        var previous = CURRENT.get();
        try (var scope = new ModelNetworkScope(config)) {
            CURRENT.set(scope);
            return operation.get();
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }

    static ProxyConfig proxy() {
        var scope = CURRENT.get();
        return scope == null ? null : scope.config;
    }

    static HttpClient http(HttpClient direct) {
        if (proxy() == null) return direct;
        var scope = CURRENT.get();
        if (scope.http == null) {
            scope.http = HttpClient.newBuilder()
                    .proxy(ProxySelector.of(scope.config.getSocketAddress()))
                    .connectTimeout(direct.connectTimeout().orElse(Duration.ofSeconds(10)))
                    .followRedirects(direct.followRedirects()).build();
        }
        return scope.http;
    }

    static HttpTransport transport() {
        if (proxy() == null) return HttpTransportFactory.getDefault();
        var scope = CURRENT.get();
        if (scope.transport == null) {
            scope.transport = new OkHttpTransport(HttpTransportConfig.builder().proxy(scope.config).build());
        }
        return scope.transport;
    }

    @Override public void close() {
        if (transport != null) transport.close();
        if (http != null) http.close();
    }
}
