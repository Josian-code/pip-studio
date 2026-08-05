package com.pip.studio.module.external.hotspot;

import com.pip.studio.module.external.hotspot.config.HotspotBrowserWorkerProperties;
import com.pip.studio.module.external.hotspot.config.HotspotTrafilaturaWorkerProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotContentFallbackWorkerClientTest {

    @Test
    void browserWorkerCanReturnTrustedMediaWithoutTextContent() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/extract", exchange -> {
            byte[] body = """
                    {"ok":true,"title":"动态视频","content":"","textContent":"","extractor":"playwright-media",
                    "finalUrl":"https://video.example.com/watch/42","media":[{"type":"video",
                    "sourceUrl":"https://cdn.example.com/video/42.m3u8","source":"page_browser",
                    "mimeType":"application/vnd.apple.mpegurl","durationSeconds":120,"width":1280,"height":720}]}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            HotspotBrowserWorkerProperties browser = new HotspotBrowserWorkerProperties();
            browser.setEnabled(true);
            browser.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
            HotspotContentFallbackWorkerClient client = new HotspotContentFallbackWorkerClient(
                    new HotspotTrafilaturaWorkerProperties(),
                    browser
            );

            HotspotContentFallbackWorkerClient.FallbackResult result = client
                    .extractWithBrowser("https://video.example.com/watch/42")
                    .orElseThrow();

            assertThat(result.content()).isBlank();
            assertThat(result.media()).hasSize(1);
            assertThat(result.media().getFirst().sourceUrl())
                    .isEqualTo("https://cdn.example.com/video/42.m3u8");
        } finally {
            server.stop(0);
        }
    }
}
