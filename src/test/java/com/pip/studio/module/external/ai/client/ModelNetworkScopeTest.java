package com.pip.studio.module.external.ai.client;

import com.pip.studio.module.external.ai.model.dto.TextModelConnectionProbeRequestDTO;
import com.pip.studio.module.external.ai.model.dto.TextModelCallRequestDTO;
import com.sun.net.httpserver.HttpServer;
import io.agentscope.core.model.transport.ProxyConfig;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ModelNetworkScopeTest {
    @Test void routesProbeAndGenerationOnlyInsideTheLocalScope() throws IOException {
        var proxy = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var calls = new AtomicInteger();
        proxy.createContext("/", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                if ("model.invalid".equals(exchange.getRequestURI().getHost())) calls.incrementAndGet();
                byte[] response = """
                        {"id":"completion","object":"chat.completion","created":1000,"model":"demo",
                         "choices":[{"index":0,"message":{"role":"assistant","content":"hello"},"finish_reason":"stop"}],
                         "usage":{"prompt_tokens":3,"completion_tokens":1,"total_tokens":4}}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type","application/json");
                exchange.sendResponseHeaders(200,response.length);
                exchange.getResponseBody().write(response);
            }
        });
        proxy.start();
        try {
            var route = ProxyConfig.http("127.0.0.1",proxy.getAddress().getPort());
            var probe = new TextModelConnectionProbeClient();
            var client = new TextModelClient();
            String base = "http://model.invalid/v1";
            var request = new TextModelConnectionProbeRequestDTO("openai",base,"demo","test-key",3);
            assertTrue(ModelNetworkScope.call(route, () -> probe.probe(request)).ok());
            var call = new TextModelCallRequestDTO("openai",base,"demo","test-key","system","user",0.2,64,5,false);
            assertEquals("hello", ModelNetworkScope.call(route, () -> client.invokeText(call)).reply());
            assertEquals(2,calls.get());
            assertNull(ModelNetworkScope.proxy());
            assertThrows(IllegalStateException.class, () -> ModelNetworkScope.call(route, () -> {
                assertSame(route, ModelNetworkScope.proxy());
                assertNull(ModelNetworkScope.call(null, ModelNetworkScope::proxy));
                assertSame(route, ModelNetworkScope.proxy());
                throw new IllegalStateException();
            }));
            assertNull(ModelNetworkScope.proxy());
        } finally {
            proxy.stop(0);
        }
    }
}
