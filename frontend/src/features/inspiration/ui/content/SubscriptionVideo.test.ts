import { createApp, h, nextTick, type App, type Component } from "vue";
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
