package com.pip.studio.module.external.ai.client;

import com.pip.studio.module.external.ai.model.dto.TextModelCallRequestDTO;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AnthropicEndpointTest {

    @Test
    void sendsMessagesToOneVersionedPathWithOrWithoutVersionInBaseUrl() throws IOException {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                byte[] body = """
                        {"id":"msg_1","type":"message","role":"assistant","model":"demo",
                         "content":[{"type":"text","text":"hello"}],"stop_reason":"end_turn",
                         "usage":{"input_tokens":3,"output_tokens":1}}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            var client = new TextModelClient();
            for (String suffix : new String[]{"/v1", "/v1/", ""}) {
                var request = new TextModelCallRequestDTO("anthropic", base + suffix, "demo",
                        "test-key", "system", "user", 0.2, 64, 5, false);
                assertEquals("hello", client.invokeText(request).reply(), base + suffix);
            }
        } finally {
            server.stop(0);
        }
    }
}
