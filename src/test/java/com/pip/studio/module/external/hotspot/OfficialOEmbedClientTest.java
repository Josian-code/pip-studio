package com.pip.studio.module.external.hotspot;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.net.InetAddress;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class OfficialOEmbedClientTest {

    @Test
    void springSelectsProductionConstructor() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(HotspotMediaProviderRegistry.class, OfficialOEmbedClient.class);
            context.refresh();

            assertThat(context.getBean(OfficialOEmbedClient.class)).isNotNull();
        }
    }

    @Test
    void registeredProviderReturnsBoundedOfficialMetadata() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        OfficialOEmbedClient client = new OfficialOEmbedClient(
                new HotspotMediaProviderRegistry(),
                (uri, timeout) -> {
                    requests.incrementAndGet();
                    assertThat(uri.getHost()).isEqualTo("www.youtube.com");
                    assertThat(uri.getPath()).isEqualTo("/oembed");
                    assertThat(timeout).isEqualTo(Duration.ofMillis(2500));
                    return new OfficialOEmbedClient.OEmbedHttpResponse(
                            200,
                            Map.of("content-type", List.of("application/json; charset=utf-8")),
                            ("{\"title\":\"视频标题\","
                                    + "\"thumbnail_url\":\"https://i.ytimg.com/vi/demo/hqdefault.jpg\","
                                    + "\"thumbnail_width\":480,\"thumbnail_height\":360}").getBytes()
                    );
                },
                host -> List.of(InetAddress.getByName("8.8.8.8"))
        );

        assertThat(client.fetch(
                "youtube",
                "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                ""
        )).get().satisfies(metadata -> {
            assertThat(metadata.title()).isEqualTo("视频标题");
            assertThat(metadata.thumbnailWidth()).isEqualTo(480);
            assertThat(metadata.registryVersion()).isEqualTo(HotspotMediaProviderRegistry.VERSION);
        });
        assertThat(requests).hasValue(1);
    }

    @Test
    void lookalikeSourceDomainNeverReachesNetwork() {
        AtomicInteger requests = new AtomicInteger();
        OfficialOEmbedClient client = new OfficialOEmbedClient(
                new HotspotMediaProviderRegistry(),
                (uri, timeout) -> {
                    requests.incrementAndGet();
                    return new OfficialOEmbedClient.OEmbedHttpResponse(200, Map.of(), new byte[0]);
                },
                host -> List.of()
        );

        assertThat(client.fetch(
                "youtube",
                "https://evil-youtube.com/watch?v=dQw4w9WgXcQ",
                ""
        )).isEmpty();
        assertThat(requests).hasValue(0);
    }

    @Test
    void redirectOutsideRegisteredEndpointIsRejectedBeforeSecondRequest() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        OfficialOEmbedClient client = new OfficialOEmbedClient(
                new HotspotMediaProviderRegistry(),
                (uri, timeout) -> {
                    requests.incrementAndGet();
                    return new OfficialOEmbedClient.OEmbedHttpResponse(
                            302,
                            Map.of("location", List.of("https://example.com/oembed")),
                            new byte[0]
                    );
                },
                host -> List.of(InetAddress.getByName("8.8.8.8"))
        );

        assertThat(client.fetch(
                "youtube",
                "https://youtu.be/dQw4w9WgXcQ",
                ""
        )).isEmpty();
        assertThat(requests).hasValue(1);
    }

    @Test
    void endpointResolvingToPrivateAddressIsRejectedBeforeNetwork() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        OfficialOEmbedClient client = new OfficialOEmbedClient(
                new HotspotMediaProviderRegistry(),
                (uri, timeout) -> {
                    requests.incrementAndGet();
                    return new OfficialOEmbedClient.OEmbedHttpResponse(200, Map.of(), new byte[0]);
                },
                host -> List.of(InetAddress.getByName("127.0.0.1"))
        );

        assertThat(client.fetch(
                "vimeo",
                "https://vimeo.com/76979871",
                ""
        )).isEmpty();
        assertThat(requests).hasValue(0);
    }
}
