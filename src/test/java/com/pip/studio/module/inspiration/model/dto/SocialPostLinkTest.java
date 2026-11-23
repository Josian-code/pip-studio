package com.pip.studio.module.inspiration.model.dto;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class SocialPostLinkTest {
    @Test
    void splitsOnlyAnExplicitQuotedStatusFromParentText() {
        String page = "https://x.com/ai_xiaomu/status/2124657933556334949";
        String quote = "<a href='https://x.com/CrazyKaomei/status/2124468488836428183'>最近比较忙，其实都是 @AveryRunsAI 在迭代。</a>";
        String parent = "大家需要啥风格的动漫 ip skill 就给烤妹儿提需求，顶级审美！";
        assertThat(SocialPostLink.fromHtml("<p>" + parent + "</p><blockquote>" + quote + "</blockquote>", page))
                .singleElement().extracting(SocialPostLink::parentPostText).isEqualTo(parent);
        assertThat(SocialPostLink.fromHtml("<p>" + parent + quote + "</p>", page))
                .singleElement().extracting(SocialPostLink::parentPostText).isNull();
    }
}
