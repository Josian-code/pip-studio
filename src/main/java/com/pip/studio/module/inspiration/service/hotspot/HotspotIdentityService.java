package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.util.JsonPayloads;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 热点身份归一服务，负责生成来源命中和跨快照去重所需的稳定 key。
 */
@Service
public class HotspotIdentityService {

    /**
     * 来源命中 key 在数据库中的最大长度，单位：字符。
     */
    private static final int SOURCE_ITEM_KEY_MAX_LENGTH = 160;
    /**
     * 来源命中 key 中来源前缀的最大长度，单位：字符。
     */
    private static final int SOURCE_ITEM_KEY_SOURCE_PREFIX_LIMIT = 96;

    /**
     * 需要从 URL 中忽略的跟踪参数。
     */
    private static final Set<String> TRACKING_QUERY_KEYS = Set.of(
            "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
            "fbclid", "gclid", "yclid", "mc_cid", "mc_eid", "spm",
            "log_pb", "rank"
    );

    /**
     * 构造来源内条目去重 key。
     *
     * @param sourceKey  来源 key
     * @param externalId 外部条目 ID
     * @param url        原文 URL
     * @param title      标题
     * @return 来源内稳定条目 key
     */
    public String sourceItemKey(String sourceKey, String externalId, String url, String title) {
        String cleanSource = compactSourceKey(sourceKey);
        String cleanExternalId = normalizeText(externalId);
        if (!cleanExternalId.isBlank()) {
            return cleanSource + ":external:" + digest(cleanExternalId);
        }
        String canonicalUrl = canonicalUrl(url);
        if (!canonicalUrl.isBlank()) {
            return cleanSource + ":url:" + digest(canonicalUrl);
        }
        return cleanSource + ":title:" + digest(normalizeTitle(title));
    }

    /**
     * 收敛适配器传入的来源条目 key，避免外部 URL、长 slug 或未规范化 ID 击穿数据库字段长度。
     *
     * @param sourceKey     来源 key
     * @param sourceItemKey 适配器传入的来源条目 key
     * @param externalId    外部条目 ID
     * @param url           原文 URL
     * @param title         标题
     * @return 数据库可保存的稳定来源条目 key
     */
    public String stableSourceItemKey(String sourceKey, String sourceItemKey, String externalId, String url, String title) {
        String key = JsonPayloads.valueOrEmpty(sourceItemKey).trim();
        if (!key.isBlank() && key.length() <= SOURCE_ITEM_KEY_MAX_LENGTH) {
            return key;
        }
        if (!key.isBlank()) {
            return compactSourceKey(sourceKey) + ":external:" + digest(key);
        }
        return sourceItemKey(sourceKey, externalId, url, title);
    }

    /**
     * 构造热点主条目去重指纹。
     *
     * @param url   原文 URL
     * @param title 标题
     * @return 跨来源热点指纹
     */
    public String itemFingerprint(String url, String title) {
        String canonicalUrl = canonicalUrl(url);
        if (!canonicalUrl.isBlank()) {
            return sha256("url:" + canonicalUrl);
        }
        return sha256("title:" + normalizeTitle(title));
    }

    /**
     * 构造规范标题 SHA-256。
     *
     * @param title 标题
     * @return 64 位十六进制摘要
     */
    public String titleFingerprint(String title) {
        return sha256(normalizeTitle(title));
    }

    // Only match complete event headlines across different URLs; short topics recur across boards.
    private static final java.util.regex.Pattern EVENT_ACTION = java.util.regex.Pattern.compile(
            "夺冠|获胜|当选|辞任|辞职|退役|宣布|发布|回应|开通|停运|暂停运营|恢复|发生|启动|通报|完成|发射|取消|打破纪录|获批|遇袭|逝世");

    public boolean isEventTitle(String title) {
        if (title == null || title.contains("?") || title.contains("？")) return false;
        String normalized = normalizeEventTitle(title);
        var action = EVENT_ACTION.matcher(normalized);
        if (!action.find()) return false;
        if (normalized.codePointCount(0, normalized.length()) >= 8) return true;
        String subject = normalized.substring(0, action.start());
        return subject.codePointCount(0, subject.length()) >= 2
                && !GENERIC_SUBJECTS.contains(subject);
    }

    private static final Set<String> GENERIC_SUBJECTS = Set.of(
            "官方", "网友", "本人", "记者", "专家", "警方", "最新", "当事人", "工作室", "有关部门");

    public String eventTitleFingerprint(String title) {
        return isEventTitle(title) ? titleFingerprint(normalizeEventTitle(title)) : titleFingerprint(title);
    }

    private String normalizeEventTitle(String title) {
        return java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFKC)
                .replaceAll("[\\p{P}\\p{Z}]+", "")
                .replace("今晨", "今早").replace("暂停运营", "停运")
                .replace("宣布退役", "退役").replace("宣布辞职", "辞职")
                .replaceAll("最新回应(了)?$", "回应").replaceAll("回应了$", "回应");
    }

    /**
     * 判断两个标题是否描述同一事件，用于跨平台热点合并。
     * 使用字符二元组 Dice 系数 ≥ 0.62，或包含度 ≥ 0.85 且较短标题足够长。
     *
     * @param a 标题 A
     * @param b 标题 B
     * @return 是否为同一事件
     */
    public boolean isSameEvent(String a, String b) {
        if (a == null || b == null || a.isBlank() || b.isBlank()) return false;
        String na = normalizeTitleForSimilarity(a);
        String nb = normalizeTitleForSimilarity(b);
        if (na.equals(nb)) return true;

        Set<String> ga = bigrams(na);
        Set<String> gb = bigrams(nb);
        if (ga.size() < 4 || gb.size() < 4) return false;

        if (hasNumberConflict(na, nb)) return false;

        int intersection = (int) ga.stream().filter(gb::contains).count();
        double dice = 2.0 * intersection / (ga.size() + gb.size());
        if (dice >= 0.62) return true;

        int minSize = Math.min(ga.size(), gb.size());
        double containment = (double) intersection / minSize;
        return containment >= 0.85 && minSize >= 6 && dice >= 0.45;
    }

    private String normalizeTitleForSimilarity(String title) {
        String s = java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        s = s.replaceAll("^(独家视频|视频|现场直击|快讯|突发|最新|热议|直播|重磅)[丨|｜:：]?", "");
        return s.replaceAll("[\\p{Punct}\\p{Z}]+", "");
    }

    private Set<String> bigrams(String text) {
        Set<String> result = new java.util.HashSet<>();
        if (text.length() < 2) return result;
        for (int i = 0; i < text.length() - 1; i++) {
            result.add(text.substring(i, i + 2));
        }
        return result;
    }

    private boolean hasNumberConflict(String a, String b) {
        Set<String> na = new java.util.HashSet<>();
        Set<String> nb = new java.util.HashSet<>();
        java.util.regex.Matcher ma = java.util.regex.Pattern.compile("\\d+(?:\\.\\d+)?").matcher(a);
        java.util.regex.Matcher mb = java.util.regex.Pattern.compile("\\d+(?:\\.\\d+)?").matcher(b);
        while (ma.find()) na.add(ma.group());
        while (mb.find()) nb.add(mb.group());
        return !na.isEmpty() && !nb.isEmpty() && java.util.Collections.disjoint(na, nb);
    }

    /**
     * 构造渠道内容事实 SHA-256。
     *
     * @param title            标题
     * @param summary          摘要
     * @param author           作者
     * @param canonicalUrl     规范 URL
     * @param publishedAt      发布时间文本
     * @param primaryMediaHash 主媒体摘要
     * @param contentBodyHash  清洗后正文摘要
     * @return 64 位十六进制摘要
     */
    public String contentFingerprint(
            String title,
            String summary,
            String author,
            String canonicalUrl,
            String publishedAt,
            String primaryMediaHash,
            String contentBodyHash
    ) {
        return contentFingerprint(
                title,
                summary,
                author,
                canonicalUrl,
                publishedAt,
                primaryMediaHash,
                contentBodyHash,
                ""
        );
    }

    /**
     * 构造包含完整作者和媒体元数据的渠道内容事实 SHA-256。
     *
     * @param title              标题
     * @param summary            摘要
     * @param author             主作者
     * @param canonicalUrl       规范 URL
     * @param publishedAt        发布时间文本
     * @param primaryMediaHash   主媒体摘要
     * @param contentBodyHash    清洗后正文摘要
     * @param sourceMetadataHash 完整作者和媒体元数据摘要
     * @return 64 位十六进制摘要
     */
    public String contentFingerprint(
            String title,
            String summary,
            String author,
            String canonicalUrl,
            String publishedAt,
            String primaryMediaHash,
            String contentBodyHash,
            String sourceMetadataHash
    ) {
        return sha256(String.join("\n",
                normalizeText(title),
                normalizeText(summary),
                normalizeText(author),
                canonicalUrl(canonicalUrl),
                normalizeText(publishedAt),
                normalizeText(primaryMediaHash),
                normalizeText(contentBodyHash),
                normalizeText(sourceMetadataHash)
        ));
    }

    /**
     * 构造任意文本 SHA-256。
     *
     * @param value 原始文本
     * @return 64 位十六进制摘要
     */
    public String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(JsonPayloads.valueOrEmpty(value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (Exception ex) {
            throw new IllegalStateException("热点指纹生成失败", ex);
        }
    }

    /**
     * 归一化 URL，忽略常见跟踪参数和普通页面锚点，保留 SPA 条目路由。
     *
     * @param url 原始 URL
     * @return 归一化 URL
     */
    public String canonicalUrl(String url) {
        String text = JsonPayloads.valueOrEmpty(url).trim();
        if (text.isBlank()) {
            return "";
        }
        try {
            URI uri = URI.create(text);
            String scheme = JsonPayloads.blankDefault(uri.getScheme(), "https").toLowerCase(Locale.ROOT);
            String host = JsonPayloads.valueOrEmpty(uri.getHost()).toLowerCase(Locale.ROOT);
            if (host.isBlank()) {
                return text;
            }
            String path = JsonPayloads.valueOrEmpty(uri.getRawPath());
            if (path.length() > 1 && path.endsWith("/")) {
                path = path.substring(0, path.length() - 1);
            }
            String query = canonicalQuery(uri.getRawQuery());
            String spaFragment = canonicalSpaFragment(uri.getRawFragment());
            String authority = (uri.getRawUserInfo() == null ? "" : uri.getRawUserInfo() + "@")
                    + host + (uri.getPort() < 0 ? "" : ":" + uri.getPort());
            return scheme + "://" + authority + path
                    + (query.isBlank() ? "" : "?" + query)
                    + spaFragment;
        } catch (Exception ignored) {
            return text;
        }
    }

    /** Executable source URLs must retain path separators, query order and signed parameters. */
    public String canonicalSourceUrl(String url) {
        String text = JsonPayloads.valueOrEmpty(url).trim();
        try {
            URI uri = URI.create(text);
            String scheme = JsonPayloads.valueOrEmpty(uri.getScheme()).toLowerCase(Locale.ROOT);
            if (java.util.Set.of("folo", "follow").contains(scheme)) {
                for (String parameter : JsonPayloads.valueOrEmpty(uri.getRawQuery()).split("&")) {
                    String[] pair = parameter.split("=", 2);
                    if (pair.length == 2 && "url".equals(pair[0])) {
                        text = java.net.URLDecoder.decode(pair[1], java.nio.charset.StandardCharsets.UTF_8);
                        uri = URI.create(text);
                        scheme = JsonPayloads.valueOrEmpty(uri.getScheme()).toLowerCase(Locale.ROOT);
                        break;
                    }
                }
            }
            if ("rsshub".equals(scheme)) {
                if (uri.getRawAuthority() == null || uri.getRawUserInfo() != null
                        || uri.getPort() != -1 || uri.getRawFragment() != null
                        || uri.getRawAuthority().contains(":")) {
                    throw new IllegalArgumentException();
                }
                return "rsshub://" + uri.getRawAuthority()
                        + JsonPayloads.valueOrEmpty(uri.getRawPath())
                        + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
            }
            if (!java.util.Set.of("http", "https").contains(scheme)
                    || uri.getHost() == null || uri.getPort() > 65535) {
                throw new IllegalArgumentException();
            }
            return scheme + "://"
                    + (uri.getRawUserInfo() == null ? "" : uri.getRawUserInfo() + "@")
                    + uri.getHost().toLowerCase(Locale.ROOT)
                    + (uri.getPort() < 0 ? "" : ":" + uri.getPort())
                    + JsonPayloads.valueOrEmpty(uri.getRawPath())
                    + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
        } catch (IllegalArgumentException ex) {
            throw new com.pip.studio.common.exception.BusinessException(
                    com.pip.studio.common.code.Code.PARAM_VERIFY_FAILED,
                    "请输入 HTTP/HTTPS 或 rsshub:// 地址；Folo 链接须包含原始 url，不能仅包含 Feed ID");
        }
    }

    private String canonicalSpaFragment(String rawFragment) {
        String fragment = JsonPayloads.valueOrEmpty(rawFragment).trim();
        if (fragment.startsWith("!/")) {
            fragment = fragment.substring(1);
        }
        if (!fragment.startsWith("/")) {
            return "";
        }
        int queryIndex = fragment.indexOf('?');
        String path = queryIndex < 0 ? fragment : fragment.substring(0, queryIndex);
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        String query = queryIndex < 0 ? "" : canonicalQuery(fragment.substring(queryIndex + 1));
        return "#" + path + (query.isBlank() ? "" : "?" + query);
    }

    private String canonicalQuery(String rawQuery) {
        String query = JsonPayloads.valueOrEmpty(rawQuery);
        if (query.isBlank()) {
            return "";
        }
        ArrayList<String> parts = new ArrayList<>();
        for (String part : query.split("&")) {
            String key = part.contains("=") ? part.substring(0, part.indexOf('=')) : part;
            if (TRACKING_QUERY_KEYS.contains(key.toLowerCase(Locale.ROOT))) {
                continue;
            }
            if (!part.isBlank()) {
                parts.add(part);
            }
        }
        parts.sort(Comparator.naturalOrder());
        return String.join("&", parts);
    }

    private String normalizeKey(String value) {
        String key = JsonPayloads.valueOrEmpty(value).trim().toLowerCase(Locale.ROOT);
        return key.isBlank() ? "unknown" : key.replaceAll("[^a-z0-9_-]+", "-");
    }

    private String compactSourceKey(String value) {
        String key = normalizeKey(value);
        if (key.length() <= SOURCE_ITEM_KEY_SOURCE_PREFIX_LIMIT) {
            return key;
        }
        return key.substring(0, SOURCE_ITEM_KEY_SOURCE_PREFIX_LIMIT - 13) + "-" + digest(key).substring(0, 12);
    }

    private String normalizeText(String value) {
        return JsonPayloads.valueOrEmpty(value).trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private String normalizeTitle(String value) {
        String text = normalizeText(value).replaceAll("[\\p{Punct}\\s]+", "");
        return text.isBlank() ? "untitled" : text;
    }

    private String digest(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(JsonPayloads.valueOrEmpty(value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes).substring(0, 24);
        } catch (Exception ex) {
            throw new IllegalStateException("热点指纹生成失败", ex);
        }
    }

    /**
     * 生成聚类标识，用于折叠展示时分组相似热点。
     * 取标题归一化后的前 8 个字符。
     *
     * @param title 标题
     * @return 聚类标识，如 "神舟24发射"
     */
    public String clusterKey(String title) {
        if (title == null || title.isBlank()) return null;
        String normalized = normalizeTitleForSimilarity(title);
        int length = Math.min(8, normalized.length());
        return normalized.substring(0, length);
    }
}
