package com.pip.studio.module.inspiration.service.content;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotTextSanitizer;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 原文媒体提取器。
 *
 * <p>只负责从已获取的 HTML/结构化状态中发现、归一化和去重媒体，不判断正文可读性，
 * 也不调用外部网络服务。</p>
 */
@Component
public class OriginalMediaExtractor {

    private static final int MAX_MEDIA = 24;
    private static final int MAX_APPLICATION_MEDIA_DEPTH = 18;
    private static final int MAX_APPLICATION_MEDIA_NODES = 50_000;
    private static final int MAX_NESTED_MEDIA_JSON_LENGTH = 2 * 1024 * 1024;
    private static final Pattern SCRIPT_OBJECT_ASSIGNMENT = Pattern.compile(
            "(?i)(?:window\\.)?([a-z_$][\\w$]*)\\s*="
    );
    private static final Set<String> STRUCTURED_CONTENT_EXCLUDED_FIELDS = Set.of(
            "comment", "comments", "reply", "replies", "review", "reviews", "recommend",
            "recommendations", "related", "sidebar", "navigation", "footer", "header", "menu",
            "menus", "list", "lists", "items", "feed", "feeds", "rank", "ranking", "search",
            "results", "result"
    );
    private static final Set<String> APPLICATION_MEDIA_URL_FIELDS = Set.of(
            "contenturl", "embedurl", "fileurl", "manifesturl", "mediaurl", "playbackurl", "playurl",
            "sourceurl", "src", "streamingurl", "streamurl", "url"
    );
    private static final Set<String> APPLICATION_MEDIA_EXCLUDED_FIELDS = Set.of(
            "ad", "ads", "advertisement", "avatar", "caption", "captions", "comment", "comments",
            "cover", "danmaku", "icon", "image", "images", "logo", "poster", "previewimage",
            "recommend", "recommendation", "recommendations", "related", "share", "sidebar",
            "subtitle", "subtitles", "thumbnail", "thumbnails"
    );
    private static final Set<String> STRUCTURED_VIDEO_TYPES = Set.of("videoobject");
    private static final Set<String> STRUCTURED_AUDIO_TYPES = Set.of("audioobject");

    /**
     * 合并候选媒体并按媒体类型与规范化 URL 去重，优先保留前一个列表。
     */
    List<HotspotSourceMediaDTO> mergeMedia(
            List<HotspotSourceMediaDTO> preferred,
            List<HotspotSourceMediaDTO> fallback,
            String baseUrl,
            String defaultSource
    ) {
        List<HotspotSourceMediaDTO> result = new ArrayList<>();
        LinkedHashSet<String> identities = new LinkedHashSet<>();
        appendMedia(result, identities, preferred, baseUrl, defaultSource);
        appendMedia(result, identities, fallback, baseUrl, defaultSource);
        return List.copyOf(result);
    }

    /**
     * 从正文片段、页面标签、JSON-LD 和应用状态提取媒体。
     */
    List<HotspotSourceMediaDTO> extract(
            Document document,
            String candidateBody,
            String baseUrl,
            String coverUrl,
            String mediaSource
    ) {
        List<HotspotSourceMediaDTO> result = new ArrayList<>();
        LinkedHashSet<String> identities = new LinkedHashSet<>();
        Document fragment = Jsoup.parseBodyFragment(clean(candidateBody), clean(baseUrl));
        for (Element image : fragment.select("img[src]")) {
            String url = firstNotBlank(image.absUrl("src"), image.attr("src"));
            if (!sameMediaUrl(url, coverUrl) && !looksLikeDecorativeImage(image, url)) {
                addMedia(result, identities, new HotspotSourceMediaDTO(
                        "image", url, mediaSource, image.attr("type"), image.attr("alt"),
                        0L, 0L, positiveInt(image.attr("width")), positiveInt(image.attr("height"))
                ));
            }
        }
        addEmbeddedMedia(fragment, baseUrl, mediaSource, result, identities);
        addOpenGraphMedia(document, baseUrl, result, identities);
        addStructuredDataMedia(document, baseUrl, result, identities);
        addApplicationStateMedia(document, baseUrl, result, identities);
        return List.copyOf(result);
    }

    private void appendMedia(
            List<HotspotSourceMediaDTO> result,
            Set<String> identities,
            List<HotspotSourceMediaDTO> media,
            String baseUrl,
            String defaultSource
    ) {
        if (media == null) {
            return;
        }
        for (HotspotSourceMediaDTO value : media) {
            if (value == null) {
                continue;
            }
            addMedia(result, identities, new HotspotSourceMediaDTO(
                    clean(value.type()).toLowerCase(Locale.ROOT),
                    absoluteUrl(value.sourceUrl(), baseUrl),
                    firstNotBlank(value.source(), defaultSource),
                    clean(value.mimeType()),
                    HotspotTextSanitizer.cleanText(value.title()),
                    Math.max(0L, value.sizeBytes()),
                    Math.max(0L, value.durationSeconds()),
                    Math.max(0, value.width()),
                    Math.max(0, value.height())
            ));
        }
    }

    private void addEmbeddedMedia(
            Document document,
            String baseUrl,
            String source,
            List<HotspotSourceMediaDTO> result,
            Set<String> identities
    ) {
        for (Element media : document.select("video,audio")) {
            String type = media.is("video") ? "video" : "audio";
            String directUrl = firstNotBlank(media.absUrl("src"), absoluteUrl(media.attr("src"), baseUrl));
            addMedia(result, identities, new HotspotSourceMediaDTO(
                    type,
                    directUrl,
                    source,
                    media.attr("type"),
                    firstNotBlank(media.attr("title"), media.attr("aria-label")),
                    0L,
                    0L,
                    positiveInt(media.attr("width")),
                    positiveInt(media.attr("height"))
            ));
            for (Element child : media.select("source[src]")) {
                addMedia(result, identities, new HotspotSourceMediaDTO(
                        type,
                        firstNotBlank(child.absUrl("src"), absoluteUrl(child.attr("src"), baseUrl)),
                        source,
                        child.attr("type"),
                        firstNotBlank(child.attr("title"), media.attr("title")),
                        0L,
                        0L,
                        positiveInt(media.attr("width")),
                        positiveInt(media.attr("height"))
                ));
            }
        }
    }

    private void addOpenGraphMedia(
            Document document,
            String baseUrl,
            List<HotspotSourceMediaDTO> result,
            Set<String> identities
    ) {
        if (document == null) {
            return;
        }
        String videoMimeType = meta(document, "property", "og:video:type");
        String audioMimeType = meta(document, "property", "og:audio:type");
        for (Element value : document.select("meta[property][content],meta[name][content]")) {
            String property = firstNotBlank(value.attr("property"), value.attr("name")).toLowerCase(Locale.ROOT);
            String type = switch (property) {
                case "og:video", "og:video:url", "og:video:secure_url", "twitter:player" -> "video";
                case "og:audio", "og:audio:url", "og:audio:secure_url" -> "audio";
                default -> "";
            };
            if (type.isBlank()) {
                continue;
            }
            String sourceUrl = absoluteUrl(value.attr("content"), baseUrl);
            if (sameMediaUrl(sourceUrl, baseUrl)) {
                continue;
            }
            addMedia(result, identities, new HotspotSourceMediaDTO(
                    type,
                    sourceUrl,
                    "page_open_graph",
                    "video".equals(type) ? videoMimeType : audioMimeType,
                    "",
                    0L,
                    0L,
                    0,
                    0
            ));
        }
    }

    private void addStructuredDataMedia(
            Document document,
            String baseUrl,
            List<HotspotSourceMediaDTO> result,
            Set<String> identities
    ) {
        if (document == null) {
            return;
        }
        for (Element script : document.select("script[type=application/ld+json]")) {
            collectStructuredDataMedia(JsonPayloads.parseJson(script.data()), false, baseUrl, result, identities);
        }
    }

    /**
     * 从页面应用状态中补齐未在标签或 JSON-LD 中声明的播放媒体。
     */
    private void addApplicationStateMedia(
            Document document,
            String baseUrl,
            List<HotspotSourceMediaDTO> result,
            Set<String> identities
    ) {
        if (document == null || result.size() >= MAX_MEDIA) {
            return;
        }
        boolean needsVideo = result.stream().noneMatch(value -> "video".equals(value.type()));
        boolean needsAudio = result.stream().noneMatch(value -> "audio".equals(value.type()));
        if (!needsVideo && !needsAudio) {
            return;
        }
        ApplicationMediaCandidate bestVideo = ApplicationMediaCandidate.empty("video");
        ApplicationMediaCandidate bestAudio = ApplicationMediaCandidate.empty("audio");
        MediaTraversalBudget videoBudget = new MediaTraversalBudget(MAX_APPLICATION_MEDIA_NODES);
        MediaTraversalBudget audioBudget = new MediaTraversalBudget(MAX_APPLICATION_MEDIA_NODES);
        for (Element script : document.select("script")) {
            if ((!needsVideo || videoBudget.exhausted()) && (!needsAudio || audioBudget.exhausted())) {
                break;
            }
            for (JsonNode root : embeddedMediaJsonRoots(script.data())) {
                if (needsVideo && !videoBudget.exhausted()) {
                    ApplicationMediaCandidate candidate = applicationStateMedia(
                            root, "", false, baseUrl, "video", 0, videoBudget
                    );
                    if (candidate.isBetterThan(bestVideo)) {
                        bestVideo = candidate;
                    }
                }
                if (needsAudio && !audioBudget.exhausted()) {
                    ApplicationMediaCandidate candidate = applicationStateMedia(
                            root, "", false, baseUrl, "audio", 0, audioBudget
                    );
                    if (candidate.isBetterThan(bestAudio)) {
                        bestAudio = candidate;
                    }
                }
            }
        }
        if (needsVideo && bestVideo.present()) {
            addMedia(result, identities, bestVideo.toMedia());
        }
        if (needsAudio && bestAudio.present()) {
            addMedia(result, identities, bestAudio.toMedia());
        }
    }

    private List<JsonNode> embeddedMediaJsonRoots(String value) {
        String script = clean(value);
        if (script.isBlank()) {
            return List.of();
        }
        List<JsonNode> roots = new ArrayList<>();
        JsonNode direct = JsonPayloads.parseJson(script);
        if (direct != null && direct.isContainerNode()) {
            roots.add(direct);
        }
        Matcher matcher = SCRIPT_OBJECT_ASSIGNMENT.matcher(script);
        while (matcher.find() && roots.size() < 8) {
            if (!pathContainsAny(matcher.group(1), "video", "audio", "media", "player", "stream", "play", "manifest")) {
                continue;
            }
            JsonNode parsed = JsonPayloads.parseJson(firstJsonContainer(script, matcher.end()));
            if (parsed != null && parsed.isContainerNode()) {
                roots.add(parsed);
            }
        }
        return roots;
    }

    private ApplicationMediaCandidate applicationStateMedia(
            JsonNode node,
            String path,
            boolean excluded,
            String baseUrl,
            String expectedType,
            int depth,
            MediaTraversalBudget budget
    ) {
        if (node == null || node.isNull() || node.isMissingNode()
                || excluded || depth > MAX_APPLICATION_MEDIA_DEPTH || !budget.consume()) {
            return ApplicationMediaCandidate.empty("");
        }
        ApplicationMediaCandidate selected = ApplicationMediaCandidate.empty("");
        if (node.isObject()) {
            var fields = node.fields();
            while (fields.hasNext() && !budget.exhausted()) {
                var field = fields.next();
                String normalizedName = normalizeApplicationField(field.getKey());
                String childPath = path.isBlank() ? normalizedName : path + "." + normalizedName;
                boolean childExcluded = isExcludedApplicationMediaField(normalizedName);
                if (!childExcluded) {
                    ApplicationMediaCandidate direct = applicationMediaValue(
                            field.getValue(), normalizedName, childPath, node, baseUrl
                    );
                    if (expectedType.equals(direct.type()) && direct.isBetterThan(selected)) {
                        selected = direct;
                    }
                    ApplicationMediaCandidate nested = applicationStateMedia(
                            nestedMediaJson(field.getValue()),
                            childPath,
                            false,
                            baseUrl,
                            expectedType,
                            depth + 1,
                            budget
                    );
                    if (nested.isBetterThan(selected)) {
                        selected = nested;
                    }
                    if (field.getValue().isContainerNode()) {
                        ApplicationMediaCandidate child = applicationStateMedia(
                                field.getValue(), childPath, false, baseUrl, expectedType, depth + 1, budget
                        );
                        if (child.isBetterThan(selected)) {
                            selected = child;
                        }
                    }
                }
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                ApplicationMediaCandidate candidate = applicationStateMedia(
                        child, path + ".item", false, baseUrl, expectedType, depth + 1, budget
                );
                if (candidate.isBetterThan(selected)) {
                    selected = candidate;
                }
                if (budget.exhausted()) {
                    break;
                }
            }
        }
        return selected;
    }

    private JsonNode nestedMediaJson(JsonNode value) {
        if (value == null || !value.isTextual()) {
            return null;
        }
        String text = clean(value.asText());
        if (text.length() < 2 || text.length() > MAX_NESTED_MEDIA_JSON_LENGTH
                || !(text.startsWith("{") || text.startsWith("["))) {
            return null;
        }
        JsonNode parsed = JsonPayloads.parseJson(text);
        return parsed != null && parsed.isContainerNode() ? parsed : null;
    }

    private ApplicationMediaCandidate applicationMediaValue(
            JsonNode value,
            String field,
            String path,
            JsonNode parent,
            String baseUrl
    ) {
        if (value == null || !value.isTextual() || !APPLICATION_MEDIA_URL_FIELDS.contains(field)) {
            return ApplicationMediaCandidate.empty("");
        }
        String sourceUrl = absoluteUrl(value.asText(), baseUrl);
        if (!isHttpUrl(sourceUrl) || sameMediaUrl(sourceUrl, baseUrl)) {
            return ApplicationMediaCandidate.empty("");
        }
        String type = applicationMediaType(sourceUrl, path, parent);
        boolean directMedia = isDirectStructuredMediaUrl(sourceUrl, type);
        boolean explicitMediaField = !"url".equals(field) && !"src".equals(field);
        if (type.isBlank() || !directMedia && !explicitMediaField) {
            return ApplicationMediaCandidate.empty("");
        }
        int width = positiveInt(JsonPayloads.textField(parent, "width"));
        int height = positiveInt(JsonPayloads.textField(parent, "height"));
        long duration = applicationDurationSeconds(parent);
        int score = 300;
        if (directMedia) {
            score += 900;
        }
        if (explicitMediaField) {
            score += 360;
        }
        if (pathContainsAny(path, "current", "primary", "main", "adaptationset", "representation")) {
            score += 260;
        }
        if (pathContainsAny(path, "backup", "alternate", "fallback")) {
            score -= 220;
        }
        score += Math.min(2400, width * height / 1000);
        score += Math.min(2000, positiveInt(firstNotBlank(
                JsonPayloads.textField(parent, "maxBitrate"),
                JsonPayloads.textField(parent, "bitrate"),
                JsonPayloads.textField(parent, "avgBitrate")
        )) / 2);
        return new ApplicationMediaCandidate(
                type,
                sourceUrl,
                firstNotBlank(
                        JsonPayloads.textField(parent, "mimeType"),
                        JsonPayloads.textField(parent, "encodingFormat"),
                        mediaMimeType(sourceUrl, type)
                ),
                firstNotBlank(
                        JsonPayloads.textField(parent, "title"),
                        JsonPayloads.textField(parent, "name"),
                        JsonPayloads.textField(parent, "fileName")
                ),
                duration,
                width,
                height,
                score
        );
    }

    private String applicationMediaType(String sourceUrl, String path, JsonNode parent) {
        String declaredType = firstNotBlank(
                JsonPayloads.textField(parent, "@type"),
                JsonPayloads.textField(parent, "mediaType"),
                JsonPayloads.textField(parent, "type"),
                JsonPayloads.textField(parent, "kind")
        ).toLowerCase(Locale.ROOT);
        if (declaredType.contains("audio")) {
            return "audio";
        }
        if (declaredType.contains("video")) {
            return "video";
        }
        if (pathContainsAny(path, "audio", "podcast", "sound")) {
            return "audio";
        }
        if (pathContainsAny(path, "video", "player", "playback", "playurl", "stream", "manifest", "adaptationset", "representation")) {
            return "video";
        }
        String normalizedPath;
        try {
            normalizedPath = clean(java.net.URI.create(clean(sourceUrl)).getPath()).toLowerCase(Locale.ROOT);
        } catch (Exception ignored) {
            return "";
        }
        if (endsWithAny(normalizedPath, ".mp3", ".m4a", ".aac", ".wav", ".ogg", ".oga", ".flac", ".opus", ".weba")) {
            return "audio";
        }
        if (endsWithAny(normalizedPath, ".mp4", ".m4v", ".webm", ".mov", ".mkv", ".avi", ".flv", ".ts", ".m3u8", ".mpd")) {
            return "video";
        }
        return "";
    }

    private long applicationDurationSeconds(JsonNode node) {
        long seconds = positiveLong(firstNotBlank(
                JsonPayloads.textField(node, "durationSeconds"),
                JsonPayloads.textField(node, "durationSecond")
        ));
        if (seconds > 0) {
            return seconds;
        }
        long millis = positiveLong(firstNotBlank(
                JsonPayloads.textField(node, "durationMillis"),
                JsonPayloads.textField(node, "durationMs"),
                JsonPayloads.textField(node, "duration")
        ));
        return millis >= 1000 ? millis / 1000 : 0L;
    }

    private long positiveLong(String value) {
        try {
            return Math.max(0L, Long.parseLong(clean(value)));
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private String mediaMimeType(String sourceUrl, String type) {
        String path;
        try {
            path = clean(java.net.URI.create(clean(sourceUrl)).getPath()).toLowerCase(Locale.ROOT);
        } catch (Exception ignored) {
            return "";
        }
        if (path.endsWith(".m3u8")) {
            return "application/vnd.apple.mpegurl";
        }
        if (path.endsWith(".mpd")) {
            return "application/dash+xml";
        }
        if (path.endsWith(".mp4") || path.endsWith(".m4v")) {
            return "video/mp4";
        }
        if (path.endsWith(".webm")) {
            return "video/webm";
        }
        if (path.endsWith(".mp3")) {
            return "audio/mpeg";
        }
        if (path.endsWith(".m4a")) {
            return "audio/mp4";
        }
        return "";
    }

    private boolean isExcludedApplicationMediaField(String value) {
        String field = clean(value).toLowerCase(Locale.ROOT);
        return APPLICATION_MEDIA_EXCLUDED_FIELDS.stream().anyMatch(marker ->
                field.equals(marker) || marker.length() >= 4 && field.contains(marker)
        );
    }

    private boolean pathContainsAny(String path, String... markers) {
        String value = clean(path).toLowerCase(Locale.ROOT);
        for (String marker : markers) {
            if (value.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    private void collectStructuredDataMedia(
            JsonNode node,
            boolean excluded,
            String baseUrl,
            List<HotspotSourceMediaDTO> result,
            Set<String> identities
    ) {
        if (node == null || node.isNull() || node.isMissingNode() || result.size() >= MAX_MEDIA) {
            return;
        }
        if (node.isObject()) {
            if (!excluded) {
                String type = hasStructuredType(node, STRUCTURED_VIDEO_TYPES)
                        ? "video"
                        : hasStructuredType(node, STRUCTURED_AUDIO_TYPES) ? "audio" : "";
                if (!type.isBlank()) {
                    String genericUrl = JsonPayloads.textField(node, "url");
                    String sourceUrl = firstNotBlank(
                            JsonPayloads.textField(node, "contentUrl"),
                            JsonPayloads.textField(node, "embedUrl")
                    );
                    if (sourceUrl.isBlank() && isDirectStructuredMediaUrl(genericUrl, type)) {
                        sourceUrl = genericUrl;
                    }
                    addMedia(result, identities, new HotspotSourceMediaDTO(
                            type,
                            absoluteUrl(sourceUrl, baseUrl),
                            "page_structured_data",
                            JsonPayloads.textField(node, "encodingFormat"),
                            JsonPayloads.textField(node, "name"),
                            0L,
                            durationSeconds(JsonPayloads.textField(node, "duration")),
                            positiveInt(JsonPayloads.textField(node, "width")),
                            positiveInt(JsonPayloads.textField(node, "height"))
                    ));
                }
            }
            var fields = node.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                boolean childExcluded = excluded
                        || STRUCTURED_CONTENT_EXCLUDED_FIELDS.contains(normalizeStructuredField(field.getKey()));
                collectStructuredDataMedia(field.getValue(), childExcluded, baseUrl, result, identities);
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                collectStructuredDataMedia(child, excluded, baseUrl, result, identities);
            }
        }
    }

    private boolean hasStructuredType(JsonNode node, Set<String> expectedTypes) {
        JsonNode type = node == null ? null : node.get("@type");
        if (type == null || type.isNull() || type.isMissingNode()) {
            return false;
        }
        if (type.isArray()) {
            for (JsonNode value : type) {
                if (expectedTypes.contains(normalizeStructuredType(value.asText()))) {
                    return true;
                }
            }
            return false;
        }
        return expectedTypes.contains(normalizeStructuredType(type.asText()));
    }

    private String normalizeStructuredType(String value) {
        String text = clean(value);
        int separator = Math.max(text.lastIndexOf('/'), text.lastIndexOf('#'));
        if (separator >= 0 && separator + 1 < text.length()) {
            text = text.substring(separator + 1);
        }
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private String normalizeStructuredField(String value) {
        return clean(value).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private String normalizeApplicationField(String value) {
        return clean(value).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private void addMedia(
            List<HotspotSourceMediaDTO> result,
            Set<String> identities,
            HotspotSourceMediaDTO media
    ) {
        if (media == null || result.size() >= MAX_MEDIA || !isHttpUrl(media.sourceUrl())) {
            return;
        }
        String identity = clean(media.type()).toLowerCase(Locale.ROOT) + "\n" + normalizedMediaUrl(media.sourceUrl());
        if (identities.add(identity)) {
            result.add(media);
        }
    }

    private boolean looksLikeDecorativeImage(Element image, String sourceUrl) {
        if (image == null) {
            return true;
        }
        int width = positiveInt(image.attr("width"));
        int height = positiveInt(image.attr("height"));
        if (width > 0 && width <= 4 || height > 0 && height <= 4) {
            return true;
        }
        String identity = (image.id() + " " + image.className() + " " + image.attr("alt") + " " + sourceUrl)
                .toLowerCase(Locale.ROOT);
        return identity.matches(".*(?:^|[/_.\\-\\s])(logo|avatar|icon|emoji|smiley|emoticon|sprite|badge|qrcode|qr-code)(?:[/_.\\-\\s]|$).*")
                || identity.contains("二维码");
    }

    private long durationSeconds(String value) {
        String text = clean(value);
        if (text.isBlank()) {
            return 0L;
        }
        try {
            return Math.max(0L, Duration.parse(text).getSeconds());
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private int positiveInt(String value) {
        try {
            return Math.max(0, Integer.parseInt(clean(value)));
        } catch (Exception ignored) {
            return 0;
        }
    }

    private boolean isHttpUrl(String value) {
        String text = clean(value).toLowerCase(Locale.ROOT);
        return text.startsWith("https://") || text.startsWith("http://");
    }

    private boolean isDirectStructuredMediaUrl(String value, String type) {
        if (!isHttpUrl(value)) {
            return false;
        }
        String path;
        try {
            path = clean(java.net.URI.create(clean(value)).getPath()).toLowerCase(Locale.ROOT);
        } catch (Exception ignored) {
            return false;
        }
        if ("audio".equals(type)) {
            return endsWithAny(path, ".mp3", ".m4a", ".aac", ".wav", ".ogg", ".oga", ".flac", ".opus", ".weba", ".m3u8");
        }
        if ("video".equals(type)) {
            return endsWithAny(path, ".mp4", ".m4v", ".webm", ".mov", ".mkv", ".avi", ".flv", ".ts", ".m3u8", ".mpd");
        }
        return false;
    }

    private boolean endsWithAny(String value, String... suffixes) {
        for (String suffix : suffixes) {
            if (value.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    private boolean sameMediaUrl(String first, String second) {
        String left = normalizedMediaUrl(first);
        String right = normalizedMediaUrl(second);
        return !left.isBlank() && left.equals(right);
    }

    private String normalizedMediaUrl(String value) {
        String text = clean(value);
        if (text.isBlank()) {
            return "";
        }
        try {
            java.net.URI uri = java.net.URI.create(text);
            String host = clean(uri.getHost()).toLowerCase(Locale.ROOT);
            String path = clean(uri.getPath());
            return host.isBlank() ? text : host + path;
        } catch (Exception ignored) {
            return text;
        }
    }

    private String firstJsonContainer(String source, int offset) {
        int start = -1;
        char opening = 0;
        for (int index = Math.max(0, offset); index < source.length(); index++) {
            char current = source.charAt(index);
            if (current == '{' || current == '[') {
                start = index;
                opening = current;
                break;
            }
            if (!Character.isWhitespace(current)) {
                return "";
            }
        }
        if (start < 0) {
            return "";
        }
        char closing = opening == '{' ? '}' : ']';
        int depth = 0;
        boolean quoted = false;
        boolean escaped = false;
        for (int index = start; index < source.length(); index++) {
            char current = source.charAt(index);
            if (quoted) {
                if (escaped) {
                    escaped = false;
                } else if (current == '\\') {
                    escaped = true;
                } else if (current == '"') {
                    quoted = false;
                }
                continue;
            }
            if (current == '"') {
                quoted = true;
            } else if (current == opening) {
                depth++;
            } else if (current == closing && --depth == 0) {
                return source.substring(start, index + 1);
            }
        }
        return "";
    }

    private String meta(Document document, String attribute, String value) {
        Element element = document == null ? null : document.selectFirst("meta[" + attribute + "=" + value + "]");
        return element == null ? "" : clean(element.attr("content"));
    }

    private String absoluteUrl(String value, String baseUrl) {
        String candidate = clean(value);
        if (candidate.isBlank()) {
            return "";
        }
        try {
            return java.net.URI.create(clean(baseUrl)).resolve(candidate).toString();
        } catch (Exception ignored) {
            return candidate;
        }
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

    private record ApplicationMediaCandidate(
            String type,
            String sourceUrl,
            String mimeType,
            String title,
            long durationSeconds,
            int width,
            int height,
            int score
    ) {

        private static ApplicationMediaCandidate empty(String type) {
            return new ApplicationMediaCandidate(type, "", "", "", 0L, 0, 0, Integer.MIN_VALUE);
        }

        private boolean present() {
            return sourceUrl != null && !sourceUrl.trim().isBlank();
        }

        private boolean isBetterThan(ApplicationMediaCandidate other) {
            return present() && (other == null || !other.present() || score > other.score());
        }

        private HotspotSourceMediaDTO toMedia() {
            return new HotspotSourceMediaDTO(
                    type,
                    sourceUrl,
                    "page_application_state",
                    mimeType,
                    title,
                    0L,
                    durationSeconds,
                    width,
                    height
            );
        }
    }

    private static final class MediaTraversalBudget {
        private int remaining;

        private MediaTraversalBudget(int remaining) {
            this.remaining = Math.max(0, remaining);
        }

        private boolean consume() {
            if (remaining <= 0) {
                return false;
            }
            remaining--;
            return true;
        }

        private boolean exhausted() {
            return remaining <= 0;
        }
    }
}
