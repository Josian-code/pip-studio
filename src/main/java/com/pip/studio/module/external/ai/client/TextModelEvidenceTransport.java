package com.pip.studio.module.external.ai.client;

import io.agentscope.core.model.transport.HttpRequest;
import io.agentscope.core.model.transport.HttpResponse;
import io.agentscope.core.model.transport.HttpTransport;
import reactor.core.publisher.Flux;

/**
 * 复用 AgentScope 传输层的只读证据旁路，不重写 HTTP、SSE、签名、超时或重试；
 * 每次模型调用独立创建，连接池生命周期仍由现有 transport factory 管理。
 */
final class TextModelEvidenceTransport implements HttpTransport {
    private final HttpTransport delegate;
    private final TextModelEvidenceCollector collector;

    TextModelEvidenceTransport(HttpTransport delegate, TextModelEvidenceCollector collector) {
        this.delegate = delegate;
        this.collector = collector;
    }

    @Override
    public HttpResponse execute(HttpRequest request) {
        HttpResponse response = delegate.execute(request);
        if (response != null && response.isSuccessful()) {
            collector.observeCompleteResponse(response.getBody());
        }
        return response;
    }

    @Override
    public Flux<String> stream(HttpRequest request) {
        return delegate.stream(request).doOnNext(collector::observe);
    }

    @Override
    public void close() {
        // 包装器不拥有共享 transport，单次调用结束不能关闭其他调用的连接池。
    }
}
