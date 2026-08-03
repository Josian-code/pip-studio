package com.pip.studio.module.inspiration.service.content;

import com.pip.studio.module.inspiration.model.dto.InspirationMediaDTO;
import com.pip.studio.module.inspiration.model.vo.InspirationMediaVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InspirationMediaCodecTest {

    private final InspirationMediaCodec codec = new InspirationMediaCodec();
    private final MediaPlaybackResolver playbackResolver = new MediaPlaybackResolver();

    @Test
    void signedUrlsKeepStableIdentityWhileSemanticParametersRemainDistinct() {
        InspirationMediaDTO first = media(
                "https://cdn.example.com/video.mp4?quality=1080&token=first&expires=100"
        );
        InspirationMediaDTO refreshed = media(
                "https://cdn.example.com/video.mp4?expires=200&quality=1080&token=second"
        );
        InspirationMediaDTO differentQuality = media(
                "https://cdn.example.com/video.mp4?quality=720&token=second&expires=200"
        );

        String firstKey = codec.decode(codec.encode(List.of(first)), "", "").getFirst().mediaKey();
        String refreshedKey = codec.decode(codec.encode(List.of(refreshed)), "", "").getFirst().mediaKey();
        String differentKey = codec.decode(codec.encode(List.of(differentQuality)), "", "").getFirst().mediaKey();

        assertThat(refreshedKey).isEqualTo(firstKey);
        assertThat(differentKey).isNotEqualTo(firstKey);
    }

    @Test
    void providerDetectionUsesExactDomainsAndValidatedMediaIds() {
        InspirationMediaDTO youtube = codec.decode(
                "[{\"type\":\"video\",\"sourceUrl\":\"https://www.youtube.com/watch?v=dQw4w9WgXcQ\"}]",
                "",
                ""
        ).getFirst();
        InspirationMediaDTO lookalike = codec.decode(
                "[{\"type\":\"video\",\"sourceUrl\":\"https://evil-youtube.com/watch?v=dQw4w9WgXcQ\"}]",
                "",
                ""
        ).getFirst();

        assertThat(youtube.provider()).isEqualTo("youtube");
        assertThat(youtube.providerMediaId()).isEqualTo("dQw4w9WgXcQ");
        assertThat(lookalike.provider()).isEqualTo("unknown");
        assertThat(playbackResolver.resolve(lookalike))
                .extracting(InspirationMediaVO::getPlaybackMode, InspirationMediaVO::getPlaybackAvailable)
                .containsExactly("external", false);
    }

    @Test
    void vimeoUsesRegisteredProviderAndOfficialEmbedShape() {
        InspirationMediaDTO vimeo = codec.decode(
                "[{\"type\":\"video\",\"sourceUrl\":\"https://vimeo.com/76979871\"}]",
                "",
                ""
        ).getFirst();

        assertThat(vimeo.provider()).isEqualTo("vimeo");
        assertThat(vimeo.providerMediaId()).isEqualTo("76979871");
        assertThat(playbackResolver.resolve(vimeo))
                .extracting(InspirationMediaVO::getPlaybackMode, InspirationMediaVO::getPlaybackAvailable)
                .containsExactly("embed", true);
    }

    @Test
    void encodedEnvelopeIsBoundedAndNeverPersistsRuntimePlaybackFields() {
        List<InspirationMediaDTO> images = java.util.stream.IntStream.range(0, 40)
                .mapToObj(index -> new InspirationMediaDTO(
                        "", "image", "https://img.example.com/" + index + ".jpg", "", "", "feed",
                        "image/jpeg", "", 0L, 0L, 0, 0, "", ""
                ))
                .toList();

        String encoded = codec.encode(images);

        assertThat(codec.decode(encoded, "", "")).hasSize(24);
        assertThat(encoded).contains("\"schemaVersion\":2");
        assertThat(encoded).doesNotContain("playbackMode", "playbackUrl", "playbackAvailable");
    }

    @Test
    void videoPreviewPrefersVideoWhenCoverImageComesFirst() {
        List<InspirationMediaDTO> media = codec.decode(codec.encode(List.of(
                media("image", "https://img.example.com/poster.jpg", "image/jpeg"),
                media("video", "https://cdn.example.com/video.mp4", "video/mp4")
        )), "", "");

        assertThat(codec.preview(media, "video"))
                .singleElement()
                .extracting(InspirationMediaDTO::type, InspirationMediaDTO::sourceUrl)
                .containsExactly("video", "https://cdn.example.com/video.mp4");
    }

    @Test
    void videoPageCreatesRuntimePlaybackCandidateWhenFeedOnlyProvidesCoverImage() {
        String pageUrl = "https://www.bilibili.com/video/BV1RANn6bEAW";
        String coverUrl = "https://i1.hdslb.com/bfs/archive/poster.jpg";
        List<InspirationMediaDTO> mediaFacts = codec.decode(
                "[{\"type\":\"image\",\"sourceUrl\":\"" + coverUrl + "\",\"pageUrl\":\"" + pageUrl + "\"}]",
                pageUrl,
                coverUrl
        );

        List<InspirationMediaDTO> displayMedia = codec.withEntryPlaybackCandidate(
                mediaFacts,
                "video",
                pageUrl,
                coverUrl
        );

        assertThat(mediaFacts).singleElement()
                .extracting(InspirationMediaDTO::type)
                .isEqualTo("image");
        assertThat(displayMedia.getFirst())
                .extracting(
                        InspirationMediaDTO::type,
                        InspirationMediaDTO::sourceUrl,
                        InspirationMediaDTO::posterUrl,
                        InspirationMediaDTO::provider,
                        InspirationMediaDTO::providerMediaId
                )
                .containsExactly("video", pageUrl, coverUrl, "bilibili", "BV1RANn6bEAW");
        assertThat(playbackResolver.resolve(displayMedia.getFirst()))
                .satisfies(playback -> {
                    assertThat(playback.getPlaybackMode()).isEqualTo("embed");
                    assertThat(playback.getPlaybackAvailable()).isTrue();
                    assertThat(playback.getPlaybackUrl())
                            .contains("player.bilibili.com", "autoplay=true", "muted=true");
                });
    }

    @Test
    void youtubePageCreatesRuntimePosterWhenPersistedMediaIsEmpty() {
        String pageUrl = "https://www.youtube.com/shorts/P5GxUjU4uBI";

        List<InspirationMediaDTO> displayMedia = codec.withEntryPlaybackCandidate(
                codec.decode("{\"schemaVersion\":2,\"items\":[]}", pageUrl, ""),
                "video",
                pageUrl,
                ""
        );

        assertThat(displayMedia).singleElement()
                .extracting(
                        InspirationMediaDTO::posterUrl,
                        InspirationMediaDTO::provider,
                        InspirationMediaDTO::providerMediaId
                )
                .containsExactly(
                        "https://i.ytimg.com/vi/P5GxUjU4uBI/hqdefault.jpg",
                        "youtube",
                        "P5GxUjU4uBI"
                );
    }

    @Test
    void audioPreviewPrefersAudioWhenCoverImageComesFirst() {
        List<InspirationMediaDTO> media = codec.decode(codec.encode(List.of(
                media("image", "https://img.example.com/podcast.jpg", "image/jpeg"),
                media("audio", "https://cdn.example.com/episode.mp3", "audio/mpeg")
        )), "", "");

        assertThat(codec.preview(media, "audio"))
                .singleElement()
                .extracting(InspirationMediaDTO::type, InspirationMediaDTO::sourceUrl)
                .containsExactly("audio", "https://cdn.example.com/episode.mp3");
    }

    private InspirationMediaDTO media(String sourceUrl) {
        return media("video", sourceUrl, "video/mp4");
    }

    private InspirationMediaDTO media(String type, String sourceUrl, String mimeType) {
        return new InspirationMediaDTO(
                "", type, sourceUrl, "", "https://example.com/post", "feed_enclosure",
                mimeType, "", 0L, 0L, 0, 0, "", ""
        );
    }

    @Test
    void genericVideoAndAudioPagesRemainReadableEvenWhenNotEmbeddable() {
        String videoPage = "https://www.douyin.com/video/123456789";
        String audioPage = "https://music.163.com/song?id=123456";

        List<InspirationMediaDTO> video = codec.withEntryPlaybackCandidate(
                List.of(), "video", videoPage, "https://img.example.com/video.jpg"
        );
        List<InspirationMediaDTO> audio = codec.withEntryPlaybackCandidate(
                List.of(), "audio", audioPage, "https://img.example.com/audio.jpg"
        );

        assertThat(video).singleElement()
                .extracting(InspirationMediaDTO::type, InspirationMediaDTO::sourceUrl, InspirationMediaDTO::source)
                .containsExactly("video", videoPage, "entry_page");
        assertThat(audio).singleElement()
                .extracting(InspirationMediaDTO::type, InspirationMediaDTO::sourceUrl, InspirationMediaDTO::source)
                .containsExactly("audio", audioPage, "entry_page");
        assertThat(OriginalContentReadabilityPolicy.hasReadableMedia(
                video, "https://img.example.com/video.jpg", "video"
        )).isTrue();
        assertThat(playbackResolver.resolve(video.getFirst()).getPlaybackAvailable()).isFalse();
    }
}
