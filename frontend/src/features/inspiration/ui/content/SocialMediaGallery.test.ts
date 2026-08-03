import { createApp, h, nextTick, type App, type Component } from "vue";
import { afterEach, describe, expect, it } from "vitest";

import type { InspirationMedia } from "../../api";
import SocialSubscriptionFeed from "../feed/SocialSubscriptionFeed.vue";
import SocialMediaGallery from "./SocialMediaGallery.vue";

let app: App | undefined;

afterEach(() => {
  app?.unmount();
  app = undefined;
  document.body.innerHTML = "";
});

describe("SocialMediaGallery", () => {
  it("keeps the source image ratio while bounding the social feed preview", async () => {
    const host = document.createElement("div");
    document.body.appendChild(host);
    app = createApp({
      render: () =>
        h(SocialMediaGallery as unknown as Component, {
          media: [{
            height: 1024,
            mediaKey: "portrait-image",
            playbackAvailable: false,
            playbackMode: "external",
            sourceUrl: "https://example.com/portrait.jpg",
            type: "image",
            width: 768,
          }],
          mode: "preview",
        }),
    });
    app.mount(host);
    await nextTick();

    const mediaButton = host.querySelector<HTMLButtonElement>(".inspiration-social-gallery-image");
    expect(mediaButton?.style.aspectRatio).toBe("0.75 / 1");
    expect(mediaButton?.style.maxWidth).toBe("100%");
    expect(mediaButton?.style.width).toBe("270px");
  });

  it("renders one normalized text block when social title and summary repeat", async () => {
    const host = document.createElement("div");
    document.body.appendChild(host);
    app = createApp({
      render: () =>
        h(SocialSubscriptionFeed as unknown as Component, {
          items: [{
            channelId: 71,
            channelKey: "social-feed",
            channelName: "社交订阅",
            inspirationType: "social",
            itemId: 501,
            mediaPreview: [],
            summary: "同一条帖子内容",
            title: "<p>同一条帖子内容</p>",
            unread: true,
          }],
        }),
    });
    app.mount(host);
    await nextTick();

    const postText = host.querySelectorAll(".inspiration-social-post");
    expect(postText).toHaveLength(1);
    expect(postText[0]?.textContent).toBe("同一条帖子内容");
    expect(host.querySelector(".inspiration-social-content > h2")).toBeNull();
  });

  it("plays only the hovered direct video in the social feed", async () => {
    const host = document.createElement("div");
    document.body.appendChild(host);
    app = createApp({
      render: () =>
        h(SocialMediaGallery as unknown as Component, {
          media: twitterVideoMedia(),
          mode: "preview",
        }),
    });
    app.mount(host);
    await nextTick();

    const preview = host.querySelector<HTMLElement>(".inspiration-social-gallery-media.is-video");
    expect(host.querySelector("video")).toBeNull();

    preview?.dispatchEvent(new MouseEvent("mouseenter"));
    await new Promise((resolve) => window.setTimeout(resolve, 220));
    await nextTick();

    const video = host.querySelector<HTMLVideoElement>("video");
    expect(video?.src).toContain("video.twimg.com/ext_tw_video/demo.mp4");
    expect(video?.autoplay).toBe(true);
    expect(video?.muted).toBe(true);
    expect(host.querySelectorAll(".inspiration-social-gallery > button")).toHaveLength(0);

    preview?.dispatchEvent(new MouseEvent("mouseleave"));
    await nextTick();
    expect(host.querySelector("video")).toBeNull();
  });

  it("plays direct twitter video in the social detail without duplicating its poster", async () => {
    const host = document.createElement("div");
    document.body.appendChild(host);
    app = createApp({
      render: () =>
        h(SocialMediaGallery as unknown as Component, {
          media: twitterVideoMedia(),
          mode: "detail",
        }),
    });
    app.mount(host);
    await nextTick();

    const video = host.querySelector<HTMLVideoElement>("video");
    expect(video?.src).toContain("video.twimg.com/ext_tw_video/demo.mp4");
    expect(video?.poster).toContain("pbs.twimg.com/ext_tw_video_thumb/demo.jpg");
    expect(video?.controls).toBe(true);
    expect(video?.autoplay).toBe(false);
    expect(host.querySelectorAll(".inspiration-social-gallery > button")).toHaveLength(0);
    expect(host.querySelectorAll(".inspiration-social-gallery-media")).toHaveLength(1);
  });

  it("disables autoplay for an embedded video in the social detail", async () => {
    const host = document.createElement("div");
    document.body.appendChild(host);
    app = createApp({
      render: () =>
        h(SocialMediaGallery as unknown as Component, {
          media: [embeddedVideoMedia()],
          mode: "detail",
        }),
    });
    app.mount(host);
    await nextTick();

    const iframe = host.querySelector<HTMLIFrameElement>("iframe");
    expect(iframe).not.toBeNull();
    expect(iframe?.src).toContain("autoplay=0");
    expect(iframe?.src).not.toContain("muted=true");
  });

  it("explains when a video cannot be played in the social detail", async () => {
    const host = document.createElement("div");
    document.body.appendChild(host);
    app = createApp({
      render: () =>
        h(SocialMediaGallery as unknown as Component, {
          media: [{
            mediaKey: "external-video",
            playbackAvailable: false,
            playbackMode: "external",
            posterUrl: "https://cdn.example.com/qqvideo-poster.jpg",
            sourceUrl: "https://v.qq.com/x/cover/demo.html",
            type: "video",
          }],
          mode: "detail",
        }),
    });
    app.mount(host);
    await nextTick();

    expect(host.querySelector("video")).toBeNull();
    expect(host.querySelector(".inspiration-social-gallery-media-status")?.textContent)
      .toContain("该视频暂不支持站内播放");
    expect(host.querySelector(".inspiration-social-gallery-media-fallback > span")).toBeNull();
  });

  it("mounts an embedded social video only while hovered", async () => {
    const host = document.createElement("div");
    document.body.appendChild(host);
    app = createApp({
      render: () =>
        h(SocialMediaGallery as unknown as Component, {
          media: [embeddedVideoMedia()],
          mode: "preview",
        }),
    });
    app.mount(host);
    await nextTick();

    const preview = host.querySelector<HTMLElement>(".inspiration-social-gallery-media.is-video");
    expect(host.querySelector("iframe")).toBeNull();

    preview?.dispatchEvent(new MouseEvent("mouseenter"));
    await new Promise((resolve) => window.setTimeout(resolve, 220));
    await nextTick();
    expect(host.querySelector<HTMLIFrameElement>("iframe")?.src).toContain("autoplay=true");

    preview?.dispatchEvent(new MouseEvent("mouseleave"));
    await nextTick();
    expect(host.querySelector("iframe")).toBeNull();
  });
});

function twitterVideoMedia(): InspirationMedia[] {
  const posterUrl = "https://pbs.twimg.com/ext_tw_video_thumb/demo.jpg";
  return [
    {
      mediaKey: "poster",
      playbackAvailable: true,
      playbackMode: "direct",
      playbackUrl: posterUrl,
      posterUrl,
      sourceUrl: posterUrl,
      type: "image",
    },
    {
      mediaKey: "video",
      height: 1080,
      mimeType: "video/mp4",
      playbackAvailable: true,
      playbackMode: "direct",
      playbackUrl: "https://video.twimg.com/ext_tw_video/demo.mp4?tag=14",
      posterUrl,
      sourceUrl: "https://video.twimg.com/ext_tw_video/demo.mp4?tag=14",
      type: "video",
      width: 1920,
    },
  ];
}

function embeddedVideoMedia(): InspirationMedia {
  return {
    mediaKey: "embedded-video",
    playbackAvailable: true,
    playbackMode: "embed",
    playbackUrl: "https://player.bilibili.com/player.html?autoplay=true&muted=true&bvid=BV1RANn6bEAW",
    posterUrl: "https://i1.hdslb.com/bfs/archive/poster.jpg",
    sourceUrl: "https://www.bilibili.com/video/BV1RANn6bEAW",
    type: "video",
  };
}
