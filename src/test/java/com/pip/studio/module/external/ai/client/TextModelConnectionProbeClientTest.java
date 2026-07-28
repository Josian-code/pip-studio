package com.pip.studio.module.external.ai.client;

import com.pip.studio.module.external.ai.model.dto.TextModelConnectionProbeRequestDTO;
import com.pip.studio.module.external.ai.model.dto.TextModelConnectionProbeResultDTO;
import org.junit.jupiter.api.Test;

import javax.net.ssl.SSLSession;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class TextModelConnectionProbeClientTest {

    @Test
    void probeTreatsHttp200ChunkResponseAsSuccess() {
        TextModelConnectionProbeClient service = new TextModelConnectionProbeClient(request ->
                response(request, 200, "{\"object\":\"chat.completion.chunk\",\"choices\":[]}")
        );

        TextModelConnectionProbeResultDTO result = service.probe(request("http://provider.test/v1"));

        assertThat(result.ok()).isTrue();
        assertThat(result.httpStatus()).isEqualTo(200);
        assertThat(result.endpoint()).isEqualTo("http://provider.test/v1/chat/completions");
        assertThat(result.responsePreview()).contains("chat.completion.chunk");
    }

    @Test
    void probePreservesHttpErrorCodeAndBody() {
        String body = "{\"error\":{\"code\":\"invalid_api_key\",\"message\":\"Incorrect API key provided\"}}";
        TextModelConnectionProbeClient service = new TextModelConnectionProbeClient(request ->
                response(request, 401, body)
        );

        TextModelConnectionProbeResultDTO result = service.probe(request("http://provider.test/v1"));

        assertThat(result.ok()).isFalse();
        assertThat(result.httpStatus()).isEqualTo(401);
        assertThat(result.message()).contains("HTTP 401 Unauthorized", "invalid_api_key", "Incorrect API key provided");
    }

    @Test
    void probeRetriesWithV1WhenFirstEndpointReturns404() {
        AtomicInteger calls = new AtomicInteger();
        List<String> paths = new ArrayList<>();
        TextModelConnectionProbeClient service = new TextModelConnectionProbeClient(request -> {
            paths.add(request.uri().getPath());
            if (calls.getAndIncrement() == 0) {
                return response(request, 404, "{\"error\":\"not_found\"}");
            }
            return response(request, 200, "{\"id\":\"chatcmpl-test\"}");
        });

        TextModelConnectionProbeResultDTO result = service.probe(request("http://provider.test"));

        assertThat(result.ok()).isTrue();
        assertThat(result.retryCount()).isEqualTo(1);
        assertThat(result.endpoint()).isEqualTo("http://provider.test/v1/chat/completions");
        assertThat(paths).containsExactly("/chat/completions", "/v1/chat/completions");
    }

    private TextModelConnectionProbeRequestDTO request(String baseUrl) {
        return new TextModelConnectionProbeRequestDTO(
                "openai",
                baseUrl,
                "gpt-4.1-mini",
                "sk-secret-789",
                20
        );
    }

    private StringHttpResponse response(HttpRequest request, int statusCode, String body) {
        return new StringHttpResponse(request, statusCode, body);
    }

    private record StringHttpResponse(HttpRequest request, int statusCode, String body) implements HttpResponse<String> {

        @Override
        public Optional<HttpResponse<String>> previousResponse() {
            return Optional.empty();
        }

        @Override
        public HttpHeaders headers() {
            return HttpHeaders.of(Map.of(), (name, value) -> true);
        }

        @Override
        public Optional<SSLSession> sslSession() {
            return Optional.empty();
        }

        @Override
        public URI uri() {
            return request.uri();
        }

        @Override
        public HttpClient.Version version() {
            return HttpClient.Version.HTTP_1_1;
        }
    }
}
