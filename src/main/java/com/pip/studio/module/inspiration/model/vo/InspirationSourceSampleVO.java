package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import com.pip.studio.module.external.hotspot.HotspotFeedContentPolicy;
import com.pip.studio.module.inspiration.model.dto.SocialPostLink;
import lombok.Builder;
import lombok.Value;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;

/**
 * 新增来源识别样例。
 */
@Value
@Builder
@JsonDeserialize(builder = InspirationSourceSampleVO.InspirationSourceSampleVOBuilder.class)
@Schema(name = "InspirationSourceSampleVO", description = "新增来源识别样例")
public class InspirationSourceSampleVO {

    @JsonPOJOBuilder(withPrefix = "")
    public static class InspirationSourceSampleVOBuilder {}

    String title;
    String url;
    String publishedAt;
    String summary;
    java.util.List<SocialPostLink> postLinks;
    String author;
    String imageUrl;
    @Builder.Default
    java.util.List<com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO> media = java.util.List.of();

    public static java.util.List<InspirationSourceSampleVO> from(
            java.util.List<com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem> items, int limit) {
        if (items == null) return java.util.List.of();
        return items.stream().filter(item -> item != null && !item.title().isBlank()).limit(limit)
                .map(item -> builder().title(item.title()).url(item.url()).publishedAt(item.publishedAt())
                        .summary(HotspotFeedContentPolicy.displaySummary(item.url(), item.description(), item.contentBody()))
                        .postLinks(SocialPostLink.fromHtml(item.contentBody(), item.url()))
                        .author(item.author()).imageUrl(item.imageUrl())
                        .media(item.media().stream().limit(12).toList()).build()).toList();
    }
}
