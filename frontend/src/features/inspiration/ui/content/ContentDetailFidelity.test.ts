import { createApp, h, nextTick, type App, type Component } from "vue";
import { afterEach, describe, expect, it, vi } from "vitest";

import type { InspirationSubscriptionDetail } from "../../api";
import ArticleContentDetail from "./ArticleContentDetail.vue";
import AudioContentDetail from "./AudioContentDetail.vue";
import ImageContentDetail from "./ImageContentDetail.vue";
import SocialContentDetail from "./SocialContentDetail.vue";
import VideoContentDetail from "./VideoContentDetail.vue";
import InspirationContentRenderer from "./InspirationContentRenderer.vue";

let app: App | undefined;

afterEach(() => {
  app?.unmount();
  app = undefined;
  document.body.innerHTML = "";
  vi.unstubAllGlobals();
});

describe("subscription content detail fidelity", () => {
  it("preserves article paragraphs, links, quotes and tables", async () => {
    const host = await mount(
      ArticleContentDetail,
      detail({
        contentBody: `
        <article>
          <p>第一段 <a href="https://example.com/more">继续阅读</a></p>
          <blockquote>原文引用</blockquote>
          <table><tbody><tr><td>原始表格</td></tr></tbody></table>
        </article>
      `,
        inspirationType: "article",
      })
    );

    expect(host.querySelectorAll("p")).toHaveLength(1);
    expect(host.querySelector("a")?.getAttribute("href")).toBe("https://example.com/more");
    expect(host.querySelector("blockquote")?.textContent).toBe("原文引用");
    expect(host.querySelector("td")?.textContent).toBe("原始表格");
  });

  it("plays structured article video when the article has no正文 body", async () => {
    const sourceUrl = "https://cdn.example.com/article.mp4";
    const host = await mount(
      ArticleContentDetail,
      detail({
        contentBody: "",
        inspirationType: "article",
        media: [video("article-video", sourceUrl)],
      })
    );

    const videos = host.querySelectorAll<HTMLVideoElement>("video");
    expect(videos).toHaveLength(1);
    expect(videos[0]?.src).toBe(sourceUrl);
    expect(videos[0]?.controls).toBe(true);
  });

  it("renders structured video media in hotspot body-only mode", async () => {
    const sourceUrl = "https://player.example/bilibili-video.mp4";
    const host = await mount(
      InspirationContentRenderer,
      detail({
        contentBody: "",
        contentFormat: "none",
        coverSourceUrl: "https://cdn.example.com/bilibili-poster.jpg",
        inspirationType: "video",
        media: [video("bilibili-video", sourceUrl)],
      }),
      { bodyOnly: true }
    );

    const renderedVideo = host.querySelector<HTMLVideoElement>("video");
    expect(renderedVideo?.src).toBe(sourceUrl);
    expect(renderedVideo?.controls).toBe(true);
  });

  it("shows an explicit unavailable state for an unplayable hotspot video", async () => {
    const host = await mount(
      InspirationContentRenderer,
      detail({
        contentBody: "",
        contentFormat: "none",
        coverSourceUrl: "https://cdn.example.com/qqvideo-poster.jpg",
        inspirationType: "video",
        media: [unavailableVideo("qqvideo", "https://v.qq.com/x/cover/demo.html")],
        summary: "不应在热点原文区域冒充正文",
      }),
      { bodyOnly: true }
    );

    expect(host.querySelector("video")).toBeNull();
    expect(host.querySelector("img")).toBeNull();
    expect(host.querySelector(".inspiration-detail-media-fallback")).toBeNull();
    expect(host.querySelector(".inspiration-detail-video")).toBeNull();
    expect(host.querySelector(".inspiration-detail-video-fallback.inspiration-content-status")).toBeTruthy();
    expect(host.querySelector(".inspiration-detail-video-fallback")?.textContent)
      .toContain("该视频暂不支持站内播放");
    expect(host.textContent).not.toContain("不应在热点原文区域冒充正文");
  });

  it("shows only an explicit unavailable state for an unplayable hotspot audio", async () => {
    const host = await mount(
      InspirationContentRenderer,
      detail({
        contentBody: "",
        contentFormat: "none",
        coverSourceUrl: "https://cdn.example.com/qqmusic-cover.jpg",
        inspirationType: "audio",
        media: [unavailableAudio("qqmusic", "https://y.qq.com/n/ryqq/songDetail/demo")],
        summary: "不应在热点原文区域冒充正文",
      }),
      { bodyOnly: true }
    );

    expect(host.querySelector(".inspiration-detail-audio-cover")).toBeNull();
    expect(host.querySelector("audio")).toBeNull();
    expect(host.querySelector(".inspiration-detail-audio")).toBeNull();
    expect(host.querySelector(".inspiration-detail-audio-fallback.inspiration-content-status")).toBeTruthy();
    expect(host.querySelector(".inspiration-detail-audio-fallback")?.textContent)
      .toContain("该音频暂不支持站内播放");
    expect(host.textContent).not.toContain("不应在热点原文区域冒充正文");
  });

  it("keeps social rich text and shows every non-duplicated media item in detail mode", async () => {
    const host = await mount(
      SocialContentDetail,
      detail({
        contentBody: '<p>正文<br>第二行</p><img src="https://cdn.example.com/inline.jpg">',
        inspirationType: "social",
        media: [
          image("inline", "https://cdn.example.com/inline.jpg"),
          image("one", "https://cdn.example.com/1.jpg"),
          image("two", "https://cdn.example.com/2.jpg"),
          image("three", "https://cdn.example.com/3.jpg"),
          image("four", "https://cdn.example.com/4.jpg"),
          image("five", "https://cdn.example.com/5.jpg"),
        ],
      })
    );

    expect(host.querySelector(".inspiration-reader-html")?.innerHTML).toContain("正文<br>第二行");
    expect(host.querySelectorAll(".inspiration-social-gallery > button")).toHaveLength(5);
  });

  it("plays structured social video instead of the duplicate inline video", async () => {
    const sourceUrl = "https://video.twimg.com/ext_tw_video/social.mp4";
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(JSON.stringify({
      code: 200,
      data: { ...video("social-video", sourceUrl), playbackUrl: "/inspiration/subscription/item/media/stream?ticket=test-ticket" },
      message: "success",
    }))));
    const host = await mount(
      SocialContentDetail,
      detail({
        contentBody: `<p>社交正文</p><video src="${sourceUrl}"></video>`,
        inspirationType: "social",
        media: [video("social-video", sourceUrl)],
      })
    );

    const videos = host.querySelectorAll<HTMLVideoElement>("video");
    expect(videos).toHaveLength(1);
    await vi.waitFor(() => expect(videos[0]?.src).toContain("/inspiration/subscription/item/media/stream?ticket=test-ticket"));
    expect(videos[0]?.controls).toBe(true);
  });

  it("does not invent a social author or正文 from source placeholders", async () => {
    const host = await mount(
      SocialContentDetail,
      detail({
        author: "unknown",
        channelName: "微博",
        inspirationType: "social",
        platformLogoSourceUrl: "/platform-logo.png",
        platformName: "微博",
        summary: "标题",
        socialContext: {
          author: { avatarUrl: "/platform-logo.png", name: "unknown" },
          relationType: "original",
        },
      })
    );

    expect(host.querySelector(".inspiration-detail-social > header")).toBeNull();
    expect(host.querySelector(".inspiration-detail-body")).toBeNull();
    expect(host.querySelector("img")).toBeNull();
    expect(host.textContent).not.toContain("unknown");
  });

  it("uses inline image content as the primary image detail without drawing it twice", async () => {
    const host = await mount(
      ImageContentDetail,
      detail({
        contentBody: '<figure><img src="https://cdn.example.com/photo.jpg"><figcaption>原始说明</figcaption></figure>',
        inspirationType: "image",
        media: [image("photo", "https://cdn.example.com/photo.jpg")],
      })
    );

    expect(host.querySelectorAll('img[src="https://cdn.example.com/photo.jpg"]')).toHaveLength(1);
    expect(host.textContent).toContain("原始说明");
  });

  it("keeps inline video and renders every additional structured video", async () => {
    const host = await mount(
      VideoContentDetail,
      detail({
        contentBody: '<p>视频说明</p><video src="https://cdn.example.com/inline.mp4"></video>',
        inspirationType: "video",
        media: [
          video("inline", "https://cdn.example.com/inline.mp4"),
          video("additional", "https://cdn.example.com/additional.mp4"),
        ],
      })
    );

    expect(host.querySelectorAll("video")).toHaveLength(2);
    expect(host.textContent).toContain("视频说明");
  });

  it("keeps inline audio and renders every additional structured audio", async () => {
    const host = await mount(
      AudioContentDetail,
      detail({
        contentBody: '<p>节目说明</p><audio src="https://cdn.example.com/inline.mp3"></audio>',
        inspirationType: "audio",
        media: [
          audio("inline", "https://cdn.example.com/inline.mp3"),
          audio("additional", "https://cdn.example.com/additional.mp3"),
        ],
      })
    );

    expect(host.querySelectorAll("audio")).toHaveLength(2);
    expect(host.textContent).toContain("节目说明");
  });

  it.each([VideoContentDetail, InspirationContentRenderer])("routes inline X video through the streaming player without hiding other videos", async (component) => {
    const sourceUrl = "https://video.twimg.com/ext_tw_video/social.mp4";
    vi.stubGlobal("fetch", vi.fn().mockImplementation(() => Promise.resolve(new Response(JSON.stringify({
      code: 200,
      data: { ...video("social-video", sourceUrl), playbackUrl: "/inspiration/subscription/item/media/stream?ticket=test-ticket" },
      message: "success",
    })))));
    const host = await mount(component, detail({
      contentBody: `<p>说明</p><video><source src="${sourceUrl}"></video><video src="https://cdn.example.com/other.mp4"></video>`,
      inspirationType: component === VideoContentDetail ? "video" : "social",
      media: [video("social-video", sourceUrl)],
    }), { bodyOnly: true });
    await vi.waitFor(() => expect(host.querySelector<HTMLVideoElement>('video[src*="stream?ticket"]')).not.toBeNull());
    expect(host.querySelectorAll("video")).toHaveLength(2);
    expect(host.querySelector('video[src="https://cdn.example.com/other.mp4"]')).not.toBeNull();
    expect(host.querySelector('source[src*="video.twimg.com"]')).toBeNull();
  });
});

async function mount(
  component: Component,
  value: InspirationSubscriptionDetail,
  props: Record<string, unknown> = {}
): Promise<HTMLDivElement> {
  const host = document.createElement("div");
  document.body.appendChild(host);
  app = createApp({ render: () => h(component, { detail: value, ...props }) });
  app.mount(host);
  await nextTick();
  return host;
}

function detail(overrides: Partial<InspirationSubscriptionDetail>): InspirationSubscriptionDetail {
  return {
    channelId: 1,
    channelKey: "source",
    channelName: "来源",
    contentBody: "",
    contentFormat: "html",
    contentSizeBytes: 0,
    contentStatus: "ready",
    inspirationType: "article",
    itemId: 1,
    media: [],
    title: "标题",
    ...overrides,
  };
}

function image(mediaKey: string, sourceUrl: string) {
  return {
    mediaKey,
    playbackAvailable: false,
    playbackMode: "external",
    sourceUrl,
    type: "image",
  } as const;
}

function video(mediaKey: string, sourceUrl: string) {
  return {
    mediaKey,
    playbackAvailable: true,
    playbackMode: "direct",
    playbackUrl: sourceUrl,
    sourceUrl,
    type: "video",
  } as const;
}

function audio(mediaKey: string, sourceUrl: string) {
  return {
    mediaKey,
    playbackAvailable: true,
    playbackMode: "direct",
    playbackUrl: sourceUrl,
    sourceUrl,
    type: "audio",
  } as const;
}

function unavailableVideo(mediaKey: string, sourceUrl: string) {
  return {
    mediaKey,
    playbackAvailable: false,
    playbackMode: "external",
    playbackReason: "provider_not_embeddable",
    sourceUrl,
    type: "video",
  } as const;
}

function unavailableAudio(mediaKey: string, sourceUrl: string) {
  return {
    mediaKey,
    playbackAvailable: false,
    playbackMode: "external",
    playbackReason: "provider_not_embeddable",
    sourceUrl,
    type: "audio",
  } as const;
}
