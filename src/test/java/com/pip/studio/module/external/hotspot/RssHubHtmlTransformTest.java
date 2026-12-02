package com.pip.studio.module.external.hotspot;

import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.model.form.InspirationHtmlSubscriptionForm;
import com.pip.studio.module.inspiration.service.hotspot.HotspotSourceFetchService;
import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;
import com.pip.studio.module.inspiration.service.ops.RssHubHtmlTransform;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RssHubHtmlTransformTest {
    @Test
    void exportedRoutePreservesSelectorDelimitersAndRunsThroughSubscriptionCollector() {
        String page = "https://example.com/news/?lang=zh&key=a%2Bb";
        var form = new InspirationHtmlSubscriptionForm();
        form.setName("科技 & 设计 + RSS");
        form.setItemSelector("article[data-tag='A&B']");
        form.setTitleSelector("h2");
        form.setLinkSelector("a");
        var config = HotspotSubscriptionProviderProperties.sourceConfig(RssHubHtmlTransform.address(page, form), "");
        var request = new HotspotFetchChannelDTO("transform-test", "", "rss", "", config.toString());
        var client = new HotspotFetchClient((url, referer) -> {
            if (url.endsWith("/robots.txt")) return "User-agent: *\nAllow: /";
            assertThat(url).isEqualTo(page);
            return "<article data-tag='A&B'><h2>发布公告</h2><a href='/post/1'>阅读</a></article>";
        });
        var result = new HotspotSourceFetchService(client).fetchResult(request, 30);
        assertThat(result.items()).singleElement().satisfies(item -> {
            assertThat(item.title()).isEqualTo("发布公告");
            assertThat(item.url()).isEqualTo("https://example.com/post/1");
        });
        assertThat(RssHubHtmlTransform.htmlConfig(config.path("route").asText(), "").path("sourceName").asText())
                .isEqualTo(form.getName());
    }
}
