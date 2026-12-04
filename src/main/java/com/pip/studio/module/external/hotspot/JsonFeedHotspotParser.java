package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceAuthorDTO;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JSON Feed 1.0/1.1 解析器，与 RSS/Atom 共用统一来源条目契约。
 */
final class JsonFeedHotspotParser {

    private static final int SUMMARY_MAX_LENGTH = 240;

    private JsonFeedHotspotParser() {
    }

    static List<HotspotFetchedItem> parse(
            byte[] payloadBytes,
            String contentType,
            String source,
            String referer,
            String endpointUrl,
            int limit
    ) {
        String body = HotspotHttpBodyDecoder.decode(payloadBytes, contentType);
        JsonNode root = JsonPayloads.parseJson(body);
        String version = JsonPayloads.valueOrEmpty(root.path("version").asText(""));
        JsonNode items = root.path("items");
        if (!root.isObject()
                || !version.startsWith("https://jsonfeed.org/version/")
                || !items.isArray()) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_PARSE_FAILED);
        }
        return parseItems(items, source, referer, endpointUrl, limit);
    }

    static List<HotspotFetchedItem> parseItems(JsonNode items, String source, String referer, String endpointUrl,
                                               int limit) {
        ArrayList<HotspotFetchedItem> result = new ArrayList<>();
        for (JsonNode item : items) {
            if (item == null || !item.isObject()
                    || (limit > 0 && result.size() >= limit)) {
                break;
            }
            String title = firstNotBlank(
                    item.path("title").asText(""),
                    summary(item.path("summary").asText("")),
                    summary(item.path("content_text").asText("")),
                    summary(item.path("content_html").asText(""))
            );
            title = HotspotTextSanitizer.cleanHtmlText(title);
            if (title.isBlank()) {
                continue;
            }
            String rawHtml = item.path("content_html").asText("");
            String rawText = item.path("content_text").asText("");
            String rawSummary = item.path("summary").asText("");
            String rawContent = firstNotBlank(rawHtml, rawText, rawSummary);
            HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeFeedContent(
                    rawContent,
                    rawHtml.isBlank() ? "text" : "html",
                    firstNotBlank(item.path("url").asText(""), referer, endpointUrl)
            );
            String url = HotspotUrlNormalizer.normalize(
                    firstNotBlank(item.path("url").asText(""), item.path("external_url").asText("")),
                    referer,
                    endpointUrl
            );
            String image = HotspotUrlNormalizer.normalize(
                    firstNotBlank(
                            item.path("image").asText(""),
                            item.path("banner_image").asText(""),
                            firstImageAttachment(item.path("attachments")),
                            HotspotImageCandidateExtractor.firstImageCandidate(rawHtml)
                    ),
                    referer,
                    endpointUrl
            );
            String publishedAt = HotspotPublishedAtParser.parsePublishedAt(item.path("date_published").asText(""));
            String updatedAt = HotspotPublishedAtParser.parsePublishedAt(item.path("date_modified").asText(""));
            List<HotspotSourceAuthorDTO> authors = sourceAuthors(item, referer, endpointUrl);
            List<HotspotSourceMediaDTO> media = sourceMedia(item, image, rawHtml, referer, endpointUrl);
            HotspotFetchedItem fetched = HotspotFetchedItem.sourceItem(
                    title,
                    source,
                    url,
                    image,
                    0D,
                    summary(firstNotBlank(rawSummary, rawText, rawHtml, title)),
                    firstNotBlank(publishedAt, updatedAt),
                    firstNotBlank(item.path("id").asText(""), url),
                    0,
                    "",
                    "{}",
                    authors.stream()
                            .map(HotspotSourceAuthorDTO::name)
                            .filter(value -> !JsonPayloads.valueOrEmpty(value).isBlank())
                            .findFirst()
                            .orElse(""),
                    "",
                    HotspotPayloadDigest.shortSha256(JsonPayloads.toJsonString(item))
            ).withSourceMetadata(authors, media)
                    .withContent(content.format(), content.body(), updatedAt);
            result.add(fetched);
        }
        return result;
    }

    private static List<HotspotSourceAuthorDTO> sourceAuthors(
            JsonNode item,
            String referer,
            String endpointUrl
    ) {
        Map<String, HotspotSourceAuthorDTO> result = new LinkedHashMap<>();
        JsonNode authors = item.path("authors");
        if (authors.isArray()) {
            for (JsonNode author : authors) {
                addAuthor(result, author, referer, endpointUrl);
            }
        }
        addAuthor(result, item.path("author"), referer, endpointUrl);
        return List.copyOf(result.values());
    }

    private static void addAuthor(
            Map<String, HotspotSourceAuthorDTO> result,
            JsonNode author,
            String referer,
            String endpointUrl
    ) {
        if (author == null || !author.isObject()) {
            return;
        }
        HotspotSourceAuthorDTO value = new HotspotSourceAuthorDTO(
                HotspotTextSanitizer.cleanHtmlText(author.path("name").asText("")),
                HotspotUrlNormalizer.normalize(author.path("url").asText(""), referer, endpointUrl),
                HotspotUrlNormalizer.normalize(author.path("avatar").asText(""), referer, endpointUrl)
        );
        if (value.name().isBlank() && value.url().isBlank() && value.avatarUrl().isBlank()) {
            return;
        }
        result.putIfAbsent(value.name() + "\n" + value.url() + "\n" + value.avatarUrl(), value);
    }

    private static List<HotspotSourceMediaDTO> sourceMedia(
            JsonNode item,
            String primaryImage,
            String rawHtml,
            String referer,
            String endpointUrl
    ) {
        Map<String, HotspotSourceMediaDTO> result = new LinkedHashMap<>();
        addMedia(result, new HotspotSourceMediaDTO(
                "image",
                primaryImage,
                "json_feed_cover",
                "",
                "",
                0L,
                0L,
                0,
                0
        ));
        JsonNode attachments = item.path("attachments");
        if (attachments.isArray()) {
            for (JsonNode attachment : attachments) {
                if (attachment == null || !attachment.isObject()) {
                    continue;
                }
                String mimeType = attachment.path("mime_type").asText("");
                String url = HotspotUrlNormalizer.normalize(
                        attachment.path("url").asText(""),
                        referer,
                        endpointUrl
                );
                addMedia(result, new HotspotSourceMediaDTO(
                        mediaType(mimeType, url),
                        url,
                        "json_feed_attachment",
                        mimeType,
                        HotspotTextSanitizer.cleanHtmlText(attachment.path("title").asText("")),
                        attachment.path("size_in_bytes").asLong(0L),
                        attachment.path("duration_in_seconds").asLong(0L),
                        0,
                        0
                ));
            }
        }
        String contentImage = HotspotUrlNormalizer.normalize(
                HotspotImageCandidateExtractor.firstImageCandidate(rawHtml),
                referer,
                endpointUrl
        );
        addMedia(result, new HotspotSourceMediaDTO(
                "image",
                contentImage,
                "feed_content",
                "",
                "",
                0L,
                0L,
                0,
                0
        ));
        return List.copyOf(result.values());
    }

    private static void addMedia(
            Map<String, HotspotSourceMediaDTO> result,
            HotspotSourceMediaDTO media
    ) {
        if (media == null || media.sourceUrl().isBlank()) {
            return;
        }
        result.putIfAbsent(media.type() + "\n" + media.sourceUrl(), media);
    }

    private static String mediaType(String mimeType, String url) {
        String mime = JsonPayloads.valueOrEmpty(mimeType).toLowerCase();
        if (mime.startsWith("image/")) {
            return "image";
        }
        if (mime.startsWith("video/")) {
            return "video";
        }
        if (mime.startsWith("audio/")) {
            return "audio";
        }
        return JsonPayloads.valueOrEmpty(url).isBlank() ? "file" : "file";
    }

    private static String firstImageAttachment(JsonNode attachments) {
        if (!attachments.isArray()) {
            return "";
        }
        for (JsonNode attachment : attachments) {
            String mimeType = attachment.path("mime_type").asText("").toLowerCase();
            String url = attachment.path("url").asText("");
            if (mimeType.startsWith("image/") && !JsonPayloads.valueOrEmpty(url).isBlank()) {
                return url;
            }
        }
        return "";
    }

    private static String summary(String value) {
        String clean = HotspotTextSanitizer.cleanHtmlText(value);
        return clean.length() <= SUMMARY_MAX_LENGTH
                ? clean
                : clean.substring(0, SUMMARY_MAX_LENGTH).strip();
    }

    private static String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            String text = JsonPayloads.valueOrEmpty(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }
}
