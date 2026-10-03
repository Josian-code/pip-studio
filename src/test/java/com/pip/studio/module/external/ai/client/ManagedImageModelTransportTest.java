package com.pip.studio.module.external.ai.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.module.external.ai.model.dto.ManagedImageCallRequestDTO;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** 本地 HTTP 端点只记录出站形态，不调用真实模型或凭据。 */
class ManagedImageModelTransportTest {
    private static final String HASH = "a".repeat(64);

    @Test
    void sendsTextToGenerationsAndReferenceBytesToEdits() throws Exception {
        var requests = new AtomicReference<ObservedRequest>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/images/", exchange -> {
            try (exchange) {
                requests.set(new ObservedRequest(exchange.getRequestURI().getPath(),
                        exchange.getRequestHeaders().getFirst("Content-Type"),
                        exchange.getRequestBody().readAllBytes()));
                exchange.sendResponseHeaders(503, -1);
            }
        });
        server.start();
        var transport = new ManagedImageModelTransport(new ObjectMapper());
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
            var text = new ManagedImageCallRequestDTO("fixed", HASH, "gpt-image-1", "prompt",
                    "1024x1024", 1000, 10);
            var textResult = transport.call(text, baseUrl, "test-key");
            var plain = requests.get();
            assertThat(textResult.evidence().callStatus()).isEqualTo(ModelCallObservationStatusEnum.RETURNED);
            assertThat(plain.path()).isEqualTo("/v1/images/generations");
            assertThat(plain.contentType()).startsWith("application/json");
            assertThat(new String(plain.body(), StandardCharsets.UTF_8)).contains("\"prompt\":\"prompt\"");

            byte[] image = new byte[] { 1, 2, 3, 4, 5 };
            var reference = new ManagedImageCallRequestDTO("fixed", HASH, "gpt-image-1", "prompt",
                    "1024x1024", 1000, 10, image, "image/png");
            var referenceResult = transport.call(reference, baseUrl, "test-key");
            var multipart = requests.get();
            assertThat(referenceResult.evidence().callStatus()).isEqualTo(ModelCallObservationStatusEnum.RETURNED);
            assertThat(multipart.path()).isEqualTo("/v1/images/edits");
            assertThat(multipart.contentType()).startsWith("multipart/form-data;");
            assertThat(new String(multipart.body(), StandardCharsets.ISO_8859_1))
                    .contains("name=\"image\"; filename=\"reference.png\"", "name=\"model\"",
                            "name=\"prompt\"", "name=\"size\"");
            assertThat(contains(multipart.body(), image)).isTrue();
        } finally {
            transport.close();
            server.stop(0);
        }
    }

    private boolean contains(byte[] body, byte[] bytes) {
        for (int index = 0; index <= body.length - bytes.length; index++) {
            if (Arrays.equals(body, index, index + bytes.length, bytes, 0, bytes.length)) {
                return true;
            }
        }
        return false;
    }

    private record ObservedRequest(String path, String contentType, byte[] body) {
    }
}
