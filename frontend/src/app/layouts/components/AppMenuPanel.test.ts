import { createApp, h, nextTick, type App } from "vue";
import { createPinia, setActivePinia } from "pinia";
import { routeLocationKey } from "vue-router";
import { afterEach, describe, expect, it, vi } from "vitest";

import AppMenuPanel from "./AppMenuPanel.vue";
import { useInspirationStore } from "@/features/inspiration";
import { useContentLibraryStore } from "@/features/content/library";

type MountedMenu = {
  app: App;
  events: string[];
  host: HTMLDivElement;
};

describe("AppMenuPanel admin inspiration menu", () => {
  afterEach(() => {
    document.body.innerHTML = "";
    vi.clearAllMocks();
  });

  it("renders inspiration management second-level entries", () => {
    const { app, events, host } = mountMenu();

    try {
      expect(host.textContent).toContain("灵感管理");
      expect(host.textContent).toContain("资讯选题");
      expect(host.textContent).toContain("图片灵感");
      expect(host.textContent).toContain("视频灵感");
      expect(host.textContent).toContain("音乐灵感");
      expect(host.textContent).not.toContain("操作审计");
      expect(host.textContent).not.toContain("平台运营台");

      const newsButton = Array.from(host.querySelectorAll("button")).find((button) =>
        button.textContent?.includes("资讯选题")
      );
      newsButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));

      const imageButton = Array.from(host.querySelectorAll("button")).find((button) =>
        button.textContent?.includes("图片灵感")
      );
      imageButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));

      expect(events).toEqual(["/admin/inspiration/news"]);
    } finally {
      app.unmount();
    }
  });

  it("does not render model types as a second-level menu", () => {
    const host = document.createElement("div");
    const app = createApp({
      render: () =>
        h(AppMenuPanel, {
          activeNavKey: "/settings?section=models",
          navGroups: [],
          routeQuery: { modelType: "llm", section: "models" },
          session: { authenticated: true, user: { role: "member" } },
        }),
    });
    app.use(createPinia());
    app.provide(routeLocationKey, {
      fullPath: "/settings?section=models&modelType=llm",
      hash: "",
      matched: [],
      meta: {},
      name: "Settings",
      params: {},
      path: "/settings",
      query: { modelType: "llm", section: "models" },
      redirectedFrom: undefined,
    });
    document.body.appendChild(host);
    app.mount(host);

    try {
      expect(host.querySelector('[aria-label="模型类型"]')).toBeNull();
      expect(host.textContent).not.toContain("文本模型");
      expect(host.textContent).not.toContain("图片模型");
      expect(host.textContent).not.toContain("视频模型");
      expect(host.textContent).not.toContain("音频模型");
    } finally {
      app.unmount();
    }
  });

  it("renders favorite works as the works second-level menu", async () => {
    const events: string[] = [];
    const host = document.createElement("div");
    const pinia = createPinia();
    setActivePinia(pinia);
    const store = useContentLibraryStore();
    store.$patch({
      draftsState: {
        loading: false,
        payload: {
          drafts: [
            {
              id: 12,
              title: "收藏的图文作品",
              sourceTypeLabel: "图文",
              statusLabel: "草稿",
              updatedAt: "2026-07-18T09:30:00",
            },
            {
              id: 13,
              title: "未收藏作品",
              sourceTypeLabel: "图文",
              statusLabel: "草稿",
              updatedAt: "2026-07-18T09:00:00",
            },
          ],
        },
        stickerDrafts: [
          {
            id: 21,
            plan: { title: "收藏的贴图作品", caption: "贴图说明" },
            createdAt: "2026-07-18T08:00:00",
            updatedAt: "2026-07-18T10:00:00",
          },
        ],
        favoriteWorkKeys: ["sticker-21", "article-12"],
      },
    });
    const app = createApp({
      render: () =>
        h(AppMenuPanel, {
          activeNavKey: "/drafts",
          navGroups: [],
          routeQuery: {},
          session: { authenticated: true, user: { role: "member" } },
          onNavClick: (path: string) => events.push(path),
        }),
    });
    app.use(pinia);
    app.provide(routeLocationKey, {
      fullPath: "/drafts",
      hash: "",
      matched: [],
      meta: {},
      name: "Drafts",
      params: {},
      path: "/drafts",
      query: {},
      redirectedFrom: undefined,
    });
    document.body.appendChild(host);
    app.mount(host);

    try {
      await vi.waitFor(() => expect(host.textContent).toContain("收藏的图文作品"));
      expect(host.textContent).toContain("收藏作品");
      expect(host.textContent).toContain("收藏的贴图作品");
      expect(host.textContent).not.toContain("未收藏作品");
      expect(host.textContent).toContain("查看全部作品");

      const articleButton = Array.from(host.querySelectorAll("button")).find((button) =>
        button.textContent?.includes("收藏的图文作品")
      );
      articleButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));

      expect(events).toContain("/articles/edit?contentItemId=12");
    } finally {
      app.unmount();
    }
  });

  it("opens subscriptions from the all-hotlist menu with their own inspiration type", async () => {
    const events: string[] = [];
    const host = document.createElement("div");
    const pinia = createPinia();
    setActivePinia(pinia);
    const store = useInspirationStore();
    store.$patch({
      followsLoaded: true,
      follows: [
        {
          followId: 1,
          followScene: "hotlist",
          inspirationType: "hotlist",
          key: "douyin",
          name: "抖音",
          pinned: true,
          sortWeight: 0,
          targetId: 101,
          targetType: "platform",
          unreadCount: 0,
        },
        {
          channelId: 202,
          followId: 2,
          followScene: "subscription",
          inspirationType: "image",
          key: "design-feed",
          name: "设计灵感",
          pinned: false,
          platformId: 301,
          platformName: "设计平台",
          sortWeight: 10,
          targetId: 202,
          targetType: "channel",
          unreadCount: 104,
        },
        {
          channelId: 204,
          followId: 4,
          followScene: "subscription",
          inspirationType: "image",
          key: "design-assets",
          name: "设计素材",
          pinned: false,
          platformId: 301,
          platformName: "设计平台",
          sortWeight: 11,
          targetId: 204,
          targetType: "channel",
          unreadCount: 5,
        },
        {
          channelId: 203,
          followId: 3,
          followScene: "subscription",
          inspirationType: "video",
          key: "video-feed",
          name: "视频观察",
          pinned: false,
          platformId: 302,
          platformName: "视频平台",
          sortWeight: 20,
          targetId: 203,
          targetType: "channel",
          unreadCount: 2,
        },
      ],
    });
    const app = createApp({
      render: () =>
        h(AppMenuPanel, {
          activeNavKey: "/ideas",
          navGroups: [],
          routeQuery: { type: "hotlist" },
          session: { authenticated: true, user: { role: "member" } },
          onNavClick: (path: string) => events.push(path),
        }),
    });
    app.use(pinia);
    app.provide(routeLocationKey, {
      fullPath: "/ideas?type=hotlist",
      hash: "",
      matched: [],
      meta: {},
      name: "Ideas",
      params: {},
      path: "/ideas",
      query: { type: "hotlist" },
      redirectedFrom: undefined,
    });
    document.body.appendChild(host);
    app.mount(host);

    try {
      const typeButtons = Array.from(host.querySelectorAll<HTMLButtonElement>(".studio-inspiration-type-item"));
      expect(typeButtons).toHaveLength(6);
      expect(typeButtons.map((button) => button.getAttribute("aria-label"))).toEqual([
        "全部热榜",
        "文章",
        "社交媒体",
        "图片",
        "音乐",
        "视频",
      ]);
      expect(typeButtons.every((button) => button.textContent?.trim() === "")).toBe(true);
      expect(host.textContent).toContain("抖音");
      expect(host.textContent).toContain("设计平台");
      expect(host.textContent).toContain("2 个订阅频道");
      expect(host.textContent).not.toContain("设计灵感");
      expect(host.textContent).not.toContain("设计素材");
      expect(host.textContent).toContain("视频平台");
      expect(host.textContent).toContain("视频观察");
      expect(host.querySelectorAll(".studio-inspiration-platform-item")).toHaveLength(1);
      expect(host.textContent).toContain("111 未读");
      expect(host.querySelector(".studio-inspiration-unread")?.textContent).toBe("99+");
      expect(host.textContent).toContain("新增订阅");

      const imageButton = typeButtons.find((button) => button.getAttribute("aria-label") === "图片");
      imageButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));
      expect(events).toContain("/ideas?type=image&view=subscription&channelId=202&platformId=301");

      const videoButton = typeButtons.find((button) => button.getAttribute("aria-label") === "视频");
      videoButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));
      expect(events).toContain("/ideas?type=video&view=subscription&channelId=203&platformId=302");

      const expandButton = host.querySelector<HTMLButtonElement>('[aria-label="展开设计平台订阅频道"]');
      expect(expandButton?.getAttribute("aria-expanded")).toBe("false");

      const platformSubscriptionButton = host.querySelector<HTMLButtonElement>(".studio-inspiration-platform-item");
      platformSubscriptionButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));
      await nextTick();
      expect(events).toContain(
        "/ideas?type=hotlist&view=subscription&channelId=202&platformId=301&subscriptionType=image"
      );
      expect(expandButton?.getAttribute("aria-expanded")).toBe("true");
      expect(host.textContent).toContain("设计灵感");
      expect(host.textContent).toContain("设计素材");

      expect(host.querySelector('[aria-label="展开视频平台订阅频道"]')).toBeNull();
      const singleChannelPlatformButton = Array.from(host.querySelectorAll("button")).find((button) =>
        button.textContent?.includes("视频观察")
      );
      singleChannelPlatformButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));
      expect(events).toContain(
        "/ideas?type=hotlist&view=subscription&channelId=203&platformId=302&subscriptionType=video"
      );

      const channelSubscriptionButton = Array.from(host.querySelectorAll("button")).find((button) =>
        button.textContent?.includes("设计素材")
      );
      channelSubscriptionButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));
      expect(events).toContain(
        "/ideas?type=hotlist&view=subscription&channelId=204&platformId=301&subscriptionType=image"
      );

      channelSubscriptionButton?.dispatchEvent(
        new MouseEvent("contextmenu", { bubbles: true, clientX: 20, clientY: 20 })
      );
      await nextTick();
      await new Promise((resolve) => window.setTimeout(resolve, 0));
      expect(document.body.textContent).toContain("全部已读");
      expect(document.body.textContent).toContain("移动分类");
      expect(document.body.textContent).toContain("取消订阅");
    } finally {
      app.unmount();
    }
  });
});

function mountMenu(): MountedMenu {
  const events: string[] = [];
  const host = document.createElement("div");
  const app = createApp({
    render: () =>
      h(AppMenuPanel, {
        activeNavKey: "/admin",
        navGroups: [],
        routeQuery: {},
        session: { authenticated: true, user: { role: "admin" } },
        onNavClick: (path: string) => events.push(path),
      }),
  });
  app.use(createPinia());
  app.provide(routeLocationKey, {
    fullPath: "/admin/inspiration/news",
    hash: "",
    matched: [],
    meta: {},
    name: "AdminInspirationNews",
    params: {},
    path: "/admin/inspiration/news",
    query: {},
    redirectedFrom: undefined,
  });
  document.body.appendChild(host);
  app.mount(host);
  return { app, events, host };
}
