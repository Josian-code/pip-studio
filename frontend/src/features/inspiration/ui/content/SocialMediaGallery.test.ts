import { createApp, h, nextTick, type App, type Component } from "vue";
import { afterEach, describe, expect, it, vi } from "vitest";

import type { InspirationMedia } from "../../api";
import SocialSubscriptionFeed from "../feed/SocialSubscriptionFeed.vue";
import SocialMediaGallery from "./SocialMediaGallery.vue";
import { socialPostText, socialQuote } from "../../lib/social-post";
import SocialPostText from "./SocialPostText.vue";

let app: App | undefined;

afterEach(() => {
  app?.unmount();
  app = undefined;
  document.body.innerHTML = "";
  vi.unstubAllGlobals();
});

describe("SocialMediaGallery", () => {
  it("previews a trailing link to another status, but not inline links, profiles, external sites or the post itself", () => {
    const sourceUrl = "https://x.com/ai_xiaomu/status/123";
    const href = "https://twitter.com/other/status/456?s=20";
    const item = { itemId: 1, channelId: 1, channelName: "X", channelKey: "x", inspirationType: "social" as const, sourceUrl, title: "原文" };
    expect(socialQuote({ ...item, summary: "原文 " + href })).toMatchObject({ href, parentPostText: "原文" });
    const label = "https://x.com/i/article/789";
    expect(socialQuote({ ...item, summary: "原文 " + label, postLinks: [{ text: label, href }] })).toMatchObject({ href, parentPostText: "原文" });
    for (const suffix of [href + " 后续正文", sourceUrl, "@other", "https://x.com/other", "https://example.com/", label]) {
      expect(socialQuote({ ...item, summary: "原文 " + suffix })).toBeUndefined();
    }
  });
  it.each(["video", "article", "nested"])("shows the %s preview without embedding full content, replies or actions", async kind => {
    const parent = "大家需要啥风格的动漫 ip skill 就给烤妹儿提需求，顶级审美！";
    const text = kind === "nested" ? "问大家一个问题。 https://x.com/isnail/status/456" : "最近比较忙，火柴人 Skill 的很多关键 PR，其实都是 @AveryRunsAI 在迭代。";
    const id = kind === "video" ? "2124468488836428183" : kind === "article" ? "234" : "345";
    const href = "https://x.com/CrazyKaomei/status/" + id;
    let visible: (() => void) | undefined;
    vi.stubGlobal("IntersectionObserver", class {
      constructor(cb: (entries: { isIntersecting: boolean }[]) => void) { visible = () => cb([{ isIntersecting: true }]); }
      observe() {} disconnect() {}
    });
    const fetch = vi.fn().mockResolvedValue(new Response(JSON.stringify({ tweet: {
      id, text: kind === "article" ? "https://x.com/i/article/2124308218499244032" : text + "长帖后续正文",
      author: { name: "疯狂的烤妹儿" }, likes: 12345, replies: 6789,
      article: kind === "article" ? { title: "Cursor 发展史", preview_text: "大家好，我是 Mai Yang。",
        cover_media: { media_info: { original_img_url: "https://pbs.twimg.com/cover.jpg" } }, content: "文章完整内容" } : null,
      quote: kind === "nested" ? { id: "456", author: { screen_name: "isnail", name: "蜗牛King" },
        text: "噪音之后 · 视频播客\n全文和章节", media: { all: [{ type: "video", url: "https://video.twimg.com/demo.mp4",
          thumbnail_url: "https://pbs.twimg.com/demo.jpg" }] } } : { text: "更深一层的帖子" }, media: { all: [{ type: "video", url: "https://video.twimg.com/demo.mp4",
        thumbnail_url: "https://pbs.twimg.com/demo.jpg" }] },
    } })));
    vi.stubGlobal("fetch", fetch);
    const host = document.createElement("div");
    document.body.append(host);
    app = createApp({ render: () => h(SocialPostText, { item: {
      title: parent, summary: parent + " " + text, itemId: 1, channelId: 1, channelName: "X", channelKey: "x", inspirationType: "social",
      sourceUrl: "https://x.com/ai_xiaomu/status/2124657933556334949", postLinks: [{ text, href, parentPostText: parent }],
    } }) });
    app.mount(host);
    expect(host.querySelector("p")?.textContent).toBe(parent);
    expect(host.textContent).toContain(text);
    await nextTick();
    expect(fetch).not.toHaveBeenCalled();
    visible!();
    await vi.waitFor(() => expect(host.querySelector("img")?.src).toBe(kind === "article" ? "https://pbs.twimg.com/cover.jpg" : "https://pbs.twimg.com/demo.jpg"));
    if (kind === "article") {
      expect(host.textContent).toContain("Cursor 发展史");
      expect(host.textContent).toContain("大家好，我是 Mai Yang。");
      expect(host.textContent).not.toContain("https://x.com/i/article/");
    }
    const author = host.querySelector("strong")!;
    expect(author.textContent).toBe("疯狂的烤妹儿");
    const outerClick = vi.fn();
    host.addEventListener("click", outerClick);
    author.click();
    expect(outerClick).not.toHaveBeenCalled();
    expect(host.textContent).not.toMatch(/12345|6789|更深一层|复制|回复|点赞|文章完整内容|长帖后续正文/);
    expect(host.querySelector("iframe")).toBeNull();
    expect(host.querySelector("a")).toBeNull();
    if (kind === "nested") {
      expect(host.querySelector("blockquote")?.textContent).toContain("蜗牛King");
      expect(host.querySelector("blockquote")?.textContent).toContain("噪音之后 · 视频播客");
      expect(host.textContent).not.toMatch(/全文和章节|https:\/\/x.com\/isnail/);
      expect(fetch).toHaveBeenCalledTimes(1);
    }
    if (kind === "video") {
      host.querySelector<HTMLButtonElement>('[aria-label="播放视频"]')!.click();
      await nextTick();
      const frame = host.querySelector<HTMLIFrameElement>('iframe[title="引用视频"]')!;
      expect(frame.classList.contains("invisible")).toBe(false);
      expect(host.querySelector('[aria-label="取消加载视频"]')).toBeTruthy();
      const doc = new DOMParser().parseFromString(frame.srcdoc, "text/html");
      expect(doc.querySelector('meta[name="referrer"]')?.getAttribute("content")).toBe("no-referrer");
      frame.dispatchEvent(new Event("load"));
      await nextTick();
      const video = frame.contentDocument!.querySelector("video[playsinline]")!;
      expect(video.getAttribute("src")).toContain("video.twimg.com");
      expect(host.querySelector('[aria-label="取消加载视频"]')).toBeTruthy();
      video.dispatchEvent(new Event("canplay"));
      await nextTick();
      expect(frame.classList.contains("invisible")).toBe(false);
      expect(frame.getAttribute("allow")).toContain("picture-in-picture");
      expect(host.querySelector('[aria-label="画中画"]')).toBeNull();
      expect(host.querySelector('[aria-label="取消加载视频"]')).toBeNull();
      expect(outerClick).not.toHaveBeenCalled();
    }
  });
  it("links quotes, mentions and visible URLs without changing the text or treating emails as mentions", () => {
    const label = "https://x.com/i/article/2124052625788461056";
    const href = "https://x.com/AdrianPunk115/status/2124098048842473619";
    const title = `引用 ${label}，谢谢 @ai_xiaomu 联系 me@example.org 查看 https://example.org/doc.`;
    const host = document.createElement("div");
    app = createApp({ render: () => h(SocialPostText, { item: {
      title, itemId: 1, channelId: 1, channelName: "X", channelKey: "x", inspirationType: "social",
      sourceUrl: "https://x.com/ai_xiaomu/status/2124123137562574940", postLinks: [{ text: label, href }],
    } }) });
    app.mount(host);
    expect(host.textContent).toBe(title);
    expect([...host.querySelectorAll("a")].map(a => [a.textContent, a.href, a.target])).toEqual([
      [label, href, "_blank"], ["@ai_xiaomu", "https://x.com/ai_xiaomu", "_blank"],
      ["https://example.org/doc", "https://example.org/doc", "_blank"],
    ]);
  });
  it("removes a flattened X video label from old previews without consuming authored text or a quoted link", () => {
    const title = "这里面有真人，也有数字人，大家分的出来不？";
    const item = { channelId: 1, itemId: 2, channelName: "X", channelKey: "x", inspirationType: "social" as const,
      title, summary: title + " Media", sourceUrl: "https://x.com/ai_xiaomu/status/2123734599503151157", mediaPreview: twitterVideoMedia() };
    expect(socialPostText(item)).toBe(title);
    const quote = " https://x.com/i/article/2124052625788461056";
    expect(socialPostText({ ...item, summary: item.summary + quote })).toBe(title + quote);
    expect(socialPostText({ ...item, title: item.summary })).toBe(item.summary);
    expect(socialPostText({ ...item, summary: title + " Media Studies" })).toBe(title + " Media Studies");
    expect(socialPostText({ ...item, mediaPreview: [] })).toBe(item.summary);
  });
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
    expect(mediaButton?.style.aspectRatio).toBe("");
    expect(mediaButton?.querySelector("img")?.src).toBe("https://example.com/portrait.jpg");
    mediaButton!.click();
    await vi.waitFor(() => expect(document.querySelector<HTMLImageElement>(".app-image-preview-img")?.src)
      .toBe("https://example.com/portrait.jpg"));
  });

  it("fits the selected image and pages through the post beyond the card limit", async () => {
    const media = Array.from({ length: 5 }, (_, i) => ({
      type: "image", mediaKey: String(i), sourceUrl: `https://example.com/${i}.jpg`,
      playbackAvailable: false, playbackMode: "external",
    } as const));
    const host = document.createElement("div");
    document.body.append(host);
    const fetch = vi.fn().mockResolvedValue(new Response(JSON.stringify({ code: 200, message: "success", data: { media } })));
    vi.stubGlobal("fetch", fetch);
    app = createApp({ render: () => h(SocialMediaGallery, { itemId: 123, hasMoreMedia: true, media: media.slice(0, 4) }) });
    app.mount(host);
    expect(fetch).not.toHaveBeenCalled();
    const track = host.querySelector<HTMLElement>(".image-track")!;
    track.scrollBy = vi.fn();
    host.querySelector<HTMLButtonElement>('[aria-label="下一张图片"]')!.click();
    await vi.waitFor(() => expect(track.scrollBy).toHaveBeenCalled());
    expect(track.querySelectorAll("button")).toHaveLength(5);
    expect(document.querySelector(".app-image-preview-img")).toBeNull();
    track.querySelectorAll<HTMLButtonElement>("button")[3]!.click();
    await vi.waitFor(() => expect(document.querySelector(".app-image-preview-img")).not.toBeNull());
    const img = document.querySelector<HTMLImageElement>(".app-image-preview-img")!;
    expect(img.src).toBe(media[3]!.sourceUrl);
    Object.defineProperties(img, { naturalWidth: { value: 720 }, naturalHeight: { value: 400 } });
    img.dispatchEvent(new Event("load"));
    await nextTick();
    const stage = document.querySelector<HTMLElement>(".app-image-preview-stage")!;
    expect(stage.classList.contains("is-image-sized")).toBe(true);
    expect(stage.style.aspectRatio).toBe("");
    expect(img.style.height).toBe("");
    const initialWidth = parseFloat(img.style.width);
    expect(initialWidth).toBe(720);
    stage.dispatchEvent(new WheelEvent("wheel", { deltaY: -100, cancelable: true }));
    await nextTick();
    expect(parseFloat(img.style.width)).toBeGreaterThan(initialWidth);
    expect(img.style.transform).toBe("");
    expect(stage.querySelector(".app-image-preview-minimap")).toBeNull();
    const next = document.querySelector<HTMLButtonElement>('[aria-label="下一张"]')!;
    await vi.waitFor(() => expect(next.disabled).toBe(false));
    next.click();
    await nextTick();
    expect(img.src).toBe(media[4]!.sourceUrl);
    expect(next.disabled).toBe(true);
    document.querySelector<HTMLButtonElement>('[aria-label="上一张"]')!.click();
    await nextTick();
    expect(img.src).toBe(media[3]!.sourceUrl);
    for (const [type, x] of [["touchstart", 180], ["touchmove", 30], ["touchend", 30]] as const) {
      stage.dispatchEvent(Object.assign(new Event(type), { touches: [{ clientX: x, clientY: 50 }] }));
    }
    await nextTick();
    expect(img.src).toBe(media[4]!.sourceUrl);
    img.click();
    await vi.waitFor(() => expect(document.querySelector(".app-image-preview-img")).toBeNull());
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

  it("opens detail from the post body without interrupting inline media interactions", async () => {
    const host = document.createElement("div");
    document.body.appendChild(host);
    const open = vi.fn();
    const read = vi.fn();
    const media = [{ ...twitterVideoMedia()[1]!, sourceUrl: "https://example.com/demo.mp4", playbackUrl: "https://example.com/demo.mp4" }];
    app = createApp({
      render: () =>
        h(SocialSubscriptionFeed as unknown as Component, {
          items: [501, 502].map(itemId => ({ itemId, title: "原帖", mediaPreview: media, unread: true })),
          onOpen: open,
          onRead: read,
        }),
    });
    app.mount(host);
    await nextTick();

    const preview = host.querySelector<HTMLElement>(".inspiration-social-gallery-media.is-video");
    expect(host.querySelector("video")).toBeNull();

    preview?.dispatchEvent(new MouseEvent("mouseenter"));
    await new Promise((resolve) => window.setTimeout(resolve, 220));
    expect(host.querySelector("video")).toBeNull();
    preview?.querySelector("button")?.click();
    await nextTick();

    const video = host.querySelector<HTMLVideoElement>("video");
    expect(video?.src).toBe("https://example.com/demo.mp4");
    expect(video?.autoplay).toBe(true);
    expect(video?.muted).toBe(false);
    expect(host.querySelector('[aria-label="取消加载视频"]')).toBeNull();
    video?.dispatchEvent(new Event("playing"));
    await nextTick();
    expect(video?.controls).toBe(true);
    expect(host.querySelector("media-control-bar")).toBeNull();

    preview?.dispatchEvent(new MouseEvent("mouseleave"));
    await nextTick();
    expect(host.querySelector("video")).toBe(video);
    video?.click();
    video?.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true }));
    const next = host.querySelector<HTMLButtonElement>('button[aria-label="播放视频"]');
    expect(next).not.toBeNull();
    next!.click();
    await nextTick();
    expect(preview?.querySelector("video")).toBeNull();
    expect(host.querySelectorAll("video")).toHaveLength(1);
    expect(open).not.toHaveBeenCalled();
    host.querySelector<HTMLElement>(".inspiration-social-post")?.click();
    host.querySelector<HTMLElement>("article")?.click();
    expect(host.querySelector("article")?.getAttribute("role")).not.toBe("button");
    expect(read).toHaveBeenCalledWith(expect.objectContaining({ itemId: 501 }));
    expect(open).toHaveBeenCalledTimes(2);
    expect(open).toHaveBeenCalledWith(expect.objectContaining({ itemId: 501 }));
  });

  it("cancels both X lookups and requests them again only after pressing play", async () => {
    const fetch = vi.fn().mockImplementation(() => new Promise(() => {}));
    vi.stubGlobal("fetch", fetch);
    const host = document.createElement("div");
    app = createApp({ render: () => h(SocialMediaGallery, { itemId: 123, media: twitterVideoMedia(), hasMoreMedia: true }) });
    app.mount(host);
    const play = () => host.querySelector<HTMLButtonElement>('[aria-label="播放视频"]')!.click();
    play();
    await nextTick();
    const signals = fetch.mock.calls.map(([url, init]) => [url, init.signal] as const);
    expect(signals).toHaveLength(2);
    expect(signals.map(([url]) => String(url))).toEqual(expect.arrayContaining([
      expect.stringContaining("/item/detail?"), expect.stringContaining("/item/media/playback?"),
    ]));
    host.querySelector<HTMLButtonElement>('[aria-label="取消加载视频"]')!.click();
    await nextTick();
    expect(signals.every(([, signal]) => signal.aborted)).toBe(true);
    expect(fetch).toHaveBeenCalledTimes(2);
    play();
    await nextTick();
    expect(fetch).toHaveBeenCalledTimes(4);
    app.unmount();
    app = undefined;
    expect(fetch.mock.calls.every(([, init]) => init.signal.aborted)).toBe(true);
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
    expect(host.querySelector("media-control-bar")).toBeNull();
    expect(video?.autoplay).toBe(false);
    expect(host.querySelectorAll(".inspiration-social-gallery > button")).toHaveLength(0);
    expect(host.querySelectorAll(".inspiration-social-gallery-media")).toHaveLength(1);
  });

  it("uses the poster ratio before playback and corrects it when the video reports its dimensions", async () => {
    const media = { ...embeddedVideoMedia(), playbackMode: "direct" as const };
    const host = document.createElement("div");
    app = createApp({ render: () => h(SocialMediaGallery, { media: [media] }) });
    app.mount(host);
    const frame = host.querySelector<HTMLElement>(".is-video")!;
    const poster = frame.querySelector("img")!;
    Object.defineProperties(poster, { naturalWidth: { value: 640 }, naturalHeight: { value: 320 } });
    poster.dispatchEvent(new Event("load"));
    await nextTick();
    expect(parseFloat(frame.style.aspectRatio)).toBe(2);
    frame.querySelector("button")!.click();
    await nextTick();
    const video = frame.querySelector("video")!;
    Object.defineProperties(video, { videoWidth: { value: 540 }, videoHeight: { value: 960 } });
    video.dispatchEvent(new Event("resize"));
    await nextTick();
    expect(parseFloat(frame.style.aspectRatio)).toBe(9 / 16);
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

  it("keeps the clicked embedded social player mounted after mouseleave", async () => {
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

    preview?.querySelector("button")?.click();
    await nextTick();
    expect(host.querySelector<HTMLIFrameElement>("iframe")?.src).toContain("autoplay=true");

    preview?.dispatchEvent(new MouseEvent("mouseleave"));
    await nextTick();
    expect(host.querySelector("iframe")).not.toBeNull();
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
