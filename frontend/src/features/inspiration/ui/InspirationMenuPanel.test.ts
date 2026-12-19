import { createApp, h, nextTick, type App } from "vue";
import { createPinia, setActivePinia } from "pinia";
import { createMemoryHistory, createRouter } from "vue-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { listInspirationFollows } from "../api/subscription.api";
import { useInspirationFollowStore } from "../model/inspiration.follow.store";
import InspirationMenuPanel from "./InspirationMenuPanel.vue";

vi.mock("../api/subscription.api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../api/subscription.api")>()),
  listInspirationFollows: vi.fn(),
}));

const listFollowsMock = vi.mocked(listInspirationFollows);

describe("InspirationMenuPanel subscription groups", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    listFollowsMock.mockResolvedValue([
      {
        channelId: 701,
        followId: 801,
        followScene: "subscription",
        iconSourceUrl: "assets/images/channel-icons/twitter-anthropic.svg",
        inspirationType: "social",
        key: "twitter-anthropic",
        name: "Twitter @Anthropic",
        pinned: false,
        platformId: 88,
        platformKey: "twitter",
        platformLogoSourceUrl: "assets/images/platform-logos/twitter.svg",
        platformName: "X (Twitter)",
        sortWeight: 0,
        targetId: 701,
        targetType: "channel",
        unreadCount: 0,
      },
      {
        channelId: 702,
        followId: 802,
        followScene: "subscription",
        iconSourceUrl: "assets/images/channel-icons/twitter-comments.svg",
        inspirationType: "social",
        key: "twitter-comments",
        name: "Twitter @Comments",
        pinned: false,
        platformId: 88,
        platformKey: "twitter",
        platformLogoSourceUrl: "assets/images/platform-logos/twitter.svg",
        platformName: "X (Twitter)",
        sortWeight: 1,
        targetId: 702,
        targetType: "channel",
        unreadCount: 0,
      },
    ]);
  });

  afterEach(() => {
    document.body.innerHTML = "";
  });

  it("highlights the selected channel and avoids highlighting unrelated views", async () => {
    const [social, hidden] = await listInspirationFollows();
    listFollowsMock.mockResolvedValue([
      { ...social!, unreadCount: 7 },
      { ...hidden!, unreadCount: 3, hideFromTimeline: true },
      { ...social!, inspirationType: "image", channelId: 703, targetId: 703, followId: 803, unreadCount: 5 },
    ]);
    const { app, host, router } = await mountMenu();
    const current = () => host.querySelector('[aria-current="page"]');
    try {
      expect(host.querySelector('[aria-label="收藏"]')).toBeNull();
      expect(current()?.textContent).toContain("全部订阅");

      await router.push("/ideas?type=social&view=subscription&channelId=702");
      expect(current()?.getAttribute("aria-label")).toBe("社交媒体");
      const active = host.querySelectorAll('[aria-label="订阅"] .studio-inspiration-follow-item.active');
      expect(active).toHaveLength(1);
      expect(active[0]?.textContent).toContain("Twitter @Comments");

      await router.push("/ideas?type=hotlist&view=subscription&savedView=starred");
      expect(current()).toBeNull();
      await router.push("/ideas/discover?mode=popular");
      expect(current()).toBeNull();
      await router.push("/ideas");
      expect(current()?.getAttribute("aria-label")).toBe("全部热榜");
    } finally {
      app.unmount();
    }
  });

  it("orders groups and their channels by the most recent subscription", async () => {
    const [anthropic, comments] = await listInspirationFollows();
    const oldest = { ...anthropic!, followedTime: "2026-12-01T09:00:00" };
    const newest = { ...comments!, followedTime: "2026-12-03T09:00:00" };
    const folderChannel = {
      ...oldest, category: "Research", channelId: 703, targetId: 703, followId: 803,
      pinned: true, followedTime: "2026-12-02T09:00:00",
    };
    listFollowsMock.mockResolvedValue([folderChannel, oldest, newest]);

    const { app, host } = await mountMenu();
    const titles = (selector: string) => Array.from(host.querySelectorAll(selector), item => item.textContent);
    try {
      const groupTitles = ".studio-inspiration-platform-item strong";
      expect(titles(groupTitles)).toEqual(["X (Twitter)", "Research"]);
      host.querySelector<HTMLButtonElement>(".studio-inspiration-subscription-toggle")?.click();
      await flushUi();
      expect(titles(".studio-inspiration-channel-item strong")).toEqual([newest.name, oldest.name]);

      useInspirationFollowStore().upsertFollow({ ...folderChannel, followedTime: "2026-12-04T09:00:00" });
      await flushUi();
      expect(titles(groupTitles)).toEqual(["Research", "X (Twitter)"]);
    } finally {
      app.unmount();
    }
  });

  it("uses the platform name and logo for a multi-channel parent", async () => {
    const { app, host } = await mountMenu();
    try {
      await vi.waitFor(() => expect(listFollowsMock).toHaveBeenCalled());
      await flushUi();

      const parent = host.querySelector(".studio-inspiration-subscription-platform");
      const parentLogo = parent?.querySelector<HTMLImageElement>(".platform-avatar img");
      expect(parent?.textContent).toContain("X (Twitter)");
      expect(parent?.textContent).toContain("2 个订阅频道");
      expect(parentLogo?.getAttribute("src")).toContain("assets/images/platform-logos/twitter.svg");
      expect(parentLogo?.getAttribute("src")).not.toContain("channel-icons");
    } finally {
      app.unmount();
    }
  });

  it("uses each channel's own icon and falls back to its platform on image error", async () => {
    const { app, host } = await mountMenu();
    try {
      await vi.waitFor(() => expect(listFollowsMock).toHaveBeenCalled());
      await flushUi();

      host.querySelector<HTMLButtonElement>(".studio-inspiration-subscription-toggle")?.click();
      await flushUi();

      const channelLogos = host.querySelectorAll<HTMLImageElement>(
        ".studio-inspiration-channel-list .platform-avatar img"
      );
      expect(channelLogos).toHaveLength(2);
      expect(Array.from(channelLogos, logo => logo.getAttribute("src"))).toEqual([
        "/assets/images/channel-icons/twitter-anthropic.svg",
        "/assets/images/channel-icons/twitter-comments.svg",
      ]);
      channelLogos.forEach(logo => logo.dispatchEvent(new Event("error")));
      await flushUi();
      const fallbackLogos = host.querySelectorAll<HTMLImageElement>(
        ".studio-inspiration-channel-list .platform-avatar img"
      );
      expect(fallbackLogos).toHaveLength(2);
      fallbackLogos.forEach((logo) => {
        expect(logo.getAttribute("src")).toContain("assets/images/platform-logos/twitter.svg");
        expect(logo.getAttribute("src")).not.toContain("channel-icons");
      });
    } finally {
      app.unmount();
    }
  });

  it("keeps personal folders independent of the first channel's platform", async () => {
    const follows = await listInspirationFollows();
    listFollowsMock.mockResolvedValue(
      follows.map((item, index) => ({
        ...item,
        category: "Research",
        platformId: index === 0 ? 88 : 99,
        platformLogoSourceUrl:
          index === 0 ? "assets/images/platform-logos/twitter.svg" : "assets/images/platform-logos/github.svg",
      }))
    );
    const { app, host } = await mountMenu();
    try {
      await vi.waitFor(() => expect(host.textContent).toContain("Research"));
      const parent = host.querySelector(".studio-inspiration-subscription-platform");
      expect(parent?.querySelector(".platform-avatar")).toBeNull();
      host.querySelector<HTMLButtonElement>(".studio-inspiration-subscription-toggle")?.click();
      await flushUi();
      const logos = [
        ...host.querySelectorAll<HTMLImageElement>(".studio-inspiration-channel-list .platform-avatar img"),
      ];
      logos.forEach(logo => logo.dispatchEvent(new Event("error")));
      await flushUi();
      const fallbackLogos = host.querySelectorAll<HTMLImageElement>(
        ".studio-inspiration-channel-list .platform-avatar img"
      );
      expect(Array.from(fallbackLogos, logo => logo.getAttribute("src"))).toEqual([
        "/assets/images/platform-logos/twitter.svg",
        "/assets/images/platform-logos/github.svg",
      ]);
    } finally {
      app.unmount();
    }
  });
});

async function mountMenu() {
  const host = document.createElement("div");
  const pinia = createPinia();
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: "/ideas", component: { render: () => null } },
      { path: "/ideas/discover", component: { render: () => null } },
    ],
  });
  setActivePinia(pinia);
  await router.push("/ideas?type=hotlist&view=subscription");
  await router.isReady();

  const app: App = createApp({
    render: () => h(InspirationMenuPanel),
  });
  app.use(pinia);
  app.use(router);
  document.body.appendChild(host);
  app.mount(host);
  await flushUi();
  return { app, host, router };
}

async function flushUi() {
  await Promise.resolve();
  await nextTick();
  await Promise.resolve();
  await nextTick();
}
