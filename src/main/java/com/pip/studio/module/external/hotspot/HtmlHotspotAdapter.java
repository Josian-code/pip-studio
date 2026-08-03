package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotChannelBlockedStageEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * 公开 HTML 榜单热点 adapter，负责配置化 HTML 来源的独立解析。
 */
class HtmlHotspotAdapter {

    /**
     * 需要尝试从相对地址归一为绝对地址的属性。
     */
    private static final Set<String> URL_ATTRIBUTES = Set.of(
            "href", "src", "data-src", "data-original", "data-lazy-src", "data-lazy", "data-url", "data-image", "poster"
    );
    private final BiFunction<String, String, String> bodyLoader;
    private final Function<HotspotConfiguredRequest, String> requestLoader;

    private HtmlHotspotAdapter(BiFunction<String, String, String> bodyLoader) {
        this.bodyLoader = bodyLoader;
        this.requestLoader = null;
    }

    private HtmlHotspotAdapter(Function<HotspotConfiguredRequest, String> requestLoader) {
        this.bodyLoader = null;
        this.requestLoader = requestLoader;
    }

    /**
     * 创建自包含 HTML adapter，用于配置化 HTML 解析和测试。
     *
     * @param bodyLoader 响应体加载函数
     * @return HTML adapter
     */
    public static HtmlHotspotAdapter withBodyLoader(BiFunction<String, String, String> bodyLoader) {
        return new HtmlHotspotAdapter(bodyLoader);
    }

    /**
     * 创建自包含 HTML adapter，用于需要公开 Header 的配置化 HTML 来源。
     *
     * @param requestLoader 响应体加载函数
     * @return HTML adapter
     */
    public static HtmlHotspotAdapter withRequestLoader(Function<HotspotConfiguredRequest, String> requestLoader) {
        return new HtmlHotspotAdapter(requestLoader);
    }

    public HotspotFetchResult fetch(HotspotFetchChannelDTO channel, int limit) {
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
        HtmlConfig config = htmlConfig(safeChannel);
        if (config.endpointUrl().isBlank()) {
            return HotspotFetchResult.success(safeChannel, List.of(), HotspotChannelBlockedStageEnum.DISCOVER_URL.getValue(), true);
        }
        HotspotConfiguredRequest request = config.request();
        String body = JsonPayloads.valueOrEmpty(requestLoader == null
                ? bodyLoader.apply(config.endpointUrl(), config.referer())
                : requestLoader.apply(request));
        if (body.strip().isBlank()) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED);
        }
        Document document = Jsoup.parse(body, config.endpointUrl());
        HtmlConfig effectiveConfig = resolvedConfig(document, config);
        List<HotspotFetchedItem> items = parseConfiguredHtml(document, effectiveConfig, Math.max(0, limit));
        boolean partial = effectiveConfig.itemSelector().isBlank() || items.isEmpty();
        return new HotspotFetchResult(
                safeChannel.sourceKey(),
                effectiveConfig.sourceName(),
                Instant.now().toString(),
                items,
                partial,
                false,
                partial ? HotspotChannelBlockedStageEnum.PARSE.getValue() : "",
                "",
                "",
                "",
                diagnosticJson(
                        effectiveConfig,
                        items.size(),
                        partial ? "empty_selector_result" : ""
                )
        );
    }

    private HtmlConfig htmlConfig(HotspotFetchChannelDTO channel) {
        JsonNode config = JsonPayloads.parseJson(channel.rawConfigJson());
        long nowMillis = Instant.now().toEpochMilli();
        String endpointUrl = HotspotEndpointUrlRenderer.renderEndpointUrl(
                HotspotConfiguredEndpointResolver.resolveHtmlEndpointUrl(config),
                config,
                nowMillis
        );
        HotspotSourceConfigContext sourceContext = HotspotSourceConfigContext.from(channel, config, endpointUrl);
        return new HtmlConfig(
                config,
                endpointUrl,
                sourceContext.sourceName(),
                sourceContext.referer(),
                sourceContext,
                JsonPayloads.textField(config, "itemSelector"),
                JsonPayloads.textField(config, "externalIdSelector"),
                JsonPayloads.textField(config, "externalIdAttribute"),
                JsonPayloads.textField(config, "titleSelector"),
                JsonPayloads.textField(config, "urlSelector"),
                JsonPayloads.textField(config, "urlAttribute"),
                JsonPayloads.textField(config, "summarySelector"),
                JsonPayloads.textField(config, "contentSelector"),
                JsonPayloads.textField(config, "contentFormat"),
                JsonPayloads.textField(config, "sourceUpdatedAtSelector"),
                JsonPayloads.textField(config, "sourceUpdatedAtAttribute"),
                JsonPayloads.textField(config, "imageSelector"),
                JsonPayloads.textField(config, "imageAttribute"),
                JsonPayloads.textField(config, "hotSelector"),
                JsonPayloads.textField(config, "publishedAtSelector"),
                JsonPayloads.textField(config, "publishedAtAttribute"),
                JsonPayloads.textField(config, "rankSelector"),
                JsonPayloads.textField(config, "rankAttribute"),
                JsonPayloads.textField(config, "rawHeatTextSelector"),
                JsonPayloads.textField(config, "rawHeatTextAttribute"),
                HotspotConfiguredPayloadReader.stringMapField(config, "metricSelectors", "metric_selectors"),
                JsonPayloads.textField(config, "authorSelector"),
                JsonPayloads.textField(config, "authorAttribute"),
                JsonPayloads.textField(config, "mobileUrlSelector"),
                JsonPayloads.textField(config, "mobileUrlAttribute"),
                HotspotConfiguredRequest.get(
                        endpointUrl,
                        sourceContext.referer(),
                        HotspotConfiguredPayloadReader.stringMapField(config, "headers")
                )
        );
    }

    private HtmlConfig resolvedConfig(Document document, HtmlConfig config) {
        if (!config.itemSelector().isBlank()
                || !config.rawConfig().path("autoSuggestSelectors").asBoolean(false)) {
            return config;
        }
        HtmlSelectorSuggestion suggestion = suggestSelectors(document);
        if (suggestion.itemSelector().isBlank()) {
            return config;
        }
        return new HtmlConfig(
                config.rawConfig(),
                config.endpointUrl(),
                config.sourceName(),
                config.referer(),
                config.sourceContext(),
                suggestion.itemSelector(),
                config.externalIdSelector(),
                config.externalIdAttribute(),
                firstNotBlank(config.titleSelector(), suggestion.titleSelector()),
                firstNotBlank(config.urlSelector(), suggestion.urlSelector()),
                firstNotBlank(config.urlAttribute(), "href"),
                firstNotBlank(config.summarySelector(), suggestion.summarySelector()),
                config.contentSelector(),
                config.contentFormat(),
                config.sourceUpdatedAtSelector(),
                config.sourceUpdatedAtAttribute(),
                firstNotBlank(config.imageSelector(), suggestion.imageSelector()),
                config.imageAttribute(),
                config.hotSelector(),
                firstNotBlank(config.publishedAtSelector(), suggestion.publishedAtSelector()),
                firstNotBlank(config.publishedAtAttribute(), suggestion.publishedAtAttribute()),
                config.rankSelector(),
                config.rankAttribute(),
                config.rawHeatTextSelector(),
                config.rawHeatTextAttribute(),
                config.metricSelectors(),
                config.authorSelector(),
                config.authorAttribute(),
                config.mobileUrlSelector(),
                config.mobileUrlAttribute(),
                config.request()
        );
    }

    private HtmlSelectorSuggestion suggestSelectors(Document document) {
        if (document == null) {
            return HtmlSelectorSuggestion.empty();
        }
        List<String> candidates = List.of(
                "main article",
                "article",
                "main .post",
                ".post",
                "main .entry",
                ".entry",
                "main .item",
                ".item",
                "main li",
                "ol li",
                "ul li"
        );
        HtmlSelectorSuggestion best = HtmlSelectorSuggestion.empty();
        int bestScore = 0;
        for (String candidate : candidates) {
            List<Element> elements = HotspotSelectorCache.select(document, candidate);
            if (elements.size() < 2 || elements.size() > 300) {
                continue;
            }
            LinkedHashSet<String> urls = new LinkedHashSet<>();
            int titled = 0;
            int summaries = 0;
            int images = 0;
            int times = 0;
            for (Element element : elements) {
                Element link = HotspotSelectorCache.selectFirst(element, "a[href]");
                if (link == null) {
                    continue;
                }
                String title = HotspotTextSanitizer.cleanHtmlText(link.text());
                String url = link.absUrl("href");
                if (title.length() < 4 || url.isBlank()) {
                    continue;
                }
                titled++;
                urls.add(url);
                if (HotspotSelectorCache.selectFirst(element, "p") != null) {
                    summaries++;
                }
                if (HotspotSelectorCache.selectFirst(element, "img") != null) {
                    images++;
                }
                if (HotspotSelectorCache.selectFirst(element, "time") != null) {
                    times++;
                }
            }
            if (titled < 2 || urls.size() < 2) {
                continue;
            }
            int score = urls.size() * 20
                    + Math.min(titled, 50)
                    - Math.max(0, elements.size() - titled) * 2
                    + ("article".equals(candidate) || "main article".equals(candidate) ? 20 : 0);
            if (score <= bestScore) {
                continue;
            }
            bestScore = score;
            best = new HtmlSelectorSuggestion(
                    candidate,
                    "a[href]",
                    "a[href]",
                    summaries * 3 >= titled ? "p" : "",
                    images * 3 >= titled ? "img" : "",
                    times * 3 >= titled ? "time" : "",
                    times * 3 >= titled ? "datetime" : ""
            );
        }
        return best;
    }

    private List<HotspotFetchedItem> parseConfiguredHtml(Document document, HtmlConfig config, int limit) {
        String itemSelector = JsonPayloads.valueOrEmpty(config.itemSelector()).strip();
        if (itemSelector.isBlank()) {
            return List.of();
        }
        List<Element> candidates = HotspotSelectorCache.select(document, itemSelector);
        ArrayList<HotspotFetchedItem> result = new ArrayList<>();
        for (Element element : candidates) {
            if (limit > 0 && result.size() >= limit) {
                break;
            }
            String title = HotspotTextSanitizer.cleanHtmlText(selectedText(element, config.titleSelector()));
            if (title.isBlank()) {
                continue;
            }
            double rawHeatValue = JsonPayloads.valueOrEmpty(config.hotSelector()).strip().isBlank()
                    ? 0D
                    : HotspotMetricTextParser.firstNumber(selectedText(element, config.hotSelector()));
            int rankNo = configuredHtmlRankNo(element, config, result.size() + 1);
            int rankWindow = limit > 0
                    ? Math.max(limit - result.size(), 1)
                    : Math.max(candidates.size(), 1);
            HeatSignal heatSignal = heatSignal(rawHeatValue, rankNo, rankWindow * 5D);
            String publishedAt = selectedValue(element, config.publishedAtSelector(), config.publishedAtAttribute());
            String summary = HotspotTextSanitizer.summary(selectedText(element, config.summarySelector()), 0);
            if (summary.isBlank()) {
                summary = title;
            }
            String rawHeatText = firstNotBlank(
                    configuredHtmlRawHeatText(element, config),
                    selectedText(element, config.hotSelector())
            );
            String url = configuredHtmlUrl(element, config);
            String imageUrl = configuredHtmlImageUrl(element, config);
            HotspotImageCandidateExtractor.CoverEvidence coverEvidence = HotspotImageCandidateExtractor.coverEvidence(imageUrl, "platform_cover");
            String fetchedAt = Instant.now().toString();
            HotspotPublishedAtParser.PublishedAtEvidence publishedAtEvidence = HotspotPublishedAtParser.parsePublishedAtEvidence(
                    publishedAt,
                    config.sourceContext().sourceTimezone(),
                    fetchedAt
            );
            String externalId = selectedValue(element, config.externalIdSelector(), config.externalIdAttribute());
            String metricJson = configuredHtmlMetricJson(element, config);
            String author = HotspotTextSanitizer.cleanHtmlText(selectedOptionalValue(
                    element,
                    config.authorSelector(),
                    config.authorAttribute()
            ));
            Element contentElement = selectedElement(element, config.contentSelector());
            String rawContent = config.contentSelector().isBlank() || contentElement == null
                    ? ""
                    : contentElement.html();
            HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeConfiguredBody(
                    rawContent,
                    config.contentFormat(),
                    firstNotBlank(url, config.referer(), config.endpointUrl()),
                    title,
                    summary,
                    author,
                    coverEvidence.coverUrl()
            );
            String sourceUpdatedAt = HotspotPublishedAtParser.parsePublishedAt(selectedValue(
                    element,
                    config.sourceUpdatedAtSelector(),
                    config.sourceUpdatedAtAttribute()
            ));
            result.add(new HotspotFetchedItem(
                    title,
                    config.sourceName(),
                    url,
                    url,
                    "",
                    url,
                    coverEvidence.coverUrl(),
                    coverEvidence.coverSource(),
                    coverEvidence.coverConfidence(),
                    coverEvidence.coverFallbackReason(),
                    heatSignal.hot(),
                    heatSignal.rawHeatValue(),
                    heatSignal.type(),
                    heatSignal.confidence(),
                    summary,
                    publishedAtEvidence.publishedAt(),
                    publishedAt,
                    publishedAt.isBlank() ? "" : "html:publishedAtSelector",
                    publishedAtEvidence.precision(),
                    publishedAtEvidence.confidence(),
                    externalId,
                    rankNo,
                    rankNo > 0 ? 1D : 0D,
                    rawHeatText,
                    metricType(rawHeatText, metricJson, rawHeatValue),
                    "",
                    metricConfidence(rawHeatValue, metricJson),
                    metricJson,
                    author,
                    HotspotUrlNormalizer.normalize(
                            selectedAttribute(element, config.mobileUrlSelector(), JsonPayloads.blankDefault(config.mobileUrlAttribute(), "href")),
                            config.referer(),
                            config.endpointUrl()
                    ),
                    "{}",
                    "{}",
                    HotspotPayloadDigest.shortSha256(element.outerHtml()),
                    HotspotFetchedItem.CONTENT_FORMAT_NONE,
                    "",
                    ""
            ).withContent(content.format(), content.body(), sourceUpdatedAt));
        }
        return result;
    }

    private HeatSignal heatSignal(double rawHeatValue, int rankNo, double rankFallbackHot) {
        if (rawHeatValue > 0D) {
            return new HeatSignal(rawHeatValue, rawHeatValue, HotspotFetchedItem.HEAT_SIGNAL_REAL_METRIC, 1.0D);
        }
        if (rankNo > 0) {
            return new HeatSignal(Math.max(rankFallbackHot, 1D), 0D, HotspotFetchedItem.HEAT_SIGNAL_RANK_FALLBACK, 0.35D);
        }
        return new HeatSignal(0D, 0D, HotspotFetchedItem.HEAT_SIGNAL_MISSING_METRIC, 0D);
    }

    private String diagnosticJson(HtmlConfig config, int parsedItemCount, String emptyReason) {
        ObjectNode diagnostic = JsonPayloads.objectNode();
        diagnostic.put("parsedItemCount", Math.max(parsedItemCount, 0));
        diagnostic.put("emptyReason", JsonPayloads.valueOrEmpty(emptyReason).strip());
        diagnostic.put("resolvedItemSelector", config.itemSelector());
        diagnostic.put("resolvedTitleSelector", config.titleSelector());
        diagnostic.put("resolvedUrlSelector", config.urlSelector());
        diagnostic.put("resolvedUrlAttribute", JsonPayloads.blankDefault(config.urlAttribute(), "href"));
        diagnostic.put("resolvedSummarySelector", config.summarySelector());
        diagnostic.put("resolvedPublishedAtSelector", config.publishedAtSelector());
        diagnostic.put("resolvedPublishedAtAttribute", config.publishedAtAttribute());
        diagnostic.put("resolvedImageSelector", config.imageSelector());
        diagnostic.put("resolvedImageAttribute", config.imageAttribute());
        diagnostic.put(
                "autoSuggested",
                config.rawConfig().path("autoSuggestSelectors").asBoolean(false)
        );
        return JsonPayloads.toJsonString(diagnostic);
    }

    private String configuredHtmlUrl(Element element, HtmlConfig config) {
        return HotspotUrlNormalizer.normalize(
                selectedAttribute(element, config.urlSelector(), JsonPayloads.blankDefault(config.urlAttribute(), "href")),
                config.referer(),
                config.endpointUrl()
        );
    }

    private String configuredHtmlImageUrl(Element element, HtmlConfig config) {
        String imageAttribute = JsonPayloads.valueOrEmpty(config.imageAttribute()).strip();
        if (!imageAttribute.isBlank()) {
            return HotspotUrlNormalizer.normalize(
                    selectedAttribute(element, config.imageSelector(), imageAttribute),
                    config.referer(),
                    config.endpointUrl()
            );
        }
        return HotspotUrlNormalizer.normalize(
                HotspotImageCandidateExtractor.imageUrlFromElement(selectedElement(element, config.imageSelector())),
                config.referer(),
                config.endpointUrl()
        );
    }

    private int configuredHtmlRankNo(Element element, HtmlConfig config, int fallbackRank) {
        double rank = HotspotMetricTextParser.firstNumber(selectedValue(element, config.rankSelector(), config.rankAttribute()));
        if (rank <= 0D) {
            return Math.max(fallbackRank, 1);
        }
        return Math.max((int) Math.round(rank), 1);
    }

    private String configuredHtmlRawHeatText(Element element, HtmlConfig config) {
        if (JsonPayloads.valueOrEmpty(config.rawHeatTextSelector()).isBlank()
                && JsonPayloads.valueOrEmpty(config.rawHeatTextAttribute()).isBlank()) {
            return "";
        }
        return selectedValue(element, config.rawHeatTextSelector(), config.rawHeatTextAttribute());
    }

    private String configuredHtmlMetricJson(Element element, HtmlConfig config) {
        if (config.metricSelectors().isEmpty()) {
            ObjectNode fallback = JsonPayloads.objectNode();
            String hotValue = HotspotTextSanitizer.cleanHtmlText(selectedText(element, config.hotSelector()));
            if (!hotValue.isBlank()) {
                if (!HotspotMetricTextParser.putNumberMetricText(fallback, "hot", hotValue)) {
                    fallback.put("hot", hotValue);
                }
            }
            return JsonPayloads.toJsonString(fallback);
        }
        ObjectNode result = JsonPayloads.objectNode();
        config.metricSelectors().forEach((name, selector) -> {
            String value = HotspotTextSanitizer.cleanHtmlText(selectedText(element, selector));
            if (value.isBlank()) {
                return;
            }
            if (HotspotMetricTextParser.shouldParseTextNumberMetric(name, value)
                    && HotspotMetricTextParser.putNumberMetricText(result, name, value)) {
                return;
            }
            result.put(name, value);
        });
        return JsonPayloads.toJsonString(result);
    }

    private String metricType(String rawHeatText, String metricJson, double rawHeatValue) {
        if (rawHeatValue > 0D || !JsonPayloads.valueOrEmpty(rawHeatText).isBlank() || hasMetricJson(metricJson)) {
            return "unknownMetric";
        }
        return HotspotFetchedItem.METRIC_TYPE_UNKNOWN;
    }

    private double metricConfidence(double rawHeatValue, String metricJson) {
        return rawHeatValue > 0D || hasMetricJson(metricJson) ? 1D : 0D;
    }

    private boolean hasMetricJson(String metricJson) {
        String text = JsonPayloads.valueOrEmpty(metricJson).strip();
        return !text.isBlank() && !"{}".equals(text);
    }

    private String selectedText(Element root, String selector) {
        Element selected = selectedElement(root, selector);
        return selected == null ? "" : selected.text();
    }

    private String selectedValue(Element root, String selector, String attribute) {
        String cleanAttribute = JsonPayloads.valueOrEmpty(attribute).strip();
        if (cleanAttribute.isBlank()) {
            return selectedText(root, selector);
        }
        return selectedAttribute(root, selector, cleanAttribute);
    }

    private String selectedOptionalValue(Element root, String selector, String attribute) {
        if (JsonPayloads.valueOrEmpty(selector).strip().isBlank()
                && JsonPayloads.valueOrEmpty(attribute).strip().isBlank()) {
            return "";
        }
        return selectedValue(root, selector, attribute);
    }

    private String selectedAttribute(Element root, String selector, String attribute) {
        Element selected = selectedElement(root, selector);
        if (selected == null) {
            return "";
        }
        String cleanAttribute = JsonPayloads.valueOrEmpty(attribute).strip();
        if ("data".equalsIgnoreCase(cleanAttribute)) {
            return JsonPayloads.valueOrEmpty(selected.data()).strip();
        }
        if ("html".equalsIgnoreCase(cleanAttribute)) {
            return JsonPayloads.valueOrEmpty(selected.html()).strip();
        }
        String imageAttributeValue = HotspotImageCandidateExtractor.selectedImageAttributeValue(selected, cleanAttribute);
        if (!imageAttributeValue.isBlank()) {
            return imageAttributeValue;
        }
        if (URL_ATTRIBUTES.contains(cleanAttribute)) {
            String absolute = selected.absUrl(cleanAttribute);
            if (!absolute.isBlank()) {
                return absolute;
            }
        }
        return JsonPayloads.valueOrEmpty(selected.attr(cleanAttribute)).strip();
    }

    private Element selectedElement(Element root, String selector) {
        if (root == null) {
            return null;
        }
        String cleanSelector = JsonPayloads.valueOrEmpty(selector).strip();
        return cleanSelector.isBlank() ? root : HotspotSelectorCache.selectFirst(root, cleanSelector);
    }

    private String firstNotBlank(String... values) {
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

    private record HtmlConfig(
            JsonNode rawConfig,
            String endpointUrl,
            String sourceName,
            String referer,
            HotspotSourceConfigContext sourceContext,
            String itemSelector,
            String externalIdSelector,
            String externalIdAttribute,
            String titleSelector,
            String urlSelector,
            String urlAttribute,
            String summarySelector,
            String contentSelector,
            String contentFormat,
            String sourceUpdatedAtSelector,
            String sourceUpdatedAtAttribute,
            String imageSelector,
            String imageAttribute,
            String hotSelector,
            String publishedAtSelector,
            String publishedAtAttribute,
            String rankSelector,
            String rankAttribute,
            String rawHeatTextSelector,
            String rawHeatTextAttribute,
            Map<String, String> metricSelectors,
            String authorSelector,
            String authorAttribute,
            String mobileUrlSelector,
            String mobileUrlAttribute,
            HotspotConfiguredRequest request
    ) {
    }

    private record HeatSignal(double hot, double rawHeatValue, String type, double confidence) {
    }

    private record HtmlSelectorSuggestion(
            String itemSelector,
            String titleSelector,
            String urlSelector,
            String summarySelector,
            String imageSelector,
            String publishedAtSelector,
            String publishedAtAttribute
    ) {

        private static HtmlSelectorSuggestion empty() {
            return new HtmlSelectorSuggestion("", "", "", "", "", "", "");
        }
    }
}
