package com.pip.studio.module.inspiration.service.content;

import com.pip.studio.module.external.hotspot.HotspotMediaProviderRegistry;
import com.pip.studio.module.external.hotspot.OfficialOEmbedClient;
import com.pip.studio.module.external.hotspot.MediaStreamClient;
import com.pip.studio.module.inspiration.model.dto.InspirationMediaDTO;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MediaMetadataEnrichmentServiceTest {

    @Test
    void missingMetadataIsFilledWithoutChangingStableIdentity() {
        OfficialOEmbedClient client = mock(OfficialOEmbedClient.class);
        when(client.fetch("youtube", "https://youtu.be/dQw4w9WgXcQ", "https://youtu.be/dQw4w9WgXcQ"))
                .thenReturn(Optional.of(new OfficialOEmbedClient.OEmbedMetadata(
                        "youtube", "标题", "https://i.ytimg.com/poster.jpg", 480, 360,
                        "作者", "YouTube", HotspotMediaProviderRegistry.VERSION
                )));
        InspirationMediaDTO source = new InspirationMediaDTO(
                "m_stable", "video", "https://youtu.be/dQw4w9WgXcQ", "",
                "https://youtu.be/dQw4w9WgXcQ", "feed", "text/html", "",
                0L, 0L, 0, 0, "youtube", "dQw4w9WgXcQ"
        );

        InspirationMediaDTO result = new MediaMetadataEnrichmentService(client, mock(MediaStreamClient.class)).enrich(source);

        assertThat(result.mediaKey()).isEqualTo("m_stable");
        assertThat(result.posterUrl()).isEqualTo("https://i.ytimg.com/poster.jpg");
        assertThat(result.title()).isEqualTo("标题");
        assertThat(result.width()).isEqualTo(480);
        assertThat(result.height()).isEqualTo(360);
    }
}
