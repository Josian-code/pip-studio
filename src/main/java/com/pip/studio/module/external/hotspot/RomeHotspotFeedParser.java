package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceAuthorDTO;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.rometools.rome.feed.synd.SyndContent;
import com.rometools.rome.feed.synd.SyndEnclosure;
import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndFeed;
import com.rometools.rome.feed.synd.SyndLink;
import com.rometools.rome.feed.synd.SyndPerson;
import com.rometools.rome.io.SyndFeedInput;
import com.rometools.rome.io.XmlReader;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 基于 ROME 的 Feed 主协议解析器。旧 DOM 解析器只作为扩展字段提取和兼容回退。
 */
final class RomeHotspotFeedParser {

    private static final int SUMMARY_MAX_LENGTH = 240;
    private static final int FALLBACK_TITLE_MAX_LENGTH = 120;
    private static final Pattern XML_ENCODING_DECLARATION_PATTERN = Pattern.compile(
            "(?is)^(\\s*<\\?xml[^>]*encoding\\s*=\\s*['\"])([^'\"]+)(['\"])"
    );

    private RomeHotspotFeedParser() {
    }

    static String engineVersion() {
        String version = SyndFeedInput.class.getPackage().getImplementationVersion();
        return JsonPayloads.blankDefault(version, "unknown");
    }

    static List<HotspotFetchedItem> parse(
            byte[] payloadBytes,
            String contentType,
            String source,
            String referer,
            String endpointUrl,
            int limit
    ) {
        try {
            return parsePrimary(
                    payloadBytes,
                    contentType,
                    source,
                    referer,
                    endpointUrl,
                    limit
            );
        } catch (Exception ex) {
            String xml = HotspotHttpBodyDecoder.decode(payloadBytes, contentType);
            List<HotspotFetchedItem> legacyItems = legacyItems(
                    xml,
                    source,
                    referer,
                    endpointUrl,
                    limit
            );
            if (!legacyItems.isEmpty()) {
                return legacyItems;
            }
            if (ex instanceof BusinessException businessException) {
                throw businessException;
            }
            throw new BusinessException(Code.HOTSPOT_SOURCE_PARSE_FAILED, ex);
        }
    }

    /**
     * 只执行 ROME 主解析并使用旧 DOM 补齐扩展字段。ROME 失败时必须抛出异常，
     * 由外层编排决定是否进入 feedparser Worker，不能在这里吞掉主解析失败证据。
     */
    static List<HotspotFetchedItem> parsePrimary(
            byte[] payloadBytes,
            String contentType,
            String source,
            String referer,
            String endpointUrl,
            int limit
    ) {
        return parsePrimaryDetails(payloadBytes, contentType, source, referer, endpointUrl, limit).items();
    }

    /** ROME 主协议加一次兼容 DOM；元数据、扩展字段和删除信号共享该 DOM。 */
    static ParsedFeed parsePrimaryDetails(
            byte[] payloadBytes,
            String contentType,
            String source,
            String referer,
            String endpointUrl,
            int limit
    ) {
        byte[] payload = payloadBytes == null ? new byte[0] : payloadBytes;
        if (payload.length == 0) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_PARSE_FAILED);
        }
        String decoded = HotspotHttpBodyDecoder.decode(payload, contentType);
        String normalized = HotspotFeedStructureHealer.heal(decoded);
        HotspotRomeModuleSanitizer.SanitizedXml sanitizedMedia =
                HotspotRomeModuleSanitizer.sanitize(normalized);
        String parseSource = sanitizedMedia.xml();
        rejectHtmlOrDoctype(parseSource);
        org.w3c.dom.Document supplementalDocument = null;
        List<HotspotFetchedItem> legacyItems = List.of();
        try {
            supplementalDocument = HotspotFeedParser.parseXml(parseSource);
            legacyItems = HotspotFeedParser.parseLegacy(supplementalDocument, source, referer, endpointUrl, limit);
        } catch (Exception ignored) {
            // 保留 ROME 可解析但旧 DOM 不接受的 Feed 兼容路径。
        }
        ObjectNode metadata = supplementalDocument == null ? null : HotspotFeedParser.feedMetadata(supplementalDocument, endpointUrl);
        try {
            boolean transcoded = !parseSource.equals(decoded);
            byte[] parsePayload = transcoded
                    ? normalizeEncodingDeclaration(parseSource).getBytes(StandardCharsets.UTF_8)
                    : payload;
            String parseContentType = transcoded
                    ? "application/xml; charset=UTF-8"
                    : contentType;
            SyndFeed feed = readFeed(parsePayload, parseContentType);
            List<HotspotFetchedItem> romeItems = mapFeed(feed, source, referer, endpointUrl, limit);
            List<HotspotFetchedItem> tombstones = supplementalDocument == null
                    ? atomTombstones(parseSource, source, referer, endpointUrl)
                    : atomTombstones(supplementalDocument, source, referer, endpointUrl);
            List<HotspotFetchedItem> items = romeItems.isEmpty() && !legacyItems.isEmpty()
                    ? legacyItems : enrichWithLegacy(romeItems, legacyItems);
            return new ParsedFeed(mergeTombstones(tombstones, items, limit), metadata);
        } catch (Exception ex) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_PARSE_FAILED, ex);
        }
    }

    record ParsedFeed(List<HotspotFetchedItem> items, ObjectNode metadata) { }

    private static List<HotspotFetchedItem> atomTombstones(
            org.w3c.dom.Document document, String source, String referer, String endpointUrl) {
        List<HotspotFetchedItem> result = new ArrayList<>();
        org.w3c.dom.NodeList nodes = document.getElementsByTagName("*");
        for (int i = 0; i < nodes.getLength(); i++) {
            org.w3c.dom.Element element = (org.w3c.dom.Element) nodes.item(i);
            String name = element.getTagName().toLowerCase(Locale.ROOT);
            if ("deleted-entry".equals(name) || name.endsWith(":deleted-entry")) {
                appendTombstone(result, element.getAttribute("ref"), element.getAttribute("when"), source, referer, endpointUrl);
            }
        }
        return result;
    }

    private static List<HotspotFetchedItem> atomTombstones(
            String xml,
            String source,
            String referer,
            String endpointUrl
    ) {
        Document document = Jsoup.parse(xml, "", Parser.xmlParser());
        ArrayList<HotspotFetchedItem> result = new ArrayList<>();
        for (Element element : document.getAllElements()) {
            String tagName = JsonPayloads.valueOrEmpty(element.tagName()).toLowerCase(Locale.ROOT);
            if (!"deleted-entry".equals(tagName) && !tagName.endsWith(":deleted-entry")) {
                continue;
            }
            appendTombstone(result, element.attr("ref"), element.attr("when"), source, referer, endpointUrl);
        }
        return result;
    }

    private static void appendTombstone(List<HotspotFetchedItem> result, String referenceValue, String deletedAtValue,
                                        String source, String referer, String endpointUrl) {
        String reference = JsonPayloads.valueOrEmpty(referenceValue).strip();
        if (reference.isBlank()) {
            return;
        }
        String deletedAt = JsonPayloads.valueOrEmpty(deletedAtValue).strip();
        String url = reference.startsWith("http://") || reference.startsWith("https://")
                ? HotspotUrlNormalizer.normalize(reference, referer, endpointUrl)
                : "";
        ObjectNode metric = JsonPayloads.objectNode();
        metric.put("sourceLifecycle", HotspotFetchedItem.SOURCE_LIFECYCLE_DELETED);
        metric.put("deletionSignal", "atom_tombstone");
        metric.put("deletedAt", deletedAt);
        result.add(HotspotFetchedItem.sourceItem(
                        "",
                        source,
                        url,
                        "",
                        0D,
                        "",
                        "",
                        reference,
                        0,
                        "",
                        JsonPayloads.toJsonString(metric),
                        "",
                        "",
                        HotspotPayloadDigest.shortSha256(reference + "\n" + deletedAt)
                )
                .withContent(HotspotFetchedItem.CONTENT_FORMAT_NONE, "", deletedAt)
                .withSourceLifecycle(HotspotFetchedItem.SOURCE_LIFECYCLE_DELETED));
    }

    private static List<HotspotFetchedItem> mergeTombstones(
            List<HotspotFetchedItem> tombstones,
            List<HotspotFetchedItem> items,
            int limit
    ) {
        LinkedHashMap<String, HotspotFetchedItem> merged = new LinkedHashMap<>();
        for (HotspotFetchedItem item : tombstones == null ? List.<HotspotFetchedItem>of() : tombstones) {
            merged.putIfAbsent(stableIdentity(item), item);
        }
        for (HotspotFetchedItem item : items == null ? List.<HotspotFetchedItem>of() : items) {
            merged.putIfAbsent(stableIdentity(item), item);
        }
        List<HotspotFetchedItem> result = new ArrayList<>(merged.values());
        return limit > 0 && result.size() > limit
                ? new ArrayList<>(result.subList(0, limit))
                : result;
    }

    private static String stableIdentity(HotspotFetchedItem item) {
        return firstNotBlank(item == null ? "" : item.externalId(), item == null ? "" : item.url(),
                item == null ? "" : item.title());
    }

    private static SyndFeed readFeed(byte[] payload, String contentType) throws Exception {
        SyndFeedInput input = new SyndFeedInput(true, Locale.ROOT);
        input.setAllowDoctypes(false);
        input.setPreserveWireFeed(true);
        input.setXmlHealerOn(true);
        try (ByteArrayInputStream stream = new ByteArrayInputStream(payload);
             XmlReader reader = JsonPayloads.valueOrEmpty(contentType).isBlank()
                     ? new XmlReader(stream)
                     : new XmlReader(stream, contentType, true)) {
            return input.build(reader);
        }
    }

    private static List<HotspotFetchedItem> mapFeed(
            SyndFeed feed,
            String source,
            String referer,
            String endpointUrl,
            int limit
    ) {
        if (feed == null || feed.getEntries() == null) {
            return List.of();
        }
        ArrayList<HotspotFetchedItem> result = new ArrayList<>();
        for (SyndEntry entry : feed.getEntries()) {
            if (entry == null || (limit > 0 && result.size() >= limit)) {
                break;
            }
            String rawDescription = contentValue(entry.getDescription());
            String rawContent = firstContent(entry.getContents());
            String title = firstNotBlank(
                    HotspotTextSanitizer.cleanFeedTitle(entry.getTitle()),
                    HotspotTextSanitizer.summary(
                            firstNotBlank(rawDescription, rawContent),
                            FALLBACK_TITLE_MAX_LENGTH
                    )
            );
            if (title.isBlank()) {
                continue;
            }
            String contentSource = firstNotBlank(rawContent, rawDescription);
            HotspotFeedContentPolicy.Selection feedContent = HotspotFeedContentPolicy.selectAtom(
                    title,
                    rawContent,
                    rawDescription
            );
            HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeFeedContent(
                    feedContent.body(),
                    "",
                    firstNotBlank(referer, endpointUrl)
            );
            List<HotspotSourceMediaDTO> embeddedMedia = HotspotFeedHtmlMediaExtractor.extract(
                    rawContent + "\n" + rawDescription,
                    referer,
                    endpointUrl
            );
            String link = normalizeLink(entryLink(entry), referer, endpointUrl);
            String image = firstImage(
                    rawContent,
                    rawDescription,
                    entry.getEnclosures(),
                    embeddedMedia,
                    referer,
                    endpointUrl
            );
            String publishedAt = instant(entry.getPublishedDate());
            String updatedAt = instant(entry.getUpdatedDate());
            List<HotspotSourceAuthorDTO> authors = entryAuthors(entry, referer, endpointUrl);
            List<HotspotSourceMediaDTO> media = entryMedia(
                    image,
                    entry.getEnclosures(),
                    embeddedMedia,
                    referer,
                    endpointUrl
            );
            String author = authors.stream()
                    .map(HotspotSourceAuthorDTO::name)
                    .filter(value -> !JsonPayloads.valueOrEmpty(value).isBlank())
                    .findFirst()
                    .orElse("");
            String description = summary(firstNotBlank(rawDescription, rawContent, title));
            String externalId = firstNotBlank(entry.getUri(), link);
            HotspotFetchedItem item = HotspotFetchedItem.sourceItem(
                    title,
                    source,
                    link,
                    image,
                    0D,
                    description,
                    firstNotBlank(publishedAt, updatedAt),
                    externalId,
                    0,
                    "",
                    "{}",
                    author,
                    "",
                    HotspotPayloadDigest.shortSha256(String.join(
                            "\n",
                            title,
                            link,
                            externalId,
                            publishedAt,
                            updatedAt,
                            contentSource
                    ))
            ).withSourceMetadata(authors, media)
                    .withContent(content.format(), content.body(), updatedAt)
                    .withContentSource(feedContent.source());
            result.add(item);
        }
        return result;
    }

    private static List<HotspotFetchedItem> legacyItems(
            String xml,
            String source,
            String referer,
            String endpointUrl,
            int limit
    ) {
        try {
            return HotspotFeedParser.parseLegacy(xml, source, referer, endpointUrl, limit);
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private static List<HotspotFetchedItem> enrichWithLegacy(
            List<HotspotFetchedItem> romeItems,
            List<HotspotFetchedItem> legacyItems
    ) {
        if (legacyItems == null || legacyItems.isEmpty()) {
            return romeItems;
        }
        Map<String, HotspotFetchedItem> legacyByIdentity = new LinkedHashMap<>();
        for (HotspotFetchedItem item : legacyItems) {
            identityKeys(item).forEach(key -> legacyByIdentity.putIfAbsent(key, item));
        }
        ArrayList<HotspotFetchedItem> result = new ArrayList<>(romeItems.size());
        for (HotspotFetchedItem item : romeItems) {
            HotspotFetchedItem legacy = null;
            for (String key : identityKeys(item)) {
                legacy = legacyByIdentity.get(key);
                if (legacy != null) {
                    break;
                }
            }
            result.add(legacy == null ? item : merge(item, legacy));
        }
        return result;
    }

    private static HotspotFetchedItem merge(HotspotFetchedItem rome, HotspotFetchedItem legacy) {
        String contentBody = firstNotBlank(legacy.contentBody(), rome.contentBody());
        String contentFormat = contentBody.isBlank()
                ? HotspotFetchedItem.CONTENT_FORMAT_NONE
                : firstNotBlank(legacy.contentFormat(), rome.contentFormat());
        String imageUrl = firstNotBlank(legacy.imageUrl(), rome.imageUrl());
        HotspotFetchedItem merged = new HotspotFetchedItem(
                firstNotBlank(rome.title(), legacy.title()),
                firstNotBlank(rome.source(), legacy.source()),
                firstNotBlank(legacy.url(), rome.url()),
                firstNotBlank(legacy.canonicalUrl(), rome.canonicalUrl()),
                firstNotBlank(legacy.finalUrl(), rome.finalUrl()),
                firstNotBlank(legacy.clickUrl(), rome.clickUrl()),
                imageUrl,
                firstNotBlank(legacy.coverSource(), rome.coverSource()),
                Math.max(legacy.coverConfidence(), rome.coverConfidence()),
                firstNotBlank(legacy.coverFallbackReason(), rome.coverFallbackReason()),
                Math.max(legacy.hot(), rome.hot()),
                Math.max(legacy.rawHeatValue(), rome.rawHeatValue()),
                firstNotBlank(legacy.heatSignalType(), rome.heatSignalType()),
                Math.max(legacy.heatConfidence(), rome.heatConfidence()),
                firstNotBlank(legacy.description(), rome.description()),
                firstNotBlank(legacy.publishedAt(), rome.publishedAt()),
                firstNotBlank(legacy.publishedAtRawText(), rome.publishedAtRawText()),
                firstNotBlank(legacy.publishedAtSource(), rome.publishedAtSource()),
                firstNotBlank(legacy.publishedAtPrecision(), rome.publishedAtPrecision()),
                Math.max(legacy.publishedAtConfidence(), rome.publishedAtConfidence()),
                firstNotBlank(legacy.externalId(), rome.externalId()),
                Math.max(legacy.rankNo(), rome.rankNo()),
                Math.max(legacy.rankConfidence(), rome.rankConfidence()),
                firstNotBlank(legacy.rawHeatText(), rome.rawHeatText()),
                firstNotBlank(legacy.metricType(), rome.metricType()),
                firstNotBlank(legacy.metricUnit(), rome.metricUnit()),
                Math.max(legacy.metricConfidence(), rome.metricConfidence()),
                richerJson(legacy.metricJson(), rome.metricJson()),
                firstNotBlank(rome.author(), legacy.author()),
                firstNotBlank(legacy.mobileUrl(), rome.mobileUrl()),
                richerJson(legacy.extractPathJson(), rome.extractPathJson()),
                richerJson(legacy.fieldCoverageJson(), rome.fieldCoverageJson()),
                firstNotBlank(legacy.rawPayloadDigest(), rome.rawPayloadDigest()),
                contentFormat,
                contentBody,
                firstNotBlank(legacy.sourceUpdatedAt(), rome.sourceUpdatedAt())
        );
        return merged.withSourceMetadata(
                joined(rome.authors(), legacy.authors()),
                joinedMedia(imageUrl, rome.media(), legacy.media())
        );
    }

    private static List<String> identityKeys(HotspotFetchedItem item) {
        if (item == null) {
            return List.of();
        }
        ArrayList<String> keys = new ArrayList<>();
        addIdentity(keys, "id:", item.externalId());
        addIdentity(keys, "url:", item.url());
        addIdentity(keys, "title:", item.title());
        return keys;
    }

    private static void addIdentity(List<String> keys, String prefix, String value) {
        String clean = JsonPayloads.valueOrEmpty(value).strip().toLowerCase(Locale.ROOT);
        if (!clean.isBlank()) {
            keys.add(prefix + clean);
        }
    }

    private static String entryLink(SyndEntry entry) {
        String direct = JsonPayloads.valueOrEmpty(entry.getLink()).strip();
        if (!direct.isBlank()) {
            return direct;
        }
        if (entry.getLinks() != null) {
            String fallback = "";
            for (SyndLink link : entry.getLinks()) {
                if (link == null || JsonPayloads.valueOrEmpty(link.getHref()).isBlank()) {
                    continue;
                }
                if (fallback.isBlank()) {
                    fallback = link.getHref();
                }
                String rel = JsonPayloads.valueOrEmpty(link.getRel()).toLowerCase(Locale.ROOT);
                String type = JsonPayloads.valueOrEmpty(link.getType()).toLowerCase(Locale.ROOT);
                if (("alternate".equals(rel) || rel.isBlank()) && (type.isBlank() || type.contains("html"))) {
                    return link.getHref();
                }
            }
            if (!fallback.isBlank()) {
                return fallback;
            }
        }
        return entry.getUri();
    }

    private static List<HotspotSourceAuthorDTO> entryAuthors(
            SyndEntry entry,
            String referer,
            String endpointUrl
    ) {
        Map<String, HotspotSourceAuthorDTO> authors = new LinkedHashMap<>();
        if (entry.getAuthors() != null) {
            for (SyndPerson person : entry.getAuthors()) {
                if (person == null) {
                    continue;
                }
                HotspotSourceAuthorDTO author = new HotspotSourceAuthorDTO(
                        JsonPayloads.valueOrEmpty(person.getName()).strip(),
                        HotspotUrlNormalizer.normalize(person.getUri(), referer, endpointUrl),
                        ""
                );
                addAuthor(authors, author);
            }
        }
        addAuthor(authors, new HotspotSourceAuthorDTO(
                JsonPayloads.valueOrEmpty(entry.getAuthor()).strip(),
                "",
                ""
        ));
        return List.copyOf(authors.values());
    }

    private static void addAuthor(
            Map<String, HotspotSourceAuthorDTO> result,
            HotspotSourceAuthorDTO author
    ) {
        if (author == null || (author.name().isBlank() && author.url().isBlank())) {
            return;
        }
        result.putIfAbsent(author.name() + "\n" + author.url(), author);
    }

    private static List<HotspotSourceMediaDTO> entryMedia(
            String primaryImage,
            List<SyndEnclosure> enclosures,
            List<HotspotSourceMediaDTO> embeddedMedia,
            String referer,
            String endpointUrl
    ) {
        Map<String, HotspotSourceMediaDTO> media = new LinkedHashMap<>();
        addMedia(media, new HotspotSourceMediaDTO(
                "image",
                primaryImage,
                "feed_cover",
                "",
                "",
                0L,
                0L,
                0,
                0
        ));
        if (enclosures != null) {
            for (SyndEnclosure enclosure : enclosures) {
                if (enclosure == null) {
                    continue;
                }
                String mimeType = JsonPayloads.valueOrEmpty(enclosure.getType()).strip();
                String url = HotspotUrlNormalizer.normalize(
                        enclosure.getUrl(),
                        referer,
                        endpointUrl
                );
                addMedia(media, new HotspotSourceMediaDTO(
                        mediaType(mimeType),
                        url,
                        "feed_enclosure",
                        mimeType,
                        "",
                        Math.max(0L, enclosure.getLength()),
                        0L,
                        0,
                        0
                ));
            }
        }
        if (embeddedMedia != null) {
            embeddedMedia.forEach(item -> addMedia(media, item));
        }
        return List.copyOf(media.values());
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

    private static String mediaType(String mimeType) {
        String mime = JsonPayloads.valueOrEmpty(mimeType).toLowerCase(Locale.ROOT);
        if (mime.startsWith("image/")) {
            return "image";
        }
        if (mime.startsWith("video/")) {
            return "video";
        }
        if (mime.startsWith("audio/")) {
            return "audio";
        }
        return "file";
    }

    private static String firstContent(List<SyndContent> contents) {
        if (contents == null) {
            return "";
        }
        for (SyndContent content : contents) {
            String value = contentValue(content);
            if (!value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private static String contentValue(SyndContent content) {
        return content == null ? "" : JsonPayloads.valueOrEmpty(content.getValue());
    }

    private static String firstImage(
            String rawContent,
            String rawDescription,
            List<SyndEnclosure> enclosures,
            List<HotspotSourceMediaDTO> embeddedMedia,
            String referer,
            String endpointUrl
    ) {
        String htmlCandidate = firstNotBlank(
                HotspotImageCandidateExtractor.firstImageCandidate(rawContent),
                HotspotImageCandidateExtractor.firstImageCandidate(rawDescription)
        );
        if (HotspotFeedHtmlMediaExtractor.isAudioOrVideoUrl(htmlCandidate)) {
            htmlCandidate = "";
        }
        String candidate = firstNotBlank(
                htmlCandidate,
                imageEnclosure(enclosures),
                embeddedImage(embeddedMedia)
        );
        return HotspotUrlNormalizer.normalize(candidate, referer, endpointUrl);
    }

    private static String embeddedImage(List<HotspotSourceMediaDTO> media) {
        if (media == null) {
            return "";
        }
        return media.stream()
                .filter(item -> item != null && "image".equals(item.type()))
                .map(HotspotSourceMediaDTO::sourceUrl)
                .filter(value -> !JsonPayloads.valueOrEmpty(value).isBlank())
                .findFirst()
                .orElse("");
    }

    private static String imageEnclosure(List<SyndEnclosure> enclosures) {
        if (enclosures == null) {
            return "";
        }
        for (SyndEnclosure enclosure : enclosures) {
            if (enclosure == null) {
                continue;
            }
            String type = JsonPayloads.valueOrEmpty(enclosure.getType()).toLowerCase(Locale.ROOT);
            String url = JsonPayloads.valueOrEmpty(enclosure.getUrl()).strip();
            if (!url.isBlank() && (type.startsWith("image/") || looksLikeImage(url))) {
                return url;
            }
        }
        return "";
    }

    private static boolean looksLikeImage(String value) {
        String text = JsonPayloads.valueOrEmpty(value).toLowerCase(Locale.ROOT);
        int query = text.indexOf('?');
        String path = query < 0 ? text : text.substring(0, query);
        return path.endsWith(".jpg")
                || path.endsWith(".jpeg")
                || path.endsWith(".png")
                || path.endsWith(".webp")
                || path.endsWith(".gif");
    }

    private static String normalizeLink(String value, String referer, String endpointUrl) {
        return HotspotUrlNormalizer.normalize(value, referer, endpointUrl);
    }

    private static String summary(String value) {
        String clean = HotspotTextSanitizer.cleanHtmlText(value);
        return clean.length() <= SUMMARY_MAX_LENGTH
                ? clean
                : clean.substring(0, SUMMARY_MAX_LENGTH).strip();
    }

    private static String instant(Date value) {
        return value == null ? "" : Instant.ofEpochMilli(value.getTime()).toString();
    }

    private static String richerJson(String first, String second) {
        String left = JsonPayloads.blankDefault(first, "{}");
        String right = JsonPayloads.blankDefault(second, "{}");
        return left.length() >= right.length() ? left : right;
    }

    private static <T> List<T> joined(List<T> first, List<T> second) {
        ArrayList<T> result = new ArrayList<>();
        if (first != null) {
            result.addAll(first);
        }
        if (second != null) {
            result.addAll(second);
        }
        return result;
    }

    private static List<HotspotSourceMediaDTO> joinedMedia(
            String primaryImage,
            List<HotspotSourceMediaDTO> first,
            List<HotspotSourceMediaDTO> second
    ) {
        Map<String, HotspotSourceMediaDTO> result = new LinkedHashMap<>();
        addMedia(result, new HotspotSourceMediaDTO(
                "image",
                primaryImage,
                "feed_cover",
                "",
                "",
                0L,
                0L,
                0,
                0
        ));
        if (first != null) {
            first.forEach(media -> addMedia(result, media));
        }
        if (second != null) {
            second.forEach(media -> addMedia(result, media));
        }
        return List.copyOf(result.values());
    }

    private static void rejectHtmlOrDoctype(String value) {
        String text = JsonPayloads.valueOrEmpty(value)
                .replaceFirst("^\\uFEFF", "")
                .stripLeading()
                .toLowerCase(Locale.ROOT);
        if (text.startsWith("<!doctype") || text.startsWith("<html")) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_PARSE_FAILED);
        }
    }

    private static String normalizeEncodingDeclaration(String value) {
        return XML_ENCODING_DECLARATION_PATTERN
                .matcher(JsonPayloads.valueOrEmpty(value))
                .replaceFirst("$1UTF-8$3");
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
