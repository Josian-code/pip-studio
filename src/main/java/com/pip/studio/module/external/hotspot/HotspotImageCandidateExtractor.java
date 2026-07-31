package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 热点外部来源图片候选提取器，统一 Feed 摘要和 HTML 榜单的封面图识别策略。
 */
final class HotspotImageCandidateExtractor {

    /**
     * HTML 图片常见 URL 属性，覆盖公开媒体站点的懒加载写法。
     */
    private static final List<String> HTML_IMAGE_URL_ATTRIBUTES = List.of(
            "src", "data-src", "data-original", "data-lazy-src", "data-lazy", "data-url", "data-image", "poster"
    );
    /**
     * HTML 响应式图片常见候选集属性。
     */
    private static final List<String> HTML_IMAGE_SRCSET_ATTRIBUTES = List.of("srcset", "data-srcset");
    /**
     * HTML 图片地址兜底匹配规则，用于容错不完整 HTML 片段。
     */
    private static final Pattern IMAGE_PATTERN = Pattern.compile("(?is)<img\\b[^>]*(?:src|data-src)\\s*=\\s*([\"'])(.*?)\\1");
    /**
     * srcset 候选分隔符。只把逗号后出现空白或新 URL 起始符的场景视为候选边界，
     * 避免把图片处理参数中的逗号（例如 OSS x-oss-process）误拆成独立地址。
     */
    private static final Pattern SRCSET_CANDIDATE_SEPARATOR_PATTERN = Pattern.compile(
            ",(?=\\s+|\\s*(?:https?://|//|/|\\.{1,2}/))",
            Pattern.CASE_INSENSITIVE
    );
    /**
     * 封面来源固定质量策略，所有公开 adapter 和 enrichment 统一使用。
     */
    private static final Map<String, Double> COVER_CONFIDENCE_POLICY = Map.of(
            "platform_cover", 0.95D,
            "feed_media", 0.85D,
            "og_image_enriched", 0.75D,
            "source_logo", 0.45D,
            "favicon", 0.35D,
            "placeholder", 0.1D
    );

    private HotspotImageCandidateExtractor() {
    }

    /**
     * 从 HTML 片段中提取第一张图片候选地址。
     *
     * @param rawHtml HTML 片段
     * @return 图片候选地址，未找到返回空字符串
     */
    public static String firstImageCandidate(String rawHtml) {
        String html = JsonPayloads.valueOrEmpty(rawHtml);
        Element image = Jsoup.parseBodyFragment(html).selectFirst("img, picture source, video[poster]");
        if (image != null) {
            String value = imageUrlFromElement(image);
            if (!value.isBlank()) {
                return value;
            }
        }
        var matcher = IMAGE_PATTERN.matcher(html);
        return matcher.find() ? matcher.group(2).strip() : "";
    }

    /**
     * 从 Jsoup 图片元素中按固定优先级提取图片地址。
     *
     * @param image 图片或 source 元素
     * @return 图片地址，未找到返回空字符串
     */
    public static String imageUrlFromElement(Element image) {
        if (image == null) {
            return "";
        }
        for (String attribute : HTML_IMAGE_URL_ATTRIBUTES) {
            String value = selectedImageAttributeValue(image, attribute);
            if (!value.isBlank()) {
                return value;
            }
        }
        for (String attribute : HTML_IMAGE_SRCSET_ATTRIBUTES) {
            String value = selectedImageAttributeValue(image, attribute);
            if (!value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    /**
     * 读取图片相关属性。普通 URL 属性优先返回 Jsoup 归一后的绝对地址，srcset 返回最后一个候选 URL。
     *
     * @param element   HTML 元素
     * @param attribute 图片属性名
     * @return 图片属性值，非图片属性或空值返回空字符串
     */
    public static String selectedImageAttributeValue(Element element, String attribute) {
        if (element == null) {
            return "";
        }
        String cleanAttribute = JsonPayloads.valueOrEmpty(attribute).strip();
        if (cleanAttribute.isBlank()) {
            return "";
        }
        if (HTML_IMAGE_SRCSET_ATTRIBUTES.contains(cleanAttribute)) {
            return preferredSrcsetCandidate(element.attr(cleanAttribute));
        }
        if (!HTML_IMAGE_URL_ATTRIBUTES.contains(cleanAttribute)) {
            return "";
        }
        String value = JsonPayloads.valueOrEmpty(element.attr(cleanAttribute)).strip();
        if (value.isBlank()) {
            return "";
        }
        String absolute = element.absUrl(cleanAttribute);
        return absolute.isBlank() ? value : absolute;
    }

    private static String preferredSrcsetCandidate(String srcset) {
        String text = JsonPayloads.valueOrEmpty(srcset).strip();
        if (text.isBlank()) {
            return "";
        }
        String selected = "";
        for (String part : SRCSET_CANDIDATE_SEPARATOR_PATTERN.split(text)) {
            String candidate = JsonPayloads.valueOrEmpty(part).strip();
            if (candidate.isBlank()) {
                continue;
            }
            String url = candidate.split("\\s+")[0].strip();
            if (!url.isBlank()) {
                selected = url;
            }
        }
        return selected;
    }

    /**
     * 按统一策略生成封面证据。缺失封面时不伪造高置信来源。
     *
     * @param coverUrl    封面地址
     * @param coverSource 封面来源
     * @return 封面证据
     */
    public static CoverEvidence coverEvidence(String coverUrl, String coverSource) {
        String cleanUrl = JsonPayloads.valueOrEmpty(coverUrl).strip();
        if (cleanUrl.isBlank()) {
            return new CoverEvidence("", "missing", 0D, "missing_cover");
        }
        String cleanSource = JsonPayloads.valueOrEmpty(coverSource).strip();
        if (cleanSource.isBlank() || !COVER_CONFIDENCE_POLICY.containsKey(cleanSource)) {
            cleanSource = "platform_cover";
        }
        return new CoverEvidence(cleanUrl, cleanSource, COVER_CONFIDENCE_POLICY.get(cleanSource), "");
    }

    /**
     * 封面证据。只表达来源和可信度，不承担图片下载或转存。
     */
    public record CoverEvidence(String coverUrl, String coverSource, double coverConfidence, String coverFallbackReason) {
        public CoverEvidence {
            coverUrl = JsonPayloads.valueOrEmpty(coverUrl).strip();
            coverSource = JsonPayloads.valueOrEmpty(coverSource).strip();
            coverConfidence = Math.max(0D, Math.min(coverConfidence, 1D));
            coverFallbackReason = JsonPayloads.valueOrEmpty(coverFallbackReason).strip();
        }
    }
}
