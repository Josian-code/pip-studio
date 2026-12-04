package com.pip.studio.module.inspiration.service.content;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.pip.studio.module.external.hotspot.HotspotMediaProviderRegistry;
import com.pip.studio.module.external.hotspot.OfficialOEmbedClient;
import com.pip.studio.module.external.hotspot.MediaStreamClient;
import com.pip.studio.module.inspiration.model.dto.InspirationMediaDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 按需补齐媒体标题、海报和尺寸；失败时保留原始媒体事实。
 */
@Service
@RequiredArgsConstructor
public class MediaMetadataEnrichmentService {

    private static final Cache<String, Optional<OfficialOEmbedClient.OEmbedMetadata>> OEMBED_CACHE = Caffeine
            .newBuilder()
            .maximumSize(4096)
            .expireAfterWrite(Duration.ofHours(6))
            .build();

    private final OfficialOEmbedClient oEmbedClient;
    private final MediaStreamClient streamClient;
    private static final String VARIANT_PREFIX = "x_variant_";

    public boolean isDiscoveredVariant(String key) {
        return key != null && key.startsWith(VARIANT_PREFIX);
    }

    public List<InspirationMediaDTO> withVideoFormats(List<InspirationMediaDTO> media, String pageUrl) {
        var result = new ArrayList<>(media);
        var paths = new HashSet<String>();
        for (var item : media) {
            if (MediaStreamClient.supports(item.sourceUrl())) paths.add(URI.create(item.sourceUrl()).getRawPath());
        }
        for (var item : media) {
            if (!"video".equals(item.type()) || !MediaStreamClient.supports(item.sourceUrl())) continue;
            for (var format : streamClient.videoFormats(pageUrl, item.sourceUrl())) {
                String path = URI.create(format.url()).getRawPath();
                if (!paths.add(path)) continue;
                String key = VARIANT_PREFIX + UUID.nameUUIDFromBytes(path.getBytes(StandardCharsets.UTF_8));
                result.add(new InspirationMediaDTO(key, "video", format.url(), item.posterUrl(), pageUrl,
                        item.source(), "video/mp4", item.title(), 0, item.durationSeconds(), format.width(),
                        format.height(), "direct", ""));
            }
        }
        return List.copyOf(result);
    }

    /**
     * 仅为已登记的官方提供方按需补齐元数据。
     */
    public List<InspirationMediaDTO> enrich(List<InspirationMediaDTO> media) {
        if (media == null || media.isEmpty()) {
            return List.of();
        }
        return media.stream().map(this::enrich).toList();
    }

    public InspirationMediaDTO enrich(InspirationMediaDTO media) {
        if (media == null || !needsEnrichment(media)) {
            return media;
        }
        String cacheKey = HotspotMediaProviderRegistry.VERSION
                + "|" + clean(media.provider())
                + "|" + firstNotBlank(media.pageUrl(), media.sourceUrl());
        Optional<OfficialOEmbedClient.OEmbedMetadata> metadata = OEMBED_CACHE.get(
                cacheKey,
                ignored -> oEmbedClient.fetch(media.provider(), media.pageUrl(), media.sourceUrl())
        );
        if (metadata == null || metadata.isEmpty()) {
            return media;
        }
        OfficialOEmbedClient.OEmbedMetadata value = metadata.get();
        return new InspirationMediaDTO(
                media.mediaKey(),
                media.type(),
                media.sourceUrl(),
                firstNotBlank(media.posterUrl(), value.thumbnailUrl()),
                media.pageUrl(),
                media.source(),
                media.mimeType(),
                firstNotBlank(media.title(), value.title()),
                media.sizeBytes(),
                media.durationSeconds(),
                media.width() > 0 ? media.width() : value.thumbnailWidth(),
                media.height() > 0 ? media.height() : value.thumbnailHeight(),
                media.provider(),
                media.providerMediaId()
        );
    }

    private boolean needsEnrichment(InspirationMediaDTO media) {
        return media != null
                && (clean(media.posterUrl()).isBlank()
                || clean(media.title()).isBlank()
                || media.width() <= 0
                || media.height() <= 0);
    }

    private String firstNotBlank(String... values) {
        if (values != null) {
            for (String value : values) {
                if (!clean(value).isBlank()) {
                    return clean(value);
                }
            }
        }
        return "";
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
