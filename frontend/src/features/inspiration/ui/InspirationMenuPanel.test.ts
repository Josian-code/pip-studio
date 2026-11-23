import { createApp, h, nextTick, type App } from "vue";
import { createPinia, setActivePinia } from "pinia";
import { createMemoryHistory, createRouter } from "vue-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { listInspirationFollows } from "../api/subscription.api";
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
      channelLogos.forEach((logo) => {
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
      expect(logos.map((logo) => logo.getAttribute("src"))).toEqual([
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
  return { app, host };
}

async function flushUi() {
  await Promise.resolve();
  await nextTick();
  await Promise.resolve();
  await nextTick();
}
