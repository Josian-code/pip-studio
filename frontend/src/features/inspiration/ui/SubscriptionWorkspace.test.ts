import { createApp, h, nextTick, ref, type App } from "vue";
import { createPinia, setActivePinia } from "pinia";
import { createMemoryHistory, createRouter, type Router } from "vue-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import {
  getInspirationSubscriptionDetail,
  listInspirationImageMedia,
  listInspirationSubscriptions,
  readInspirationChannel,
  readAllInspirationChannels,
} from "../api/subscription.api";
import { recommendCreationAccounts } from "../api/creation-subscription.api";
import SubscriptionWorkspace from "./SubscriptionWorkspace.vue";
import { useInspirationFollowStore } from "../model/inspiration.follow.store";

vi.mock("../api/subscription.api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../api/subscription.api")>()),
  getInspirationSubscriptionDetail: vi.fn(),
  listInspirationImageMedia: vi.fn(),
  listInspirationSubscriptions: vi.fn(),
  readInspirationChannel: vi.fn(),
  readAllInspirationChannels: vi.fn(),
}));
vi.mock("../api/creation-subscription.api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../api/creation-subscription.api")>()),
  recommendCreationAccounts: vi.fn(),
}));

const getDetailMock = vi.mocked(getInspirationSubscriptionDetail);
const listImageMediaMock = vi.mocked(listInspirationImageMedia);
const listSubscriptionsMock = vi.mocked(listInspirationSubscriptions);
const readChannelMock = vi.mocked(readInspirationChannel);
const recommendAccountsMock = vi.mocked(recommendCreationAccounts);

interface MountedWorkspace {
  app: App;
  host: HTMLDivElement;
  router: Router;
  scrollHost: HTMLDivElement;
}

describe("SubscriptionWorkspace detail routing", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    recommendAccountsMock.mockResolvedValue([]);
    listSubscriptionsMock.mockResolvedValue({
      hasMore: false,
      items: [
        {
          author: "设计作者",
          channelId: 71,
          channelKey: "design-feed",
          channelName: "设计订阅",
          heatAvailable: true,
          industryJson: '[{"key":"design","label":"设计"}]',
          inspirationType: "image",
          itemId: 501,
          lastSeenTime: "2026-07-18T16:20:00+08:00",
          metricJson: '{"views":12800,"likes":320}',
          platformLogoSourceUrl: "/platform-logos/catalog/design.svg",
          platformName: "设计平台",
          publishedTime: "2026-07-18T12:30:00+08:00",
          publishedTimeReliable: true,
          sourceUrl: "https://example.com/design/501",
          sourceUpdatedTime: "2026-07-18T14:45:00+08:00",
          summary: "产品界面与交互设计案例。",
          title: "产品界面灵感",
          unread: true,
        },
      ],
    });
    listImageMediaMock.mockResolvedValue({
      hasMore: false,
      items: [
        {
          author: "设计作者",
          channelId: 71,
          channelKey: "design-feed",
          channelName: "设计订阅",
          itemId: 501,
          media: {
            mediaKey: "image-501",
            playbackAvailable: false,
            playbackMode: "external",
            type: "image",
          },
          mediaPosition: 1,
          platformLogoSourceUrl: "/platform-logos/catalog/design.svg",
          platformName: "设计平台",
          publishedTime: "2026-07-18T12:30:00+08:00",
          sameItemMediaCount: 1,
          sourceUrl: "https://example.com/design/501",
          summary: "产品界面与交互设计案例。",
          title: "产品界面灵感",
          unread: true,
        },
      ],
    });
    getDetailMock.mockResolvedValue({
      channelId: 71,
      channelKey: "design-feed",
      channelName: "设计订阅",
      contentBody: "<p>订阅正文</p>",
      contentFormat: "html",
      contentSizeBytes: 16,
      contentStatus: "ready",
      inspirationType: "image",
      itemId: 501,
      media: [{
        mediaKey: "image-detail-501",
        playbackAvailable: false,
        playbackMode: "external",
        sourceUrl: "https://example.com/image-detail-501.jpg",
        type: "image",
      }],
      title: "产品界面灵感",
      unread: true,
    });
    readChannelMock.mockResolvedValue({
      channelId: 71,
      followId: 801,
      followScene: "subscription",
      inspirationType: "image",
      key: "channel:71",
      name: "设计订阅",
      pinned: false,
      sortWeight: 0,
      targetId: 71,
      targetType: "channel",
      unreadCount: 0,
    });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    document.body.innerHTML = "";
  });

  it("limits batch reading to unread items in the filtered list without opening a detail", async () => {
    vi.mocked(readAllInspirationChannels).mockResolvedValue([]);
    const mounted = await mountWorkspace("/ideas?type=image&view=subscription&platformId=301");
    try {
      expect(mounted.host.querySelector('[aria-label="查看原文"]')).toBeTruthy();
      expect(mounted.host.querySelector('[aria-label="添加星标"], [aria-label="稍后阅读"], [aria-label="标为已读"]')).toBeNull();
      expect(getDetailMock).not.toHaveBeenCalled();
      expect(readChannelMock).not.toHaveBeenCalled();
      const button = (label: string) => Array.from(mounted.host.querySelectorAll("button"))
        .find(el => el.textContent?.includes(label));
      button("只看未读")?.click();
      await vi.waitFor(() => expect(listImageMediaMock).toHaveBeenLastCalledWith(
        expect.objectContaining({ platformId: "301", unreadOnly: true })
      ));
      button("全部已读")?.click();
      await vi.waitFor(() => expect(readAllInspirationChannels).toHaveBeenCalledWith(undefined, ["501"]));
    } finally {
      mounted.app.unmount();
    }
  });

  it("keeps the library open while navigating to and from a saved item", async () => {
    const mounted = await mountWorkspace("/ideas?type=hotlist&view=subscription&savedView=starred&itemId=501");
    try {
      expect(listSubscriptionsMock).toHaveBeenCalledWith(expect.objectContaining({ savedView: "starred" }));
      expect(getDetailMock).toHaveBeenCalledWith("501");
      expect(mounted.router.currentRoute.value.query["savedView"]).toBe("starred");
    } finally {
      mounted.app.unmount();
    }
  });

  it("restores channel and item detail from the URL and keeps the channel when closing", async () => {
    const mounted = await mountWorkspace(
      "/ideas?type=hotlist&view=subscription&channelId=71&itemId=501&subscriptionType=image"
    );

    try {
      await vi.waitFor(() => {
        expect(getDetailMock).toHaveBeenCalledWith("501");
      });
      expect(listImageMediaMock).toHaveBeenCalledWith(
        expect.objectContaining({
          channelId: "71",
          inspirationType: "image",
        })
      );
      expect(readChannelMock).toHaveBeenCalledWith(71, 501);
      expect(
        document.body.querySelector<HTMLImageElement>(
          'img[src="https://example.com/image-detail-501.jpg"]'
        )
      ).not.toBeNull();

      const closeButton = document.body.querySelector<HTMLButtonElement>(
        'button[aria-label="关闭抽屉"]'
      );
      closeButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));

      await vi.waitFor(() => {
        expect(mounted.router.currentRoute.value.query["itemId"]).toBeUndefined();
      });
      expect(mounted.router.currentRoute.value.query["channelId"]).toBe("71");
      expect(mounted.router.currentRoute.value.query["type"]).toBe("hotlist");
      expect(mounted.router.currentRoute.value.query["subscriptionType"]).toBe("image");
      expect(mounted.router.currentRoute.value.query["view"]).toBe("subscription");
      expect(mounted.host.querySelector(".inspiration-filter-panel")).not.toBeNull();
      expect(mounted.host.querySelector(".inspiration-search-control")).not.toBeNull();
      expect(mounted.host.querySelector(".inspiration-image-grid")).not.toBeNull();
      expect(mounted.host.querySelector(".inspiration-news-row")).toBeNull();
      expect(
        mounted.host.querySelector<HTMLImageElement>(
          'img[src="/platform-logos/catalog/design.svg"]'
        )
      ).not.toBeNull();
      expect(mounted.host.textContent).toContain("2026");

      const createButton = mounted.host.querySelector<HTMLButtonElement>(
        'button[aria-label="去创作"]'
      );
      createButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));

      await vi.waitFor(() => {
        expect(document.body.textContent).toContain("根据这条灵感创作");
      });
      expect(recommendAccountsMock).toHaveBeenCalledWith({ workspaceId: "1", channelItemId: "501" });
      expect(mounted.router.currentRoute.value.path).toBe("/ideas");
    } finally {
      mounted.app.unmount();
    }
  });

  it("clears unread dots when different items are opened consecutively", async () => {
    listSubscriptionsMock.mockResolvedValueOnce({
      hasMore: false,
      items: [
        {
          channelId: 71,
          channelKey: "article-feed",
          channelName: "文章订阅",
          inspirationType: "article",
          itemId: 501,
          title: "第一条内容",
          unread: true,
        },
        {
          channelId: 71,
          channelKey: "article-feed",
          channelName: "文章订阅",
          inspirationType: "article",
          itemId: 502,
          title: "第二条内容",
          unread: true,
        },
      ],
    });
    getDetailMock
      .mockResolvedValueOnce({
        channelId: 71,
        channelKey: "article-feed",
        channelName: "文章订阅",
        contentBody: "第一条正文",
        contentFormat: "text",
        contentSizeBytes: 5,
        contentStatus: "ready",
        inspirationType: "article",
        itemId: 501,
        media: [],
        title: "第一条内容",
        unread: true,
      })
      .mockResolvedValueOnce({
        channelId: 71,
        channelKey: "article-feed",
        channelName: "文章订阅",
        contentBody: "第二条正文",
        contentFormat: "text",
        contentSizeBytes: 5,
        contentStatus: "ready",
        inspirationType: "article",
        itemId: 502,
        media: [],
        title: "第二条内容",
        unread: false,
      });
    const mounted = await mountWorkspace("/ideas?type=article&view=subscription&channelId=71");

    try {
      await vi.waitFor(() => expect(mounted.host.querySelectorAll(".inspiration-news-row")).toHaveLength(2));
      const rows = mounted.host.querySelectorAll<HTMLElement>(".inspiration-news-row");
      rows[0]?.dispatchEvent(new MouseEvent("click", { bubbles: true }));
      await vi.waitFor(() => expect(readChannelMock).toHaveBeenCalledWith(71, 501));
      expect(
        mounted.host.querySelectorAll<HTMLElement>(".inspiration-news-row")[0]
          ?.querySelector('[aria-label="未读"]') ?? null
      ).toBeNull();

      await mounted.router.push(
        "/ideas?type=article&view=subscription&channelId=71&itemId=502&subscriptionType=article"
      );
      await vi.waitFor(() => expect(readChannelMock).toHaveBeenCalledWith(71, 502));
      expect(
        mounted.host.querySelectorAll<HTMLElement>(".inspiration-news-row")[1]
          ?.querySelector('[aria-label="未读"]') ?? null
      ).toBeNull();
    } finally {
      mounted.app.unmount();
    }
  });

  it("renders the Feed summary directly without submitting page extraction", async () => {
    getDetailMock.mockResolvedValueOnce({
      channelId: 71,
      channelKey: "article-feed",
      channelName: "文章订阅",
      canonicalUrl: "https://example.com/article/501",
      contentBody: "只有摘要",
      contentFormat: "text",
      contentSizeBytes: 12,
      contentSource: "feed-summary",
      contentStatus: "ready",
      inspirationType: "article",
      itemId: 501,
      media: [],
      summary: "只有摘要",
      title: "文章标题",
      unread: true,
    });
    const mounted = await mountWorkspace(
      "/ideas?type=article&view=subscription&channelId=71&itemId=501"
    );

    try {
      await vi.waitFor(() => expect(document.body.textContent).toContain("只有摘要"));
      expect(getDetailMock).toHaveBeenCalledTimes(1);
      expect(document.body.textContent).not.toContain("无法获取原文");
    } finally {
      mounted.app.unmount();
    }
  });

  it.each([
    ["article", ".inspiration-news-list"],
    ["social", ".inspiration-social-feed"],
    ["audio", ".inspiration-audio-list"],
    ["video", ".inspiration-video-grid"],
  ])("renders the %s subscription with its dedicated feed layout", async (type, selector) => {
    const mounted = await mountWorkspace(`/ideas?type=${type}&view=subscription&channelId=71`);

    try {
      await vi.waitFor(() => {
        expect(mounted.host.querySelector(selector)).not.toBeNull();
      });
    } finally {
      mounted.app.unmount();
    }
  });

  it("does not show the previous social channel while a new image channel is loading", async () => {
    let resolveImageRequest!: (value: Awaited<ReturnType<typeof listInspirationImageMedia>>) => void;
    const imageRequest = new Promise<Awaited<ReturnType<typeof listInspirationImageMedia>>>((resolve) => {
      resolveImageRequest = resolve;
    });
    listSubscriptionsMock.mockResolvedValueOnce({
      hasMore: false,
      items: [{
        channelId: 71,
        channelKey: "twitter-trump",
        channelName: "Twitter @Donald J. Trump",
        inspirationType: "social",
        itemId: 501,
        title: "Twitter @Donald J. Trump old content",
      }],
    });
    listImageMediaMock.mockReturnValueOnce(imageRequest);
    const mounted = await mountWorkspace("/ideas?type=social&view=subscription&channelId=71");

    try {
      await vi.waitFor(() => expect(mounted.host.textContent).toContain("Twitter @Donald J. Trump old content"));
      await mounted.router.push("/ideas?type=image&view=subscription&channelId=72");
      await flushUi();

      expect(mounted.host.textContent).not.toContain("Twitter @Donald J. Trump old content");
      expect(mounted.host.querySelector(".inspiration-social-feed")).toBeNull();

      resolveImageRequest({
        hasMore: false,
        items: [{
          channelId: 72,
          channelKey: "new-image",
          channelName: "New image",
          itemId: 601,
          media: {
            mediaKey: "new-image-601",
            playbackAvailable: false,
            playbackMode: "external",
            sourceUrl: "https://example.com/new-image-601.jpg",
            type: "image",
          },
          mediaPosition: 1,
          sameItemMediaCount: 1,
          title: "New image content",
        }],
      });
      await vi.waitFor(() => expect(mounted.host.textContent).toContain("New image content"));
      expect(mounted.host.querySelector(".inspiration-image-grid")).not.toBeNull();
    } finally {
      mounted.app.unmount();
    }
  });

  it("avoids repeating social post metadata in the detail header", async () => {
    getDetailMock.mockResolvedValueOnce({
      author: "测试作者",
      channelId: 71,
      channelKey: "social-feed",
      channelName: "社交订阅",
      contentBody: "<p>同一条帖子内容</p>",
      contentFormat: "html",
      contentSizeBytes: 30,
      contentStatus: "ready",
      inspirationType: "social",
      itemId: 501,
      media: [],
      title: "同一条帖子内容",
      unread: true,
    });
    const mounted = await mountWorkspace("/ideas?type=social&view=subscription&channelId=71&itemId=501");

    try {
      await vi.waitFor(() => expect(document.body.querySelector(".inspiration-detail-social")).not.toBeNull());
      expect(document.body.querySelector(".inspiration-content-detail-title")).toBeNull();
    } finally {
      mounted.app.unmount();
    }
  });

  it("queries all subscribed channels under the selected platform and refreshes the current list", async () => {
    const mounted = await mountWorkspace(
      "/ideas?type=image&view=subscription&platformId=301"
    );

    try {
      await vi.waitFor(() => {
        expect(listImageMediaMock).toHaveBeenCalledWith(
          expect.objectContaining({
            inspirationType: "image",
            platformId: "301",
          })
        );
      });
      const refreshButton = Array.from(mounted.host.querySelectorAll<HTMLButtonElement>("button"))
        .find((button) => button.textContent?.includes("刷新列表"));
      refreshButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));

      await vi.waitFor(() => {
        expect(listImageMediaMock).toHaveBeenCalledTimes(2);
      });
      expect(refreshButton).toBeTruthy();
      expect(mounted.host.textContent).not.toContain("查看全部订阅");
    } finally {
      mounted.app.unmount();
    }
  });

  it("loads the next cursor page after the user scrolls to the list bottom", async () => {
    let observerCallback: IntersectionObserverCallback | undefined;
    let observerRoot: Element | Document | null | undefined;
    class MockIntersectionObserver {
      disconnect = vi.fn();
      observe = vi.fn();
      unobserve = vi.fn();
      root = null;
      rootMargin = "360px";
      thresholds = [0];

      constructor(callback: IntersectionObserverCallback, options?: IntersectionObserverInit) {
        observerCallback = callback;
        observerRoot = options?.root;
      }

      takeRecords() {
        return [];
      }
    }
    vi.stubGlobal("IntersectionObserver", MockIntersectionObserver);
    listImageMediaMock
      .mockResolvedValueOnce({
        hasMore: true,
        items: [
          {
            channelId: 71,
            channelKey: "design-feed",
            channelName: "设计订阅",
            itemId: 501,
            media: {
              mediaKey: "image-501",
              playbackAvailable: false,
              playbackMode: "external",
              sourceUrl: "https://example.com/image-501.jpg",
              type: "image",
            },
            mediaPosition: 1,
            sameItemMediaCount: 1,
            title: "第一页订阅",
          },
        ],
        nextCursorFeedTime: "2026-07-18T12:30:00+08:00",
        nextCursorItemId: 501,
        nextCursorMediaKey: "image-501",
      })
      .mockResolvedValueOnce({
        hasMore: false,
        items: [
          {
            channelId: 71,
            channelKey: "design-feed",
            channelName: "设计订阅",
            itemId: 502,
            media: {
              mediaKey: "image-502",
              playbackAvailable: false,
              playbackMode: "external",
              sourceUrl: "https://example.com/image-502.jpg",
              type: "image",
            },
            mediaPosition: 1,
            sameItemMediaCount: 1,
            title: "第二页订阅",
          },
        ],
      });

    const mounted = await mountWorkspace(
      "/ideas?type=image&view=subscription&channelId=71"
    );

    try {
      await vi.waitFor(() => {
        expect(listImageMediaMock).toHaveBeenCalledTimes(1);
      });
      expect(observerRoot).toBe(document.querySelector(".studio-content"));
      expect(mounted.host.textContent).not.toContain("加载更多");
      mounted.scrollHost.scrollTop = 640;
      window.dispatchEvent(new Event("wheel"));
      observerCallback?.(
        [{ isIntersecting: true } as IntersectionObserverEntry],
        {} as IntersectionObserver
      );

      await vi.waitFor(() => {
        expect(listImageMediaMock).toHaveBeenCalledTimes(2);
      });
      expect(listImageMediaMock).toHaveBeenLastCalledWith(
        expect.objectContaining({
          channelId: "71",
          cursorFeedTime: "2026-07-18T12:30:00+08:00",
          cursorItemId: 501,
          cursorMediaKey: "image-501",
          inspirationType: "image",
        })
      );
      expect(mounted.host.textContent).toContain("第一页订阅");
      await vi.waitFor(() => {
        expect(mounted.host.textContent).toContain("第二页订阅");
      });
      expect(mounted.scrollHost.scrollTop).toBe(640);
    } finally {
      mounted.app.unmount();
    }
  });

  it("reloads when the followed channel type arrives after navigation", async () => {
    const mounted = await mountWorkspace("/ideas?type=social&view=subscription&channelId=71");
    try {
      expect(listSubscriptionsMock).toHaveBeenCalledTimes(1);
      useInspirationFollowStore().follows = [await readChannelMock(71, 501)];
      await flushUi();
      expect(listImageMediaMock).toHaveBeenCalledWith(expect.objectContaining({ inspirationType: "image", channelId: "71" }));
    } finally {
      mounted.app.unmount();
    }
  });

  it("shows the first collected items without a manual refresh", async () => {
    vi.useFakeTimers();
    listImageMediaMock.mockResolvedValueOnce({ items: [], hasMore: false });
    const mounted = await mountWorkspace("/ideas?type=image&view=subscription&channelId=71");
    try {
      await vi.advanceTimersByTimeAsync(2_000);
      await flushUi();
      expect(mounted.host.textContent).toContain("产品界面灵感");
      await vi.advanceTimersByTimeAsync(10_000);
      expect(listImageMediaMock).toHaveBeenCalledTimes(2);
    } finally {
      mounted.app.unmount();
      vi.useRealTimers();
    }
  });

  it("automatically refreshes the current subscription list without reloading the page", async () => {
    vi.useFakeTimers();
    listImageMediaMock
      .mockResolvedValueOnce({
        hasMore: false,
        items: [
          {
            channelId: 71,
            channelKey: "design-feed",
            channelName: "设计订阅",
            itemId: 501,
            media: {
              mediaKey: "image-501",
              playbackAvailable: false,
              playbackMode: "external",
              sourceUrl: "https://example.com/image-501.jpg",
              type: "image",
            },
            mediaPosition: 1,
            sameItemMediaCount: 1,
            title: "已有订阅",
          },
        ],
      })
      .mockResolvedValueOnce({
        hasMore: false,
        items: [
          {
            channelId: 71,
            channelKey: "design-feed",
            channelName: "设计订阅",
            itemId: 502,
            media: {
              mediaKey: "image-502",
              playbackAvailable: false,
              playbackMode: "external",
              sourceUrl: "https://example.com/image-502.jpg",
              type: "image",
            },
            mediaPosition: 1,
            sameItemMediaCount: 1,
            title: "自动刷新新增",
          },
        ],
      });

    const mounted = await mountWorkspace(
      "/ideas?type=image&view=subscription&channelId=71"
    );

    try {
      expect(listImageMediaMock).toHaveBeenCalledTimes(1);
      expect(mounted.host.textContent).toContain("已有订阅");

      await vi.advanceTimersByTimeAsync(30_000);
      await flushUi();

      expect(listImageMediaMock).toHaveBeenCalledTimes(2);
      expect(mounted.host.textContent).toContain("自动刷新新增");
      expect(mounted.host.textContent).toContain("已有订阅");
      expect(mounted.router.currentRoute.value.query["channelId"]).toBe("71");
    } finally {
      mounted.app.unmount();
      vi.useRealTimers();
    }
  });

  it("defers automatic refresh while the user is browsing below the first screen", async () => {
    vi.useFakeTimers();
    listImageMediaMock
      .mockResolvedValueOnce({
        hasMore: false,
        items: [
          {
            channelId: 71,
            channelKey: "design-feed",
            channelName: "设计订阅",
            itemId: 501,
            media: {
              mediaKey: "image-501",
              playbackAvailable: false,
              playbackMode: "external",
              sourceUrl: "https://example.com/image-501.jpg",
              type: "image",
            },
            mediaPosition: 1,
            sameItemMediaCount: 1,
            title: "已有订阅",
          },
        ],
      })
      .mockResolvedValue({
        hasMore: false,
        items: [],
      });

    const mounted = await mountWorkspace(
      "/ideas?type=image&view=subscription&channelId=71"
    );

    try {
      expect(listImageMediaMock).toHaveBeenCalledTimes(1);
      mounted.scrollHost.scrollTop = 640;

      await vi.advanceTimersByTimeAsync(30_000);
      await flushUi();

      expect(listImageMediaMock).toHaveBeenCalledTimes(1);
      expect(mounted.scrollHost.scrollTop).toBe(640);

      mounted.scrollHost.scrollTop = 0;
      await vi.advanceTimersByTimeAsync(30_000);
      await flushUi();

      expect(listImageMediaMock).toHaveBeenCalledTimes(2);
    } finally {
      mounted.app.unmount();
      vi.useRealTimers();
    }
  });
});

async function mountWorkspace(path: string): Promise<MountedWorkspace> {
  const scrollHost = document.createElement("div");
  scrollHost.className = "studio-content";
  const host = document.createElement("div");
  const pinia = createPinia();
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: "/ideas", component: { render: () => null } },
    ],
  });
  setActivePinia(pinia);
  await router.push(path);
  await router.isReady();

  const app = createApp({
    render: () => h(SubscriptionWorkspace),
  });
  app.use(pinia);
  app.use(router);
  app.provide("shellSession", ref({
    activeWorkspaceId: "1", authenticated: true, permissions: ["content.write"],
  }));
  scrollHost.appendChild(host);
  document.body.appendChild(scrollHost);
  app.mount(host);
  await flushUi();
  return { app, host, router, scrollHost };
}

async function flushUi() {
  await Promise.resolve();
  await nextTick();
  await Promise.resolve();
  await nextTick();
}
