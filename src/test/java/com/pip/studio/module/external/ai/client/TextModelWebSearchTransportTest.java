package com.pip.studio.module.external.ai.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.ModelUsageMetricEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.ai.model.dto.TextModelCallRequestDTO;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

/** 仅访问本地 HTTP fixture，不调用真实模型。 */
class TextModelWebSearchTransportTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final TextModelClient client = new TextModelClient();
    private HttpServer server;
    private final List<String> paths = new ArrayList<>();
    private final List<String> bodies = new ArrayList<>();
    private int searchStatus = 200;
    private String searchBody = """
            {"id":"resp_1","object":"response","status":"completed","model":"configured-model",
            "usage":{"input_tokens":120,"output_tokens":80,"total_tokens":200},"output":[
              {"type":"web_search_call","status":"completed","action":{"type":"search","sources":[
                {"url":"https://example.org/source","title":"真实来源"}]}},
              {"type":"message","role":"assistant","status":"completed","content":[
                {"type":"output_text","text":"规划结果","annotations":[]}]}]}
            """;

    @BeforeEach void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getPath();
                paths.add(path);
                bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                String body = path.endsWith("responses") ? searchBody : """
                        {"id":"chat_1","object":"chat.completion","model":"configured-model",
                        "choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant","content":"仅依据摘要的规划"}}],
                        "usage":{"prompt_tokens":10,"completion_tokens":20,"total_tokens":30}}
                        """;
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(path.endsWith("responses") ? searchStatus : 200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
    }
    @AfterEach void stop() { client.close(); if (server != null) server.stop(0); }

    @Test void requiresNativeSearchAndRetainsActualSourcesAndUsage() throws Exception {
        var result = client.invokeText(request());
        assertThat(paths).containsExactly("/v1/responses");
        var body = mapper.readTree(bodies.getFirst());
        assertThat(body.path("tools").get(0).path("type").asText()).isEqualTo("web_search");
        assertThat(body.path("tool_choice").asText()).isEqualTo("required");
        assertThat(body.path("store").asBoolean()).isFalse();
        assertThat(body.path("model").asText()).isEqualTo("configured-model");
        assertThat(result.reply()).isEqualTo("规划结果");
        assertThat(result.webSearch().completed()).isTrue();
        assertThat(result.webSearch().sources().getFirst().url()).isEqualTo("https://example.org/source");
        assertThat(result.evidence().units()).containsEntry(ModelUsageMetricEnum.INPUT, 120L);
        assertThat(result.evidence().finishReason()).isEqualTo("stop");
    }

    @Test void explicitUnsupportedToolUsesAvailableDataWithoutClaimingASearch() throws Exception {
        searchStatus = 400;
        searchBody = "{\"error\":{\"param\":\"tools\",\"message\":\"web_search is not supported\"}}";
        var result = client.invokeText(request());
        assertThat(paths).containsExactly("/v1/responses", "/v1/chat/completions");
        assertThat(result.webSearch().completed()).isFalse();
        assertThat(result.webSearch().sources()).isEmpty();
        assertThat(bodies.get(1)).contains("本次未进行联网搜索");
    }

    @Test void serverFailureNeverRetriesOrFallsBackToAnotherChargedCall() {
        searchStatus = 503;
        searchBody = "{}";
        assertThatThrownBy(() -> client.invokeText(request())).isInstanceOf(BusinessException.class);
        assertThat(paths).containsExactly("/v1/responses");
    }

    @Test void successfulResponseWithoutActualSearchIsNotAcceptedOrRetried() {
        searchBody = searchBody.replace("web_search_call", "ignored_tool");
        assertThatThrownBy(() -> client.invokeText(request())).isInstanceOf(BusinessException.class);
        assertThat(paths).containsExactly("/v1/responses");
    }

    private TextModelCallRequestDTO request() {
        return new TextModelCallRequestDTO("openai", "http://127.0.0.1:" + server.getAddress().getPort() + "/v1",
                "configured-model", "fixture-key", "规划并保留来源", "已有摘要", 0.6, 1000, 3, false, true);
    }
}
