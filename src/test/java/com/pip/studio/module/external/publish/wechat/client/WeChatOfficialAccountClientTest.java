package com.pip.studio.module.external.publish.wechat.client;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WeChatOfficialAccountClientTest {

    @Test
    void parsesWechatJsonWithJacksonBoundary() {
        ObjectNode response = WeChatOfficialAccountClient.parseJsonObject("""
                {"access_token":" token-value ", "expires_in":"7200", "errcode":"0"}
                """);

        assertThat(WeChatOfficialAccountClient.textField(response, "access_token")).isEqualTo("token-value");
        assertThat(WeChatOfficialAccountClient.intField(response, "expires_in")).isEqualTo(7200);
        assertThat(WeChatOfficialAccountClient.intField(response, "missing")).isZero();
        assertThat(WeChatOfficialAccountClient.parseJsonObject("[1,2,3]").isEmpty()).isTrue();
        assertThat(WeChatOfficialAccountClient.parseJsonObject("not-json").isEmpty()).isTrue();
    }

    @Test
    void buildsArticleDraftBodyWithWechatProtocolFields() {
        ObjectNode body = WeChatOfficialAccountClient.articleDraftBody(
                "标题",
                "<p>正文</p>",
                "摘要",
                "thumb-media-id",
                "作者"
        );

        assertThat(body.path("articles").size()).isEqualTo(1);
        ObjectNode article = (ObjectNode) body.path("articles").get(0);
        assertThat(article.path("title").asText()).isEqualTo("标题");
        assertThat(article.path("author").asText()).isEqualTo("作者");
        assertThat(article.path("digest").asText()).isEqualTo("摘要");
        assertThat(article.path("content").asText()).isEqualTo("<p>正文</p>");
        assertThat(article.path("show_cover_pic").asInt()).isZero();
        assertThat(article.path("thumb_media_id").asText()).isEqualTo("thumb-media-id");

        ObjectNode bodyWithoutThumb = WeChatOfficialAccountClient.articleDraftBody("标题", "正文", "", "", "");
        assertThat(bodyWithoutThumb.path("articles").get(0).has("thumb_media_id")).isFalse();
    }

    @Test
    void buildsImageDraftBodyWithWechatNewspicFields() {
        ObjectNode body = WeChatOfficialAccountClient.imageDraftBody(
                "贴图标题",
                List.of("media-1", "media-2"),
                "贴图正文"
        );

        ObjectNode article = (ObjectNode) body.path("articles").get(0);
        assertThat(article.path("article_type").asText()).isEqualTo("newspic");
        assertThat(article.path("title").asText()).isEqualTo("贴图标题");
        assertThat(article.path("content").asText()).isEqualTo("贴图正文");
        assertThat(article.path("need_open_comment").asInt()).isZero();
        assertThat(article.path("only_fans_can_comment").asInt()).isZero();
        assertThat(article.path("image_info").path("image_list").size()).isEqualTo(2);
        assertThat(article.path("image_info").path("image_list").get(0).path("image_media_id").asText()).isEqualTo("media-1");
        assertThat(article.path("image_info").path("image_list").get(1).path("image_media_id").asText()).isEqualTo("media-2");
    }
}
