import { createApp, h, nextTick, type App } from "vue";
import { createPinia, setActivePinia } from "pinia";
import { createMemoryHistory, createRouter } from "vue-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import {
  cancelInspirationFollow,
  listInspirationFollows,
  listInspirationSubscriptions,
  readAllInspirationChannels,
} from "../api/subscription.api";
import {
  getInspirationSubscriptionOptions,
  listInspirationDiscoveryCategories,
  listInspirationDiscoveryChannels,
  listInspirationDiscoveryPlatforms,
  listPopularInspirationDiscoveryChannels,
  searchInspirationDiscoveryPlatforms,
} from "../api/discovery.api";
import InspirationWorkspaceView from "./InspirationWorkspaceView.vue";

vi.mock("../api/subscription.api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../api/subscription.api")>()),
  cancelInspirationFollow: vi.fn(),
  listInspirationFollows: vi.fn(),
  listInspirationSubscriptions: vi.fn(),
  readAllInspirationChannels: vi.fn(),
}));
vi.mock("../api/discovery.api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../api/discovery.api")>()),
  getInspirationSubscriptionOptions: vi.fn(),
  listInspirationDiscoveryCategories: vi.fn(),
  listInspirationDiscoveryChannels: vi.fn(),
  listInspirationDiscoveryPlatforms: vi.fn(),
  listPopularInspirationDiscoveryChannels: vi.fn(),
  searchInspirationDiscoveryPlatforms: vi.fn(),
}));

const cancelFollowMock = vi.mocked(cancelInspirationFollow);
const listFollowsMock = vi.mocked(listInspirationFollows);
const listSubscriptionsMock = vi.mocked(listInspirationSubscriptions);
const readAllChannelsMock = vi.mocked(readAllInspirationChannels);
const listDiscoveryCategoriesMock = vi.mocked(listInspirationDiscoveryCategories);
const listDiscoveryChannelsMock = vi.mocked(listInspirationDiscoveryChannels);
const listDiscoveryPlatformsMock = vi.mocked(listInspirationDiscoveryPlatforms);
const listPopularChannelsMock = vi.mocked(listPopularInspirationDiscoveryChannels);
const searchDiscoveryPlatformsMock = vi.mocked(searchInspirationDiscoveryPlatforms);

describe("InspirationWorkspaceView subscription layout", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    listFollowsMock.mockResolvedValue([
      {
        channelId: 71,
        followId: 801,
        followScene: "subscription",
        inspirationType: "social",
        key: "channel:71",
        name: "社交订阅",
        pinned: false,
        sortWeight: 0,
        targetId: 71,
        targetType: "channel",
        unreadCount: 2,
      },
    ]);
    listSubscriptionsMock.mockResolvedValue({
      hasMore: false,
      items: [],
    });
    listDiscoveryCategoriesMock.mockResolvedValue([]);
    listDiscoveryChannelsMock.mockResolvedValue({
      hasMore: false,
      items: [],
      pageNo: 1,
      pageSize: 20,
      platformId: 0,
      platformKey: "",
      platformName: "",
      total: 0,
    });
    listPopularChannelsMock.mockResolvedValue({
      hasMore: false,
      items: [],
      pageNo: 1,
      pageSize: 20,
      platformId: 0,
      platformKey: "",
      platformName: "",
      total: 0,
    });
    listDiscoveryPlatformsMock.mockResolvedValue({
      hasMore: false,
      items: [],
      pageNo: 1,
      pageSize: 20,
      total: 0,
    });
    searchDiscoveryPlatformsMock.mockResolvedValue({
      hasMore: false,
      items: [],
      pageNo: 1,
      pageSize: 20,
      total: 0,
    });
    cancelFollowMock.mockResolvedValue({
      channelId: 71,
      followId: 801,
      followScene: "subscription",
      inspirationType: "social",
      key: "channel:71",
      name: "社交订阅",
      pinned: false,
      sortWeight: 0,
      targetId: 71,
      targetType: "channel",
      unreadCount: 0,
    });
    readAllChannelsMock.mockResolvedValue([]);
  });

  afterEach(() => {
    document.body.innerHTML = "";
  });

  it("uses the hotlist workspace hierarchy without duplicate subscription entry points", async () => {
    const { app, host } = await mountWorkspace("/ideas?type=social&view=subscription");
    await flushUi();

    try {
      await vi.waitFor(() => {
        expect(listFollowsMock).toHaveBeenCalled();
        expect(listSubscriptionsMock).toHaveBeenCalled();
      });
      expect(host.querySelector(".inspiration-workspace-head")).not.toBeNull();
      expect(host.querySelector(".inspiration-filter-panel")).not.toBeNull();
      expect(host.querySelector(".inspiration-workspace-tabs")).toBeNull();
      expect(host.textContent).toContain("社交媒体订阅");
      expect(host.textContent).not.toContain("系统推荐");
      expect(
        Array.from(host.querySelectorAll("button")).some((button) => button.textContent?.trim() === "新增订阅")
      ).toBe(false);
    } finally {
      app.unmount();
    }
  });

  it("shows a back-to-top action after scrolling and returns the workspace to the top", async () => {
    const scrollHost = document.createElement("div");
    scrollHost.className = "studio-content";
    Object.defineProperty(scrollHost, "scrollTop", { configurable: true, writable: true, value: 400 });
    scrollHost.scrollTo = vi.fn();
    document.body.appendChild(scrollHost);
    const { app, host } = await mountWorkspace("/ideas?type=social&view=subscription");

    try {
      scrollHost.dispatchEvent(new Event("scroll"));
      await flushUi();
      const button = host.querySelector<HTMLButtonElement>('[aria-label="回到顶部"]');
      expect(button).not.toBeNull();
      button?.click();
      expect(scrollHost.scrollTo).toHaveBeenCalledWith({ top: 0, behavior: "smooth" });
    } finally {
      app.unmount();
    }
  });

  it("opens high heat across all formats and restores the mixed list after filtering", async () => {
    const { app, host } = await mountWorkspace("/ideas/discover?mode=popular");
    const query = { keyword: "", pageNo: 1, pageSize: 20, sort: "hot" };
    const selectType = (label: string) => {
      const buttons = host.querySelectorAll<HTMLButtonElement>('[aria-label="高热 RSS 灵感类型"] button');
      const button = Array.from(buttons).find((item) => item.textContent?.trim() === label);
      expect(button).toBeDefined();
      button!.click();
    };
    try {
      await vi.waitFor(() => expect(listPopularChannelsMock).toHaveBeenLastCalledWith(query));
      selectType("视频");
      await vi.waitFor(() => expect(listPopularChannelsMock).toHaveBeenLastCalledWith({
        ...query, inspirationType: "video",
      }));
      selectType("全部");
      await vi.waitFor(() => expect(listPopularChannelsMock).toHaveBeenLastCalledWith(query));
    } finally {
      app.unmount();
    }
  });

  it("opens an account template from high heat and shows its subscribing workspace count", async () => {
    listPopularChannelsMock.mockResolvedValueOnce({
      hasMore: false, pageNo: 1, pageSize: 20, total: 1, platformKey: "", platformName: "",
      items: [{
        channelId: 301, channelKey: "x-user", channelName: "User timeline", entryType: "route_template",
        followed: false, followable: false, platformId: 91, platformKey: "twitter", platformName: "X (Twitter)",
        subscriberCount: 3, subscriptionAvailable: true, subscriptionStatus: "available",
        templateSchemaJson: JSON.stringify({
          type: "object", required: ["id"], properties: { id: { type: "string", title: "账号名" } },
        }),
      }],
    });
    vi.mocked(getInspirationSubscriptionOptions).mockResolvedValueOnce({
      sourceCreationEnabled: true, opmlImportEnabled: false, htmlToRssEnabled: false, opmlMaxFeeds: 10,
    });
    const { app, host } = await mountWorkspace("/ideas/discover?mode=popular");
    try {
      await vi.waitFor(() => expect(host.textContent).toContain("3 个工作区订阅"));
      const button = Array.from(host.querySelectorAll("button")).find(item => item.textContent?.trim() === "填写参数");
      expect(button).toBeDefined();
      button!.click();
      await vi.waitFor(() => expect(document.querySelector("input#inspiration-template-id")).not.toBeNull());
    } finally {
      app.unmount();
    }
  });

  it("searches every RSS channel from high heat without the current inspiration type", async () => {
    const { app, host } = await mountWorkspace("/ideas/discover?type=image&mode=popular&keyword=Twitter");

    try {
      await vi.waitFor(() => {
        expect(listPopularChannelsMock).toHaveBeenCalledWith({
          keyword: "Twitter",
          pageNo: 1,
          pageSize: 20,
          sort: "hot",
        });
      });
      expect(host.querySelector<HTMLInputElement>('[aria-label="搜索订阅目录"]')?.placeholder).toBe(
        "搜索全部 RSS 频道"
      );
      expect(host.querySelector('[aria-label="高热 RSS 灵感类型"]')).toBeNull();
    } finally {
      app.unmount();
    }
  });

  it("drops high heat filters when browsing a category and its platform channels", async () => {
    listDiscoveryCategoriesMock.mockResolvedValue([
      { key: "technology", label: "科技", platformCount: 1 },
    ]);
    listDiscoveryPlatformsMock.mockResolvedValue({
      hasMore: false,
      items: [{
        channelCount: 2,
        platformId: 301,
        platformKey: "tech",
        platformName: "科技资讯",
        platformType: "media",
        subscriberCount: 1,
        subscriptionTypeKeys: ["technology"],
      }],
      pageNo: 1,
      pageSize: 20,
      total: 1,
    });
    const { app, host, router } = await mountWorkspace("/ideas/discover?type=article&mode=popular");
    const clickButton = (selector: string, label: string) => {
      const button = Array.from(host.querySelectorAll<HTMLButtonElement>(selector))
        .find((item) => item.textContent?.trim() === label);
      expect(button).toBeDefined();
      button?.click();
    };

    try {
      clickButton('[aria-label="高热 RSS 灵感类型"] button', "图片");
      await vi.waitFor(() => expect(listPopularChannelsMock).toHaveBeenLastCalledWith({
        inspirationType: "image", keyword: "", pageNo: 1, pageSize: 20, sort: "hot",
      }));

      await router.push("/ideas/discover?type=image&mode=popular&keyword=图片搜索");
      await flushUi();
      clickButton('[aria-label="订阅目录模式"] button', "分类");
      await vi.waitFor(() => {
        expect(router.currentRoute.value.query["keyword"]).toBeUndefined();
        expect(host.querySelector<HTMLInputElement>('[aria-label="搜索订阅目录"]')?.value).toBe("");
        expect(host.querySelector(".inspiration-category-card")).not.toBeNull();
      });
      host.querySelector<HTMLButtonElement>(".inspiration-category-card")?.click();
      const categoryQuery = {
        keyword: "", pageNo: 1, pageSize: 20, sort: "catalog", subscriptionTypeKey: "technology",
      };
      await vi.waitFor(() => expect(listDiscoveryPlatformsMock).toHaveBeenLastCalledWith(categoryQuery));
      expect(host.textContent).toContain("科技资讯");

      host.querySelector<HTMLButtonElement>(".inspiration-platform-card")?.click();
      await vi.waitFor(() => expect(listDiscoveryChannelsMock).toHaveBeenLastCalledWith({
        keyword: "", pageNo: 1, pageSize: 20, platformId: "301", sort: "hot", subscriptionTypeKey: "technology",
      }));
      expect(host.querySelector<HTMLInputElement>('[aria-label="搜索订阅目录"]')?.placeholder)
        .toBe("搜索该平台在本分类下的频道");

      const input = host.querySelector<HTMLInputElement>('[aria-label="搜索订阅目录"]')!;
      input.value = "新闻";
      input.dispatchEvent(new Event("input", { bubbles: true }));
      await flushUi();
      clickButton("button", "搜索");
      await vi.waitFor(() => expect(listDiscoveryChannelsMock).toHaveBeenLastCalledWith({
        keyword: "新闻", pageNo: 1, pageSize: 20, platformId: "301", sort: "hot", subscriptionTypeKey: "technology",
      }));

      listDiscoveryPlatformsMock.mockClear();
      clickButton("button", "返回平台");
      await vi.waitFor(() => expect(listDiscoveryPlatformsMock).toHaveBeenLastCalledWith(categoryQuery));
      expect(router.currentRoute.value.query).toMatchObject({ mode: "category", subscriptionTypeKey: "technology" });
      expect(router.currentRoute.value.query["keyword"]).toBeUndefined();
    } finally {
      app.unmount();
    }
  });

  it("keeps the topic filter when refreshing a category platform URL with a previous image type", async () => {
    const { app } = await mountWorkspace(
      "/ideas/discover?type=image&mode=platform&platformId=301&subscriptionTypeKey=technology"
    );
    try {
      await vi.waitFor(() => expect(listDiscoveryChannelsMock).toHaveBeenCalledWith({
        keyword: "", pageNo: 1, pageSize: 20, platformId: "301", sort: "hot", subscriptionTypeKey: "technology",
      }));
    } finally {
      app.unmount();
    }
  });

  it("keeps category cards visible until the selected category's platforms arrive", async () => {
    listDiscoveryCategoriesMock.mockResolvedValue([
      { key: "sport", label: "体育", platformCount: 1 },
      { key: "music", label: "音乐", platformCount: 1 },
    ]);
    const platformPage = (name: string) => ({
      hasMore: false, pageNo: 1, pageSize: 20, total: 1,
      items: [{ channelCount: 1, platformId: 1, platformKey: name, platformName: name,
        platformType: "media", subscriberCount: 0, subscriptionTypeKeys: [] }],
    });
    let finishMusic!: (page: ReturnType<typeof platformPage>) => void;
    listDiscoveryPlatformsMock.mockResolvedValueOnce(platformPage("体育平台"))
      .mockReturnValueOnce(new Promise((resolve) => { finishMusic = resolve; }));
    const index = "/ideas/discover?mode=category&type=article";
    const { app, host, router } = await mountWorkspace(index);
    try {
      host.querySelector<HTMLButtonElement>(".inspiration-category-card")?.click();
      await vi.waitFor(() => expect(host.textContent).toContain("体育平台"));
      await router.push(index);
      await flushUi();
      const cards = host.querySelectorAll<HTMLButtonElement>(".inspiration-category-card");
      cards[1]!.click();
      await vi.waitFor(() => expect(listDiscoveryPlatformsMock).toHaveBeenCalledTimes(2));
      expect(host.querySelector(".inspiration-platform-card")).toBeNull();
      expect(host.querySelector(".inspiration-category-card")).toBe(cards[0]);
      finishMusic(platformPage("音乐平台"));
      await vi.waitFor(() => expect(host.textContent).toContain("音乐平台"));
      expect(host.querySelector(".inspiration-category-card")).toBeNull();
    } finally {
      app.unmount();
    }
  });

  it("opens the same platform when its bookmarked category has been retired", async () => {
    listDiscoveryCategoriesMock.mockResolvedValue([{ key: "sport", label: "体育", platformCount: 1 }]);
    const { app, router } = await mountWorkspace(
      "/ideas/discover?type=image&mode=platform&platformId=301&subscriptionTypeKey=football"
    );
    try {
      await vi.waitFor(() => expect(listDiscoveryChannelsMock).toHaveBeenCalledWith({
        keyword: "", pageNo: 1, pageSize: 20, platformId: "301", sort: "hot",
      }));
      expect(router.currentRoute.value.query["subscriptionTypeKey"]).toBeUndefined();
    } finally {
      app.unmount();
    }
  });

  it("searches every RSS platform from category without type or category filters", async () => {
    searchDiscoveryPlatformsMock.mockResolvedValueOnce({
      hasMore: false,
      items: [
        {
          channelCount: 35,
          platformId: 1102337722156660,
          platformKey: "twitter",
          platformName: "X (Twitter)",
          platformType: "social",
          subscriberCount: 0,
          subscriptionTypeKeys: ["social"],
        },
      ],
      pageNo: 1,
      pageSize: 20,
      total: 1,
    });
    const { app, host } = await mountWorkspace(
      "/ideas/discover?type=image&mode=search&keyword=微博&subscriptionTypeKey=technology"
    );

    try {
      await vi.waitFor(() => {
        expect(searchDiscoveryPlatformsMock).toHaveBeenCalledWith({
          keyword: "微博",
          pageNo: 1,
          pageSize: 20,
          sort: "hot",
        });
      });
      expect(host.querySelector<HTMLInputElement>('[aria-label="搜索订阅目录"]')?.placeholder).toBe(
        "搜索全部 RSS 平台"
      );
      const categoryButton = Array.from(
        host.querySelectorAll<HTMLButtonElement>('[aria-label="订阅目录模式"] button')
      ).find((button) => button.textContent?.trim() === "分类");
      expect(categoryButton?.getAttribute("aria-pressed")).toBe("true");

      host.querySelector<HTMLButtonElement>(".inspiration-platform-card")?.click();
      await vi.waitFor(() => {
        expect(listDiscoveryChannelsMock).toHaveBeenCalledWith({
          keyword: "",
          pageNo: 1,
          pageSize: 20,
          platformId: "1102337722156660",
          sort: "hot",
        });
      });
    } finally {
      app.unmount();
    }
  });

  it("shows cancel subscription in the selected channel header", async () => {
    const { app, host } = await mountWorkspace("/ideas?type=social&view=subscription&channelId=71");
    await vi.waitFor(() => expect(host.textContent).toContain("社交订阅"));

    try {
      const cancelButton = Array.from(host.querySelectorAll<HTMLButtonElement>("button")).find(
        (button) => button.textContent?.trim() === "取消订阅"
      );
      expect(cancelButton).toBeDefined();
      cancelButton?.click();
      await flushUi();
      expect(document.body.textContent).toContain("取消订阅吗？");
    } finally {
      app.unmount();
    }
  });
});

async function mountWorkspace(path: string) {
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
  await router.push(path);
  await router.isReady();

  const app: App = createApp({
    render: () => h(InspirationWorkspaceView),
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
