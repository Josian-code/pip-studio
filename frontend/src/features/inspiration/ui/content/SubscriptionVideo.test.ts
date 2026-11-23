import { createApp, h, nextTick, ref, type App, type Component } from "vue";
import { afterEach, describe, expect, it, vi } from "vitest";

import type { InspirationMedia } from "../../api";
import SubscriptionVideo from "./SubscriptionVideo.vue";

let app: App | undefined;
const media: InspirationMedia = {
  mediaKey: "video-key",
  type: "video",
  playbackMode: "direct",
  playbackAvailable: true,
  sourceUrl: "https://video.twimg.com/ext_tw_video/demo.mp4?tag=14",
};

afterEach(() => {
  app?.unmount();
  app = undefined;
  document.body.innerHTML = "";
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

function mount(value = media) {
  const host = document.createElement("div");
  document.body.appendChild(host);
  app = createApp({ render: () => h(SubscriptionVideo as unknown as Component, {
    itemId: "123456789012345678",
    media: value,
    controls: true,
    poster: "https://pbs.twimg.com/poster.jpg",
  }) });
  app.mount(host);
  return host;
}

function playbackResponse(ticket = "scoped-ticket") {
  return new Response(JSON.stringify({ code: 200, message: "success", data: {
    ...media,
    playbackUrl: `/inspiration/subscription/item/media/stream?ticket=${ticket}`,
  } }));
}

describe("SubscriptionVideo", () => {
  it("shows the native player once the stream is available", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(playbackResponse()));
    const host = document.createElement("div");
    app = createApp({ render: () => h(SubscriptionVideo, { itemId: 123, media, autoplay: true, controls: true }) });
    app.mount(host);
    const spinner = () => host.querySelector('[aria-label="视频加载中"]');
    expect(spinner()).not.toBeNull();
    const video = host.querySelector("video")!;
    expect(video.controls).toBe(false);
    await vi.waitFor(() => expect(video.controls).toBe(true));
    video.dispatchEvent(new Event("waiting"));
    await nextTick();
    expect(spinner()).toBeNull();
  });
  it("keeps the hovered stream across feed refreshes and shows loading only until playback resumes", async () => {
    const value = ref({ ...media });
    const fetchMock = vi.fn().mockResolvedValue(playbackResponse());
    vi.stubGlobal("fetch", fetchMock);
    const host = document.createElement("div");
    app = createApp({ render: () => h(SubscriptionVideo, { itemId: 123, media: value.value, autoplay: true }) });
    app.mount(host);
    const spinner = () => host.querySelector('[aria-label="视频加载中"]');
    expect(spinner()).not.toBeNull();
    const video = host.querySelector("video")!;
    await vi.waitFor(() => expect(video.src).toContain("ticket=scoped-ticket"));
    expect(video.preload).toBe("auto");
    video.dispatchEvent(new Event("playing"));
    await nextTick();
    expect(spinner()).toBeNull();
    value.value = { ...value.value, title: "更新后的帖子" };
    await nextTick();
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(spinner()).toBeNull();
    video.dispatchEvent(new Event("waiting"));
    await nextTick();
    expect(spinner()).not.toBeNull();
    video.dispatchEvent(new Event("playing"));
    await nextTick();
    expect(spinner()).toBeNull();
  });

  it("requests only playback metadata and lets native video stream from the scoped URL", async () => {
    const fetchMock = vi.fn().mockImplementation(() => Promise.resolve(playbackResponse()));
    vi.stubGlobal("fetch", fetchMock);
    const blob = vi.spyOn(Response.prototype, "blob");
    const host = mount();
    expect(host.querySelector("video")?.getAttribute("src")).toBeNull();
    await vi.waitFor(() => expect(host.querySelector<HTMLVideoElement>("video")?.src).toContain("stream?ticket=scoped-ticket"));
    const video = host.querySelector<HTMLVideoElement>("video");
    expect(video?.src).not.toContain("video.twimg.com");
    expect(video?.preload).toBe("none");
    expect(video?.controls).toBe(true);
    expect(host.querySelector('[aria-label="视频设置"], [aria-label="画中画"]')).toBeNull();
    expect(video?.poster).toContain("pbs.twimg.com/poster.jpg");
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(String(fetchMock.mock.calls[0]?.[0])).toContain("itemId=123456789012345678&mediaKey=video-key");
    expect(blob).not.toHaveBeenCalled();
  });

  it("renews a failed stream once and then explains the failure instead of leaving an empty player", async () => {
    const fetchMock = vi.fn().mockImplementation(() => Promise.resolve(playbackResponse(String(fetchMock.mock.calls.length))));
    vi.stubGlobal("fetch", fetchMock);
    const host = mount();
    await vi.waitFor(() => expect(host.querySelector<HTMLVideoElement>("video")?.src).toContain("ticket=1"));
    host.querySelector("video")?.dispatchEvent(new Event("error"));
    await vi.waitFor(() => expect(host.querySelector<HTMLVideoElement>("video")?.src).toContain("ticket=2"));
    host.querySelector("video")?.dispatchEvent(new Event("error"));
    await nextTick();
    expect(host.querySelector("video")).toBeNull();
    expect(host.querySelector('[role="status"]')?.textContent).toContain("视频加载失败");
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it("shows a fallback when playback authorization fails", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new Error("forbidden")));
    const host = mount();
    await vi.waitFor(() => expect(host.querySelector('[role="status"]')?.textContent).toContain("查看原文"));
    expect(host.querySelector("video")).toBeNull();
  });

  it("cancels a pending playback lookup when the preview leaves the page", async () => {
    const fetchMock = vi.fn().mockImplementation(() => new Promise(() => {}));
    vi.stubGlobal("fetch", fetchMock);
    mount();
    const signal = (fetchMock.mock.calls[0]?.[1] as RequestInit).signal;
    app?.unmount();
    app = undefined;
    expect(signal?.aborted).toBe(true);
  });

  it("preserves other direct video providers without a playback request", () => {
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    const host = mount({ ...media, sourceUrl: "https://cdn.example.com/video.mp4" });
    expect(host.querySelector<HTMLVideoElement>("video")?.src).toBe("https://cdn.example.com/video.mp4");
    expect(fetchMock).not.toHaveBeenCalled();
  });
});
