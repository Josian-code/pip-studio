package com.pip.studio.module.external.ai.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.external.ai.model.dto.TextModelCallRequestDTO;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** 在回环接口核对真实 AgentScope 格式器及传输，不连接外部供应商。 */
class AgentScopeStreamingTest {
    @Test
    void preservesRepeatedCharactersAndWhitespaceAndReportsOneTerminalObservation() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var calls = new AtomicInteger();
        var posted = new AtomicReference<String>();
        var mapper = new ObjectMapper();
        server.createContext("/v1/chat/completions", exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                posted.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
                exchange.sendResponseHeaders(200, 0);
                for (var delta : List.of("看", "看", " ", "河面", "\n", "🌙", "。")) {
                    String event = """
                            data: {"id":"test-1","object":"chat.completion.chunk","created":1000,"model":"demo","choices":[{"index":0,"delta":{"content":%s},"finish_reason":null}]}

                            """.formatted(mapper.writeValueAsString(delta));
                    exchange.getResponseBody().write(event.getBytes(StandardCharsets.UTF_8));
                    exchange.getResponseBody().flush();
                }
                exchange.getResponseBody().write("""
                        data: {"id":"test-1","object":"chat.completion.chunk","created":1000,"model":"demo","choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}

                        data: {"id":"test-1","object":"chat.completion.chunk","created":1000,"model":"demo","choices":[],"usage":{"prompt_tokens":1,"completion_tokens":7,"total_tokens":8}}

                        data: [DONE]

                        """.getBytes(StandardCharsets.UTF_8));
            }
        });
        server.start();
        var client = new TextModelClient();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
            var request = new TextModelCallRequestDTO("openai", url, "demo", "test-only",
                    "写作助手", "写两行", 0.2, 64, 10, true);
            var observed = new AtomicInteger();
            var chunks = new StringBuilder();
            var result = client.streamText(request, chunks::append, evidence -> observed.incrementAndGet());
            assertEquals(1, calls.get());
            assertEquals(1, observed.get());
            assertTrue(mapper.readTree(posted.get()).path("stream").asBoolean());
            assertTrue(posted.get().contains("写两行"));
            assertEquals("看看 河面\n🌙。", result.reply());
            assertEquals(result.reply(), chunks.toString());
            assertTrue(result.evidence().finishObserved());
            assertEquals("test-1", result.evidence().providerResponseId());
        } finally {
            server.stop(0);
            client.close();
        }
    }
}
