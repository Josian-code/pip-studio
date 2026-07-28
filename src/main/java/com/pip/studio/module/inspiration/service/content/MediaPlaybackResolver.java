package com.pip.studio.module.inspiration.service.content;

import com.pip.studio.module.inspiration.model.dto.InspirationMediaDTO;
import com.pip.studio.module.inspiration.model.vo.InspirationMediaVO;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/**
 * 媒体播放能力唯一事实源。只返回公开直链或已登记的官方嵌入地址，不提供任意 URL 代理。
 */
@Service
public class MediaPlaybackResolver {

    /**
     * 解析单个媒体的运行时播放能力。
     */
    public InspirationMediaVO resolve(InspirationMediaDTO media) {
        InspirationMediaDTO safe = media == null
                ? new InspirationMediaDTO("", "file", "", "", "", "", "", "", 0L, 0L, 0, 0, "unknown", "")
                : media;
        Playback playback = playback(safe);
        return InspirationMediaVO.builder()
                .mediaKey(clean(safe.mediaKey()))
                .type(clean(safe.type()))
                .sourceUrl(clean(safe.sourceUrl()))
                .posterUrl(clean(safe.posterUrl()))
                .pageUrl(clean(safe.pageUrl()))
                .source(clean(safe.source()))
                .mimeType(clean(safe.mimeType()))
                .title(clean(safe.title()))
                .sizeBytes(Math.max(0L, safe.sizeBytes()))
                .durationSeconds(Math.max(0L, safe.durationSeconds()))
                .width(Math.max(0, safe.width()))
                .height(Math.max(0, safe.height()))
                .provider(clean(safe.provider()))
                .providerMediaId(clean(safe.providerMediaId()))
                .playbackMode(playback.mode())
                .playbackUrl(playback.url())
                .playbackExpiresAt(null)
                .playbackAvailable(playback.available())
                .playbackReason(playback.reason())
                .build();
    }

    /**
     * 批量解析媒体能力。
     */
    public List<InspirationMediaVO> resolveAll(List<InspirationMediaDTO> media) {
        return media == null ? List.of() : media.stream().map(this::resolve).toList();
    }

    private Playback playback(InspirationMediaDTO media) {
        String type = clean(media.type());
        String sourceUrl = clean(media.sourceUrl());
        String provider = clean(media.provider()).toLowerCase(Locale.ROOT);
        String mediaId = clean(media.providerMediaId());
        if ("image".equals(type) && isHttpUrl(sourceUrl)) {
            return new Playback("direct", sourceUrl, true, "");
        }
        if ("direct".equals(provider) && SetLike.MEDIA_TYPES.contains(type) && isHttpUrl(sourceUrl)) {
            return new Playback("direct", sourceUrl, true, "");
        }
        if ("youtube".equals(provider) && !mediaId.isBlank()) {
            return new Playback(
                    "embed",
                    "https://www.youtube-nocookie.com/embed/" + mediaId + "?autoplay=1&mute=1&playsinline=1&rel=0",
                    true,
                    ""
            );
        }
        if ("bilibili".equals(provider) && !mediaId.isBlank()) {
            return new Playback(
                    "embed",
                    "https://player.bilibili.com/player.html?isOutside=true&autoplay=true"
                            + "&muted=true&highQuality=true&danmaku=false&bvid=" + mediaId,
                    true,
                    ""
            );
        }
        if ("vimeo".equals(provider) && mediaId.matches("[0-9]{5,12}")) {
            return new Playback(
                    "embed",
                    "https://player.vimeo.com/video/" + mediaId + "?autoplay=1&muted=1",
                    true,
                    ""
            );
        }
        return new Playback("external", "", false, sourceUrl.isBlank() ? "missing_source" : "provider_not_embeddable");
    }

    private boolean isHttpUrl(String value) {
        String lower = clean(value).toLowerCase(Locale.ROOT);
        return lower.startsWith("https://") || lower.startsWith("http://");
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private record Playback(String mode, String url, boolean available, String reason) {
    }

    private static final class SetLike {
        private static final java.util.Set<String> MEDIA_TYPES = java.util.Set.of("audio", "video");

        private SetLike() {
        }
    }
}
