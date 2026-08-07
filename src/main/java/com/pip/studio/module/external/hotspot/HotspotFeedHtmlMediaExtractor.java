package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从 Feed 正文 HTML 中提取结构化媒体事实，避免正文白名单清洗后丢失媒体地址。
 */
final class HotspotFeedHtmlMediaExtractor {

    /** 单条 Feed 正文最多保留的内嵌图片、音视频和海报数量。 */
    private static final int MAX_EMBEDDED_MEDIA = 24;
    /** HTML 宽高属性中的首个正整数。 */
    private static final Pattern POSITIVE_INTEGER_PATTERN = Pattern.compile("(?:^|\\D)(\\d{1,6})(?:\\D|$)");

    private HotspotFeedHtmlMediaExtractor() {
    }

    /**
     * 提取图片、video、audio、source 和视频 poster，返回可进入统一媒体模型的事实列表。
     *
     * @param rawHtml     Feed description/content 原始 HTML
     * @param referer     来源主页或条目页
     * @param endpointUrl Feed endpoint
     * @return 去重后的媒体事实
     */
    static List<HotspotSourceMediaDTO> extract(
            String rawHtml,
            String referer,
            String endpointUrl
    ) {
        String source = JsonPayloads.valueOrEmpty(rawHtml).strip();
        if (source.isBlank()) {
            return List.of();
        }
        Document fragment = parse(source, referer, endpointUrl);
        if (fragment.select("video, audio").isEmpty() && containsEscapedMediaMarkup(source)) {
            fragment = parse(Parser.unescapeEntities(source, false), referer, endpointUrl);
        }
        Map<String, HotspotSourceMediaDTO> result = new LinkedHashMap<>();
        for (Element video : fragment.select("video")) {
            addPoster(result, video, referer, endpointUrl);
            addElementMedia(result, video, "video", "feed_html_video", referer, endpointUrl);
            for (Element sourceElement : video.select("source[src]")) {
                addElementMedia(
                        result,
                        sourceElement,
                        "video",
                        "feed_html_video_source",
                        referer,
                        endpointUrl,
                        video
                );
            }
        }
        for (Element audio : fragment.select("audio")) {
            addElementMedia(result, audio, "audio", "feed_html_audio", referer, endpointUrl);
            for (Element sourceElement : audio.select("source[src]")) {
                addElementMedia(
                        result,
                        sourceElement,
                        "audio",
                        "feed_html_audio_source",
                        referer,
                        endpointUrl,
                        audio
                );
            }
        }
        for (Element image : fragment.select("img")) {
            addImage(result, image, referer, endpointUrl);
        }
        return List.copyOf(new ArrayList<>(result.values()).subList(
                0,
                Math.min(result.size(), MAX_EMBEDDED_MEDIA)
        ));
    }

    /**
     * 判断候选 URL 是否明确指向音视频文件，防止媒体地址被误写为封面图。
     *
     * @param value URL 候选
     * @return 是否为常见音视频文件
     */
    static boolean isAudioOrVideoUrl(String value) {
        String lower = JsonPayloads.valueOrEmpty(value).toLowerCase(Locale.ROOT);
        String path = lower.split("[?#]", 2)[0];
        return path.endsWith(".mp4")
                || path.endsWith(".m4v")
                || path.endsWith(".webm")
                || path.endsWith(".mov")
                || path.endsWith(".mp3")
                || path.endsWith(".m4a")
                || path.endsWith(".aac")
                || path.endsWith(".ogg")
                || path.endsWith(".wav")
                || path.endsWith(".flac");
    }

    private static Document parse(String html, String referer, String endpointUrl) {
        return Jsoup.parseBodyFragment(
                JsonPayloads.valueOrEmpty(html),
                firstNotBlank(referer, endpointUrl)
        );
    }

    private static boolean containsEscapedMediaMarkup(String value) {
        String lower = JsonPayloads.valueOrEmpty(value).toLowerCase(Locale.ROOT);
        return lower.contains("&lt;img") || lower.contains("&lt;video") || lower.contains("&lt;audio");
    }

    private static void addImage(
            Map<String, HotspotSourceMediaDTO> result,
            Element image,
            String referer,
            String endpointUrl
    ) {
        String sourceUrl = mediaUrl(firstNotBlank(
                image.attr("data-original"),
                image.attr("data-src"),
                image.attr("data-lazy-src"),
                image.attr("data-url"),
                image.attr("src")
        ), referer, endpointUrl);
        addMedia(result, new HotspotSourceMediaDTO(
                "image",
                sourceUrl,
                "feed_html_image",
                inferredMimeType("image", sourceUrl),
                mediaTitle(image),
                0L,
                0L,
                positiveInt(image.attr("width")),
                positiveInt(image.attr("height"))
        ));
    }

    private static void addPoster(
            Map<String, HotspotSourceMediaDTO> result,
            Element video,
            String referer,
            String endpointUrl
    ) {
        String posterUrl = mediaUrl(video.attr("poster"), referer, endpointUrl);
        addMedia(result, new HotspotSourceMediaDTO(
                "image",
                posterUrl,
                "feed_html_video_poster",
                inferredMimeType("image", posterUrl),
                mediaTitle(video),
                0L,
                0L,
                positiveInt(video.attr("width")),
                positiveInt(video.attr("height"))
        ));
    }

    private static void addElementMedia(
            Map<String, HotspotSourceMediaDTO> result,
            Element element,
            String mediaType,
            String source,
            String referer,
            String endpointUrl
    ) {
        addElementMedia(result, element, mediaType, source, referer, endpointUrl, element);
    }

    private static void addElementMedia(
            Map<String, HotspotSourceMediaDTO> result,
            Element element,
            String mediaType,
            String source,
            String referer,
            String endpointUrl,
            Element metadataElement
    ) {
        String sourceUrl = mediaUrl(element.attr("src"), referer, endpointUrl);
        String mimeType = firstNotBlank(
                JsonPayloads.valueOrEmpty(element.attr("type")).strip(),
                inferredMimeType(mediaType, sourceUrl)
        );
        addMedia(result, new HotspotSourceMediaDTO(
                mediaType,
                sourceUrl,
                source,
                mimeType,
                firstNotBlank(mediaTitle(element), mediaTitle(metadataElement)),
                0L,
                0L,
                positiveInt(metadataElement.attr("width")),
                positiveInt(metadataElement.attr("height"))
        ));
    }

    private static void addMedia(
            Map<String, HotspotSourceMediaDTO> result,
            HotspotSourceMediaDTO media
    ) {
        if (media == null || media.sourceUrl().isBlank() || result.size() >= MAX_EMBEDDED_MEDIA) {
            return;
        }
        result.putIfAbsent(media.type() + "\n" + media.sourceUrl(), media);
    }

    private static String mediaUrl(String value, String referer, String endpointUrl) {
        String normalized = HotspotUrlNormalizer.normalize(value, referer, endpointUrl);
        try {
            URI uri = URI.create(normalized);
            String scheme = JsonPayloads.valueOrEmpty(uri.getScheme()).toLowerCase(Locale.ROOT);
            return List.of("http", "https").contains(scheme) ? normalized : "";
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String mediaTitle(Element element) {
        if (element == null) {
            return "";
        }
        return HotspotTextSanitizer.cleanHtmlText(firstNotBlank(
                element.attr("title"),
                element.attr("aria-label"),
                element.attr("alt")
        ));
    }

    private static int positiveInt(String value) {
        Matcher matcher = POSITIVE_INTEGER_PATTERN.matcher(JsonPayloads.valueOrEmpty(value));
        if (!matcher.find()) {
            return 0;
        }
        try {
            return Math.max(0, Integer.parseInt(matcher.group(1)));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static String inferredMimeType(String mediaType, String sourceUrl) {
        String lower = JsonPayloads.valueOrEmpty(sourceUrl).toLowerCase(Locale.ROOT);
        String path = lower.split("[?#]", 2)[0];
        if (path.endsWith(".mp4") || path.endsWith(".m4v")) {
            return "video/mp4";
        }
        if (path.endsWith(".webm")) {
            return "video/webm";
        }
        if (path.endsWith(".mov")) {
            return "video/quicktime";
        }
        if (path.endsWith(".mp3")) {
            return "audio/mpeg";
        }
        if (path.endsWith(".m4a")) {
            return "audio/mp4";
        }
        if (path.endsWith(".ogg") || path.endsWith(".oga")) {
            return "audio/ogg";
        }
        if (path.endsWith(".wav")) {
            return "audio/wav";
        }
        if (path.endsWith(".png")) {
            return "image/png";
        }
        if (path.endsWith(".webp")) {
            return "image/webp";
        }
        if (path.endsWith(".gif")) {
            return "image/gif";
        }
        if (path.endsWith(".jpg") || path.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        return switch (JsonPayloads.valueOrEmpty(mediaType).toLowerCase(Locale.ROOT)) {
            case "video" -> "video/*";
            case "audio" -> "audio/*";
            case "image" -> "image/*";
            default -> "";
        };
    }

    private static String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            String text = JsonPayloads.valueOrEmpty(value).strip();
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }
}
