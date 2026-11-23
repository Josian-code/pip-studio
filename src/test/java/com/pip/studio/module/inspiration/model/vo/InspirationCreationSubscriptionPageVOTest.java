package com.pip.studio.module.inspiration.model.vo;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InspirationCreationSubscriptionPageVOTest {
    @Test
    void projectsCardPreviewAndPreservesLongIdsAndCursor() {
        var time = LocalDateTime.of(2026, 10, 26, 10, 0);
        var item = InspirationSubscriptionItemVO.builder().itemId(Long.MAX_VALUE)
                .channelName("订阅频道").inspirationType("image").title("来源标题")
                .summary("来源摘要").coverSourceUrl("/cover.jpg").platformLogoSourceUrl("/logo.svg")
                .feedTime(time).build();
        var result = InspirationCreationSubscriptionPageVO.from(InspirationSubscriptionPageVO.builder()
                .items(List.of(item)).hasMore(true).nextCursorItemId(Long.MAX_VALUE)
                .nextCursorFeedTime(time.toString()).build());
        assertThat(result.items()).hasSize(1);
        assertThat(result.items().getFirst().itemId()).isEqualTo(Long.toString(Long.MAX_VALUE));
        assertThat(result.items().getFirst().summary()).isEqualTo("来源摘要");
        assertThat(result.items().getFirst().coverUrl()).isEqualTo("/cover.jpg");
        assertThat(result.items().getFirst().platformLogoUrl()).isEqualTo("/logo.svg");
        assertThat(result.items().getFirst().publishedTime()).isEqualTo(time);
        assertThat(result.nextCursorItemId()).isEqualTo(Long.toString(Long.MAX_VALUE));
        assertThat(result.nextCursorFeedTime()).isEqualTo(time.toString());
        assertThat(result.hasMore()).isTrue();
    }
}
