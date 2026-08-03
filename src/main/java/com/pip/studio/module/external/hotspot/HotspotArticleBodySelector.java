package com.pip.studio.module.external.hotspot;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 通用 HTML 正文容器选择器。
 *
 * <p>这里不识别平台名称，也不维护渠道白名单。正文候选只依据语义标记、正文密度、段落结构、链接占比和重复卡片结构评分，
 * 因此榜单列表页、搜索结果页和推荐流不会因为存在一个 article 标签就被当成正文。</p>
 */
public final class HotspotArticleBodySelector {

    private static final String EXPLICIT_BODY_SELECTOR = String.join(",",
            "article.markdown-body",
            ".markdown-body",
            "[itemprop=articleBody]",
            "[role=article]",
            ".article-body",
            ".article__body",
            ".article_body",
            ".article-content",
            ".article__content",
            ".article_content",
            ".post-content",
            ".post__content",
            ".post_content",
            ".entry-content",
            ".entry__content",
            ".story-body",
            ".story-content",
            ".detail-content",
            ".topic-content",
            ".topic_content",
            ".thread-content",
            ".news-content",
            ".markdown_views",
            "#article-body",
            "#article-content",
            "#article_content",
            "#post-content",
            "#entry-content",
            "#story-body",
            "#story-content",
            "#detail-content",
            "#topic-content",
            "#thread-content",
            "#news-content",
            "#maincontent",
            "#content_views",
            "#alarmtext",
            "[id^=postmessage_]",
            "[id^=postmessage-]",
            "[data-testid*=article-body]",
            "[data-testid*=article-content]",
            "[data-testid*=post-content]"
    );
    private static final String STRUCTURAL_BODY_SELECTOR = String.join(",",
            "article",
            "main",
            "main section:has(p)",
            "main div:has(p)",
            "main section:has(pre)",
            "main div:has(pre)",
            "article section:has(p)",
            "article div:has(p)",
            "article section:has(pre)",
            "article div:has(pre)",
            "body > section:has(p)",
            "body > div:has(p)",
            "body > section:has(pre)",
            "body > div:has(pre)"
    );
    private static final String ALL_BODY_SELECTOR = EXPLICIT_BODY_SELECTOR + "," + STRUCTURAL_BODY_SELECTOR;
    private static final String CONTENT_BLOCK_SELECTOR = String.join(",",
            "p", "li", "pre", "blockquote", "h2", "h3", "h4", "figure", "table", "video", "audio"
    );
    private static final String CONTENT_MEDIA_SELECTOR = "img,video,audio,picture,source";
    private static final String PAGE_CHROME_SELECTOR = String.join(",",
            "script", "style", "nav", "footer", "header", "aside", "noscript", "iframe", "form",
            "button", "input", "select", "textarea", "dialog", "[role=dialog]", "[role=navigation]",
            "[role=menu]", "[role=toolbar]", "[aria-modal=true]",
            "[class~=comment]", "[class*=comment-]", "[class*=comment_]", "[class*=comments]",
            "[id=comment]", "[id^=comment-]", "[id^=comment_]", "[id*=comments]",
            "[class*=reaction]", "[class*=popover]", "[class*=toolbar]",
            "[class*=related]", "[id*=related]", "[class*=recommend]", "[id*=recommend]",
            "[class*=share]", "[id*=share]", "[class*=newsletter]", "[id*=newsletter]",
            "[class*=subscribe]", "[class*=subscription]", "[id*=subscribe]",
            "[class*=advertisement]", "[id*=advertisement]", "[class*=ad-slot]", "[class*=ad_slot]",
            "[class*=sidebar]", "[id*=sidebar]", "[class*=breadcrumb]", "[id*=breadcrumb]",
            "[class*=author-card]", "[class*=author_card]", "[class*=pagination]", "[id*=pagination]",
            "[class*=pager]", "[class*=promo]", "[class*=outbrain]",
            "[class*=login]", "[id*=login]", "[class*=register]", "[id*=register]",
            "[class*=download]", "[id*=download]", "[class*=copyright]", "[id*=copyright]",
            ".article__footer", ".article__bar__wrapper", ".article__directory__wrapper"
    );
    private static final Pattern COLLECTION_TOKEN_PATTERN = Pattern.compile(
            "(?i)(?:^|[-_\\s])(list|listing|lists|feed|feeds|rank|ranking|recommend|related|topic|search|result|results|grid|tabs?)(?:$|[-_\\s])"
    );
    private static final Pattern PAGE_CHROME_IDENTITY_PATTERN = Pattern.compile(
            "(?i)(?:^|[-_\\s])(header|footer|nav|navigation|menu|login|register|download|copyright|breadcrumb|recommend|related|comment|reaction|toolbar|side[-_]?bar|sidebar|pagination|pager|subscribe|subscription|newsletter|advertisement|promo|share)(?:[a-z]+)?(?:$|[-_\\s])"
    );
    private static final int MIN_TEXT_LENGTH = 72;
    private static final int MIN_PARAGRAPH_TEXT_LENGTH = 120;
    private static final int MIN_FOCUSED_BODY_TEXT_LENGTH = 240;
    private static final int MIN_SHORT_PARAGRAPH_BODY_TEXT_LENGTH = 16;

    private HotspotArticleBodySelector() {
    }

    /**
     * 从完整页面或 HTML 片段中选择最可信的正文容器。
     */
    public static Selection select(Document document) {
        if (document == null) {
            return Selection.empty();
        }
        List<Candidate> candidates = new ArrayList<>();
        LinkedHashSet<Element> candidateElements = new LinkedHashSet<>(document.select(ALL_BODY_SELECTOR));
        document.select("[id],[class],[itemprop],[role]").stream()
                .filter(HotspotArticleBodySelector::isSemanticBodyElement)
                .filter(HotspotArticleBodySelector::isDiscoveredSemanticCandidate)
                .forEach(candidateElements::add);
        for (Element element : candidateElements) {
            Candidate candidate = score(element);
            if (candidate != null) {
                candidates.add(candidate);
            }
        }
        boolean collectionPage = looksLikeCollection(document);
        candidates.sort(Comparator.comparingDouble(Candidate::score).reversed());
        Candidate selected = candidates.stream()
                .filter(candidate -> !candidate.collectionLike())
                .filter(candidate -> !collectionPage || focusedBodyCandidate(candidate))
                .findFirst()
                .orElse(null);
        if (selected == null && (!candidates.isEmpty() || collectionPage)) {
            return Selection.rejected();
        }
        if (selected == null) {
            return Selection.empty();
        }
        return new Selection(
                mergedRepeatedIdBody(selected.element()),
                isSemanticBodyElement(selected.element()),
                false
        );
    }

    /**
     * 移除导航、评论、推荐、侧栏和操作控件等页面壳节点，并清除明显的链接卡片集合。
     */
    static void removePageChrome(Element root) {
        if (root != null) {
            removeKnownPageChrome(root);
            removeLinkCollections(root);
        }
    }

    /**
     * 判断页面是否更像榜单、搜索结果或推荐流，而不是单条内容详情。
     */
    public static boolean looksLikeCollection(Document document) {
        if (document == null || document.body() == null) {
            return false;
        }
        Element body = document.body().clone();
        removeKnownPageChrome(body);
        int articleCount = body.select("article").size();
        int anchorCount = body.select("a[href]").size();
        int headingCount = body.select("h1,h2,h3,h4").size();
        int mediaCount = body.select(CONTENT_MEDIA_SELECTOR).size();
        int shortArticleCount = (int) body.select("article").stream()
                .filter(value -> normalizedLength(value.text()) < MIN_PARAGRAPH_TEXT_LENGTH)
                .count();
        int longArticleCount = (int) body.select("article").stream()
                .filter(value -> normalizedLength(value.text()) >= MIN_FOCUSED_BODY_TEXT_LENGTH)
                .count();
        int bodyTextLength = normalizedLength(body.text());
        int linkTextLength = body.select("a[href]").stream()
                .mapToInt(value -> normalizedLength(value.text()))
                .sum();
        double linkRatio = bodyTextLength == 0 ? 0D : (double) linkTextLength / bodyTextLength;
        int collectionIdentityCount = (int) body.select("*").stream()
                .map(value -> (value.id() + " " + value.className()).replace('_', '-'))
                .filter(identity -> COLLECTION_TOKEN_PATTERN.matcher(identity).find())
                .count();
        boolean semanticCollectionShell = collectionIdentityCount >= 2
                || collectionIdentityCount >= 1
                && body.select("p,pre,blockquote,figure,table,video,audio").isEmpty()
                && bodyTextLength < 1600;
        boolean repeatedArticleCards = articleCount >= 4
                && longArticleCount == 0
                && shortArticleCount >= Math.max(3, articleCount - 1);
        return repeatedArticleCards
                || repeatedCardChildren(body)
                || semanticCollectionShell
                || anchorCount >= 12 && headingCount >= 4 && linkRatio >= 0.42D
                || mediaCount >= 8 && anchorCount >= 8 && headingCount >= 4 && linkRatio >= 0.32D;
    }

    private static void removeKnownPageChrome(Element root) {
        root.select(PAGE_CHROME_SELECTOR).remove();
        for (Element element : new ArrayList<>(root.select("*"))) {
            if (element.parent() == null || isExplicitBodyElement(element)) {
                continue;
            }
            if (PAGE_CHROME_IDENTITY_PATTERN.matcher(element.id() + " " + element.className()).find()) {
                element.remove();
            }
        }
    }

    private static Candidate score(Element element) {
        if (element == null || insidePageChrome(element)) {
            return null;
        }
        Element cleaned = element.clone();
        int originalTextLength = normalizedLength(cleaned.text());
        int noiseTextLength = cleaned.select(PAGE_CHROME_SELECTOR).stream()
                .mapToInt(value -> normalizedLength(value.text()))
                .sum();
        removePageChrome(cleaned);
        int textLength = normalizedLength(cleaned.text());
        int mediaCount = cleaned.select(CONTENT_MEDIA_SELECTOR).size();
        int paragraphCount = cleaned.select("p,pre,blockquote").size();
        boolean shortParagraphBody = paragraphCount > 0
                && textLength >= MIN_SHORT_PARAGRAPH_BODY_TEXT_LENGTH;
        boolean explicitShortBody = isSemanticBodyElement(element)
                && textLength >= MIN_SHORT_PARAGRAPH_BODY_TEXT_LENGTH;
        if (textLength < MIN_TEXT_LENGTH && mediaCount == 0 && !shortParagraphBody && !explicitShortBody) {
            return null;
        }

        int blockCount = cleaned.select(CONTENT_BLOCK_SELECTOR).size();
        int linkCount = cleaned.select("a[href]").size();
        int linkTextLength = cleaned.select("a[href]").stream()
                .mapToInt(link -> normalizedLength(link.text()))
                .sum();
        double linkRatio = textLength == 0 ? 0D : Math.min(1D, (double) linkTextLength / textLength);
        double noiseRatio = originalTextLength == 0
                ? 0D
                : Math.min(1D, (double) noiseTextLength / originalTextLength);
        boolean collectionLike = collectionLike(element, cleaned, textLength, paragraphCount, linkRatio);
        boolean strongCollectionSignal = collectionLike
                && (element.is("main") || repeatedSiblingCount(element) >= 3 || linkRatio >= 0.68D);
        if (strongCollectionSignal) {
            return new Candidate(element, Double.NEGATIVE_INFINITY, textLength, paragraphCount, linkRatio, element.parents().size(), true);
        }
        double score = semanticScore(element)
                + Math.min(130D, textLength / 38D)
                + Math.min(120D, blockCount * 10D)
                + Math.min(40D, mediaCount * 8D)
                + Math.min(70D, paragraphCount * 12D)
                + Math.min(24D, element.parents().size() * 2D)
                - linkRatio * 210D
                - noiseRatio * 110D
                - dominantNestedBodyPenalty(element, textLength);
        if (linkCount >= 6 && linkCount > Math.max(2, blockCount * 2)) {
            score -= 70D;
        }
        if (collectionLike) {
            score -= 180D;
        }
        return new Candidate(element, score, textLength, paragraphCount, linkRatio, element.parents().size(), collectionLike);
    }

    private static boolean collectionLike(
            Element element,
            Element cleaned,
            int textLength,
            int paragraphCount,
            double linkRatio
    ) {
        boolean semanticLongForm = isSemanticBodyElement(element)
                && textLength >= 1200
                && linkRatio < 0.45D;
        if (!isSemanticBodyElement(element) && repeatedSiblingCount(element) >= 3) {
            return true;
        }
        if (repeatedCardChildren(cleaned) && !semanticLongForm) {
            return true;
        }
        String identity = (element.id() + " " + element.className()).replace('_', '-');
        if (!isSemanticBodyElement(element)
                && COLLECTION_TOKEN_PATTERN.matcher(identity).find()
                && paragraphCount < 4
                && textLength < 1200) {
            return true;
        }
        int directCardCount = (int) cleaned.children().stream()
                .filter(HotspotArticleBodySelector::isLinkedCard)
                .count();
        return directCardCount >= 4 && !semanticLongForm
                || linkRatio >= 0.68D && paragraphCount < 3;
    }

    private static boolean repeatedCardChildren(Element element) {
        List<Element> children = element.children();
        if (children.size() < 4) {
            return false;
        }
        int largestGroup = 0;
        int cardCount = 0;
        for (Element child : children) {
            if (!isLinkedCard(child)) {
                continue;
            }
            cardCount++;
            int sameIdentity = (int) children.stream()
                    .filter(sibling -> isLinkedCard(sibling))
                    .filter(sibling -> structuralIdentity(sibling).equals(structuralIdentity(child)))
                    .count();
            largestGroup = Math.max(largestGroup, sameIdentity);
        }
        return cardCount >= 4 && largestGroup >= 4;
    }

    private static boolean isLinkedCard(Element element) {
        int textLength = normalizedLength(element.text());
        int linkCount = element.select("a[href]").size();
        boolean explicitCardContainer = "article".equals(element.tagName())
                || "li".equals(element.tagName());
        boolean genericCardContainer = ("div".equals(element.tagName()) || "section".equals(element.tagName()))
                && (element.select("p,blockquote,figure,img,video,audio").size() > 0 || linkCount >= 2);
        return (explicitCardContainer || genericCardContainer)
                && textLength > 0
                && textLength <= 480
                && linkCount > 0;
    }

    private static boolean focusedBodyCandidate(Candidate candidate) {
        if (isExplicitBodyElement(candidate.element())) {
            return true;
        }
        if (isSemanticBodyElement(candidate.element())
                && candidate.textLength() >= 1200
                && candidate.linkRatio() < 0.45D) {
            return true;
        }
        return candidate.textLength() >= MIN_FOCUSED_BODY_TEXT_LENGTH
                && candidate.paragraphCount() >= 2
                && candidate.linkRatio() < 0.55D;
    }

    private static boolean isDiscoveredSemanticCandidate(Element element) {
        if (element == null || insidePageChrome(element)) {
            return false;
        }
        Element cleaned = element.clone();
        removePageChrome(cleaned);
        int textLength = normalizedLength(cleaned.text());
        int paragraphCount = cleaned.select("p,pre,blockquote").size();
        String identity = (element.id() + " " + element.className())
                .toLowerCase(Locale.ROOT)
                .replace('_', '-');
        return textLength >= MIN_TEXT_LENGTH
                || paragraphCount > 0 && textLength >= MIN_SHORT_PARAGRAPH_BODY_TEXT_LENGTH
                || containsBodyToken(identity) && textLength >= MIN_SHORT_PARAGRAPH_BODY_TEXT_LENGTH;
    }

    /**
     * 少数内容页会错误地给相邻正文块复用同一个 id，例如正文与防御指南分成两个块。
     * 这里只合并同父级、同非空 id、数量有限且链接占比低的正文块，避免扩大到列表或导航区域。
     */
    private static String mergedRepeatedIdBody(Element selected) {
        String id = selected == null ? "" : selected.id().strip();
        Element parent = selected == null ? null : selected.parent();
        if (id.isBlank() || parent == null) {
            return selected == null ? "" : selected.html();
        }
        List<Element> siblings = parent.children().stream()
                .filter(element -> id.equals(element.id()))
                .filter(HotspotArticleBodySelector::mergeableRepeatedIdBody)
                .toList();
        if (siblings.size() < 2 || siblings.size() > 4 || !siblings.contains(selected)) {
            return selected.html();
        }
        StringBuilder html = new StringBuilder();
        html.append("<article class=\"article-body\">");
        for (Element sibling : siblings) {
            html.append("<section>").append(sibling.html()).append("</section>");
        }
        html.append("</article>");
        return html.toString();
    }

    private static boolean mergeableRepeatedIdBody(Element element) {
        if (element == null || insidePageChrome(element)) {
            return false;
        }
        Element cleaned = element.clone();
        removePageChrome(cleaned);
        int textLength = normalizedLength(cleaned.text());
        int mediaCount = cleaned.select(CONTENT_MEDIA_SELECTOR).size();
        if (textLength < MIN_SHORT_PARAGRAPH_BODY_TEXT_LENGTH && mediaCount == 0) {
            return false;
        }
        int linkTextLength = cleaned.select("a[href]").stream()
                .mapToInt(value -> normalizedLength(value.text()))
                .sum();
        return textLength == 0 || (double) linkTextLength / textLength < 0.5D;
    }

    private static int repeatedSiblingCount(Element element) {
        Element parent = element.parent();
        if (parent == null) {
            return 0;
        }
        String identity = structuralIdentity(element);
        return (int) parent.children().stream()
                .filter(sibling -> sibling != element)
                .filter(sibling -> structuralIdentity(sibling).equals(identity))
                .count() + 1;
    }

    private static String structuralIdentity(Element element) {
        String className = element.className().replaceAll("\\d+", "#");
        return element.tagName() + ":" + className;
    }

    private static void removeLinkCollections(Element root) {
        List<Element> elements = new ArrayList<>(root.select("div,section,ul,ol,main,article"));
        elements.sort(Comparator.comparingInt((Element element) -> element.parents().size()).reversed());
        for (Element element : elements) {
            if (element.parent() == null || element.is("body")) {
                continue;
            }
            int textLength = normalizedLength(element.text());
            if (textLength == 0) {
                continue;
            }
            int linkCount = element.select("a[href]").size();
            int paragraphCount = element.select("p,pre,blockquote").size();
            int childCount = element.children().size();
            int linkTextLength = element.select("a[href]").stream()
                    .mapToInt(value -> normalizedLength(value.text()))
                    .sum();
            boolean linkDominated = linkCount >= 5
                    && linkTextLength >= textLength * 0.68D
                    && paragraphCount < 3;
            boolean repeatedCards = childCount >= 5
                    && element.children().stream().filter(HotspotArticleBodySelector::isLinkedCard).count() >= 4
                    && paragraphCount <= childCount;
            if (linkDominated || repeatedCards) {
                element.remove();
            }
        }
    }

    private static double dominantNestedBodyPenalty(Element element, int textLength) {
        if (textLength == 0) {
            return 0D;
        }
        double maximumRatio = 0D;
        for (Element nested : element.select(ALL_BODY_SELECTOR)) {
            if (nested == element || insidePageChrome(nested)) {
                continue;
            }
            Element cleaned = nested.clone();
            removePageChrome(cleaned);
            int nestedLength = normalizedLength(cleaned.text());
            if (nestedLength < MIN_SHORT_PARAGRAPH_BODY_TEXT_LENGTH) {
                continue;
            }
            maximumRatio = Math.max(maximumRatio, Math.min(1D, (double) nestedLength / textLength));
        }
        return maximumRatio < 0.55D ? 0D : 180D + maximumRatio * 160D;
    }

    private static double semanticScore(Element element) {
        String itemProp = element.attr("itemprop");
        String role = element.attr("role");
        String identity = (element.id() + " " + element.className())
                .toLowerCase(Locale.ROOT)
                .replace('_', '-');
        double score = 0D;
        if (isExplicitBodyElement(element)) {
            score += 165D;
        }
        if ("articlebody".equalsIgnoreCase(itemProp)) {
            score += 65D;
        }
        if (element.hasClass("markdown-body")) {
            score += 35D;
        }
        if (containsBodyToken(identity)) {
            score += 165D;
        } else if (containsContentToken(identity)) {
            score += 130D;
        }
        if ("article".equals(element.tagName())) {
            score += 105D;
        }
        if ("article".equalsIgnoreCase(role)) {
            score += 110D;
        }
        return score;
    }

    private static boolean containsBodyToken(String identity) {
        return identity.contains("article-body")
                || identity.contains("content-body")
                || identity.contains("post-body")
                || identity.contains("story-body");
    }

    private static boolean containsContentToken(String identity) {
        return identity.contains("content")
                || identity.contains("article-content")
                || identity.contains("post-content")
                || identity.contains("entry-content")
                || identity.contains("story-content")
                || identity.contains("news-content")
                || identity.contains("detail-content")
                || identity.contains("topic-content")
                || identity.contains("thread-content")
                || identity.contains("maincontent");
    }

    private static boolean isSemanticBodyElement(Element element) {
        if (element == null) {
            return false;
        }
        String identity = (element.id() + " " + element.className())
                .toLowerCase(Locale.ROOT)
                .replace('_', '-');
        return isExplicitBodyElement(element)
                || containsBodyToken(identity)
                || containsContentToken(identity);
    }

    private static boolean isExplicitBodyElement(Element element) {
        if (element == null) {
            return false;
        }
        String id = element.id().toLowerCase(Locale.ROOT).replace('_', '-');
        Set<String> classes = new LinkedHashSet<>();
        element.classNames().stream()
                .map(value -> value.toLowerCase(Locale.ROOT).replace('_', '-'))
                .forEach(classes::add);
        String testId = element.attr("data-testid").toLowerCase(Locale.ROOT).replace('_', '-');
        return "articlebody".equalsIgnoreCase(element.attr("itemprop"))
                || "article".equalsIgnoreCase(element.attr("role"))
                || "alarmtext".equals(id)
                || id.startsWith("postmessage-")
                || Set.of(
                "article-body", "article-content", "post-content", "entry-content", "story-body",
                "story-content", "detail-content", "topic-content", "thread-content", "news-content",
                "maincontent", "content-views"
        ).contains(id)
                || classes.stream().anyMatch(Set.of(
                "markdown-body", "markdown-views", "article-body", "article-content", "post-content",
                "entry-content", "story-body", "story-content", "detail-content", "topic-content",
                "thread-content", "news-content"
        )::contains)
                || testId.contains("article-body")
                || testId.contains("article-content")
                || testId.contains("post-content");
    }

    private static boolean insidePageChrome(Element element) {
        return element.parents().stream().anyMatch(parent -> parent.is(PAGE_CHROME_SELECTOR)
                || PAGE_CHROME_IDENTITY_PATTERN.matcher(parent.id() + " " + parent.className()).find());
    }

    private static int normalizedLength(String value) {
        return value == null ? 0 : value.replaceAll("\\s+", "").length();
    }

    /**
     * 正文容器选择结果。
     *
     * @param html     容器内部 HTML
     * @param explicit 是否命中明确正文语义，而不是仅命中普通 article/main 标签
     * @param rejectedAsCollection 是否识别为榜单、搜索结果或推荐集合
     */
    public record Selection(String html, boolean explicit, boolean rejectedAsCollection) {

        private static Selection empty() {
            return new Selection("", false, false);
        }

        private static Selection rejected() {
            return new Selection("", false, true);
        }

        public boolean found() {
            return html != null && !html.isBlank();
        }
    }

    private record Candidate(
            Element element,
            double score,
            int textLength,
            int paragraphCount,
            double linkRatio,
            int depth,
            boolean collectionLike
    ) {
    }
}
