package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.StringJoiner;

/** FxTwitter v2 mixes focal posts, thread arrays, profiles and trends. Normalize them to JSON Feed items. */
final class FxTwitterFeedParser {
    private FxTwitterFeedParser() {}

    static List<HotspotFetchedItem> parse(String feed, String body, String source, String referer, String url, int limit) {
        JsonNode root = JsonPayloads.parseJson(body);
        if (root == null || !root.isObject() || !root.path("code").canConvertToInt()) throw invalid();
        if (root.path("code").asInt() != 200) throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED);
        ArrayNode items = JsonPayloads.arrayNode();
        switch (feed) {
            case "profile" -> items.add(profile(root.path("user")));
            case "followers", "following", "reposts" -> {
                for (JsonNode user : array(root, "results")) items.add(profile(user));
            }
            case "trends" -> {
                for (JsonNode trend : array(root, "trends")) items.add(trend(trend));
            }
            case "articles", "status", "thread", "conversation" -> {
                var posts = JsonPayloads.arrayNode();
                if (feed.equals("articles")) {
                    posts.addAll(array(root, "results"));
                } else {
                    JsonNode focal = root.path("status");
                    if (!focal.isObject() || "tombstone".equals(focal.path("type").asText())) {
                        throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "该帖子不存在或无法公开读取");
                    }
                    if (!feed.equals("status") && root.hasNonNull("thread")) posts.addAll(array(root, "thread"));
                    posts.add(focal);
                    if (feed.equals("conversation") && root.hasNonNull("replies")) posts.addAll(array(root, "replies"));
                }
                var seen = new HashSet<String>();
                for (JsonNode post : posts) {
                    if ("tombstone".equals(post.path("type").asText())) continue;
                    if (seen.add(required(post, "id"))) items.add(post(post));
                }
            }
            default -> throw invalid();
        }
        return JsonFeedHotspotParser.parseItems(items, source, referer, url, limit);
    }

    private static ObjectNode profile(JsonNode user) {
        String handle = required(user, "screen_name");
        String name = user.path("name").asText(handle) + " (@" + handle + ")";
        var item = JsonPayloads.objectNode().put("id", required(user, "id"))
                .put("url", user.path("url").asText("https://x.com/" + handle))
                .put("title", name).put("image", user.path("avatar_url").asText(""));
        var details = new StringJoiner("\n");
        addDetail(details, "", user.path("description"));
        addDetail(details, "位置", user.path("location"));
        addDetail(details, "粉丝", user.path("followers"));
        addDetail(details, "正在关注", user.path("following"));
        addDetail(details, "帖子数", user.path("statuses"));
        addDetail(details, "注册时间", user.path("joined"));
        addDetail(details, "网站", user.path("website").path("url"));
        JsonNode about = user.path("about_account");
        addDetail(details, "账号所在地", about.path("based_in"));
        addDetail(details, "连接来源", about.path("source"));
        addDetail(details, "改名次数", about.path("username_changes").path("count"));
        addDetail(details, "最近改名", about.path("username_changes").path("last_changed_at"));
        item.put("content_text", details.toString());
        item.set("author", author(user));
        return item;
    }

    private static ObjectNode author(JsonNode user) {
        return JsonPayloads.objectNode().put("name", user.path("name").asText(user.path("screen_name").asText("")))
                .put("url", user.path("url").asText("")).put("avatar", user.path("avatar_url").asText(""));
    }

    private static ObjectNode post(JsonNode post) {
        String id = required(post, "id");
        JsonNode article = post.path("article");
        var blocks = new StringJoiner("\n\n");
        for (JsonNode block : article.path("content").path("blocks")) addDetail(blocks, "", block.path("text"));
        String text = JsonPayloads.blankDefault(blocks.toString(), article.path("preview_text").asText(
                post.path("translation").path("text").asText(post.path("text").asText(""))));
        var item = JsonPayloads.objectNode().put("id", id)
                .put("url", post.path("url").asText("https://x.com/i/status/" + id))
                .put("content_text", text)
                .put("date_published", post.path("created_timestamp").asText(post.path("created_at").asText("")))
                .put("date_modified", article.path("modified_at").asText(""));
        if (article.hasNonNull("title")) item.put("title", article.path("title").asText());
        else if (text.isBlank()) item.put("title", "@" + post.path("author").path("screen_name").asText("X") + " 的帖子");
        item.set("author", author(post.path("author")));
        String cover = article.path("cover_media").path("media_info").path("original_img_url").asText("");
        if (!cover.isBlank()) item.put("image", cover);
        JsonNode media = post.path("media");
        ArrayNode attachments = item.putArray("attachments");
        for (JsonNode photo : media.path("photos")) {
            addAttachment(attachments, photo, "image/" + photo.path("format").asText("jpeg"));
        }
        for (JsonNode video : media.path("videos")) {
            addVideo(item, attachments, video);
        }
        if (media.path("external").isObject()) addVideo(item, attachments, media.path("external"));
        return item;
    }

    private static void addVideo(ObjectNode item, ArrayNode attachments, JsonNode video) {
        if (!item.has("image") && video.hasNonNull("thumbnail_url")) item.put("image", video.path("thumbnail_url").asText());
        addAttachment(attachments, video, "video/mp4");
    }

    private static void addAttachment(ArrayNode attachments, JsonNode media, String mime) {
        String url = media.path("url").asText("");
        if (!url.isBlank()) attachments.addObject().put("url", url).put("mime_type", mime)
                .put("title", media.path("altText").asText("")).put("duration_in_seconds", media.path("duration").asLong(0));
    }

    private static ObjectNode trend(JsonNode trend) {
        String name = required(trend, "name");
        var details = new StringJoiner("\n");
        addDetail(details, "排名", trend.path("rank"));
        addDetail(details, "", trend.path("context"));
        return JsonPayloads.objectNode().put("id", name).put("title", name).put("content_text", details.toString())
                .put("url", "https://x.com/search?q=" + URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20"));
    }

    private static void addDetail(StringJoiner details, String label, JsonNode value) {
        String text = value.asText("");
        if (!text.isBlank()) details.add(label.isEmpty() ? text : label + "：" + text);
    }

    private static String required(JsonNode node, String key) {
        String value = node.path(key).asText("");
        if (value.isBlank()) throw invalid();
        return value;
    }

    private static ArrayNode array(JsonNode root, String key) {
        if (root.get(key) instanceof ArrayNode values) return values;
        throw invalid();
    }

    private static BusinessException invalid() {
        return new BusinessException(Code.HOTSPOT_SOURCE_PARSE_FAILED);
    }
}
