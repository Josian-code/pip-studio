import { createPinia, setActivePinia } from "pinia";
import { beforeEach, describe, expect, it, vi } from "vitest";

import {
  createInspirationFollow,
  getInspirationSubscriptionDetail,
  listInspirationFollows,
  listInspirationImageMedia,
  listInspirationSubscriptions,
  readAllInspirationChannels,
  readInspirationChannel,
} from "../api/subscription.api";
import {
  createTemplateInspirationSubscription,
  listInspirationDiscoveryCategories,
  listInspirationDiscoveryChannels,
  listInspirationDiscoveryPlatforms,
  listPopularInspirationDiscoveryChannels,
} from "../api/discovery.api";
import { useInspirationDiscoveryStore } from "./inspiration.discovery.store";
import { useInspirationFollowStore } from "./inspiration.follow.store";
import { useInspirationStore } from "./inspiration.store";
import { useInspirationSubscriptionStore } from "./inspiration.subscription.store";

vi.mock("../api/subscription.api", () => ({
  cancelInspirationFollow: vi.fn(),
  createInspirationFollow: vi.fn(),
  getInspirationSubscriptionDetail: vi.fn(),
  listInspirationFollows: vi.fn(),
  listInspirationImageMedia: vi.fn(),
  listInspirationSubscriptions: vi.fn(),
  readAllInspirationChannels: vi.fn(),
  readInspirationChannel: vi.fn(),
  updateInspirationFollow: vi.fn(),
}));
vi.mock("../api/discovery.api", () => ({
  createCustomInspirationSubscription: vi.fn(),
  createTemplateInspirationSubscription: vi.fn(),
  listInspirationDiscoveryCategories: vi.fn(),
  listInspirationDiscoveryChannels: vi.fn(),
  listInspirationDiscoveryPlatforms: vi.fn(),
  listPopularInspirationDiscoveryChannels: vi.fn(),
  searchInspirationDiscoveryPlatforms: vi.fn(),
}));

const createFollowMock = vi.mocked(createInspirationFollow);
const createTemplateSubscriptionMock = vi.mocked(createTemplateInspirationSubscription);
const getDetailMock = vi.mocked(getInspirationSubscriptionDetail);
const listCategoriesMock = vi.mocked(listInspirationDiscoveryCategories);
const listChannelsMock = vi.mocked(listInspirationDiscoveryChannels);
const listFollowsMock = vi.mocked(listInspirationFollows);
const listImageMediaMock = vi.mocked(listInspirationImageMedia);
const listPlatformsMock = vi.mocked(listInspirationDiscoveryPlatforms);
const listPopularChannelsMock = vi.mocked(listPopularInspirationDiscoveryChannels);
const listSubscriptionsMock = vi.mocked(listInspirationSubscriptions);
const readAllChannelsMock = vi.mocked(readAllInspirationChannels);
const readChannelMock = vi.mocked(readInspirationChannel);

function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((resolvePromise) => {
    resolve = resolvePromise;
  });
  return { promise, resolve };
}

describe("inspiration store workspace isolation", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    vi.clearAllMocks();
  });

  it("clears tenant data when active workspace changes", () => {
    const workspaceStore = useInspirationStore();
    const discoveryStore = useInspirationDiscoveryStore();
    const followStore = useInspirationFollowStore();
    const subscriptionStore = useInspirationSubscriptionStore();
    workspaceStore.activateWorkspace(10);
    discoveryStore.$patch({
      platforms: [
        {
          channelCount: 1,
          platformId: 101,
          platformKey: "example",
          platformName: "Example",
          platformType: "media",
          subscriberCount: 1,
          subscriptionTypeKeys: ["new-media"],
        },
      ],
    });
    followStore.$patch({
      followsLoaded: true,
    });
    subscriptionStore.$patch({
      timeline: [
        {
          channelId: 100,
          channelKey: "workspace-10-feed",
          channelName: "Workspace 10",
          inspirationType: "article",
          itemId: 501,
          title: "Workspace 10 item",
        },
      ],
    });

    workspaceStore.activateWorkspace(20);

    expect(workspaceStore.workspaceKey).toBe("20");
    expect(followStore.followsLoaded).toBe(false);
    expect(subscriptionStore.timeline).toEqual([]);
    expect(discoveryStore.platforms).toEqual([]);
    expect(discoveryStore.channels).toEqual([]);
    expect(subscriptionStore.subscriptionDetail).toBeNull();
  });

  it("marks only the selected subscription channel as read", async () => {
    readAllChannelsMock.mockResolvedValue([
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
        unreadCount: 0,
      },
    ]);
    const store = useInspirationSubscriptionStore();
    store.$patch({
      timeline: [
        {
          channelId: 71,
          channelKey: "channel-71",
          channelName: "频道 71",
          inspirationType: "article",
          itemId: 1,
          title: "内容 1",
          unread: true,
        },
        {
          channelId: 72,
          channelKey: "channel-72",
          channelName: "频道 72",
          inspirationType: "article",
          itemId: 2,
          title: "内容 2",
          unread: true,
        },
      ],
    });

    await store.markAllRead(71);

    expect(readAllChannelsMock).toHaveBeenCalledWith(71);
    expect(store.timeline.find((item) => String(item.channelId) === "71")?.unread).toBe(false);
    expect(store.timeline.find((item) => String(item.channelId) === "72")?.unread).toBe(true);
  });

  it("marks the opened item read in every subscription presentation", async () => {
    readChannelMock.mockResolvedValue({
      channelId: 71,
      followId: 801,
      followScene: "subscription",
      inspirationType: "image",
      key: "channel:71",
      name: "图片订阅",
      pinned: false,
      sortWeight: 0,
      targetId: 71,
      targetType: "channel",
      unreadCount: 1,
    });
    const store = useInspirationSubscriptionStore();
    store.$patch({
      imageTimeline: [
        {
          channelId: 71,
          channelKey: "channel-71",
          channelName: "频道 71",
          itemId: 501,
          media: {
            mediaKey: "image-501",
            playbackAvailable: false,
            playbackMode: "external",
            type: "image",
          },
          mediaPosition: 1,
          sameItemMediaCount: 1,
          title: "图片内容",
          unread: true,
        },
      ],
      subscriptionDetail: {
        channelId: 71,
        channelKey: "channel-71",
        channelName: "频道 71",
        contentBody: "",
        contentFormat: "none",
        contentSizeBytes: 0,
        contentStatus: "ready",
        inspirationType: "image",
        itemId: 501,
        media: [],
        title: "图片内容",
        unread: true,
      },
      timeline: [
        {
          channelId: 71,
          channelKey: "channel-71",
          channelName: "频道 71",
          inspirationType: "image",
          itemId: 501,
          title: "图片内容",
          unread: true,
        },
      ],
    });

    await store.markItemRead(71, 501);

    expect(readChannelMock).toHaveBeenCalledWith(71, 501);
    expect(store.timeline[0]?.unread).toBe(false);
    expect(store.imageTimeline[0]?.unread).toBe(false);
    expect(store.subscriptionDetail?.unread).toBe(false);
  });

  it("shares one follow request while the same workspace is loading", async () => {
    const workspaceStore = useInspirationStore();
    const store = useInspirationFollowStore();
    const pending = deferred<Awaited<ReturnType<typeof listInspirationFollows>>>();
    listFollowsMock.mockReturnValue(pending.promise);
    workspaceStore.activateWorkspace(10);

    const first = store.loadFollows();
    const second = store.loadFollows();
    pending.resolve([]);

    await expect(Promise.all([first, second])).resolves.toEqual([[], []]);
    expect(listFollowsMock).toHaveBeenCalledTimes(1);
  });

  it("does not insert a late subscription into another workspace", async () => {
    const store = useInspirationFollowStore();
    store.activateWorkspace("10");
    const pending = deferred<Awaited<ReturnType<typeof createInspirationFollow>>>();
    createFollowMock.mockReturnValue(pending.promise);
    const creation = store.followTarget("channel", 1, "subscription", "article");
    store.activateWorkspace("20");
    pending.resolve({
      followId: 1,
      targetId: 1,
      targetType: "channel",
      followScene: "subscription",
      key: "old",
      name: "Old",
      inspirationType: "article",
      pinned: false,
      sortWeight: 0,
      unreadCount: 0,
    });
    await creation;
    expect(store.follows).toEqual([]);
  });

  it("keeps the newest timeline when an older request finishes last", async () => {
    const store = useInspirationSubscriptionStore();
    const oldRequest = deferred<Awaited<ReturnType<typeof listInspirationSubscriptions>>>();
    const newRequest = deferred<Awaited<ReturnType<typeof listInspirationSubscriptions>>>();
    listSubscriptionsMock.mockReturnValueOnce(oldRequest.promise).mockReturnValueOnce(newRequest.promise);

    const oldLoad = store.loadTimeline({ keyword: "old" });
    const newLoad = store.loadTimeline({ keyword: "new" });
    newRequest.resolve({
      hasMore: false,
      items: [
        {
          channelId: 20,
          channelKey: "new-feed",
          channelName: "New feed",
          inspirationType: "article",
          itemId: 2,
          title: "Newest result",
        },
      ],
    });
    await newLoad;
    oldRequest.resolve({ hasMore: false, items: [] });
    await oldLoad;

    expect(store.timeline.map((item) => item.itemId)).toEqual([2]);
  });

  it("clears previous channel content while a new timeline is loading", async () => {
    const store = useInspirationSubscriptionStore();
    const timelineRequest = deferred<Awaited<ReturnType<typeof listInspirationSubscriptions>>>();
    const imageRequest = deferred<Awaited<ReturnType<typeof listInspirationImageMedia>>>();
    store.$patch({
      timeline: [
        {
          channelId: 10,
          channelKey: "old-social",
          channelName: "Old social",
          inspirationType: "social",
          itemId: 1,
          title: "Old Twitter content",
        },
      ],
      timelineHasMore: true,
      timelineLoadedMore: true,
      timelineNextCursorFeedTime: "2026-07-18T12:30:00+08:00",
      timelineNextCursorItemId: 1,
      imageTimeline: [
        {
          channelId: 20,
          channelKey: "old-image",
          channelName: "Old image",
          itemId: 2,
          media: {
            mediaKey: "old-image-2",
            playbackAvailable: false,
            playbackMode: "external",
            type: "image",
          },
          mediaPosition: 1,
          sameItemMediaCount: 1,
          title: "Old image content",
        },
      ],
      imageTimelineHasMore: true,
      imageTimelineLoadedMore: true,
      imageTimelineNextCursorFeedTime: "2026-07-18T12:30:00+08:00",
      imageTimelineNextCursorItemId: 2,
      imageTimelineNextCursorMediaKey: "old-image-2",
    });
    listSubscriptionsMock.mockReturnValueOnce(timelineRequest.promise);
    listImageMediaMock.mockReturnValueOnce(imageRequest.promise);

    const timelineLoad = store.loadTimeline({ channelId: 11 });
    expect(store.timeline).toEqual([]);
    expect(store.timelineHasMore).toBe(false);
    expect(store.timelineLoadedMore).toBe(false);
    expect(store.timelineNextCursorFeedTime).toBe("");
    expect(store.timelineNextCursorItemId).toBeUndefined();
    timelineRequest.resolve({ hasMore: false, items: [] });
    await timelineLoad;

    const imageLoad = store.loadImageTimeline({ channelId: 21 });
    expect(store.imageTimeline).toEqual([]);
    expect(store.imageTimelineHasMore).toBe(false);
    expect(store.imageTimelineLoadedMore).toBe(false);
    expect(store.imageTimelineNextCursorFeedTime).toBe("");
    expect(store.imageTimelineNextCursorItemId).toBeUndefined();
    expect(store.imageTimelineNextCursorMediaKey).toBe("");
    imageRequest.resolve({ hasMore: false, items: [] });
    await imageLoad;
  });

  it("refreshes the timeline first page without dropping loaded history", async () => {
    const store = useInspirationSubscriptionStore();
    listSubscriptionsMock
      .mockResolvedValueOnce({
        hasMore: true,
        items: [
          {
            channelId: 20,
            channelKey: "feed",
            channelName: "Feed",
            inspirationType: "article",
            itemId: 1,
            title: "第一页",
          },
        ],
        nextCursorFeedTime: "2026-07-21T09:00:00+08:00",
        nextCursorItemId: 1,
      })
      .mockResolvedValueOnce({
        hasMore: false,
        items: [
          {
            channelId: 20,
            channelKey: "feed",
            channelName: "Feed",
            inspirationType: "article",
            itemId: 2,
            title: "历史页",
          },
        ],
      })
      .mockResolvedValueOnce({
        hasMore: true,
        items: [
          {
            channelId: 20,
            channelKey: "feed",
            channelName: "Feed",
            inspirationType: "article",
            itemId: 3,
            title: "自动刷新新增",
          },
          {
            channelId: 20,
            channelKey: "feed",
            channelName: "Feed",
            inspirationType: "article",
            itemId: 1,
            title: "第一页已更新",
          },
        ],
        nextCursorFeedTime: "2026-07-21T09:00:00+08:00",
        nextCursorItemId: 1,
      });

    await store.loadTimeline({ channelId: 20, limit: 1 });
    await store.loadMoreTimeline({ channelId: 20, limit: 1 });
    await store.refreshTimeline({ channelId: 20, limit: 1 }, { silent: true });

    expect(store.timeline.map((item) => item.itemId)).toEqual([3, 1, 2]);
    expect(store.timeline[1]?.title).toBe("第一页已更新");
    expect(store.timelineHasMore).toBe(false);
    expect(store.timelineNextCursorItemId).toBeUndefined();
  });

  it("does not reopen detail when a closed request finishes later", async () => {
    const store = useInspirationSubscriptionStore();
    const pending = deferred<Awaited<ReturnType<typeof getInspirationSubscriptionDetail>>>();
    getDetailMock.mockReturnValue(pending.promise);

    const load = store.loadSubscriptionDetail(501);
    store.clearSubscriptionDetail();
    pending.resolve({
      channelId: 20,
      channelKey: "detail-feed",
      channelName: "Detail feed",
      contentBody: "detail body",
      contentFormat: "text",
      contentSizeBytes: 11,
      contentStatus: "ready",
      inspirationType: "article",
      itemId: 501,
      media: [],
      title: "Closed detail",
    });
    await load;

    expect(store.subscriptionDetail).toBeNull();
  });

  it("keeps the newest discovery platform query result", async () => {
    const store = useInspirationDiscoveryStore();
    const oldRequest = deferred<Awaited<ReturnType<typeof listInspirationDiscoveryPlatforms>>>();
    const newRequest = deferred<Awaited<ReturnType<typeof listInspirationDiscoveryPlatforms>>>();
    listPlatformsMock.mockReturnValueOnce(oldRequest.promise).mockReturnValueOnce(newRequest.promise);

    const oldLoad = store.loadPlatforms("category", { subscriptionTypeKey: "blog" });
    const newLoad = store.loadPlatforms("category", { subscriptionTypeKey: "design" });
    newRequest.resolve({
      hasMore: false,
      items: [
        {
          channelCount: 2,
          platformId: 2,
          platformKey: "new",
          platformName: "New",
          platformType: "media",
          subscriberCount: 20,
          subscriptionTypeKeys: ["design"],
        },
      ],
      pageNo: 1,
      pageSize: 20,
      total: 1,
    });
    await newLoad;
    oldRequest.resolve({ hasMore: false, items: [], pageNo: 1, pageSize: 20, total: 0 });
    await oldLoad;

    expect(store.platforms.map((item) => item.platformId)).toEqual([2]);
  });

  it("appends discovery platform pages without replacing earlier results", async () => {
    const store = useInspirationDiscoveryStore();
    listPlatformsMock
      .mockResolvedValueOnce({
        hasMore: true,
        items: [
          {
            channelCount: 2,
            platformId: 1,
            platformKey: "first",
            platformName: "First",
            platformType: "media",
            subscriberCount: 20,
            subscriptionTypeKeys: ["design"],
          },
        ],
        pageNo: 1,
        pageSize: 20,
        total: 2,
      })
      .mockResolvedValueOnce({
        hasMore: false,
        items: [
          {
            channelCount: 1,
            platformId: 2,
            platformKey: "second",
            platformName: "Second",
            platformType: "media",
            subscriberCount: 10,
            subscriptionTypeKeys: ["design"],
          },
        ],
        pageNo: 2,
        pageSize: 20,
        total: 2,
      });

    await store.loadPlatforms("category", { pageNo: 1, pageSize: 20 });
    await store.loadPlatforms("category", { pageNo: 2, pageSize: 20 }, { append: true });

    expect(store.platforms.map((item) => item.platformId)).toEqual([1, 2]);
    expect(store.platformsHasMore).toBe(false);
    expect(store.platformsPageNo).toBe(2);
  });

  it("loads categories and subscribes with the selected user inspiration type", async () => {
    const discoveryStore = useInspirationDiscoveryStore();
    const followStore = useInspirationFollowStore();
    listCategoriesMock.mockResolvedValue([{ key: "design", label: "设计", platformCount: 2 }]);
    listChannelsMock.mockResolvedValue({
      hasMore: false,
      items: [],
      pageNo: 1,
      pageSize: 20,
      platformId: 101,
      platformKey: "bilibili",
      platformName: "哔哩哔哩",
      total: 0,
    });
    createFollowMock.mockResolvedValue({
      channelId: 501,
      followId: 1,
      followScene: "subscription",
      inspirationType: "image",
      key: "design-feed",
      name: "Design feed",
      pinned: false,
      sortWeight: 0,
      targetId: 501,
      targetType: "channel",
      unreadCount: 0,
    });

    await discoveryStore.loadCategories();
    await discoveryStore.loadChannels({ platformId: 101 });
    await followStore.followTarget("channel", 501, "subscription", "image");

    expect(discoveryStore.categories).toEqual([{ key: "design", label: "设计", platformCount: 2 }]);
    expect(createFollowMock).toHaveBeenCalledWith({
      followScene: "subscription",
      inspirationType: "image",
      targetId: 501,
      targetType: "channel",
    });
  });

  it("loads popular RSS channels directly instead of returning platform cards", async () => {
    const store = useInspirationDiscoveryStore();
    listPopularChannelsMock.mockResolvedValue({
      hasMore: false,
      items: [
        {
          channelId: 501,
          channelKey: "bilibili-up-posts",
          channelName: "UP主投稿",
          entryType: "executable_channel",
          followed: false,
          followable: true,
          subscriptionAvailable: true,
          subscriptionStatus: "available",
          platformId: 101,
          platformKey: "bilibili",
          platformName: "哔哩哔哩",
          subscriberCount: 18,
          templateSchemaJson: "{}",
        },
      ],
      pageNo: 1,
      pageSize: 20,
      platformId: 0,
      platformKey: "",
      platformName: "",
      total: 1,
    });

    await store.loadPopularChannels({ pageNo: 1, pageSize: 20 });

    expect(store.channels.map((item) => item.channelId)).toEqual([501]);
    expect(store.platforms).toEqual([]);
    expect(listPopularChannelsMock).toHaveBeenCalledWith({ pageNo: 1, pageSize: 20 });
  });

  it("adds a parameterized template subscription to the shared follow menu", async () => {
    const discoveryStore = useInspirationDiscoveryStore();
    const followStore = useInspirationFollowStore();
    createTemplateSubscriptionMock.mockResolvedValue({
      channelId: 601,
      followId: 11,
      followScene: "subscription",
      inspirationType: "video",
      key: "youtube-channel-UC123",
      name: "YouTube Channel · UC123",
      pinned: false,
      sortWeight: 0,
      targetId: 601,
      targetType: "channel",
      unreadCount: 0,
    });

    await discoveryStore.createTemplateSubscription({
      inspirationType: "video",
      parameters: { channelId: "UC123" },
      templateChannelId: 3203,
    });

    expect(followStore.follows).toHaveLength(1);
    expect(followStore.follows[0]?.channelId).toBe(601);
    expect(createTemplateSubscriptionMock).toHaveBeenCalledWith({
      inspirationType: "video",
      parameters: { channelId: "UC123" },
      templateChannelId: 3203,
    });
  });
});
