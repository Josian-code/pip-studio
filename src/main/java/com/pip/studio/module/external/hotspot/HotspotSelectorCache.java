package com.pip.studio.module.external.hotspot;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.pip.studio.common.util.JsonPayloads;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.jsoup.select.Evaluator;
import org.jsoup.select.QueryParser;
import org.jsoup.select.Selector;

import java.time.Duration;

/**
 * 热点 HTML Selector 编译缓存，避免每条热点、每次采集重复解析 CSS Selector。
 */
final class HotspotSelectorCache {

    private static final Cache<String, Evaluator> CACHE = Caffeine.newBuilder()
            .maximumSize(4096)
            .expireAfterAccess(Duration.ofMinutes(30))
            .build();

    private HotspotSelectorCache() {
    }

    static Evaluator compile(String selector) {
        String cleanSelector = JsonPayloads.valueOrEmpty(selector).strip();
        if (cleanSelector.isBlank()) {
            return null;
        }
        return CACHE.get(cleanSelector, QueryParser::parse);
    }

    static Elements select(Element root, String selector) {
        if (root == null) {
            return new Elements();
        }
        Evaluator evaluator = compile(selector);
        if (evaluator == null) {
            return new Elements(root);
        }
        return Selector.select(evaluator, root);
    }

    static Element selectFirst(Element root, String selector) {
        if (root == null) {
            return null;
        }
        Evaluator evaluator = compile(selector);
        if (evaluator == null) {
            return root;
        }
        Elements selected = Selector.select(evaluator, root);
        return selected.isEmpty() ? null : selected.first();
    }
}
