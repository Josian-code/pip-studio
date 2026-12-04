import { createApp, h, nextTick, ref, type App, type Component } from "vue";
import { afterEach, describe, expect, it, vi } from "vitest";

import type { InspirationMedia } from "../../api";
import { saveAuthToken } from "@/shared/api/auth-token";
import SubscriptionVideo from "./SubscriptionVideo.vue";

let app: App | undefined;
const media: InspirationMedia = {
  durationSeconds: 64,
  mediaKey: "video-key",
  type: "video",
  playbackMode: "direct",
  playbackAvailable: true,
  sourceUrl: "https://video.twimg.com/ext_tw_video/demo.mp4?tag=14",
};

afterEach(() => {
  app?.unmount();
  app = undefined;
  localStorage.clear();
  document.body.innerHTML = "";
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

function mount(value = media, renditions?: InspirationMedia[], itemId = "123456789012345678", autoplay = false, muted = false) {
  const host = document.createElement("div");
  app = createApp({ render: () => h(SubscriptionVideo as unknown as Component, {
    itemId,
    media: value,
    renditions,
    autoplay,
    muted,
    controls: true,
    poster: "https://pbs.twimg.com/poster.jpg",
  }) });
  app.provide("shellSession", ref({ authenticated: true, activeWorkspaceId: "workspace", user: { id: "user" } }));
  document.body.appendChild(host);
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
  it("keeps player controls and the loading state stable after the stream is ready", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(playbackResponse()));
    const host = document.createElement("div");
    app = createApp({ render: () => h(SubscriptionVideo, { itemId: 123, media, autoplay: true, controls: true }) });
    app.mount(host);
    const video = host.querySelector("video")!;
    expect(video.controls).toBe(true);
    expect(host.querySelector('[aria-label="视频进度"]')).toBeNull();
    expect(host.querySelector('[aria-label="更多播放设置"]')).toBeNull();
    await vi.waitFor(() => expect(video.src).toContain("ticket=scoped-ticket"));
    expect(video.controls).toBe(true);
    expect(host.querySelector('[aria-label="更多播放设置"]')).toBeNull();
    video.dispatchEvent(new Event("waiting"));
    await nextTick();
    expect(video.classList.contains("subscription-video-loading")).toBe(true);
    video.dispatchEvent(new Event("canplay"));
    await nextTick();
    expect(video.classList.contains("subscription-video-loading")).toBe(false);
  });
  it("keeps the hovered stream across feed refreshes and shows loading only until playback resumes", async () => {
    const value = ref({ ...media });
    const fetchMock = vi.fn().mockResolvedValue(playbackResponse());
    vi.stubGlobal("fetch", fetchMock);
    const host = document.createElement("div");
    app = createApp({ render: () => h(SubscriptionVideo, { itemId: 123, media: value.value, autoplay: true }) });
    app.mount(host);
    const video = host.querySelector("video")!;
    await vi.waitFor(() => expect(video.src).toContain("ticket=scoped-ticket"));
    expect(video.preload).toBe("auto");
    video.dispatchEvent(new Event("playing"));
    await nextTick();
    value.value = { ...value.value, title: "更新后的帖子" };
    await nextTick();
    expect(fetchMock).toHaveBeenCalledTimes(1);
    video.dispatchEvent(new Event("waiting"));
    await nextTick();
    video.dispatchEvent(new Event("playing"));
    await nextTick();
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
    expect(video?.preload).toBe("metadata");
    expect(video?.controls).toBe(true);
    expect(host.querySelector("media-control-bar")).toBeNull();
    expect(host.querySelector('[aria-label="视频设置"], [aria-label="画中画"]')).toBeNull();
    expect(host.querySelector('[aria-label="更多播放设置"]')).toBeNull();
    expect(video?.poster).toContain("pbs.twimg.com/poster.jpg");
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(String(fetchMock.mock.calls[0]?.[0])).toContain("itemId=123456789012345678&mediaKey=video-key");
    expect(blob).not.toHaveBeenCalled();
  });

  it("cancels a pending playback lookup, ignores its late result and allows another play", async () => {
    let resolvePlayback!: (response: Response) => void;
    const fetchMock = vi.fn().mockImplementationOnce(() => new Promise<Response>(resolve => { resolvePlayback = resolve; }))
      .mockResolvedValueOnce(playbackResponse("retry"));
    vi.stubGlobal("fetch", fetchMock);
    const host = mount(media, undefined, "123", true);
    host.querySelector<HTMLButtonElement>('[aria-label="取消加载视频"]')!.click();
    await nextTick();
    expect(fetchMock.mock.calls[0]![1].signal.aborted).toBe(true);
    resolvePlayback(playbackResponse("cancelled"));
    await nextTick();
    expect(host.querySelector("video")!.hasAttribute("src")).toBe(false);
    host.querySelector<HTMLButtonElement>('[aria-label="播放视频"]')!.click();
    await vi.waitFor(() => expect(host.querySelector("video")!.src).toContain("ticket=retry"));
  });

  it("keeps buffering on ordinary pause and releases the native stream on explicit cancel", async () => {
    const fetchMock = vi.fn(() => Promise.resolve(playbackResponse()));
    vi.stubGlobal("fetch", fetchMock);
    const host = mount();
    const video = host.querySelector<HTMLVideoElement>("video")!;
    await vi.waitFor(() => expect(video.src).toContain("ticket=scoped-ticket"));
    const load = vi.spyOn(video, "load").mockImplementation(() => {});
    const network = vi.spyOn(video, "networkState", "get").mockReturnValue(HTMLMediaElement.NETWORK_LOADING);
    video.dispatchEvent(new Event("play"));
    video.dispatchEvent(new Event("playing"));
    video.currentTime = 12;
    video.dispatchEvent(new Event("pause"));
    await nextTick();
    expect(video.preload).toBe("auto");
    expect(video.src).toContain("ticket=scoped-ticket");
    expect(load).not.toHaveBeenCalled();
    expect(host.querySelector('[aria-label="取消加载视频"]')).toBeTruthy();
    network.mockReturnValue(HTMLMediaElement.NETWORK_IDLE);
    video.dispatchEvent(new Event("suspend"));
    await nextTick();
    expect(host.querySelector('[aria-label="取消加载视频"]')).toBeNull();
    network.mockReturnValue(HTMLMediaElement.NETWORK_LOADING);
    video.dispatchEvent(new Event("progress"));
    await nextTick();
    expect(video.controls).toBe(true);
    host.querySelector<HTMLButtonElement>('[aria-label="取消加载视频"]')!.click();
    expect(video.hasAttribute("src")).toBe(false);
    expect(load).toHaveBeenCalledOnce();
    await nextTick();
    expect(fetchMock).toHaveBeenCalledTimes(1);
    host.querySelector<HTMLButtonElement>('[aria-label="播放视频"]')!.click();
    await vi.waitFor(() => expect(host.querySelector("video")!.src).toContain("ticket=scoped-ticket#t=12"));
  });

  it("restores the saved position when the feed player is replaced by the detail player", async () => {
    vi.stubGlobal("fetch", vi.fn().mockImplementation(() => Promise.resolve(playbackResponse())));
    const feedHost = mount(media, undefined, "456");
    await vi.waitFor(() => expect(feedHost.querySelector<HTMLVideoElement>("video")?.src).toContain("ticket=scoped-ticket"));
    const feedVideo = feedHost.querySelector<HTMLVideoElement>("video")!;
    let savedTime = 32;
    Object.defineProperty(feedVideo, "currentTime", { configurable: true, get: () => savedTime, set: value => { savedTime = value; } });
    Object.defineProperty(feedVideo, "paused", { configurable: true, value: true });
    app?.unmount();
    app = undefined;

    const detailHost = mount(media, undefined, "456");
    await vi.waitFor(() => expect(detailHost.querySelector<HTMLVideoElement>("video")?.src).toContain("ticket=scoped-ticket"));
    const detailVideo = detailHost.querySelector<HTMLVideoElement>("video")!;
    let restoredTime = 0;
    Object.defineProperty(detailVideo, "currentTime", { configurable: true, get: () => restoredTime, set: value => { restoredTime = value; } });
    Object.defineProperty(detailVideo, "duration", { configurable: true, value: 100 });
    detailVideo.dispatchEvent(new Event("loadedmetadata"));

    expect(detailVideo.currentTime).toBe(32);
    expect(detailVideo.paused).toBe(true);
  });

  it("continues a playing preview in the detail player, including its muted state", async () => {
    vi.stubGlobal("fetch", vi.fn().mockImplementation(() => Promise.resolve(playbackResponse())));
    const feedHost = mount(media, undefined, "456", true, true);
    await vi.waitFor(() => expect(feedHost.querySelector<HTMLVideoElement>("video")?.src).toContain("ticket=scoped-ticket"));
    const feedVideo = feedHost.querySelector<HTMLVideoElement>("video")!;
    let savedTime = 32;
    Object.defineProperty(feedVideo, "currentTime", { configurable: true, get: () => savedTime, set: value => { savedTime = value; } });
    Object.defineProperty(feedVideo, "paused", { configurable: true, value: false });
    feedVideo.dispatchEvent(new Event("playing"));
    app?.unmount();
    app = undefined;

    const detailHost = mount(media, undefined, "456");
    await vi.waitFor(() => expect(detailHost.querySelector<HTMLVideoElement>("video")?.src).toContain("ticket=scoped-ticket"));
    const detailVideo = detailHost.querySelector<HTMLVideoElement>("video")!;
    let restoredTime = 0;
    Object.defineProperty(detailVideo, "currentTime", { configurable: true, get: () => restoredTime, set: value => { restoredTime = value; } });
    Object.defineProperty(detailVideo, "duration", { configurable: true, value: 100 });
    const play = vi.spyOn(detailVideo, "play").mockResolvedValue(undefined);
    expect(detailVideo.autoplay).toBe(false);
    expect(detailVideo.preload).toBe("auto");
    detailVideo.dispatchEvent(new Event("loadedmetadata"));

    expect(detailVideo.currentTime).toBe(32);
    expect(detailVideo.muted).toBe(true);
    expect(play).toHaveBeenCalledOnce();
  });

  it("carries the native player stream, time and volume into detail", async () => {
    saveAuthToken("test-header", "test-session");
    const variants = ["720", "360"].map(size => ({
      ...media, mediaKey: size, height: Number(size),
      sourceUrl: "https://video.twimg.com/ext_tw_video/42/pu/vid/1280x" + size + "/test.mp4",
    }));
    const fetch = vi.fn(async (url: string) => new Response(JSON.stringify({
      code: 200, message: "success", data: {
        playbackUrl: "/stream/" + new URL(url, location.href).searchParams.get("mediaKey"),
        playbackExpiresAt: new Date(Date.now() + 600000).toISOString().slice(0, -1),
      },
    })));
    vi.stubGlobal("fetch", fetch);
    function openCard() {
      const host = document.body.appendChild(document.createElement("div"));
      app = createApp({ render: () => h(SubscriptionVideo, {
        media: variants[0]!, renditions: variants, itemId: "card-test", controls: true,
      }) });
      app.provide("shellSession", ref({ authenticated: true, activeWorkspaceId: "space", user: { id: "user" } }));
      app.mount(host);
      return host;
    }
    const host = openCard();
    const video = host.querySelector("video")!;
    await vi.waitFor(() => expect(video.src).toContain("/stream/720"));
    video.currentTime = 17;
    expect(video.controls).toBe(true);
    expect(host.querySelector('[aria-label="视频音量"], [aria-label="视频全屏"]')).toBeNull();
    video.volume = 0.35;
    const select = host.querySelector<HTMLSelectElement>('[aria-label="视频清晰度"]')!;
    expect([...select.options].map(option => option.text)).toEqual(["720p", "360p"]);
    select.value = "360";
    select.dispatchEvent(new Event("change"));
    await vi.waitFor(() => expect(video.src).toContain("/stream/360#t=17"));
    video.dispatchEvent(new Event("loadedmetadata"));
    expect(video.currentTime).toBe(17);
    expect(video.paused).toBe(true);
    app!.unmount();
    const detailHost = openCard();
    const detail = detailHost.querySelector("video")!;
    await vi.waitFor(() => expect(detail.src).toContain("/stream/360#t=17"));
    expect(detailHost.querySelector("select")?.value).toBe("360");
    detail.dispatchEvent(new Event("loadedmetadata"));
    expect(detail.currentTime).toBe(17);
    expect(detail.volume).toBe(0.35);
    expect(fetch).toHaveBeenCalledTimes(2);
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
