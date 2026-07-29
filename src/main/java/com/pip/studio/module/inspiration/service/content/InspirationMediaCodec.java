package com.pip.studio.module.inspiration.service.content;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationMediaDTO;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * inspiration-media-v2 编解码器，统一媒体身份、数量上限和旧裸数组迁移读取。
 */
@Component
public class InspirationMediaCodec {

    public static final int SCHEMA_VERSION = 2;
    public static final String SCHEMA_NAME = "inspiration-media-v2";
    private static final int MAX_TOTAL_MEDIA = 32;
    private static final int MAX_IMAGE_MEDIA = 24;
    private static final int MAX_OTHER_MEDIA = 8;
    private static final int MAX_MEDIA_JSON_BYTES = 128 * 1024;
    private static final Set<String> PLAYABLE_VIDEO_PROVIDERS = Set.of(
            "direct",
            "youtube",
            "bilibili",
            "vimeo"
    );
    private static final Set<String> VOLATILE_QUERY_KEYS = Set.of(
            "auth", "auth_key", "authorization", "expire", "expires", "expiration",
            "signature", "sig", "token", "access_token", "policy", "key-pair-id",
            "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
            "fbclid", "gclid", "spm", "from", "source"
    );

    /**
     * 把采集层媒体事实编码为 v2 envelope。
     */
    public String encodeSourceMedia(
            List<HotspotSourceMediaDTO> sourceMedia,
            String coverUrl,
            String coverSource,
            String pageUrl
    ) {
        List<InspirationMediaDTO> items = new ArrayList<>();
        if (sourceMedia != null) {
            for (HotspotSourceMediaDTO source : sourceMedia) {
                if (source == null) {
                    continue;
                }
                items.add(normalize(new InspirationMediaDTO(
                        "",
                        source.type(),
                        source.sourceUrl(),
                        "",
                        pageUrl,
                        source.source(),
                        source.mimeType(),
                        source.title(),
                        source.sizeBytes(),
                        source.durationSeconds(),
                        source.width(),
                        source.height(),
                        "",
                        ""
                ), pageUrl, coverUrl));
            }
        }
        String safeCover = clean(coverUrl);
        if (!safeCover.isBlank()) {
            items.add(normalize(new InspirationMediaDTO(
                    "",
                    "image",
                    safeCover,
                    "",
                    pageUrl,
                    clean(coverSource),
                    imageMimeType(safeCover),
                    "",
                    0L,
                    0L,
                    0,
                    0,
                    "",
                    ""
            ), pageUrl, safeCover));
        }
        return encode(items);
    }

    /**
     * 编码标准媒体列表并应用数量和字节上限。
     */
    public String encode(List<InspirationMediaDTO> values) {
        List<InspirationMediaDTO> items = bounded(values);
        ObjectNode root = JsonNodeFactory.instance.objectNode();
        root.put("schemaVersion", SCHEMA_VERSION);
        ArrayNode array = root.putArray("items");
        for (InspirationMediaDTO item : items) {
            array.add(toJson(item));
            if (root.toString().getBytes(StandardCharsets.UTF_8).length > MAX_MEDIA_JSON_BYTES) {
                array.remove(array.size() - 1);
                break;
            }
        }
        return root.toString();
    }

    /**
     * 兼容读取旧裸数组，统一返回带稳定 mediaKey 的媒体事实。
     */
    public List<InspirationMediaDTO> decode(String json, String fallbackPageUrl, String fallbackCoverUrl) {
        JsonNode root = JsonPayloads.parseJson(clean(json).isBlank() ? "[]" : json);
        JsonNode values = root != null && root.isObject() ? root.path("items") : root;
        List<InspirationMediaDTO> result = new ArrayList<>();
        if (values != null && values.isArray()) {
            for (JsonNode value : values) {
                if (value == null || !value.isObject()) {
                    continue;
                }
                result.add(normalize(new InspirationMediaDTO(
                        text(value, "mediaKey"),
                        text(value, "type"),
                        text(value, "sourceUrl"),
                        text(value, "posterUrl"),
                        text(value, "pageUrl"),
                        text(value, "source"),
                        text(value, "mimeType"),
                        text(value, "title"),
                        longValue(value, "sizeBytes"),
                        longValue(value, "durationSeconds"),
                        intValue(value, "width"),
                        intValue(value, "height"),
                        text(value, "provider"),
                        text(value, "providerMediaId")
                ), fallbackPageUrl, fallbackCoverUrl));
            }
        }
        if (result.isEmpty() && !clean(fallbackCoverUrl).isBlank()) {
            result.add(normalize(new InspirationMediaDTO(
                    "", "image", fallbackCoverUrl, "", fallbackPageUrl,
                    "feed_cover", imageMimeType(fallbackCoverUrl), "",
                    0L, 0L, 0, 0, "", ""
            ), fallbackPageUrl, fallbackCoverUrl));
        }
        return bounded(result);
    }

    /**
     * 按灵感类型返回列表需要的有界媒体预览。
     */
    public List<InspirationMediaDTO> preview(List<InspirationMediaDTO> media, String inspirationType) {
        if (media == null || media.isEmpty()) {
            return List.of();
        }
        String type = clean(inspirationType).toLowerCase(Locale.ROOT);
        if ("social".equals(type)) {
            return media.stream().limit(4).toList();
        }
        String preferredMediaType = switch (type) {
            case "video" -> "video";
            case "audio" -> "audio";
            case "article", "image" -> "image";
            default -> "";
        };
        if (!preferredMediaType.isBlank()) {
            return media.stream()
                    .filter(item -> item != null && preferredMediaType.equals(item.type()))
                    .findFirst()
                    .map(List::of)
                    .orElseGet(() -> List.of(media.getFirst()));
        }
        return List.of(media.getFirst());
    }

    /**
     * 视频订阅经常只提供条目页面和封面图。运行时从页面地址补出播放器候选，
     * 但不把该派生记录写回媒体事实，避免封面与视频重复持久化。
     */
    public List<InspirationMediaDTO> withEntryPlaybackCandidate(
            List<InspirationMediaDTO> media,
            String inspirationType,
            String pageUrl,
            String fallbackPosterUrl
    ) {
        List<InspirationMediaDTO> facts = bounded(media);
        if (!"video".equals(clean(inspirationType).toLowerCase(Locale.ROOT))) {
            return facts;
        }
        boolean hasPlayableVideo = facts.stream().anyMatch(item -> item != null
                && "video".equals(item.type())
                && PLAYABLE_VIDEO_PROVIDERS.contains(clean(item.provider()).toLowerCase(Locale.ROOT)));
        if (hasPlayableVideo || clean(pageUrl).isBlank()) {
            return facts;
        }
        String posterUrl = firstNotBlank(
                fallbackPosterUrl,
                facts.stream()
                        .filter(item -> item != null && "image".equals(item.type()))
                        .map(item -> firstNotBlank(item.posterUrl(), item.sourceUrl()))
                        .filter(value -> !value.isBlank())
                        .findFirst()
                        .orElse("")
        );
        InspirationMediaDTO candidate = normalize(new InspirationMediaDTO(
                "",
                "video",
                clean(pageUrl),
                posterUrl,
                clean(pageUrl),
                "entry_page",
                "text/html",
                "",
                0L,
                0L,
                0,
                0,
                "",
                ""
        ), pageUrl, posterUrl);
        if (!PLAYABLE_VIDEO_PROVIDERS.contains(candidate.provider())
                || (!"direct".equals(candidate.provider()) && candidate.providerMediaId().isBlank())) {
            return facts;
        }
        List<InspirationMediaDTO> displayMedia = new ArrayList<>(facts.size() + 1);
        displayMedia.add(candidate);
        displayMedia.addAll(facts);
        return bounded(displayMedia);
    }

    private List<InspirationMediaDTO> bounded(List<InspirationMediaDTO> values) {
        LinkedHashMap<String, InspirationMediaDTO> unique = new LinkedHashMap<>();
        int images = 0;
        int others = 0;
        if (values != null) {
            for (InspirationMediaDTO value : values) {
                if (value == null) {
                    continue;
                }
                InspirationMediaDTO item = normalize(value, value.pageUrl(), value.posterUrl());
                if (item.sourceUrl().isBlank() || unique.containsKey(item.mediaKey())) {
                    continue;
                }
                if ("image".equals(item.type())) {
                    if (images >= MAX_IMAGE_MEDIA) {
                        continue;
                    }
                    images++;
                } else {
                    if (others >= MAX_OTHER_MEDIA) {
                        continue;
                    }
                    others++;
                }
                unique.put(item.mediaKey(), item);
                if (unique.size() >= MAX_TOTAL_MEDIA) {
                    break;
                }
            }
        }
        return List.copyOf(unique.values());
    }

    private InspirationMediaDTO normalize(
            InspirationMediaDTO value,
            String fallbackPageUrl,
            String fallbackPosterUrl
    ) {
        String sourceUrl = clean(value == null ? "" : value.sourceUrl());
        String mimeType = clean(value == null ? "" : value.mimeType()).toLowerCase(Locale.ROOT);
        String type = mediaType(value == null ? "" : value.type(), mimeType, sourceUrl);
        String pageUrl = firstNotBlank(value == null ? "" : value.pageUrl(), fallbackPageUrl);
        Provider provider = provider(value == null ? "" : value.provider(), value == null ? "" : value.providerMediaId(), sourceUrl, pageUrl, mimeType, type);
        String posterUrl = firstNotBlank(
                value == null ? "" : value.posterUrl(),
                "image".equals(type) ? sourceUrl : "",
                fallbackPosterUrl,
                providerPosterUrl(provider, type)
        );
        String identityBasis = provider.mediaId().isBlank()
                ? stableMediaUrl(sourceUrl)
                : provider.key() + ":" + provider.mediaId();
        String mediaKey = clean(value == null ? "" : value.mediaKey());
        if (mediaKey.isBlank()) {
            mediaKey = "m_" + shortHash(type + "|" + identityBasis);
        }
        return new InspirationMediaDTO(
                mediaKey,
                type,
                sourceUrl,
                posterUrl,
                pageUrl,
                clean(value == null ? "" : value.source()),
                mimeType,
                clean(value == null ? "" : value.title()),
                Math.max(0L, value == null ? 0L : value.sizeBytes()),
                Math.max(0L, value == null ? 0L : value.durationSeconds()),
                Math.max(0, value == null ? 0 : value.width()),
                Math.max(0, value == null ? 0 : value.height()),
                provider.key(),
                provider.mediaId()
        );
    }

    private String providerPosterUrl(Provider provider, String type) {
        if (provider == null || !"video".equals(type)) {
            return "";
        }
        if ("youtube".equals(provider.key()) && !provider.mediaId().isBlank()) {
            return "https://i.ytimg.com/vi/" + provider.mediaId() + "/hqdefault.jpg";
        }
        return "";
    }

    private Provider provider(
            String configuredProvider,
            String configuredMediaId,
            String sourceUrl,
            String pageUrl,
            String mimeType,
            String type
    ) {
        String provider = clean(configuredProvider).toLowerCase(Locale.ROOT);
        String mediaId = clean(configuredMediaId);
        if (!provider.isBlank() && !"unknown".equals(provider)) {
            return new Provider(provider, mediaId);
        }
        String target = firstNotBlank(pageUrl, sourceUrl);
        String youtubeId = youtubeId(target);
        if (!youtubeId.isBlank()) {
            return new Provider("youtube", youtubeId);
        }
        String bilibiliId = bilibiliId(target);
        if (!bilibiliId.isBlank()) {
            return new Provider("bilibili", bilibiliId);
        }
        String vimeoId = vimeoId(target);
        if (!vimeoId.isBlank()) {
            return new Provider("vimeo", vimeoId);
        }
        if ("image".equals(type) || mimeType.startsWith("audio/") || mimeType.startsWith("video/") || directMediaUrl(sourceUrl)) {
            return new Provider("direct", "");
        }
        return new Provider("unknown", "");
    }

    private String youtubeId(String value) {
        try {
            URI uri = URI.create(clean(value));
            String host = clean(uri.getHost()).toLowerCase(Locale.ROOT);
            String path = clean(uri.getPath());
            if (hostMatches(host, "youtu.be")) {
                return validYoutubeId(firstPathSegment(path));
            }
            if (hostMatches(host, "youtube.com") || hostMatches(host, "youtube-nocookie.com")) {
                if (path.startsWith("/embed/") || path.startsWith("/shorts/")) {
                    return validYoutubeId(firstPathSegment(path.substring(path.indexOf('/', 1) + 1)));
                }
                return validYoutubeId(queryValue(uri.getRawQuery(), "v"));
            }
        } catch (Exception ignored) {
            return "";
        }
        return "";
    }

    private String bilibiliId(String value) {
        try {
            URI uri = URI.create(clean(value));
            String host = clean(uri.getHost()).toLowerCase(Locale.ROOT);
            if (!hostMatches(host, "bilibili.com") && !hostMatches(host, "b23.tv")) {
                return "";
            }
            String text = clean(uri.getPath());
            int bvIndex = text.indexOf("BV");
            if (bvIndex >= 0) {
                String candidate = text.substring(bvIndex).split("[^A-Za-z0-9]", 2)[0];
                return candidate.matches("BV[1-9A-HJ-NP-Za-km-z]{10}") ? candidate : "";
            }
        } catch (Exception ignored) {
            return "";
        }
        return "";
    }

    private String vimeoId(String value) {
        try {
            URI uri = URI.create(clean(value));
            String host = clean(uri.getHost()).toLowerCase(Locale.ROOT);
            if (!hostMatches(host, "vimeo.com")) {
                return "";
            }
            String[] segments = clean(uri.getPath()).split("/");
            for (int index = segments.length - 1; index >= 0; index--) {
                if (segments[index].matches("[0-9]{5,12}")) {
                    return segments[index];
                }
            }
        } catch (Exception ignored) {
            return "";
        }
        return "";
    }

    private boolean hostMatches(String host, String registrableDomain) {
        String value = clean(host).toLowerCase(Locale.ROOT);
        String domain = clean(registrableDomain).toLowerCase(Locale.ROOT);
        return value.equals(domain) || value.endsWith("." + domain);
    }

    private String validYoutubeId(String value) {
        String candidate = clean(value);
        return candidate.matches("[A-Za-z0-9_-]{11}") ? candidate : "";
    }

    private String stableMediaUrl(String value) {
        String text = clean(value);
        if (text.isBlank()) {
            return "missing";
        }
        try {
            URI uri = URI.create(text);
            String scheme = clean(uri.getScheme()).toLowerCase(Locale.ROOT);
            String host = clean(uri.getHost()).toLowerCase(Locale.ROOT);
            int port = uri.getPort();
            if (("http".equals(scheme) && port == 80) || ("https".equals(scheme) && port == 443)) {
                port = -1;
            }
            List<String> queryParts = new ArrayList<>();
            String rawQuery = clean(uri.getRawQuery());
            if (!rawQuery.isBlank()) {
                for (String part : rawQuery.split("&")) {
                    String key = part.split("=", 2)[0].toLowerCase(Locale.ROOT);
                    if (!volatileQueryKey(key)) {
                        queryParts.add(part);
                    }
                }
                queryParts.sort(Comparator.naturalOrder());
            }
            return new URI(
                    scheme,
                    null,
                    host,
                    port,
                    clean(uri.getRawPath()).isBlank() ? "/" : uri.getRawPath(),
                    queryParts.isEmpty() ? null : String.join("&", queryParts),
                    null
            ).toString();
        } catch (Exception ignored) {
            return text;
        }
    }

    private boolean volatileQueryKey(String value) {
        String key = clean(value).toLowerCase(Locale.ROOT);
        return VOLATILE_QUERY_KEYS.contains(key)
                || key.startsWith("x-amz-")
                || key.startsWith("utm_")
                || key.startsWith("oss-")
                || key.startsWith("aliyun-");
    }

    private boolean directMediaUrl(String value) {
        String lower = clean(value).toLowerCase(Locale.ROOT);
        return lower.matches(".*\\.(?:mp3|m4a|aac|ogg|wav|flac|mp4|m4v|webm|mov|jpg|jpeg|png|webp|gif|avif)(?:[?#].*)?$");
    }

    private String mediaType(String configured, String mimeType, String sourceUrl) {
        String type = clean(configured).toLowerCase(Locale.ROOT);
        if (Set.of("image", "video", "audio", "file").contains(type)) {
            return type;
        }
        if (mimeType.startsWith("image/")) {
            return "image";
        }
        if (mimeType.startsWith("video/")) {
            return "video";
        }
        if (mimeType.startsWith("audio/")) {
            return "audio";
        }
        String lower = clean(sourceUrl).toLowerCase(Locale.ROOT);
        if (lower.matches(".*\\.(?:jpg|jpeg|png|webp|gif|avif)(?:[?#].*)?$")) {
            return "image";
        }
        if (lower.matches(".*\\.(?:mp4|m4v|webm|mov)(?:[?#].*)?$")) {
            return "video";
        }
        if (lower.matches(".*\\.(?:mp3|m4a|aac|ogg|wav|flac)(?:[?#].*)?$")) {
            return "audio";
        }
        return "file";
    }

    private ObjectNode toJson(InspirationMediaDTO item) {
        ObjectNode value = JsonNodeFactory.instance.objectNode();
        value.put("mediaKey", item.mediaKey());
        value.put("type", item.type());
        value.put("sourceUrl", item.sourceUrl());
        value.put("posterUrl", item.posterUrl());
        value.put("pageUrl", item.pageUrl());
        value.put("source", item.source());
        value.put("mimeType", item.mimeType());
        value.put("title", item.title());
        value.put("sizeBytes", item.sizeBytes());
        value.put("durationSeconds", item.durationSeconds());
        value.put("width", item.width());
        value.put("height", item.height());
        value.put("provider", item.provider());
        value.put("providerMediaId", item.providerMediaId());
        return value;
    }

    private String queryValue(String rawQuery, String key) {
        if (clean(rawQuery).isBlank()) {
            return "";
        }
        for (String part : rawQuery.split("&")) {
            String[] pair = part.split("=", 2);
            if (pair.length > 0 && key.equalsIgnoreCase(pair[0])) {
                return pair.length == 2
                        ? clean(URLDecoder.decode(pair[1], StandardCharsets.UTF_8))
                        : "";
            }
        }
        return "";
    }

    private String firstPathSegment(String value) {
        String path = clean(value).replaceFirst("^/+", "");
        return path.isBlank() ? "" : path.split("/", 2)[0];
    }

    private String imageMimeType(String value) {
        String lower = clean(value).toLowerCase(Locale.ROOT);
        if (lower.matches(".*\\.png(?:[?#].*)?$")) {
            return "image/png";
        }
        if (lower.matches(".*\\.webp(?:[?#].*)?$")) {
            return "image/webp";
        }
        if (lower.matches(".*\\.gif(?:[?#].*)?$")) {
            return "image/gif";
        }
        return "image/jpeg";
    }

    private String shortHash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(clean(value).getBytes(StandardCharsets.UTF_8))).substring(0, 16);
        } catch (Exception ex) {
            throw new IllegalStateException("媒体稳定身份生成失败", ex);
        }
    }

    private String text(JsonNode node, String field) {
        return JsonPayloads.textField(node, field);
    }

    private long longValue(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value != null && value.isNumber() ? Math.max(0L, value.asLong()) : 0L;
    }

    private int intValue(JsonNode node, String field) {
        return Math.max(0, JsonPayloads.intField(node, field));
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

    private record Provider(String key, String mediaId) {
    }
}
