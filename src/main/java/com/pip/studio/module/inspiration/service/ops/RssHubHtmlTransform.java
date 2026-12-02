package com.pip.studio.module.inspiration.service.ops;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.model.form.InspirationHtmlSubscriptionForm;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.StringJoiner;

public final class RssHubHtmlTransform {
    public static final String ROUTE = "/rsshub/transform/html/";
    public static final String PREFIX = "rsshub://rsshub/transform/html/";
    private static final Map<String, String> FIELDS = Map.ofEntries(
            Map.entry("title", "sourceName"), Map.entry("item", "itemSelector"),
            Map.entry("itemTitle", "titleSelector"), Map.entry("itemTitleAttr", "titleAttribute"),
            Map.entry("itemLink", "urlSelector"), Map.entry("itemLinkAttr", "urlAttribute"),
            Map.entry("itemDesc", "summarySelector"), Map.entry("itemDescAttr", "summaryAttribute"),
            Map.entry("itemPubDate", "publishedAtSelector"), Map.entry("itemPubDateAttr", "publishedAtAttribute"),
            Map.entry("itemContent", "detailContentSelector"), Map.entry("encoding", "encoding"));

    private RssHubHtmlTransform() {}

    public static String address(String page, InspirationHtmlSubscriptionForm form) {
        StringJoiner params = new StringJoiner("&");
        add(params, "title", form.getName());
        add(params, "item", form.getItemSelector() == null || form.getItemSelector().isBlank() ? "html" : form.getItemSelector());
        add(params, "itemTitle", form.getTitleSelector());
        add(params, "itemTitleAttr", form.getTitleAttribute());
        add(params, "itemLink", form.getLinkSelector());
        add(params, "itemLinkAttr", form.getLinkAttribute());
        add(params, "itemDesc", form.getSummarySelector());
        add(params, "itemDescAttr", form.getSummaryAttribute());
        add(params, "itemPubDate", form.getPublishedTimeSelector());
        add(params, "itemPubDateAttr", form.getPublishedTimeAttribute());
        add(params, "itemContent", form.getContentSelector());
        add(params, "encoding", form.getEncoding());
        return PREFIX + encode(page) + "/" + encode(params.toString());
    }

    private static void add(StringJoiner params, String key, String value) {
        if (value != null && !value.isBlank()) {
            String escaped = value.strip().replace("%", "%25").replace("&", "%26").replace("+", "%2B");
            params.add(key + "=" + escaped);
        }
    }

    // The path contains two segments. RSSHub parses the second as URLSearchParams after path decoding.
    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20")
                .replace("%7E", "~").replace("%21", "!").replace("%27", "'")
                .replace("%28", "(").replace("%29", ")");
    }

    public static ObjectNode htmlConfig(String route, String name) {
        try {
            String[] parts = route.substring(ROUTE.length()).split("/", -1);
            if (parts.length != 2) throw new IllegalArgumentException();
            String page = decodeSegment(parts[0]);
            URI uri = URI.create(page);
            if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null) throw new IllegalArgumentException();
            ObjectNode config = JsonPayloads.objectNode().put("pageUrl", page).put("collectionMode", "feed")
                    .put("rsshubHtmlTransform", true).put("respectRobots", true).put("sourceName", name).put("itemSelector", "html");
            for (String pair : decodeSegment(parts[1]).split("&")) {
                String[] kv = pair.split("=", 2);
                String field = FIELDS.get(kv[0]);
                if (field != null && kv.length == 2) config.put(field, URLDecoder.decode(kv[1], StandardCharsets.UTF_8));
            }
            return config;
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "网页转换地址或规则无效");
        }
    }

    private static String decodeSegment(String segment) {
        return URLDecoder.decode(segment.replace("+", "%2B"), StandardCharsets.UTF_8);
    }
}
