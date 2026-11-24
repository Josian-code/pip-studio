import { createApp, h, nextTick, type App, type Component } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import type {
  InspirationSubscriptionDetail,
  InspirationSubscriptionItem,
} from "../../api";
import VideoContentDetail from "../content/VideoContentDetail.vue";
import VideoSubscriptionFeed from "./VideoSubscriptionFeed.vue";
import SubscriptionTypePreview from "../SubscriptionTypePreview.vue";

let app: App | undefined;

describe("video subscription playback", () => {
  beforeEach(() => {
    vi.spyOn(HTMLElement.prototype, "getBoundingClientRect").mockReturnValue({
      bottom: 720,
      height: 240,
      left: 0,
      right: 1280,
      top: 0,
      width: 1280,
      x: 0,
      y: 0,
      toJSON: () => ({}),
    });
    vi.spyOn(HTMLElement.prototype, "offsetHeight", "get").mockReturnValue(240);
    vi.spyOn(HTMLElement.prototype, "offsetWidth", "get").mockReturnValue(1280);
    Object.defineProperty(window, "innerHeight", { configurable: true, value: 800 });
    Object.defineProperty(window, "innerWidth", { configurable: true, value: 1280 });
  });

  afterEach(() => {
    app?.unmount();
    app = undefined;
    vi.restoreAllMocks();
    document.body.innerHTML = "";
  });

  it("replaces the poster with a non-interactive embedded preview after hover", async () => {
    const host = document.createElement("div");
    document.body.appendChild(host);
    const open = vi.fn();
    app = createApp({
      render: () => h(VideoSubscriptionFeed as unknown as Component, {
        items: [videoItem()],
        onOpen: open,
      }),
    });
    app.mount(host);
    await nextTick();
    await nextTick();
    await vi.waitFor(() => expect(host.querySelector("article")).not.toBeNull());

    host.querySelector("article")?.dispatchEvent(new MouseEvent("mouseenter"));
    await new Promise((resolve) => window.setTimeout(resolve, 220));
    await nextTick();

    const iframe = host.querySelector<HTMLIFrameElement>(".inspiration-video-poster iframe");
    expect(iframe?.src).toContain("player.bilibili.com");
    expect(iframe?.src).toContain("muted=true");
    expect(iframe?.tabIndex).toBe(-1);
    expect(iframe?.hasAttribute("sandbox")).toBe(false);
    expect(host.querySelector('[aria-label="视频加载中"]')).not.toBeNull();
    iframe?.dispatchEvent(new Event("load"));
    await nextTick();
    expect(host.querySelector('[aria-label="视频加载中"]')).toBeNull();

    host.querySelector("article")?.dispatchEvent(new MouseEvent("click", { bubbles: true }));
    expect(open).toHaveBeenCalledOnce();
  });

  it("plays only the clicked settings preview and leaves buffering to its player", async () => {
    vi.useFakeTimers();
    const host = document.createElement("div");
    const item = videoItem();
    const sourceUrl = "https://example.com/video.mp4";
    item.mediaPreview = [{ mediaKey: "m1", playbackAvailable: true, playbackMode: "direct", sourceUrl, type: "video" }];
    const sample = { ...item, itemId: "preview-0", sourceUrl: "https://x.com/i/status/3",
      mediaPreview: [{ ...item.mediaPreview[0]!, sourceUrl: "https://video.twimg.com/demo.mp4" }] };
    app = createApp({ render: () => h(SubscriptionTypePreview, { selectedType: "video", previewItems: [item, sample, youtubeVideoItem()] }) });
    app.mount(host);
    try {
      const [card, unavailable, embedded] = host.querySelectorAll("article");
      card?.dispatchEvent(new MouseEvent("mouseenter"));
      await vi.advanceTimersByTimeAsync(200);
      expect(host.querySelector("video, iframe, [aria-label='视频加载中']")).toBeNull();
      expect(unavailable?.querySelector("button")).toBeNull();
      card?.querySelector("button")?.click();
      await nextTick();
      const video = card?.querySelector("video");
      expect(video?.autoplay).toBe(true);
      expect(video?.controls).toBe(true);
      video?.dispatchEvent(new Event("waiting"));
      card?.dispatchEvent(new MouseEvent("mouseleave"));
      await nextTick();
      expect(card?.querySelector("video")).toBe(video);
      expect(card?.querySelector('[aria-label="视频加载中"]')).toBeNull();
      embedded?.querySelector("button")?.click();
      await nextTick();
      expect(embedded?.querySelector("iframe")?.tabIndex).toBe(0);
      expect(host.querySelector("video, [aria-label='视频加载中']")).toBeNull();
    } finally {
      vi.useRealTimers();
    }
  });

  it("loads the embedded player in detail without starting autoplay", async () => {
    const host = document.createElement("div");
    document.body.appendChild(host);
    app = createApp({
      render: () => h(VideoContentDetail as unknown as Component, {
        detail: videoDetail(),
      }),
    });
    app.mount(host);
    await nextTick();

    const iframe = host.querySelector<HTMLIFrameElement>(".inspiration-detail-video iframe");
    expect(iframe).not.toBeNull();
    expect(iframe?.src).toContain("player.bilibili.com");
    expect(iframe?.src).toContain("autoplay=0");
    expect(iframe?.src).not.toContain("muted=true");
    expect(iframe?.hasAttribute("allowfullscreen")).toBe(true);
    expect(iframe?.hasAttribute("sandbox")).toBe(false);
  });

  it("renders a YouTube poster and starts its trusted embedded preview on hover", async () => {
    const host = document.createElement("div");
    document.body.appendChild(host);
    app = createApp({
      render: () => h(VideoSubscriptionFeed as unknown as Component, {
        items: [youtubeVideoItem()],
      }),
    });
    app.mount(host);
    await nextTick();
    await nextTick();
    await vi.waitFor(() => expect(host.querySelector("article")).not.toBeNull());

    const poster = host.querySelector<HTMLImageElement>(".inspiration-video-poster img");
    expect(poster?.src).toBe("https://i.ytimg.com/vi/P5GxUjU4uBI/hqdefault.jpg");

    host.querySelector("article")?.dispatchEvent(new MouseEvent("mouseenter"));
    await new Promise((resolve) => window.setTimeout(resolve, 220));
    await nextTick();

    const iframe = host.querySelector<HTMLIFrameElement>(".inspiration-video-poster iframe");
    expect(iframe?.src).toContain("youtube-nocookie.com/embed/P5GxUjU4uBI");
    expect(iframe?.getAttribute("allow")).toContain("autoplay");

    host.querySelector("article")?.dispatchEvent(new MouseEvent("mouseleave"));
    await nextTick();
    expect(host.querySelector(".inspiration-video-poster iframe")).toBeNull();
  });

  it("centers the platform logo when a subscribed video has no cover", async () => {
    const host = document.createElement("div");
    document.body.appendChild(host);
    app = createApp({
      render: () => h(VideoSubscriptionFeed as unknown as Component, {
        items: [logoFallbackVideoItem()],
      }),
    });
    app.mount(host);
    await nextTick();
    await nextTick();
    await vi.waitFor(() => expect(host.querySelector("article")).not.toBeNull());

    const fallback = host.querySelector(".inspiration-subscription-cover.is-platform-fallback");
    expect(fallback).not.toBeNull();
    expect(fallback?.querySelector<HTMLImageElement>("img")?.src).toContain("platform-logos/pornhub.svg");
  });
});

function videoItem(): InspirationSubscriptionItem {
  return {
    channelId: 71,
    channelKey: "bilibili-weekly",
    channelName: "B站每周必看",
    coverSourceUrl: "https://i1.hdslb.com/bfs/archive/poster.jpg",
    inspirationType: "video",
    itemId: 501,
    mediaPreview: [{
      mediaKey: "m_video",
      playbackAvailable: true,
      playbackMode: "embed",
      playbackUrl: "https://player.bilibili.com/player.html?autoplay=true&muted=true&bvid=BV1RANn6bEAW",
      posterUrl: "https://i1.hdslb.com/bfs/archive/poster.jpg",
      provider: "bilibili",
      providerMediaId: "BV1RANn6bEAW",
      sourceUrl: "https://www.bilibili.com/video/BV1RANn6bEAW",
      type: "video",
    }],
    sourceUrl: "https://www.bilibili.com/video/BV1RANn6bEAW",
    title: "B站视频",
    unread: true,
  };
}

function videoDetail(): InspirationSubscriptionDetail {
  return {
    ...videoItem(),
    contentBody: "",
    contentFormat: "none",
    contentSizeBytes: 0,
    contentStatus: "ready",
    media: videoItem().mediaPreview || [],
  };
}

function youtubeVideoItem(): InspirationSubscriptionItem {
  return {
    channelId: 1103154166443001,
    channelKey: "youtube-apple",
    channelName: "YouTube Apple",
    coverSourceUrl: "",
    inspirationType: "video",
    itemId: 127092674023712,
    mediaPreview: [{
      mediaKey: "m_youtube",
      playbackAvailable: true,
      playbackMode: "embed",
      playbackUrl: "https://www.youtube-nocookie.com/embed/P5GxUjU4uBI?autoplay=1&mute=1",
      posterUrl: "",
      provider: "youtube",
      providerMediaId: "P5GxUjU4uBI",
      sourceUrl: "https://www.youtube.com/shorts/P5GxUjU4uBI",
      type: "video",
    }],
    sourceUrl: "https://www.youtube.com/shorts/P5GxUjU4uBI",
    title: "Apple video",
    unread: true,
  };
}

function logoFallbackVideoItem(): InspirationSubscriptionItem {
  const item = videoItem();
  return {
    ...item,
    coverSourceUrl: "",
    platformLogoSourceUrl: "assets/images/platform-logos/pornhub.svg",
    platformName: "Pornhub",
    mediaPreview: (item.mediaPreview || []).map((media) => ({
      ...media,
      posterUrl: "",
      provider: "",
    })),
  };
}
