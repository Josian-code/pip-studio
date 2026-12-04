import { createApp, h, nextTick, ref, type App, type Component } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import type {
  InspirationSubscriptionDetail,
  InspirationSubscriptionItem,
} from "../../api";
import VideoContentDetail from "../content/VideoContentDetail.vue";
import VideoSubscriptionFeed from "./VideoSubscriptionFeed.vue";
import SubscriptionVideoPoster from "./SubscriptionVideoPoster.vue";
import SubscriptionTypePreview from "../SubscriptionTypePreview.vue";
import { useActiveMediaController } from "../../model/useActiveMediaController";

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
    localStorage.clear();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
    document.body.innerHTML = "";
  });

  it("opens the native player in the list and resumes the same video in detail", async () => {
    vi.spyOn(HTMLMediaElement.prototype, "play").mockResolvedValue();
    vi.stubGlobal("IntersectionObserver", class {
      observe() {}
      disconnect() {}
    });
    const rendition = (key: string, size: string, asset = 73) => ({
      mediaKey: key, type: "video", playbackMode: "direct", playbackAvailable: true,
      sourceUrl: `https://video.twimg.com/ext_tw_video/${asset}/pu/vid/${size}/${key}.mp4`,
    } as const);
    const high = rendition("high", "1280x720");
    const low = rendition("low", "640x360");
    const other = rendition("other", "960x540", 74);
    const item = { ...videoItem(), mediaPreview: [high] };
    const detail = { ...videoDetail(), media: [high, other, low] };
    const response = (data: unknown) => new Response(JSON.stringify({ code: 200, message: "success", data }));
    let finishLookup!: () => void;
    vi.stubGlobal("fetch", vi.fn(async (url: string) => {
      if (url.includes("/item/detail")) {
        await new Promise<void>(resolve => { finishLookup = resolve; });
        return response(detail);
      }
      return response({ playbackUrl: "/stream/" + new URL(url, location.href).searchParams.get("mediaKey") });
    }));
    const opened = ref(false);
    const original = vi.fn();
    const host = document.body.appendChild(document.createElement("div"));
    app = createApp({ render: () => opened.value ? h(VideoContentDetail, { detail }) :
      h(VideoSubscriptionFeed, { items: [item], onOriginal: original, onOpen: () => {
        useActiveMediaController().deactivateVideo();
        opened.value = true;
      } }) });
    app.provide("shellSession", ref({ authenticated: true, activeWorkspaceId: "1", user: { id: "2" } }));
    app.mount(host);
    await vi.waitFor(() => expect(host.querySelector("article")).toBeTruthy());
    const card = host.querySelector("article")!;
    card.dispatchEvent(new MouseEvent("mouseenter"));
    await vi.waitFor(() => expect(card.querySelector("video")?.src).toContain("/stream/high"));
    finishLookup();
    await nextTick();
    expect(card.querySelector('[aria-label="更多播放设置"]')).toBeNull();
    card.querySelector("video")!.currentTime = 17;
    card.dispatchEvent(new MouseEvent("mouseleave"));
    card.querySelector<HTMLButtonElement>('[aria-label="查看原文"]')!.click();
    expect(original).toHaveBeenCalledOnce();
    expect(opened.value).toBe(false);
    card.querySelector("h2")!.click();
    await vi.waitFor(() => expect(host.querySelector("video")?.src).toContain("/stream/high"));
    expect(host.querySelectorAll("video")).toHaveLength(2);
    host.querySelector("video")!.dispatchEvent(new Event("loadedmetadata"));
    expect(host.querySelector("video")!.currentTime).toBe(17);
  });

  it("keeps a paused X preview on mouseleave and requires a click to reload after cancel", async () => {
    const hovered = ref(true);
    const item = { ...videoItem(), mediaPreview: [{
      mediaKey: "x", type: "video", playbackMode: "direct", playbackAvailable: true,
      sourceUrl: "https://video.twimg.com/demo.mp4",
    } as const] };
    const fetch = vi.fn(async () => new Response(JSON.stringify({ code: 200, message: "success", data: { playbackUrl: "/stream/x" } })));
    vi.stubGlobal("fetch", fetch);
    const host = document.body.appendChild(document.createElement("div"));
    app = createApp({ render: () => h(SubscriptionVideoPoster, { item, hovered: hovered.value }) });
    app.provide("shellSession", ref({ authenticated: true, activeWorkspaceId: "1", user: { id: "2" } }));
    app.mount(host);
    await vi.waitFor(() => expect(host.querySelector("video")?.src).toContain("/stream/x"));
    const video = host.querySelector("video")!;
    vi.spyOn(video, "load").mockImplementation(() => {});
    vi.spyOn(video, "networkState", "get").mockReturnValue(HTMLMediaElement.NETWORK_LOADING);
    video.dispatchEvent(new Event("playing"));
    video.currentTime = 7;
    video.dispatchEvent(new Event("pause"));
    hovered.value = false;
    await nextTick();
    expect(host.querySelector("video")).toBe(video);
    host.querySelector<HTMLButtonElement>('[aria-label="取消加载视频"]')!.click();
    useActiveMediaController().deactivateVideo();
    hovered.value = true;
    await new Promise(resolve => setTimeout(resolve, 220));
    expect(host.querySelector("video")).toBeNull();
    expect(fetch).toHaveBeenCalledOnce();
    host.querySelector("button")!.click();
    await vi.waitFor(() => expect(host.querySelector("video")?.src).toContain("/stream/x#t=7"));
    const resumed = host.querySelector("video")!;
    const play = vi.spyOn(resumed, "play").mockResolvedValue();
    resumed.dispatchEvent(new Event("loadedmetadata"));
    expect(play).toHaveBeenCalledOnce();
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
    expect(host.querySelector('[aria-label="视频加载中"]')).toBeNull();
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
      expect(card?.querySelector("media-control-bar")).toBeNull();
      video?.dispatchEvent(new Event("waiting"));
      card?.dispatchEvent(new MouseEvent("mouseleave"));
      await nextTick();
      expect(card?.querySelector("video")).toBe(video);
      expect(card?.querySelector('[aria-label="视频加载中"]')).toBeNull();
      video?.dispatchEvent(new Event("playing"));
      await nextTick();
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
