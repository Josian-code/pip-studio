package com.pip.studio.module.external.hotspot;

import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JsonApiHotspotAdapterTest {

    @Test
    void keepsEveryJsonItemWhenCollectionIsUnbounded() {
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> {
            StringBuilder body = new StringBuilder("{\"items\":[");
            for (int index = 1; index <= 501; index++) {
                if (index > 1) {
                    body.append(',');
                }
                body.append("{\"id\":\"").append(index)
                        .append("\",\"title\":\"JSON 条目 ").append(index)
                        .append("\",\"url\":\"https://example.com/items/").append(index)
                        .append("\"}");
            }
            return body.append("]}").toString();
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "unbounded-json",
                        "Unbounded JSON",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/items",
                                  "itemsPath": "items",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlPath": "url"
                                }
                                """
                ),
                0
        );

        assertThat(result.items()).hasSize(501);
        assertThat(result.items().getFirst().title()).isEqualTo("JSON 条目 1");
        assertThat(result.items().getLast().title()).isEqualTo("JSON 条目 501");
    }

    @Test
    void fetchesConfiguredJsonApiItemsWithoutDelegatingToHotspotFetchClient() {
        String body = """
                {
                  "data": {
                    "list": [
                      {
                        "id": "post-1001",
                        "rank": 3,
                        "content": {
                          "title": "JSON adapter owns configurable parsing",
                          "summary": "<p>Adapter parses public JSON APIs directly.</p>",
                          "body": "<p>JSON subscription content.</p><script>unsafe()</script>",
                          "image": "/covers/json-adapter.png"
                        },
                        "links": {
                          "web": "/posts/1001",
                          "mobile": "/m/posts/1001"
                        },
                        "stats": {
                          "heat": "1.2万",
                          "comments": 88,
                          "likes": "0099"
                        },
                        "author": {
                          "name": "Example Author"
                        },
                        "publishedAt": "2026-07-01T16:30:00+08:00",
                        "updatedAt": "2026-07-01T17:30:00+08:00"
                      }
                    ]
                  }
                }
                """;
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> {
            assertThat(url).isEqualTo("https://api.example.com/hot?page=1");
            assertThat(referer).isEqualTo("https://example.com/hot");
            return body;
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "example-json",
                        "Example JSON",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/hot",
                                  "sourceName": "Example JSON",
                                  "referer": "https://example.com/hot",
                                  "queryParams": {"page": "1"},
                                  "itemsPath": "data.list",
                                  "externalIdPath": "id",
                                  "rankPath": "rank",
                                  "titlePath": "content.title",
                                  "urlPath": "links.web",
                                  "mobileUrlPath": "links.mobile",
                                  "summaryPath": "content.summary",
                                  "contentPath": "content.body",
                                  "contentFormat": "html",
                                  "sourceUpdatedAtPath": "updatedAt",
                                  "imagePath": "content.image",
                                  "authorPath": "author.name",
                                  "hotPath": "stats.heat",
                                  "rawHeatTextPath": "stats.heat",
                                  "metricPaths": {
                                    "comments": "stats.comments",
                                    "likes": "stats.likes",
                                    "heat": "stats.heat"
                                  },
                                  "publishedAtPath": "publishedAt"
                                }
                                """
                ),
                5
        );

        assertThat(result.partial()).isFalse();
        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.source()).isEqualTo("Example JSON");
        assertThat(item.title()).isEqualTo("JSON adapter owns configurable parsing");
        assertThat(item.url()).isEqualTo("https://example.com/posts/1001");
        assertThat(item.mobileUrl()).isEqualTo("https://example.com/m/posts/1001");
        assertThat(item.imageUrl()).isEqualTo("https://example.com/covers/json-adapter.png");
        assertThat(item.hot()).isEqualTo(12000D);
        assertThat(item.rawHeatValue()).isEqualTo(12000D);
        assertThat(item.heatSignalType()).isEqualTo("realMetric");
        assertThat(item.heatConfidence()).isEqualTo(1.0D);
        assertThat(item.description()).isEqualTo("Adapter parses public JSON APIs directly.");
        assertThat(item.contentFormat()).isEqualTo("html");
        assertThat(item.contentBody()).contains("JSON subscription content.");
        assertThat(item.contentBody()).doesNotContain("<script");
        assertThat(item.sourceUpdatedAt()).isEqualTo("2026-07-01T09:30:00Z");
        assertThat(item.publishedAt()).isEqualTo("2026-07-01T08:30:00Z");
        assertThat(item.externalId()).isEqualTo("post-1001");
        assertThat(item.rankNo()).isEqualTo(3);
        assertThat(item.rawHeatText()).isEqualTo("1.2万");
        assertThat(item.metricJson()).contains("\"comments\":88");
        assertThat(item.metricJson()).contains("\"likes\":\"0099\"");
        assertThat(item.metricJson()).contains("\"heat\":12000");
        assertThat(item.author()).isEqualTo("Example Author");
        assertThat(item.rawPayloadDigest()).isNotBlank();
    }

    @Test
    void joinsConfiguredContentPartsWithoutDroppingTheContinuation() {
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> """
                {
                  "items": [
                    {
                      "id": "live-1",
                      "title": "分段快讯",
                      "url": "https://example.com/live/1",
                      "content": "<p>第一段正文。</p>",
                      "content_more": "<p>后续背景和影响。</p>"
                    }
                  ]
                }
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "joined-content",
                        "分段快讯",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/live",
                                  "itemsPath": "items",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "contentJoinPaths": ["content", "content_more"],
                                  "contentFormat": "html"
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        assertThat(result.items().getFirst().contentBody())
                .contains("第一段正文", "后续背景和影响");
    }

    @Test
    void configuredContentDoesNotPromoteTitleOrSummaryFieldsToBody() {
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> """
                {
                  "items": [
                    {
                      "id": "metadata-only",
                      "title": "只有标题的热点",
                      "summary": "只有概述，没有正文。",
                      "content": "只有标题的热点",
                      "url": "https://example.com/hot/metadata-only"
                    },
                    {
                      "id": "real-body",
                      "title": "有正文的热点",
                      "summary": "正文概述",
                      "content": "有正文的热点<br><br>这是来源明确提供的正文，包含事实、背景和结论。",
                      "url": "https://example.com/hot/real-body"
                    }
                  ]
                }
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "content-boundary",
                        "正文边界",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/hot",
                                  "itemsPath": "items",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "summaryPath": "summary",
                                  "contentPath": "content",
                                  "contentFormat": "html",
                                  "urlPath": "url"
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).hasSize(2);
        assertThat(result.items().get(0).contentBody()).isBlank();
        assertThat(result.items().get(0).contentFormat()).isEqualTo(HotspotFetchedItem.CONTENT_FORMAT_NONE);
        assertThat(result.items().get(1).contentBody())
                .contains("这是来源明确提供的正文")
                .doesNotContain("有正文的热点");
    }

    @Test
    void keepsExplicitSummaryPathAsTrustedTextBody() {
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> """
                {
                  "data": [
                    {
                      "target": {
                        "id": "question-100",
                        "title": "为什么这个现象会持续发生？",
                        "excerpt": "这个问题描述了现象发生的背景、主要争议和待解释的关键事实。"
                      },
                      "detail_text": "128 万热度"
                    }
                  ]
                }
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "zhihu-hot",
                        "知乎热榜",
                        "json",
                        "https://www.zhihu.com/hot",
                        """
                                {
                                  "apiUrl": "https://api.zhihu.com/topstory/hot-lists/total?limit=30",
                                  "itemsPath": "data",
                                  "externalIdPath": "target.id",
                                  "titlePath": "target.title",
                                  "summaryPath": "target.excerpt",
                                  "contentPath": "target.excerpt",
                                  "contentFormat": "text",
                                  "urlTemplate": "https://www.zhihu.com/question/{target.id}",
                                  "hotPath": "detail_text"
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.description()).isEqualTo("这个问题描述了现象发生的背景、主要争议和待解释的关键事实。");
        assertThat(item.contentFormat()).isEqualTo("text");
        assertThat(item.contentBody()).isEqualTo(item.description());
    }

    @Test
    void rendersStructuredFieldsIntoConfiguredTextContent() {
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> """
                [{
                  "id":"earthquake-1",
                  "epicenter":"四川甘孜州泸定县",
                  "orig_time":"2026-08-05 08:12:00",
                  "num_mag":"4.2",
                  "depth":"12",
                  "latitudes":"29.61",
                  "longitudes":"102.03"
                }]
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "earthquake-latest",
                        "震情速递",
                        "json",
                        "https://www.cea.gov.cn/",
                        """
                                {
                                  "apiUrl":"https://www.cea.gov.cn/api/earthquakes",
                                  "itemsPath":"",
                                  "externalIdPath":"id",
                                  "titlePath":"epicenter",
                                  "contentTemplate":"地点：{epicenter}\\n时间：{orig_time}\\n震级：{num_mag} 级\\n深度：{depth} 千米\\n坐标：北纬 {latitudes}°，东经 {longitudes}°",
                                  "contentFormat":"text"
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        assertThat(result.items().getFirst().contentBody())
                .contains("2026-08-05 08:12:00", "4.2 级", "12 千米", "102.03°")
                .doesNotContain("地点：四川甘孜州泸定县");
    }

    @Test
    void allowsCompleteFlashTextToEqualTitleOnlyWhenConfigured() {
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> """
                {"data":[{"id":"flash-1","content":"央行宣布下调政策利率十个基点。"}]}
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "market-flash",
                        "市场快讯",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl":"https://api.example.com/flash",
                                  "itemsPath":"data",
                                  "externalIdPath":"id",
                                  "titlePath":"content",
                                  "summaryPath":"content",
                                  "contentPath":"content",
                                  "contentFormat":"text",
                                  "contentAllowsTitleEquivalent":true
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        assertThat(result.items().getFirst().contentBody())
                .isEqualTo("央行宣布下调政策利率十个基点。");
    }

    @Test
    void loadsMissingListContentFromAConfiguredPerItemDetailRequest() {
        AtomicInteger detailRequests = new AtomicInteger();
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> {
            if (url.contains("getPostFull")) {
                detailRequests.incrementAndGet();
                assertThat(url).endsWith("post_id=77109942");
                return """
                        {"data":{"post":{"post":{
                          "content":"<p>活动期间完成挑战可获得双倍奖励。</p>",
                          "updated_at":1785860780
                        },"user":{"nickname":"原神"},"image_list":[{
                          "url":"https://upload.example.com/activity.png"
                        }]}}}
                        """;
            }
            return """
                    {"data":{"list":[{"post":{
                      "post_id":"77109942",
                      "subject":"地脉移涌活动公告",
                      "content":"",
                      "created_at":1785556811
                    }}]}}
                    """;
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "miyoushe-official",
                        "官方公告",
                        "json",
                        "https://www.miyoushe.com/",
                        """
                                {
                                  "apiUrl":"https://bbs-api-static.miyoushe.com/painter/wapi/getNewsList",
                                  "itemsPath":"data.list",
                                  "externalIdPath":"post.post_id",
                                  "titlePath":"post.subject",
                                  "contentPath":"post.content",
                                  "contentFormat":"html",
                                  "itemDetailRequest":{
                                    "apiUrlTemplate":"https://bbs-api-static.miyoushe.com/post/wapi/getPostFull?post_id={post.post_id}",
                                    "contentPath":"data.post.post.content",
                                    "contentFormat":"html",
                                    "authorPath":"data.post.user.nickname",
                                    "imagePath":"data.post.image_list[0].url",
                                    "sourceUpdatedAtPath":"data.post.post.updated_at",
                                    "maxRequests":10
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(detailRequests).hasValue(1);
        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.contentBody()).contains("双倍奖励");
        assertThat(item.author()).isEqualTo("原神");
        assertThat(item.imageUrl()).isEqualTo("https://upload.example.com/activity.png");
        assertThat(item.sourceUpdatedAt()).isNotBlank();
    }

    @Test
    void parsesWikimediaCommonsObjectPagesAndPreservesRightsMetadata() {
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> """
                {
                  "query": {
                    "pages": {
                      "89274662": {
                        "pageid": 89274662,
                        "title": "File:Everything is Going to be Alright.jpg",
                        "imageinfo": [
                          {
                            "url": "https://upload.wikimedia.org/original.jpg",
                            "thumburl": "https://upload.wikimedia.org/thumb.jpg",
                            "descriptionurl": "https://commons.wikimedia.org/wiki/File:Everything.jpg",
                            "mime": "image/jpeg",
                            "mediatype": "BITMAP",
                            "extmetadata": {
                              "ObjectName": {
                                "value": "<div class=\\"fn\\">Everything is Going to be Alright</div>"
                              },
                              "ImageDescription": {
                                "value": "<p>Public artwork by <strong>Martin Creed</strong>.</p>"
                              },
                              "Artist": {
                                "value": "<a href=\\"/wiki/User:Podzemnik\\">Michal Klajban</a>"
                              },
                              "LicenseShortName": {
                                "value": "CC BY-SA 4.0"
                              },
                              "UsageTerms": {
                                "value": "Creative Commons Attribution-Share Alike 4.0"
                              },
                              "AttributionRequired": {
                                "value": "true"
                              },
                              "Credit": {
                                "value": "<span>Own work</span>"
                              }
                            }
                          }
                        ]
                      }
                    }
                  }
                }
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "wikimedia-commons-featured-images",
                        "Wikimedia Commons 精选图片",
                        "json",
                        "https://commons.wikimedia.org/",
                        """
                                {
                                  "apiUrl": "https://commons.wikimedia.org/w/api.php?action=query",
                                  "sourceName": "Wikimedia Commons 精选图片",
                                  "platformKey": "wikimedia-commons",
                                  "boardKey": "featured-images",
                                  "collectionMode": "recommendation",
                                  "region": "international",
                                  "language": "en-US",
                                  "mediaType": "image",
                                  "itemsPath": "query.pages",
                                  "externalIdPath": "pageid",
                                  "titlePath": "imageinfo[0].extmetadata.ObjectName.value|title",
                                  "urlPath": "imageinfo[0].descriptionurl",
                                  "summaryPath": "imageinfo[0].extmetadata.ImageDescription.value|title",
                                  "imagePath": "imageinfo[0].thumburl|imageinfo[0].url",
                                  "authorPath": "imageinfo[0].extmetadata.Artist.value",
                                  "metricPaths": {
                                    "mediaSourceUrl": "imageinfo[0].url",
                                    "mimeType": "imageinfo[0].mime",
                                    "mediaType": "imageinfo[0].mediatype",
                                    "licenseCode": "imageinfo[0].extmetadata.LicenseShortName.value",
                                    "usageTerms": "imageinfo[0].extmetadata.UsageTerms.value",
                                    "attributionRequired": "imageinfo[0].extmetadata.AttributionRequired.value",
                                    "credit": "imageinfo[0].extmetadata.Credit.value"
                                  }
                                }
                                """
                ),
                10
        );

        assertThat(result.partial()).isFalse();
        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.externalId()).isEqualTo("89274662");
        assertThat(item.title()).isEqualTo("Everything is Going to be Alright");
        assertThat(item.description()).isEqualTo("Public artwork by Martin Creed.");
        assertThat(item.author()).isEqualTo("Michal Klajban");
        assertThat(item.url()).isEqualTo("https://commons.wikimedia.org/wiki/File:Everything.jpg");
        assertThat(item.imageUrl()).isEqualTo("https://upload.wikimedia.org/thumb.jpg");
        assertThat(item.metricJson())
                .contains("\"mediaSourceUrl\":\"https://upload.wikimedia.org/original.jpg\"")
                .contains("\"mimeType\":\"image/jpeg\"")
                .contains("\"licenseCode\":\"CC BY-SA 4.0\"")
                .contains("\"attributionRequired\":\"true\"");
    }

    @Test
    void fetchesConfiguredJsonApiItemsWithAdapterV2SourceContext() {
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> """
                {
                  "items": [
                    {
                      "id": "zhihu-100",
                      "rank": 7,
                      "title": "JSON adapter 输出 v2 来源上下文",
                      "url": "https://www.zhihu.com/question/100",
                      "cover": "https://pic.example/cover.jpg",
                      "hot": "123万",
                      "publishedAt": "2026-07-01T12:00:00+08:00"
                    }
                  ]
                }
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "zhihu-hot",
                        "知乎热榜",
                        "json",
                        "https://www.zhihu.com/hot",
                        """
                                {
                                  "apiUrl": "https://api.zhihu.example/hot",
                                  "sourceName": "知乎热榜",
                                  "platformKey": "zhihu",
                                  "boardKey": "question-hot",
                                  "collectionMode": "hot_list",
                                  "timeWindow": "24h",
                                  "region": "domestic",
                                  "language": "zh-CN",
                                  "mediaType": "post",
                                  "sourceTopN": 50,
                                  "sourceTimezone": "Asia/Shanghai",
                                  "itemsPath": "items",
                                  "externalIdPath": "id",
                                  "rankPath": "rank",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "imagePath": "cover",
                                  "hotPath": "hot",
                                  "rawHeatTextPath": "hot",
                                  "publishedAtPath": "publishedAt"
                                }
                                """
                ),
                5
        );

        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.coverSource()).isEqualTo("platform_cover");
        assertThat(item.coverConfidence()).isEqualTo(0.95D);
        assertThat(item.publishedAtRawText()).isEqualTo("2026-07-01T12:00:00+08:00");
        assertThat(item.publishedAtSource()).isEqualTo("json:publishedAtPath");
        assertThat(item.publishedAtPrecision()).isEqualTo("absolute");
        assertThat(item.publishedAtConfidence()).isGreaterThan(0.8D);
        assertThat(item.rankConfidence()).isEqualTo(1.0D);
        assertThat(item.metricType()).isEqualTo("unknownMetric");
        assertThat(item.metricConfidence()).isEqualTo(1.0D);
        assertThat(item.extractPathJson()).contains("\"title\":\"title\"");
        assertThat(item.fieldCoverageJson()).contains("\"cover\":true");
        assertThat(item.rawPayloadDigest()).isNotBlank();
    }

    @Test
    void suppressesSharedRankingDecorationImagesAsContentCovers() {
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> """
                {
                  "items": [
                    {"id":"1","title":"热点一","icon":"https://cdn.example.com/hot.png"},
                    {"id":"2","title":"热点二","icon":"https://cdn.example.com/hot.png"},
                    {"id":"3","title":"热点三","icon":"https://cdn.example.com/hot.png"},
                    {"id":"4","title":"热点四","icon":"https://cdn.example.com/item-four.jpg"}
                  ]
                }
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "ranking-decoration",
                        "榜单装饰图测试",
                        "json",
                        "https://example.com/hot",
                        """
                                {
                                  "apiUrl":"https://example.com/api/hot",
                                  "itemsPath":"items",
                                  "externalIdPath":"id",
                                  "titlePath":"title",
                                  "imagePath":"icon",
                                  "urlTemplate":"https://example.com/search?q={urlEncode:title}"
                                }
                                """
                ),
                10
        );

        assertThat(result.items()).hasSize(4);
        assertThat(result.items().subList(0, 3)).allSatisfy(item -> {
            assertThat(item.imageUrl()).isBlank();
            assertThat(item.coverSource()).isEqualTo("missing");
            assertThat(item.coverFallbackReason()).isEqualTo("shared_decorative_cover");
            assertThat(item.media()).isEmpty();
            assertThat(item.fieldCoverageJson()).contains("\"cover\":false");
        });
        assertThat(result.items().get(3).imageUrl()).isEqualTo("https://cdn.example.com/item-four.jpg");
    }

    @Test
    void parsesEspnOneFeedNestedNowPayload() {
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> """
                {
                  "status": "success",
                  "feed": [
                    {
                      "date": "2026-07-10T21:30:00Z",
                      "data": {
                        "now": [
                          {
                            "id": 49328194,
                            "contentKey": "49328194-1-293-1",
                            "type": "Story",
                            "eventId": 401881828,
                            "headline": "ESPN oneFeed can be collected by the generic JSON adapter",
                            "description": "No RSS bridge or authenticated session is required.",
                            "byline": "ESPN Staff",
                            "links": {
                              "web": {
                                "href": "https://www.espn.com/nba/story/_/id/49328194/example"
                              }
                            },
                            "images": [
                              {
                                "url": "https://a.espncdn.com/photo/example.jpg"
                              }
                            ]
                          }
                        ]
                      }
                    }
                  ]
                }
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "espn-nba-news",
                        "ESPN NBA News",
                        "json",
                        "https://www.espn.com/nba/",
                        """
                                {
                                  "apiUrl": "https://onefeed.fan.api.espn.com/apis/v3/cached/contentEngine/oneFeed/leagues/nba?offset=0",
                                  "sourceName": "ESPN NBA News",
                                  "itemsPath": "feed",
                                  "externalIdPath": "data.now[0].id|data.now[0].contentKey",
                                  "titlePath": "data.now[0].headline",
                                  "urlPath": "data.now[0].links.web.href",
                                  "summaryPath": "data.now[0].description|data.now[0].headline",
                                  "imagePath": "data.now[0].images[0].url",
                                  "authorPath": "data.now[0].byline",
                                  "publishedAtPath": "date",
                                  "rawHeatTextPath": "data.now[0].type",
                                  "metricPaths": {
                                    "eventId": "data.now[0].eventId",
                                    "contentType": "data.now[0].type"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result.partial()).isFalse();
        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.externalId()).isEqualTo("49328194");
        assertThat(item.title()).isEqualTo("ESPN oneFeed can be collected by the generic JSON adapter");
        assertThat(item.url()).isEqualTo("https://www.espn.com/nba/story/_/id/49328194/example");
        assertThat(item.description()).isEqualTo("No RSS bridge or authenticated session is required.");
        assertThat(item.imageUrl()).isEqualTo("https://a.espncdn.com/photo/example.jpg");
        assertThat(item.author()).isEqualTo("ESPN Staff");
        assertThat(item.publishedAt()).isEqualTo("2026-07-10T21:30:00Z");
        assertThat(item.rawHeatText()).isEqualTo("Story");
        assertThat(item.metricJson()).contains("\"eventId\":401881828");
    }

    @Test
    void publishedAtParserResolvesRelativeTimeWithEvidence() {
        HotspotPublishedAtParser.PublishedAtEvidence evidence = HotspotPublishedAtParser.parsePublishedAtEvidence(
                "3 小时前",
                "Asia/Shanghai",
                "2026-07-07T12:00:00Z"
        );

        assertThat(evidence.publishedAt()).isEqualTo("2026-07-07T09:00:00Z");
        assertThat(evidence.rawText()).isEqualTo("3 小时前");
        assertThat(evidence.precision()).isEqualTo("relative");
        assertThat(evidence.confidence()).isGreaterThan(0D);
        assertThat(evidence.observedAt()).isEqualTo("2026-07-07T12:00:00Z");
    }

    @Test
    void publishedAtParserDoesNotInventMissingSourceTime() {
        HotspotPublishedAtParser.PublishedAtEvidence evidence = HotspotPublishedAtParser.parsePublishedAtEvidence(
                "",
                "Asia/Shanghai",
                "2026-07-07T12:00:00Z"
        );

        assertThat(evidence.publishedAt()).isBlank();
        assertThat(evidence.rawText()).isBlank();
        assertThat(evidence.precision()).isEqualTo("missing");
        assertThat(evidence.confidence()).isZero();
        assertThat(evidence.observedAt()).isEqualTo("2026-07-07T12:00:00Z");
    }

    @Test
    void sendsPostBodyAndPublicHeadersThroughConfiguredRequestLoader() {
        AtomicReference<HotspotConfiguredRequest> capturedRequest = new AtomicReference<>();
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withRequestLoader(request -> {
            capturedRequest.set(request);
            return """
                    {
                      "items": [
                        {
                          "id": "post-json-1",
                          "title": "POST JSON source keeps request metadata",
                          "url": "https://example.com/post-json-1",
                          "hot": 128
                        }
                      ]
                    }
                    """;
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "example-post-json",
                        "Example POST JSON",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/rank/hot",
                                  "sourceName": "Example POST JSON",
                                  "referer": "https://example.com/hot",
                                  "method": "POST",
                                  "body": {
                                    "partner_id": "wap",
                                    "param": {
                                      "siteId": 1,
                                      "platformId": 2
                                    }
                                  },
                                  "headers": {
                                    "Origin": "https://example.com",
                                    "Accept-Language": "zh-CN,zh;q=0.9"
                                  },
                                  "itemsPath": "items",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "hotPath": "hot"
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        HotspotConfiguredRequest request = capturedRequest.get();
        assertThat(request.url()).isEqualTo("https://api.example.com/rank/hot");
        assertThat(request.referer()).isEqualTo("https://example.com/hot");
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.contentType()).isEqualTo("application/json; charset=utf-8");
        assertThat(request.body()).contains("\"partner_id\":\"wap\"");
        assertThat(request.body()).contains("\"siteId\":1");
        assertThat(request.headers()).containsEntry("Origin", "https://example.com");
        assertThat(request.headers()).containsEntry("Accept-Language", "zh-CN,zh;q=0.9");
    }

    @Test
    void parsesTencentNewsHotRankingAndExcludesProtocolDescriptionRow() {
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> """
                {
                  "ret": 0,
                  "idlist": [
                    {
                      "newslist": [
                        {
                          "id": "TIP2022042216544300",
                          "title": "腾讯新闻用户最关注的热点，每10分钟更新一次"
                        },
                        {
                          "id": "20260714A06BQZ00",
                          "title": "AI 内容平台进入新一轮产品竞争",
                          "url": "https://view.inews.qq.com/a/20260714A06BQZ00",
                          "shareUrl": "https://view.inews.qq.com/a/20260714A06BQZ00",
                          "abstract": "热点榜正文摘要",
                          "source": "腾讯新闻",
                          "timestamp": 1784008247,
                          "miniProShareImage": "https://inews.gtimg.com/demo.jpg",
                          "readCount": 14965,
                          "commentNum": 8,
                          "likeInfo": 263,
                          "shareCount": 160,
                          "hotEvent": {
                            "ranking": 1,
                            "hotScore": 905353
                          }
                        }
                      ]
                    }
                  ]
                }
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "qq-news-hot",
                        "腾讯新闻热点榜",
                        "json",
                        "https://news.qq.com/",
                        """
                                {
                                  "apiUrl": "https://r.inews.qq.com/gw/event/hot_ranking_list?page_size=50",
                                  "sourceName": "腾讯新闻热点榜",
                                  "referer": "https://news.qq.com/",
                                  "itemsPath": "idlist[0].newslist",
                                  "externalIdPath": "id",
                                  "rankPath": "hotEvent.ranking|ranking",
                                  "titlePath": "title|hotEvent.title",
                                  "urlPath": "url|surl|shareUrl",
                                  "urlTemplate": "https://new.qq.com/rain/a/{id}",
                                  "mobileUrlPath": "shareUrl|short_url",
                                  "summaryPath": "abstract|nlpAbstract|nlpContentAbstract|title",
                                  "imagePath": "miniProShareImage|thumbnails_big[0]|thumbnails[0]",
                                  "authorPath": "source|chlname|card.chlname",
                                  "hotPath": "hotEvent.hotScore|readCount|ranking",
                                  "rawHeatTextPath": "hotEvent.hotScore|readCount|ranking",
                                  "metricPaths": {
                                    "hotScore": "hotEvent.hotScore",
                                    "ranking": "hotEvent.ranking",
                                    "readCount": "readCount",
                                    "comments": "commentNum",
                                    "likes": "likeInfo",
                                    "shares": "shareCount"
                                  },
                                  "publishedAtPath": "timestamp|time",
                                  "excludePath": "id",
                                  "excludeContains": "TIP2022042216544300"
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.externalId()).isEqualTo("20260714A06BQZ00");
        assertThat(item.title()).isEqualTo("AI 内容平台进入新一轮产品竞争");
        assertThat(item.url()).isEqualTo("https://view.inews.qq.com/a/20260714A06BQZ00");
        assertThat(item.mobileUrl()).isEqualTo("https://view.inews.qq.com/a/20260714A06BQZ00");
        assertThat(item.rankNo()).isEqualTo(1);
        assertThat(item.hot()).isEqualTo(905353D);
        assertThat(item.author()).isEqualTo("腾讯新闻");
        assertThat(item.imageUrl()).isEqualTo("https://inews.gtimg.com/demo.jpg");
        assertThat(item.metricJson())
                .contains("\"hotScore\":905353")
                .contains("\"readCount\":14965")
                .contains("\"shares\":160");
    }

    @Test
    void sendsTencentVideoHotSearchPostBodyAndParsesNestedCards() {
        AtomicReference<HotspotConfiguredRequest> capturedRequest = new AtomicReference<>();
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withRequestLoader(request -> {
            capturedRequest.set(request);
            return """
                    {
                      "ret": 0,
                      "data": {
                        "card": {
                          "children_list": {
                            "list": {
                              "cards": [
                                {
                                  "id": "mzc00200nfe7al6",
                                  "params": {
                                    "cid": "mzc00200nfe7al6",
                                    "rank_num": "1",
                                    "title": "百花杀",
                                    "rec_normal_reason": "世家女陷害不成反落水",
                                    "sub_title": "冷情郡主绿茶太子谋真心",
                                    "rec_subtitle": "古装爱情",
                                    "image_url": "https://vcover-hz-pic.puui.qpic.cn/demo.jpg",
                                    "item_score": "0",
                                    "topic_label": "何与|孟子义"
                                  }
                                }
                              ]
                            }
                          }
                        }
                      }
                    }
                    """;
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "qqvideo-hot-search",
                        "腾讯视频电视剧热搜榜",
                        "json",
                        "https://v.qq.com/channel/tv",
                        """
                                {
                                  "apiUrl": "https://pbaccess.video.qq.com/trpc.vector_layout.page_view.PageService/getCard?video_appid=3000010&vversion_platform=2",
                                  "sourceName": "腾讯视频电视剧热搜榜",
                                  "referer": "https://v.qq.com/",
                                  "method": "POST",
                                  "contentType": "application/json; charset=utf-8",
                                  "body": {
                                    "page_params": {
                                      "rank_channel_id": "100113",
                                      "rank_name": "HotSearch",
                                      "rank_page_size": "30",
                                      "tab_name": "热搜榜",
                                      "tab_type": "hot_rank",
                                      "page_id": "scms_shake",
                                      "page_type": "scms_shake"
                                    },
                                    "page_context": {
                                      "page_index": "1"
                                    },
                                    "flip_info": {
                                      "page_module_id": "792ac_19e77",
                                      "sub_module_id": "20251106065177"
                                    }
                                  },
                                  "itemsPath": "data.card.children_list.list.cards",
                                  "externalIdPath": "id|params.cid",
                                  "rankPath": "params.rank_num",
                                  "titlePath": "params.title",
                                  "urlTemplate": "https://v.qq.com/x/cover/{id}.html",
                                  "summaryPath": "params.rec_normal_reason|params.sub_title|params.rec_subtitle",
                                  "imagePath": "params.image_url",
                                  "rawHeatTextPath": "params.rank_num",
                                  "metricPaths": {
                                    "rank": "params.rank_num",
                                    "itemScore": "params.item_score",
                                    "subtitle": "params.sub_title",
                                    "labels": "params.topic_label"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        HotspotConfiguredRequest request = capturedRequest.get();
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.contentType()).isEqualTo("application/json; charset=utf-8");
        assertThat(request.body())
                .contains("\"rank_channel_id\":\"100113\"")
                .contains("\"rank_name\":\"HotSearch\"")
                .contains("\"page_module_id\":\"792ac_19e77\"");
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.externalId()).isEqualTo("mzc00200nfe7al6");
        assertThat(item.title()).isEqualTo("百花杀");
        assertThat(item.url()).isEqualTo("https://v.qq.com/x/cover/mzc00200nfe7al6.html");
        assertThat(item.rankNo()).isEqualTo(1);
        assertThat(item.imageUrl()).isEqualTo("https://vcover-hz-pic.puui.qpic.cn/demo.jpg");
        assertThat(item.description()).isEqualTo("世家女陷害不成反落水");
        assertThat(item.metricJson()).contains("\"labels\":\"何与|孟子义\"");
    }

    @Test
    void parsesYouTubeMusicTrendingPostResponseWithDeepArrayPaths() {
        AtomicReference<HotspotConfiguredRequest> capturedRequest = new AtomicReference<>();
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withRequestLoader(request -> {
            capturedRequest.set(request);
            return """
                    {
                      "contents": {
                        "sectionListRenderer": {
                          "contents": [
                            {
                              "musicAnalyticsSectionRenderer": {
                                "content": {
                                  "videos": [
                                    {},
                                    {
                                      "videoViews": [
                                        {
                                          "id": "video-100",
                                          "title": "Reference-backed YouTube trending track",
                                          "channelName": "Example Channel",
                                          "videoDuration": 215,
                                          "chartEntryMetadata": {
                                            "currentPosition": 3
                                          },
                                          "artists": [
                                            {
                                              "name": "Example Artist"
                                            }
                                          ],
                                          "thumbnail": {
                                            "thumbnails": [
                                              {
                                                "url": "https://i.ytimg.com/vi/video-100/default.jpg"
                                              }
                                            ]
                                          }
                                        }
                                      ]
                                    }
                                  ]
                                }
                              }
                            }
                          ]
                        }
                      }
                    }
                    """;
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "youtube-music-trending",
                        "YouTube Music Trending US",
                        "json",
                        "https://charts.youtube.com/charts/TrendingVideos/us",
                        """
                                {
                                  "apiUrl": "https://charts.youtube.com/youtubei/v1/browse?alt=json&key=test",
                                  "sourceName": "YouTube Music Trending US",
                                  "method": "POST",
                                  "contentType": "application/json; charset=utf-8",
                                  "body": {
                                    "browseId": "FEmusic_analytics_charts_home",
                                    "query": "selected_chart=TRACKS"
                                  },
                                  "itemsPath": "contents.sectionListRenderer.contents[0].musicAnalyticsSectionRenderer.content.videos[1].videoViews",
                                  "externalIdPath": "id",
                                  "rankPath": "chartEntryMetadata.currentPosition",
                                  "titlePath": "title",
                                  "urlTemplate": "https://www.youtube.com/watch?v={id}",
                                  "summaryPath": "channelName",
                                  "imagePath": "thumbnail.thumbnails[0].url",
                                  "authorPath": "artists[0].name|channelName",
                                  "rawHeatTextPath": "chartEntryMetadata.currentPosition",
                                  "metricPaths": {
                                    "position": "chartEntryMetadata.currentPosition",
                                    "durationSeconds": "videoDuration"
                                  }
                                }
                                """
                ),
                5
        );

        HotspotConfiguredRequest request = capturedRequest.get();
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.body()).contains("\"browseId\":\"FEmusic_analytics_charts_home\"");
        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.externalId()).isEqualTo("video-100");
        assertThat(item.title()).isEqualTo("Reference-backed YouTube trending track");
        assertThat(item.url()).isEqualTo("https://www.youtube.com/watch?v=video-100");
        assertThat(item.rankNo()).isEqualTo(3);
        assertThat(item.author()).isEqualTo("Example Artist");
        assertThat(item.imageUrl()).isEqualTo("https://i.ytimg.com/vi/video-100/default.jpg");
        assertThat(item.metricJson()).contains("\"position\":3");
        assertThat(item.metricJson()).contains("\"durationSeconds\":215");
    }

    @Test
    void parsesCeaEarthquakeRootArrayAndSkipsEmptyEpicenters() {
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> """
                [
                  {
                    "id": "cea-100",
                    "epicenter": "四川宜宾市高县",
                    "orig_time": "2026-07-11 09:15:00",
                    "latitudes": "28.54",
                    "longitudes": "104.67",
                    "num_mag": "3.2",
                    "depth": "10"
                  },
                  {
                    "id": "cea-empty",
                    "epicenter": "",
                    "orig_time": "",
                    "latitudes": "",
                    "longitudes": "",
                    "num_mag": "",
                    "depth": ""
                  }
                ]
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "example-earthquake",
                        "示例地震速报",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://example.com/api/earthquakes",
                                  "sourceName": "示例地震速报",
                                  "itemsPath": "",
                                  "externalIdPath": "id",
                                  "titlePath": "epicenter",
                                  "urlTemplate": "https://example.com/earthquakes/{id}",
                                  "summaryPath": "epicenter",
                                  "hotPath": "num_mag",
                                  "rawHeatTextPath": "num_mag",
                                  "metricPaths": {
                                    "magnitude": "num_mag",
                                    "depthKm": "depth",
                                    "latitude": "latitudes",
                                    "longitude": "longitudes"
                                  },
                                  "publishedAtPath": "orig_time",
                                  "excludeRules": [
                                    {
                                      "path": "epicenter",
                                      "equals": ""
                                    }
                                  ]
                                }
                                """
                ),
                10
        );

        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.externalId()).isEqualTo("cea-100");
        assertThat(item.title()).isEqualTo("四川宜宾市高县");
        assertThat(item.hot()).isEqualTo(3.2D);
        assertThat(item.metricJson()).contains("\"magnitude\":3.2");
        assertThat(item.metricJson()).contains("\"depthKm\":10");
        assertThat(item.metricJson()).contains("\"latitude\":\"28.54\"");
        assertThat(item.metricJson()).contains("\"longitude\":\"104.67\"");
    }

    @Test
    void sendsPostFormBodyThroughConfiguredRequestLoader() {
        AtomicReference<HotspotConfiguredRequest> capturedRequest = new AtomicReference<>();
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withRequestLoader(request -> {
            capturedRequest.set(request);
            return """
                    {
                      "items": [
                        {
                          "id": "post-form-1",
                          "title": "POST form source keeps encoded request body",
                          "url": "https://example.com/post-form-1",
                          "hot": 64
                        }
                      ]
                    }
                    """;
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "example-post-form",
                        "Example POST Form",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/forum/hot",
                                  "sourceName": "Example POST Form",
                                  "referer": "https://example.com/forum",
                                  "method": "POST",
                                  "formBody": {
                                    "__output": "14",
                                    "keyword": "热点 灵感",
                                    "fid": "-7"
                                  },
                                  "itemsPath": "items",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "hotPath": "hot"
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        HotspotConfiguredRequest request = capturedRequest.get();
        assertThat(request.url()).isEqualTo("https://api.example.com/forum/hot");
        assertThat(request.referer()).isEqualTo("https://example.com/forum");
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.contentType()).isEqualTo("application/x-www-form-urlencoded; charset=utf-8");
        assertThat(request.body()).contains("__output=14");
        assertThat(request.body()).contains("keyword=%E7%83%AD%E7%82%B9+%E7%81%B5%E6%84%9F");
        assertThat(request.body()).contains("fid=-7");
    }

    @Test
    void extractsEmbeddedScriptJsonAndAppliesRegexExcludeRulesAndChinaLocalTime() {
        String body = """
                <html>
                  <body>
                    <script>
                      window.__HOTSPOT__ = {
                        "items": [
                          {
                            "id": "market-1",
                            "title": "【AI】算力平台继续升温",
                            "summary": "【快讯】 AI 算力板块午后快速拉升。",
                            "url": "/news/market-1",
                            "hot": "3.2万",
                            "publishedAt": "2026-07-01 16:30:00",
                            "status": "normal"
                          },
                          {
                            "id": "ad-1",
                            "title": "【广告】不应进入热点",
                            "summary": "广告内容",
                            "url": "/ad/1",
                            "hot": 99,
                            "publishedAt": "2026-07-01 16:40:00",
                            "status": "ad"
                          }
                        ]
                      };
                    </script>
                  </body>
                </html>
                """;
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> body);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "example-script-json",
                        "Example Script JSON",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://example.com/hot",
                                  "sourceName": "Example Script JSON",
                                  "referer": "https://example.com/hot",
                                  "itemsPath": "items",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "titleRegex": "^【([^】]+)】",
                                  "summaryPath": "summary",
                                  "summaryRegex": "^【[^】]+】\\\\s*(.*)$",
                                  "urlPath": "url",
                                  "hotPath": "hot",
                                  "publishedAtPath": "publishedAt",
                                  "excludeRules": [
                                    {"path": "status", "equals": "ad"}
                                  ]
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.externalId()).isEqualTo("market-1");
        assertThat(item.title()).isEqualTo("AI");
        assertThat(item.description()).isEqualTo("AI 算力板块午后快速拉升。");
        assertThat(item.url()).isEqualTo("https://example.com/news/market-1");
        assertThat(item.hot()).isEqualTo(32000D);
        assertThat(item.publishedAt()).isEqualTo("2026-07-01T08:30:00Z");
    }

    @Test
    void rendersChinaDatePlaceholdersInJsonApiUrlAndItemsPath() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        String month = today.format(DateTimeFormatter.ofPattern("MM"));
        String monthDay = today.format(DateTimeFormatter.ofPattern("MMdd"));
        AtomicReference<String> capturedUrl = new AtomicReference<>();
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> {
            capturedUrl.set(url);
            assertThat(referer).isEqualTo("https://baike.baidu.com/");
            return """
                    {
                      "%s": {
                        "%s": [
                          {
                            "title": "<a>历史事件进入热点素材池</a>",
                            "desc": "<p>用于测试日期路径渲染。</p>",
                            "year": "1937",
                            "type": "history",
                            "link": "https://baike.baidu.com/item/demo"
                          }
                        ]
                      }
                    }
                    """.formatted(month, monthDay);
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "baidu-baike-history",
                        "百度百科历史上的今天",
                        "json",
                        "https://baike.baidu.com/",
                        """
                                {
                                  "apiUrl": "https://baike.baidu.com/cms/home/eventsOnHistory/{todayMonth2}.json",
                                  "sourceName": "百度百科历史上的今天",
                                  "referer": "https://baike.baidu.com/",
                                  "itemsPath": "{todayMonth2}.{todayMonthDay4}",
                                  "externalIdPath": "link|title|year",
                                  "titlePath": "stripHtml:title",
                                  "urlPath": "link",
                                  "summaryPath": "stripHtml:desc|type",
                                  "rawHeatTextPath": "year",
                                  "metricPaths": {
                                    "year": "year",
                                    "type": "type"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(capturedUrl.get()).isEqualTo("https://baike.baidu.com/cms/home/eventsOnHistory/" + month + ".json");
        assertThat(result.partial()).isFalse();
        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.title()).isEqualTo("历史事件进入热点素材池");
        assertThat(item.description()).isEqualTo("用于测试日期路径渲染。");
        assertThat(item.url()).isEqualTo("https://baike.baidu.com/item/demo");
        assertThat(item.rawHeatText()).isEqualTo("1937");
        assertThat(item.metricJson()).contains("\"year\":\"1937\"", "\"type\":\"history\"");
    }

    @Test
    void rejectsSensitiveJsonApiRequestConfigBeforeFetching() {
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> {
            throw new AssertionError("sensitive config must be rejected before external fetch");
        });

        assertThatThrownBy(() -> adapter.fetch(
                new HotspotFetchChannelDTO(
                        "example-sensitive-json",
                        "Example Sensitive JSON",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/hot",
                                  "headers": {
                                    "Authorization": "Bearer private-token",
                                    "Cookie": "sid=private",
                                    "Host": "evil.example"
                                  },
                                  "body": {
                                    "sessionId": "private-session",
                                    "keyword": "hot"
                                  }
                                }
                                """
                ),
                5
        )).isInstanceOf(RuntimeException.class);

        assertThatThrownBy(() -> adapter.fetch(
                new HotspotFetchChannelDTO(
                        "example-sensitive-form-json",
                        "Example Sensitive Form JSON",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/hot",
                                  "method": "POST",
                                  "formBody": {
                                    "sessionId": "private-session",
                                    "keyword": "hot"
                                  }
                                }
                                """
                ),
                5
        )).isInstanceOf(RuntimeException.class);
    }

    @Test
    void preflightCanDeriveCookieHeaderWithoutStaticCookieConfig() {
        AtomicInteger requestCount = new AtomicInteger();
        AtomicReference<HotspotConfiguredRequest> mainRequest = new AtomicReference<>();
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withResponseLoader(request -> {
            if (requestCount.getAndIncrement() == 0) {
                assertThat(request.url()).isEqualTo("https://www.douyin.com/passport/general/login_guiding_strategy/?aid=6383");
                return new HotspotConfiguredRequest.Response(
                        "",
                        Map.of("Set-Cookie", List.of(
                                "passport_csrf_token=csrf-123; Path=/; HttpOnly",
                                "passport_csrf_token_default=ignored; Path=/"
                        ))
                );
            }
            mainRequest.set(request);
            return new HotspotConfiguredRequest.Response(
                    """
                            {
                              "data": {
                                "word_list": [
                                  {
                                    "sentence_id": "729001",
                                    "word": "抖音临时 Cookie 热榜",
                                    "event_time": "2026-07-07 10:00:00",
                                    "hot_value": 920000
                                  }
                                ]
                              }
                            }
                            """,
                    Map.of()
            );
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "douyin-hot",
                        "抖音",
                        "json",
                        "https://www.douyin.com/",
                        """
                                {
                                  "apiUrl": "https://www.douyin.com/aweme/v1/web/hot/search/list/?device_platform=webapp&aid=6383&channel=channel_pc_web&detail_list=1",
                                  "sourceName": "抖音",
                                  "preflight": {
                                    "url": "https://www.douyin.com/passport/general/login_guiding_strategy/?aid=6383",
                                    "captureCookies": true,
                                    "cookieNames": ["passport_csrf_token"]
                                  },
                                  "itemsPath": "data.word_list",
                                  "externalIdPath": "sentence_id",
                                  "titlePath": "word",
                                  "urlTemplate": "https://www.douyin.com/hot/{sentence_id}",
                                  "hotPath": "hot_value",
                                  "rawHeatTextPath": "hot_value",
                                  "publishedAtPath": "event_time"
                                }
                                """
                ),
                5
        );

        assertThat(requestCount.get()).isEqualTo(2);
        assertThat(mainRequest.get().runtimeHeaders()).containsEntry("Cookie", "passport_csrf_token=csrf-123");
        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.externalId()).isEqualTo("729001");
        assertThat(item.title()).isEqualTo("抖音临时 Cookie 热榜");
        assertThat(item.url()).isEqualTo("https://www.douyin.com/hot/729001");
        assertThat(item.hot()).isEqualTo(920000D);
        assertThat(item.publishedAt()).isEqualTo("2026-07-07T02:00:00Z");
    }

    @Test
    void httpSequenceCanCaptureRuntimeValuesCookiesAndRenderMainRequest() {
        AtomicInteger requestCount = new AtomicInteger();
        AtomicReference<HotspotConfiguredRequest> mainRequest = new AtomicReference<>();
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withResponseLoader(request -> {
            int index = requestCount.getAndIncrement();
            if (index == 0) {
                assertThat(request.url()).isEqualTo("https://www.example.com/bootstrap");
                return new HotspotConfiguredRequest.Response(
                        "<html><script>window.__nonce__ = 'nonce-123';</script></html>",
                        Map.of("Set-Cookie", List.of("sid=runtime-session; Path=/; HttpOnly"))
                );
            }
            mainRequest.set(request);
            return new HotspotConfiguredRequest.Response(
                    """
                            {
                              "items": [
                                {
                                  "id": "runtime-1",
                                  "title": "多步捕获变量进入热点",
                                  "url": "/runtime-1",
                                  "hot": 1800
                                }
                              ]
                            }
                            """,
                    Map.of()
            );
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "sequence-json",
                        "Sequence JSON",
                        "json",
                        "https://www.example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/hot",
                                  "sourceName": "Sequence JSON",
                                  "referer": "https://www.example.com/hot",
                                  "httpSequence": [
                                    {
                                      "name": "bootstrap",
                                      "url": "https://www.example.com/bootstrap",
                                      "captureCookies": true,
                                      "cookieNames": ["sid"],
                                      "captures": {
                                        "nonce": {
                                          "from": "bodyRegex",
                                          "regex": "__nonce__ = '([^']+)'"
                                        }
                                      }
                                    }
                                  ],
                                  "queryParams": {
                                    "challenge": "{capture.nonce}"
                                  },
                                  "headers": {
                                    "X-Hotspot-Nonce": "{capture.nonce}"
                                  },
                                  "itemsPath": "items",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "hotPath": "hot"
                                }
                                """
                ),
                5
        );

        assertThat(requestCount.get()).isEqualTo(2);
        assertThat(mainRequest.get().url()).isEqualTo("https://api.example.com/hot?challenge=nonce-123");
        assertThat(mainRequest.get().headers()).containsEntry("X-Hotspot-Nonce", "nonce-123");
        assertThat(mainRequest.get().runtimeHeaders()).containsEntry("Cookie", "sid=runtime-session");
        assertThat(result.items()).hasSize(1);
        assertThat(result.items().getFirst().title()).isEqualTo("多步捕获变量进入热点");
    }

    @Test
    void signs51CtoRequestWithCapturedPublicToken() {
        AtomicReference<HotspotConfiguredRequest> mainRequest = new AtomicReference<>();
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withResponseLoader(request -> {
            if (request.url().contains("/api/token-get")) {
                return new HotspotConfiguredRequest.Response(
                        """
                                {"data":{"data":{"token":"public-token"}}}
                                """,
                        Map.of()
                );
            }
            mainRequest.set(request);
            return new HotspotConfiguredRequest.Response(
                    """
                            {"data":{"data":{"list":[
                              {"source_id":"51cto-1","title":"51CTO item","url":"https://www.51cto.com/article/1"}
                            ]}}}
                            """,
                    Map.of()
            );
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "51cto-recommend",
                        "51CTO 推荐榜",
                        "json",
                        "https://www.51cto.com/",
                        """
                                {
                                  "apiUrl":"https://api-media.51cto.com/index/index/recommend",
                                  "signatureType":"51cto",
                                  "signaturePath":"index/index/recommend",
                                  "signatureCaptureName":"sessionValue",
                                  "httpSequence":[
                                    {
                                      "url":"https://api-media.51cto.com/api/token-get",
                                      "captures":{
                                        "sessionValue":{"from":"jsonPath","path":"data.data.token"}
                                      }
                                    }
                                  ],
                                  "queryParams":{
                                    "page":"1",
                                    "page_size":"50",
                                    "limit_time":"0",
                                    "name_en":"",
                                    "timestamp":"1710000000000"
                                  },
                                  "itemsPath":"data.data.list",
                                  "externalIdPath":"source_id",
                                  "titlePath":"title",
                                  "urlPath":"url"
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        assertThat(mainRequest.get().url())
                .contains("token=public-token")
                .contains("timestamp=1710000000000")
                .contains("sign=");
        assertThat(mainRequest.get().url()).doesNotContain("sessionValue");
    }

    @Test
    void paginatesConfiguredJsonApiRequestsUntilLimit() {
        AtomicInteger requestCount = new AtomicInteger();
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withResponseLoader(request -> {
            int page = requestCount.incrementAndGet();
            assertThat(request.url()).isEqualTo("https://api.example.com/hot?page=" + page);
            return new HotspotConfiguredRequest.Response(
                    """
                            {
                              "items": [
                                {
                                  "id": "page-%d",
                                  "title": "分页热点 %d",
                                  "url": "https://example.com/page-%d",
                                  "hot": %d
                                }
                              ]
                            }
                            """.formatted(page, page, page, 1000 - page),
                    Map.of()
            );
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "paged-json",
                        "Paged JSON",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/hot",
                                  "sourceName": "Paged JSON",
                                  "queryParams": {
                                    "page": "{page}"
                                  },
                                  "pagination": {
                                    "pageParam": "page",
                                    "startPage": 1,
                                    "maxPages": 3
                                  },
                                  "itemsPath": "items",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "hotPath": "hot"
                                }
                                """
                ),
                2
        );

        assertThat(requestCount.get()).isEqualTo(2);
        assertThat(result.items()).extracting(HotspotFetchedItem::title)
                .containsExactly("分页热点 1", "分页热点 2");
    }

    @Test
    void paginatesConfiguredJsonApiWithCursorUntilHasMoreFalse() {
        AtomicInteger requestCount = new AtomicInteger();
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withResponseLoader(request -> {
            int index = requestCount.incrementAndGet();
            if (index == 1) {
                assertThat(request.url()).isEqualTo("https://api.example.com/hot?cursor=first");
                return new HotspotConfiguredRequest.Response(
                        """
                                {
                                  "data": {
                                    "items": [
                                      {
                                        "id": "cursor-1",
                                        "title": "第一页 cursor 热点",
                                        "url": "https://example.com/cursor-1",
                                        "hot": 900
                                      }
                                    ],
                                    "hasMore": true,
                                    "nextCursor": "second"
                                  }
                                }
                                """,
                        Map.of()
                );
            }
            assertThat(request.url()).isEqualTo("https://api.example.com/hot?cursor=second");
            return new HotspotConfiguredRequest.Response(
                    """
                            {
                              "data": {
                                "items": [
                                  {
                                    "id": "cursor-2",
                                    "title": "第二页 cursor 热点",
                                    "url": "https://example.com/cursor-2",
                                    "hot": 800
                                  }
                                ],
                                "hasMore": false,
                                "nextCursor": "third"
                              }
                            }
                            """,
                    Map.of()
            );
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "cursor-json",
                        "Cursor JSON",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/hot",
                                  "sourceName": "Cursor JSON",
                                  "queryParams": {
                                    "cursor": "{cursor}"
                                  },
                                  "pagination": {
                                    "startCursor": "first",
                                    "cursorVariable": "cursor",
                                    "nextCursorPath": "data.nextCursor",
                                    "hasMorePath": "data.hasMore",
                                    "maxPages": 5,
                                    "stopWhenEmpty": true
                                  },
                                  "itemsPath": "data.items",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "hotPath": "hot"
                                }
                                """
                ),
                10
        );

        assertThat(requestCount.get()).isEqualTo(2);
        assertThat(result.items()).extracting(HotspotFetchedItem::externalId)
                .containsExactly("cursor-1", "cursor-2");
        assertThat(result.diagnosticJson())
                .contains("\"usedPagination\":true")
                .contains("\"requestCount\":2")
                .contains("\"pageCount\":2")
                .contains("\"parsedItemCount\":2");
    }

    @Test
    void marksHeatSignalAsRankFallbackWhenJsonHotMetricMissing() {
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> """
                {
                  "items": [
                    {
                      "id": "rank-only-1",
                      "title": "只有排名没有热度的热点",
                      "url": "https://example.com/rank-only-1",
                      "rank": 2
                    }
                  ]
                }
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "rank-only-json",
                        "Rank Only JSON",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/rank-only",
                                  "sourceName": "Rank Only JSON",
                                  "itemsPath": "items",
                                  "externalIdPath": "id",
                                  "rankPath": "rank",
                                  "titlePath": "title",
                                  "urlPath": "url"
                                }
                                """
                ),
                5
        );

        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.hot()).isGreaterThan(0D);
        assertThat(item.rawHeatValue()).isEqualTo(0D);
        assertThat(item.heatSignalType()).isEqualTo("rankFallback");
        assertThat(item.heatConfidence()).isLessThan(0.5D);
        assertThat(result.diagnosticJson()).contains("\"emptyReason\":\"\"");
    }

    @Test
    void defersWorkerRequiredJsonSourceWithoutFetching() {
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> {
            throw new AssertionError("worker-required source must not use Java HTTP adapter");
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "worker-required-json",
                        "Worker Required JSON",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/protected-hot",
                                  "sourceName": "Worker Required JSON",
                                  "requiresBrowser": true,
                                  "requiresLogin": true,
                                  "itemsPath": "items",
                                  "titlePath": "title"
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).isEmpty();
        assertThat(result.partial()).isTrue();
        assertThat(result.blockedStage()).isEqualTo("auth");
        assertThat(result.diagnosticJson())
                .contains("\"requiresAdapter\":true")
                .contains("\"requiresBrowser\":true")
                .contains("\"requiresLogin\":true");
    }

    @Test
    void coolapkSignatureStrategyAddsRuntimeHeadersWithoutStaticTokenConfig() {
        AtomicReference<HotspotConfiguredRequest> capturedRequest = new AtomicReference<>();
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withRequestLoader(request -> {
            capturedRequest.set(request);
            return """
                    {
                      "data": [
                        {
                          "id": "feed-1",
                          "message": "酷安签名热榜",
                          "tpic": "https://image.example.com/feed-1.png",
                          "username": "Cool User",
                          "ttitle": "今日热门",
                          "shareUrl": "https://www.coolapk.com/feed/1"
                        }
                      ]
                    }
                    """;
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "coolapk-hot",
                        "酷安",
                        "json",
                        "https://www.coolapk.com/",
                        """
                                {
                                  "apiUrl": "https://api.coolapk.com/v6/page/dataList",
                                  "sourceName": "酷安",
                                  "queryParams": {
                                    "url": "/feed/statList?cacheExpires=300&statType=day&sortField=detailnum&title=今日热门&page=1"
                                  },
                                  "signatureStrategy": "coolapk_app_token",
                                  "signatureDeviceId": "device-fixed",
                                  "signatureNowSeconds": "1800000000",
                                  "itemsPath": "data",
                                  "externalIdPath": "id",
                                  "titlePath": "message",
                                  "urlPath": "shareUrl",
                                  "imagePath": "tpic",
                                  "summaryPath": "ttitle",
                                  "authorPath": "username"
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        HotspotConfiguredRequest request = capturedRequest.get();
        assertThat(request.headers()).doesNotContainKeys("X-App-Token", "Cookie", "Authorization");
        assertThat(request.runtimeHeaders())
                .containsEntry("X-Requested-With", "XMLHttpRequest")
                .containsEntry("X-App-Id", "com.coolapk.market")
                .containsEntry("X-Sdk-Int", "29")
                .containsEntry("X-App-Version", "11.0");
        assertThat(request.runtimeHeaders().get("User-Agent"))
                .contains("Dalvik/2.1.0")
                .contains("+CoolMarket/11.0-2101202");
        assertThat(request.runtimeHeaders().get("X-App-Token"))
                .contains("device-fixed")
                .endsWith("0x6b49d200");
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.title()).isEqualTo("酷安签名热榜");
        assertThat(item.imageUrl()).isEqualTo("https://image.example.com/feed-1.png");
        assertThat(item.author()).isEqualTo("Cool User");
    }

    @Test
    void parsesDongchediTodayNewsFromEmbeddedNextData() {
        String body = """
                <html>
                  <head>
                    <script>window.__NOISE__ = {"items":[{"title":"错误脚本"}]};</script>
                  </head>
                  <body>
                  <main>%s</main>
                  <script crossorigin="anonymous" id="__NEXT_DATA__" type="application/json" nonce="test">
                    {
                      "props": {
                        "pageProps": {
                          "todayNews": {
                            "head_article": [
                              {"gid_str":"1001","title":"懂车帝头条一","article_type":2,"hot":1}
                            ],
                            "content_article": [
                              {"gid_str":"1002","title":"懂车帝热门二","article_type":1,"hot":0},
                              {"gid_str":"1003","title":"懂车帝热门三","article_type":2,"hot":0}
                            ]
                          }
                        }
                      }
                    }
                  </script>
                  <script>window.__MORE_NOISE__ = {"props":{"pageProps":{}}};</script>
                  </body>
                </html>
                """.formatted("普通页面内容".repeat(1000));
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> body);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "dongchedi-hot",
                        "懂车帝今日热门",
                        "json",
                        "https://www.dongchedi.com/",
                        """
                                {
                                  "apiUrl": "https://www.dongchedi.com/",
                                  "jsonScriptSelector": "script#__NEXT_DATA__",
                                  "itemsPath": "$.props.pageProps.todayNews.*[*]",
                                  "externalIdPath": "gid_str",
                                  "titlePath": "title",
                                  "urlTemplate": "https://www.dongchedi.com/search?keyword={urlEncode:title}"
                                }
                                """
                ),
                30
        );

        assertThat(result.items()).extracting(HotspotFetchedItem::title)
                .containsExactly("懂车帝头条一", "懂车帝热门二", "懂车帝热门三");
        assertThat(result.items()).extracting(HotspotFetchedItem::rankNo)
                .containsExactly(1, 2, 3);
        assertThat(result.items().getFirst().url())
                .isEqualTo("https://www.dongchedi.com/search?keyword=%E6%87%82%E8%BD%A6%E5%B8%9D%E5%A4%B4%E6%9D%A1%E4%B8%80");
    }

    @Test
    void liveProbeDongchediEmbeddedNextDataWhenExplicitlyEnabled() {
        Assumptions.assumeTrue(
                Boolean.getBoolean("hotspot.dongchediLiveProbe"),
                "set -Dhotspot.dongchediLiveProbe=true to run the bounded live probe"
        );
        HotspotFetchClient client = new HotspotFetchClient();
        try {
            HotspotFetchResult result = client.fetchJsonApi(
                    new HotspotFetchChannelDTO(
                            "dongchedi-hot",
                            "懂车帝今日热门",
                            "json",
                            "https://www.dongchedi.com/",
                            """
                                    {
                                      "apiUrl":"https://www.dongchedi.com/",
                                      "headers":{
                                        "User-Agent":"Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/138.0.0.0 Safari/537.36",
                                        "Referer":"https://www.dongchedi.com/"
                                      },
                                      "jsonScriptSelector":"script#__NEXT_DATA__",
                                      "itemsPath":"$.props.pageProps.todayNews.*[*]",
                                      "externalIdPath":"gid_str",
                                      "titlePath":"title",
                                      "urlTemplate":"https://www.dongchedi.com/search?keyword={urlEncode:title}",
                                      "sourceName":"懂车帝今日热门"
                                    }
                                    """
                    ),
                    5
            );

            assertThat(result.items())
                    .withFailMessage("懂车帝真实 JSON 抓取未解析出条目，diagnostic=%s", result.diagnosticJson())
                    .isNotEmpty()
                    .hasSizeLessThanOrEqualTo(5);
            assertThat(result.items()).allSatisfy(item -> {
                assertThat(item.title()).isNotBlank();
                assertThat(item.url()).startsWith("https://www.dongchedi.com/search?keyword=");
            });
        } finally {
            client.closeHttpRuntime();
        }
    }

    @Test
    void xiaohongshuHeaderStrategyKeepsFixedClientHeadersOutOfChannelConfig() {
        AtomicReference<HotspotConfiguredRequest> capturedRequest = new AtomicReference<>();
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withResponseLoader(request -> {
            capturedRequest.set(request);
            return new HotspotConfiguredRequest.Response(
                    """
                            {
                              "success": true,
                              "data": {
                                "items": [
                                  {"id":"dora_1","title":"小红书实时热点","score":"903.4w","word_type":"热"}
                                ]
                              }
                            }
                            """,
                    Map.of()
            );
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "xiaohongshu-hot",
                        "小红书实时热榜",
                        "json",
                        "https://www.xiaohongshu.com/",
                        """
                                {
                                  "apiUrl": "https://edith.xiaohongshu.com/api/sns/v1/search/hot_list",
                                  "runtimeHeaderStrategy": "xiaohongshu_hot_list",
                                  "itemsPath": "data.items",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "hotPath": "score"
                                }
                                """
                ),
                30
        );

        assertThat(result.items()).hasSize(1);
        HotspotConfiguredRequest request = capturedRequest.get();
        assertThat(request.headers()).isEmpty();
        assertThat(request.runtimeHeaders())
                .containsEntry("Referer", "https://app.xhs.cn/")
                .containsEntry("xy-direction", "22")
                .containsKeys("shield", "xy-platform-info", "xy-common-params");
        assertThat(request.runtimeHeaders().get("User-Agent"))
                .contains("iPhone")
                .contains("MicroMessenger");
        assertThat(request.runtimeHeaders().keySet())
                .allMatch(HotspotConfiguredHeaderPolicy::isAllowedRuntimeRequestHeader);
        assertThat(result.items().getFirst().title()).isEqualTo("小红书实时热点");
        assertThat(result.items().getFirst().rawHeatText()).isEqualTo("903.4w");
    }

    @Test
    void resolvesJsonItemsThroughReferenceTemplatesForEmbeddedState() {
        String body = """
                <html>
                  <script>
                    window.__APOLLO_STATE__ = {
                      "defaultClient": {
                        "ROOT_QUERY": {
                          "visionHotRank({\\"page\\":\\"home\\"})": {
                            "id": "HotRankData:home"
                          }
                        },
                        "HotRankData:home": {
                          "items": [
                            {"id": "VisionHotRankItem:kw-one"},
                            {"id": "VisionHotRankItem:pinned"}
                          ]
                        },
                        "VisionHotRankItem:kw-one": {
                          "name": "快手内嵌状态热点",
                          "iconUrl": "https://static.example.com/kw-one.png",
                          "tagType": "普通"
                        },
                        "VisionHotRankItem:pinned": {
                          "name": "置顶内容",
                          "iconUrl": "https://static.example.com/pinned.png",
                          "tagType": "置顶"
                        }
                      }
                    };
                  </script>
                </html>
                """;
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> body);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "kuaishou-hot",
                        "快手",
                        "json",
                        "https://www.kuaishou.com/",
                        """
                                {
                                  "apiUrl": "https://www.kuaishou.com/?isHome=1",
                                  "sourceName": "快手",
                                  "itemsPathValuePath": "defaultClient.ROOT_QUERY.visionHotRank({\\\\\\"page\\\\\\":\\\\\\"home\\\\\\"}).id",
                                  "itemsPathTemplate": "defaultClient.{value}.items",
                                  "itemRefPath": "id",
                                  "itemPathTemplate": "defaultClient.{id}",
                                  "externalIdPath": "id",
                                  "titlePath": "name",
                                  "urlTemplate": "https://www.kuaishou.com/search/video?searchKey={urlEncode:name}",
                                  "imagePath": "iconUrl",
                                  "excludeRules": [
                                    {"path": "tagType", "equals": "置顶"}
                                  ]
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.externalId()).isEqualTo("VisionHotRankItem:kw-one");
        assertThat(item.title()).isEqualTo("快手内嵌状态热点");
        assertThat(item.url()).isEqualTo("https://www.kuaishou.com/search/video?searchKey=%E5%BF%AB%E6%89%8B%E5%86%85%E5%B5%8C%E7%8A%B6%E6%80%81%E7%83%AD%E7%82%B9");
        assertThat(item.imageUrl()).isEqualTo("https://static.example.com/kw-one.png");
        assertThat(item.rankNo()).isEqualTo(1);
    }

    @Test
    void resolvesCurrentKuaishouApolloObjectKeyContainingDots() {
        String body = """
                <html>
                  <script>
                    window.__APOLLO_STATE__={
                      "defaultClient": {
                        "$ROOT_QUERY.visionHotRank({\\"page\\":\\"home\\"})": {
                          "items": [
                            {"id": "VisionHotRankItem:pinned"},
                            {"id": "VisionHotRankItem:kw-one"}
                          ]
                        },
                        "VisionHotRankItem:pinned": {
                          "id": "置顶内容",
                          "name": "置顶内容",
                          "tagType": "置顶"
                        },
                        "VisionHotRankItem:kw-one": {
                          "id": "快手热点一",
                          "name": "快手热点一",
                          "iconUrl": "https://static.example.com/kw-one.png",
                          "tagType": "普通"
                        }
                      }
                    };
                  </script>
                </html>
                """;
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> body);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "kuaishou-hot",
                        "快手",
                        "json",
                        "https://www.kuaishou.com/",
                        """
                                {
                                  "apiUrl": "https://www.kuaishou.com/?isHome=1",
                                  "sourceName": "快手",
                                  "itemsPath": "defaultClient['$ROOT_QUERY.visionHotRank({\\"page\\":\\"home\\"})'].items",
                                  "itemRefPath": "id",
                                  "itemPathTemplate": "defaultClient['{id}']",
                                  "externalIdPath": "id",
                                  "titlePath": "name",
                                  "urlTemplate": "https://www.kuaishou.com/search/video?searchKey={urlEncode:name}",
                                  "imagePath": "iconUrl",
                                  "excludeRules": [
                                    {"path": "tagType", "equals": "置顶"}
                                  ]
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        assertThat(result.items().getFirst().title()).isEqualTo("快手热点一");
    }

    @Test
    void parsesQqMusicPopularityRankingPayload() {
        JsonApiHotspotAdapter adapter = JsonApiHotspotAdapter.withBodyLoader((url, referer) -> {
            assertThat(referer).isEqualTo("https://y.qq.com/");
            return """
                    {
                      "songlist": [
                        {
                          "Franking_value": "126.8万",
                          "cur_count": "1268000",
                          "old_count": "1100000",
                          "data": {
                            "songid": 10001,
                            "songmid": "song-mid-10001",
                            "songname": "流行指数测试歌曲",
                            "albumname": "测试专辑",
                            "albummid": "album-mid-10001",
                            "singer": [{"name": "测试歌手"}]
                          }
                        }
                      ]
                    }
                    """;
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "qq-music-popularity-index",
                        "QQ 音乐流行指数榜",
                        "json",
                        "https://y.qq.com/n/ryqq/toplist/4",
                        """
                                {
                                  "apiUrl": "https://c.y.qq.com/v8/fcg-bin/fcg_v8_toplist_cp.fcg?topid=4&format=json",
                                  "referer": "https://y.qq.com/",
                                  "itemsPath": "songlist",
                                  "externalIdPath": "data.songmid|data.songid",
                                  "titlePath": "data.songname",
                                  "urlTemplate": "https://y.qq.com/n/ryqq/songDetail/{data.songmid}",
                                  "imageUrlTemplate": "https://y.gtimg.cn/music/photo_new/T002R300x300M000{data.albummid}.jpg",
                                  "summaryPath": "data.albumname",
                                  "authorPath": "data.singer[0].name",
                                  "hotPath": "Franking_value|cur_count",
                                  "rawHeatTextPath": "Franking_value|cur_count",
                                  "metricPaths": {
                                    "popularity": "Franking_value",
                                    "currentCount": "cur_count",
                                    "previousCount": "old_count"
                                  }
                                }
                                """
                ),
                30
        );

        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.externalId()).isEqualTo("song-mid-10001");
        assertThat(item.title()).isEqualTo("流行指数测试歌曲");
        assertThat(item.description()).isEqualTo("测试专辑");
        assertThat(item.author()).isEqualTo("测试歌手");
        assertThat(item.url()).isEqualTo("https://y.qq.com/n/ryqq/songDetail/song-mid-10001");
        assertThat(item.imageUrl()).isEqualTo(
                "https://y.gtimg.cn/music/photo_new/T002R300x300M000album-mid-10001.jpg"
        );
        assertThat(item.hot()).isEqualTo(1_268_000D);
        assertThat(item.rawHeatText()).isEqualTo("126.8万");
        assertThat(item.rankNo()).isEqualTo(1);
        assertThat(item.metricJson())
                .contains("\"popularity\":1268000")
                .contains("\"currentCount\":1268000")
                .contains("\"previousCount\":1100000");
    }

    private HotspotFetchChannelDTO channel(String collectMode) {
        return new HotspotFetchChannelDTO("test", "Test", collectMode, "https://example.com/", "{}");
    }
}
