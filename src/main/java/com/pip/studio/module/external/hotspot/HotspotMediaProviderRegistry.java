package com.pip.studio.module.external.hotspot;

import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * 站内媒体提供方的版本化注册表。来源页面只能命中这里登记的官方能力。
 */
@Component
public class HotspotMediaProviderRegistry {

    public static final String VERSION = "2026-07-21.1";

    private static final List<ProviderDefinition> DEFINITIONS = List.of(
            new ProviderDefinition(
                    "youtube",
                    Set.of("youtube.com", "youtube-nocookie.com", "youtu.be"),
                    URI.create("https://www.youtube.com/oembed"),
                    Set.of("youtube.com"),
                    Set.of("video"),
                    Set.of("www.youtube-nocookie.com")
            ),
            new ProviderDefinition(
                    "vimeo",
                    Set.of("vimeo.com"),
                    URI.create("https://vimeo.com/api/oembed.json"),
                    Set.of("vimeo.com"),
                    Set.of("video"),
                    Set.of("player.vimeo.com")
            )
    );

    /**
     * 查找已登记且来源域名匹配的官方 oEmbed 能力。
     */
    public Optional<ProviderMatch> oEmbedMatch(String provider, String pageUrl, String sourceUrl) {
        String key = clean(provider).toLowerCase(Locale.ROOT);
        return DEFINITIONS.stream()
                .filter(definition -> definition.key().equals(key))
                .flatMap(definition -> List.of(clean(pageUrl), clean(sourceUrl)).stream()
                        .filter(value -> sourceMatches(definition, value))
                        .findFirst()
                        .map(value -> new ProviderMatch(definition, value))
                        .stream())
                .findFirst();
    }

    /**
     * oEmbed 重定向也必须留在当前提供方登记的 endpoint 域名内。
     */
    public boolean endpointAllowed(ProviderDefinition definition, URI uri) {
        if (definition == null || uri == null || uri.getHost() == null || uri.getUserInfo() != null) {
            return false;
        }
        String scheme = clean(uri.getScheme()).toLowerCase(Locale.ROOT);
        String host = clean(uri.getHost()).toLowerCase(Locale.ROOT);
        return ("https".equals(scheme) || "http".equals(scheme))
                && definition.endpointDomains().stream().anyMatch(domain -> hostMatches(host, domain));
    }

    private boolean sourceMatches(ProviderDefinition definition, String value) {
        try {
            URI uri = URI.create(clean(value));
            String scheme = clean(uri.getScheme()).toLowerCase(Locale.ROOT);
            String host = clean(uri.getHost()).toLowerCase(Locale.ROOT);
            return ("https".equals(scheme) || "http".equals(scheme))
                    && uri.getUserInfo() == null
                    && definition.sourceDomains().stream().anyMatch(domain -> hostMatches(host, domain));
        } catch (Exception ignored) {
            return false;
        }
    }

    private boolean hostMatches(String host, String domain) {
        String value = clean(host).toLowerCase(Locale.ROOT);
        String suffix = clean(domain).toLowerCase(Locale.ROOT);
        return value.equals(suffix) || value.endsWith("." + suffix);
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    public record ProviderDefinition(
            String key,
            Set<String> sourceDomains,
            URI oEmbedEndpoint,
            Set<String> endpointDomains,
            Set<String> mediaTypes,
            Set<String> iframeDomains
    ) {
    }

    public record ProviderMatch(ProviderDefinition definition, String sourceUrl) {
    }
}
