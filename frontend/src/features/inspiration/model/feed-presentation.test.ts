import { describe, expect, it } from "vitest";

import type { InspirationSubscriptionItem } from "../api";
import {
  formatInspirationFeedTime,
  inspirationIndustryLabels,
  inspirationMediaPosterUrl,
  inspirationPlayableMediaUrl,
  inspirationMediaUrl,
  inspirationMetricDisplays,
} from "./feed-presentation";

function item(overrides: Partial<InspirationSubscriptionItem> = {}): InspirationSubscriptionItem {
  return {
    channelId: 71,
    channelKey: "design-feed",
    channelName: "设计订阅",
    inspirationType: "image",
    itemId: 501,
    title: "产品界面灵感",
    unread: false,
    ...overrides,
  };
}

describe("feed presentation", () => {
  it("formats subscription time with a full date", () => {
    expect(formatInspirationFeedTime("2026-07-18T12:30:00+08:00")).toContain("2026");
  });

  it("parses industry labels without duplicates", () => {
    expect(inspirationIndustryLabels(item({
      industryJson: JSON.stringify([
        { key: "design", label: "设计" },
        { key: "design", label: "设计" },
        { key: "technology", label: "科技" },
      ]),
    }))).toEqual(["设计", "科技"]);
  });

  it("localizes original metric keys and keeps missing metrics empty", () => {
    expect(inspirationMetricDisplays(item({
      heatAvailable: true,
      metricJson: '{"view_count":12800,"likeCount":320,"comments":18}',
    }))).toEqual([
      { key: "view_count", label: "浏览", value: "1.28万" },
      { key: "likeCount", label: "点赞", value: "320" },
      { key: "comments", label: "评论", value: "18" },
    ]);
    expect(inspirationMetricDisplays(item({
      heatAvailable: false,
      metricJson: "{}",
      rawHeatText: "unavailable",
    }))).toEqual([]);
  });

  it("does not expose custom fallback metric labels", () => {
    expect(inspirationMetricDisplays(item({
      heatAvailable: true,
      metricJson: '{"custom_score":256,"ratingCount":88}',
    }))).toEqual([
      { key: "ratingCount", label: "评分人数", value: "88" },
    ]);
  });

  it("labels a raw numeric fallback instead of rendering a bare number", () => {
    expect(inspirationMetricDisplays(item({
      heatAvailable: true,
      metricJson: "{}",
      rawHeatValue: 128,
    }))).toEqual([
      { key: "raw-heat", label: "来源热度", value: "128" },
    ]);
  });

  it("qualifies a generic heat metric with the platform name", () => {
    expect(inspirationMetricDisplays(item({
      heatAvailable: true,
      metricJson: '{"hotValue":35100000}',
      platformName: "今日头条",
    }))).toEqual([
      { key: "hotValue", label: "今日头条热度", value: "3510万" },
    ]);
  });

  it("keeps video source and poster URLs separate", () => {
    const videoItem = item({
      mediaPreview: [{
        mediaKey: "video-example",
        playbackAvailable: true,
        playbackMode: "direct",
        posterUrl: "https://example.com/poster.jpg",
        sourceUrl: "https://example.com/video.mp4",
        type: "video",
      }],
    });

    expect(inspirationMediaPosterUrl(videoItem, "video"))
      .toBe("https://example.com/poster.jpg");
    expect(inspirationMediaUrl(videoItem, "video"))
      .toBe("https://example.com/video.mp4");
    expect(inspirationPlayableMediaUrl(videoItem, "video"))
      .toBe("https://example.com/video.mp4");
  });

  it("derives a YouTube poster when an existing record has no persisted cover", () => {
    const videoItem = item({
      inspirationType: "video",
      mediaPreview: [{
        mediaKey: "youtube-video",
        playbackAvailable: true,
        playbackMode: "embed",
        playbackUrl: "https://www.youtube-nocookie.com/embed/P5GxUjU4uBI",
        posterUrl: "",
        provider: "youtube",
        providerMediaId: "P5GxUjU4uBI",
        sourceUrl: "https://www.youtube.com/shorts/P5GxUjU4uBI",
        type: "video",
      }],
    });

    expect(inspirationMediaPosterUrl(videoItem, "video"))
      .toBe("https://i.ytimg.com/vi/P5GxUjU4uBI/hqdefault.jpg");
  });
});
